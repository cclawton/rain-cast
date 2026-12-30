package com.rainapp.nowcast

import java.util.stream.IntStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sqrt

/** Echo motion in image pixels per minute (+x east, +y south), with a 0..1 match quality. */
data class Motion(val vx: Double, val vy: Double, val quality: Double) {
    fun speedKmH(rangeKm: Int) = hypot(vx, vy) * 60 * rangeKm / (RainGrid.SIZE / 2)

    /** Compass bearing the rain is coming from. */
    fun fromDegrees(): Double = (Math.toDegrees(kotlin.math.atan2(-vx, vy)) + 360) % 360
}

/**
 * Finds the velocity that best lines up older frames with newer ones.
 *
 * Every frame pair scores every candidate velocity and the scores are averaged before a
 * winner is picked. One noisy pair then cannot drag the answer around, which averaging
 * the per-pair winners would allow.
 */
object MotionEstimator {
    private const val CELL = 4
    private const val N = RainGrid.SIZE / CELL
    private const val MAX_SPEED_KMH = 120.0
    private const val MIN_WET_CELLS = 12

    /** Coarse log-rain field; log keeps one heavy core from dominating the match. */
    private fun coarsen(grid: RainGrid): FloatArray {
        val out = FloatArray(N * N)
        for (y in RainGrid.TOP until RainGrid.BOTTOM) {
            for (x in 0 until RainGrid.SIZE) {
                val level = grid.level(x, y)
                if (level > 0) out[(y / CELL) * N + x / CELL] += LOG_RATE[level] / (CELL * CELL)
            }
        }
        return out
    }

    private val LOG_RATE = FloatArray(16) { ln(1.0 + RainGrid.RATE_MM_H[it]).toFloat() }

    private class Window(val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    /**
     * @param focusX where the user is, in image pixels
     * @param radiusKm limit the match to echoes this close to the user, or null for the whole image
     */
    fun estimate(
        frames: List<Frame>,
        rangeKm: Int,
        focusX: Double,
        focusY: Double,
        radiusKm: Double?,
    ): Motion? {
        if (frames.size < 2) return null
        val latest = frames.last().epochSeconds
        val recent = frames.filter { latest - it.epochSeconds <= 45 * 60 }
        val fields = recent.map { coarsen(it.grid) }

        val kmPerCell = rangeKm.toDouble() / (RainGrid.SIZE / 2) * CELL
        val window = if (radiusKm == null) {
            Window(0, 0, N, N)
        } else {
            val r = radiusKm / kmPerCell
            val cx = focusX / CELL
            val cy = focusY / CELL
            Window(
                (cx - r).toInt().coerceIn(0, N), (cy - r).toInt().coerceIn(0, N),
                ceil(cx + r).toInt().coerceIn(0, N), ceil(cy + r).toInt().coerceIn(0, N),
            )
        }

        var wet = 0
        val last = fields.last()
        for (y in window.y0 until window.y1) for (x in window.x0 until window.x1) {
            if (last[y * N + x] > 0.05f) wet++
        }
        if (wet < MIN_WET_CELLS) return null

        // Pairs 10 to 20 minutes apart: long enough to move several cells, short enough
        // that the cells have not changed beyond recognition.
        class Pair(val a: FloatArray, val b: FloatArray, val minutes: Double, val weight: Double)
        val pairs = mutableListOf<Pair>()
        for (j in recent.indices) for (i in 0 until j) {
            val minutes = (recent[j].epochSeconds - recent[i].epochSeconds) / 60.0
            if (minutes < 9 || minutes > 21) continue
            val age = (latest - recent[j].epochSeconds) / 60.0
            pairs += Pair(fields[i], fields[j], minutes, 1.0 / (1 + age / 15))
        }
        if (pairs.isEmpty()) return null

        // Velocity grid in cells per minute, spaced so a 15 minute pair moves half a cell a step.
        val step = 1.0 / 30
        val max = ceil(MAX_SPEED_KMH / 60 / kmPerCell / step).toInt()
        val side = 2 * max + 1
        val score = DoubleArray(side * side)
        var weights = 0.0

        // Matching is most of the work and each pair is independent. Adding them up stays in
        // order below, so the answer does not depend on which finishes first.
        fun reachOf(p: Pair) = ceil(max * step * p.minutes).toInt() + 1
        val surfaces = arrayOfNulls<DoubleArray>(pairs.size)
        IntStream.range(0, pairs.size).parallel().forEach {
            surfaces[it] = correlate(pairs[it].a, pairs[it].b, window, reachOf(pairs[it]))
        }

        for ((n, p) in pairs.withIndex()) {
            val reach = reachOf(p)
            val surface = surfaces[n]!!
            val w = 2 * reach + 1
            for (j in 0 until side) for (i in 0 until side) {
                val dx = (i - max) * step * p.minutes + reach
                val dy = (j - max) * step * p.minutes + reach
                val x0 = floor(dx).toInt().coerceIn(0, w - 2)
                val y0 = floor(dy).toInt().coerceIn(0, w - 2)
                val fx = dx - x0
                val fy = dy - y0
                val top = surface[y0 * w + x0] * (1 - fx) + surface[y0 * w + x0 + 1] * fx
                val bottom = surface[(y0 + 1) * w + x0] * (1 - fx) + surface[(y0 + 1) * w + x0 + 1] * fx
                score[j * side + i] += p.weight * (top * (1 - fy) + bottom * fy)
            }
            weights += p.weight
        }

        var best = -1
        var bestScore = 0.0
        for (k in score.indices) {
            val i = k % side - max
            val j = k / side - max
            if (hypot(i.toDouble(), j.toDouble()) > max) continue
            if (score[k] > bestScore) {
                bestScore = score[k]
                best = k
            }
        }
        if (best < 0) return null

        val pxPerMinute = step * CELL
        return Motion(
            vx = (best % side - max) * pxPerMinute,
            vy = (best / side - max) * pxPerMinute,
            quality = (bestScore / weights).coerceIn(0.0, 1.0),
        )
    }

    /**
     * Cosine similarity between [a] inside the window and [b] shifted by each whole-cell
     * offset up to [reach].
     */
    private fun correlate(a: FloatArray, b: FloatArray, window: Window, reach: Int): DoubleArray {
        // Only wet cells of [a] contribute to the dot product, so visit just those.
        val xs = IntArray(N * N)
        val ys = IntArray(N * N)
        var count = 0
        var energyA = 0.0
        for (y in window.y0 until window.y1) for (x in window.x0 until window.x1) {
            val v = a[y * N + x]
            if (v > 0f) {
                xs[count] = x
                ys[count] = y
                count++
                energyA += v * v
            }
        }
        val side = 2 * reach + 1
        val out = DoubleArray(side * side)
        if (count == 0) return out

        // Summed-area table of b squared gives the energy under the shifted window.
        val sat = DoubleArray((N + 1) * (N + 1))
        for (y in 0 until N) for (x in 0 until N) {
            val v = b[y * N + x].toDouble()
            sat[(y + 1) * (N + 1) + x + 1] =
                v * v + sat[y * (N + 1) + x + 1] + sat[(y + 1) * (N + 1) + x] - sat[y * (N + 1) + x]
        }

        for (dy in -reach..reach) for (dx in -reach..reach) {
            var dot = 0.0
            for (k in 0 until count) {
                val x = xs[k] + dx
                val y = ys[k] + dy
                if (x in 0 until N && y in 0 until N) dot += a[ys[k] * N + xs[k]] * b[y * N + x]
            }
            val x0 = (window.x0 + dx).coerceIn(0, N)
            val x1 = (window.x1 + dx).coerceIn(0, N)
            val y0 = (window.y0 + dy).coerceIn(0, N)
            val y1 = (window.y1 + dy).coerceIn(0, N)
            val energyB = sat[y1 * (N + 1) + x1] - sat[y0 * (N + 1) + x1] -
                sat[y1 * (N + 1) + x0] + sat[y0 * (N + 1) + x0]
            if (energyB > 1e-9) out[(dy + reach) * side + dx + reach] = dot / sqrt(energyA * energyB)
        }
        return out
    }
}
