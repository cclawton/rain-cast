package com.rainapp.nowcast

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/**
 * @param minutes minutes after "now"
 * @param chance fraction of the sampled neighbourhood that is raining, 0..1
 * @param rateIfRaining typical mm/h where it is raining in that neighbourhood
 * @param covered false when the rain for this time would come from beyond the radar image
 */
data class Step(
    val minutes: Int,
    val chance: Double,
    val rateIfRaining: Double,
    val covered: Boolean,
) {
    val expectedRate get() = chance * rateIfRaining
}

enum class Confidence { HIGH, MEDIUM, LOW }

data class Forecast(
    val steps: List<Step>,
    val motion: Motion?,
    val rangeKm: Int,
    val radarTimeEpochSeconds: Long,
    val rainingNow: Boolean,
    /** Rain area nearby is changing quickly, so showers may form or die on the way. */
    val developing: Boolean,
    val confidence: Confidence,
) {
    /** Minutes until rain is more likely than not, or null if that does not happen. */
    val startsInMinutes get() = steps.firstOrNull { it.covered && it.chance >= LIKELY }?.minutes

    /** For rain that is falling now: when it drops below likely and stays there for 15 minutes. */
    val stopsInMinutes: Int?
        get() {
            if (!rainingNow) return null
            val known = steps.takeWhile { it.covered }
            return known.indices.firstOrNull { i ->
                i + 2 < known.size && (i..i + 2).all { known[it].chance < LIKELY }
            }?.let { known[it].minutes }
        }

    val totalMm get() = steps.sumOf { it.expectedRate } * Forecaster.STEP_MINUTES / 60.0

    companion object {
        const val LIKELY = 0.5
    }
}

/** Tunable so the backtest can compare variants. */
data class Tuning(
    /** Neighbourhood radius at the moment of the latest frame. */
    val baseRadiusKm: Double = 2.0,
    /** How fast the neighbourhood widens when the motion match is perfect, km per minute. */
    val spreadKmPerMinute: Double = 0.22,
    /** Extra widening as the motion match gets worse. */
    val doubtKmPerMinute: Double = 0.45,
    val maxRadiusKm: Double = 25.0,
    val useMotion: Boolean = true,
    /** Search near the user before falling back to the whole image. */
    val localMotionRadiusKm: Double? = 60.0,
)

object Forecaster {
    const val STEP_MINUTES = 5
    const val HORIZON_MINUTES = 90

    /**
     * @param frames oldest first
     * @param nowEpochSeconds the radar is always a few minutes old, and that delay is
     * included in how far the rain has travelled
     */
    fun forecast(
        frames: List<Frame>,
        radar: Radar,
        rangeKm: Int,
        latitude: Double,
        longitude: Double,
        nowEpochSeconds: Long,
        tuning: Tuning = Tuning(),
        /** Pass a precomputed estimate to avoid matching the frames again. */
        motion: Motion? = if (tuning.useMotion) motion(frames, radar, rangeKm, latitude, longitude, tuning) else null,
    ): Forecast {
        require(frames.isNotEmpty())
        val latest = frames.last()
        val (ux, uy) = radar.toPixel(latitude, longitude, rangeKm)
        val pxPerKm = (RainGrid.SIZE / 2.0) / rangeKm
        val age = ((nowEpochSeconds - latest.epochSeconds) / 60.0).coerceIn(0.0, 30.0)

        // With nothing to track, assume it stays put but admit we do not know.
        val quality = motion?.quality ?: 0.0
        val growthKm = tuning.spreadKmPerMinute + tuning.doubtKmPerMinute * (1 - quality)

        val steps = (0..HORIZON_MINUTES step STEP_MINUTES).map { minutes ->
            val lead = minutes + age
            val radiusKm = (tuning.baseRadiusKm + growthKm * lead).coerceAtMost(tuning.maxRadiusKm)
            sample(
                latest.grid,
                ux - (motion?.vx ?: 0.0) * lead,
                uy - (motion?.vy ?: 0.0) * lead,
                radiusKm * pxPerKm,
                minutes,
            )
        }

        val developing = isDeveloping(frames, motion, ux, uy, 40 * pxPerKm)
        val confidence = when {
            motion == null || motion.quality < 0.35 -> Confidence.LOW
            developing || motion.quality < 0.6 -> Confidence.MEDIUM
            else -> Confidence.HIGH
        }
        return Forecast(
            steps, motion, rangeKm, latest.epochSeconds,
            rainingNow = steps.first().chance >= Forecast.LIKELY,
            developing = developing,
            confidence = confidence,
        )
    }

    fun motion(
        frames: List<Frame>,
        radar: Radar,
        rangeKm: Int,
        latitude: Double,
        longitude: Double,
        tuning: Tuning = Tuning(),
    ): Motion? {
        val (x, y) = radar.toPixel(latitude, longitude, rangeKm)
        val wide = MotionEstimator.estimate(frames, rangeKm, x, y, null)
        val radius = tuning.localMotionRadiusKm ?: return wide
        val local = MotionEstimator.estimate(frames, rangeKm, x, y, radius) ?: return wide
        if (wide == null) return local
        // Trust the nearby echoes in proportion to how well they matched.
        val w = local.quality * local.quality
        val g = 0.5 * wide.quality * wide.quality
        if (w + g == 0.0) return wide
        return Motion(
            (local.vx * w + wide.vx * g) / (w + g),
            (local.vy * w + wide.vy * g) / (w + g),
            (local.quality * w + wide.quality * g) / (w + g),
        )
    }

    /** Rain statistics over a disc of the image, centred on where the rain is now. */
    fun sample(grid: RainGrid, cx: Double, cy: Double, radius: Double, minutes: Int): Step {
        var total = 0
        var known = 0
        var wet = 0
        var rate = 0.0
        val r = radius.coerceAtLeast(1.0)
        for (y in floor(cy - r).toInt()..ceil(cy + r).toInt()) {
            for (x in floor(cx - r).toInt()..ceil(cx + r).toInt()) {
                if (hypot(x - cx, y - cy) > r) continue
                total++
                if (!RainGrid.covers(x, y)) continue
                known++
                if (grid.level(x, y) > 0) {
                    wet++
                    rate += grid.rate(x, y)
                }
            }
        }
        if (total == 0 || known < total / 2) return Step(minutes, 0.0, 0.0, false)
        return Step(minutes, wet.toDouble() / known, if (wet == 0) 0.0 else rate / wet, true)
    }

    /** Compares wet area around the user with the same patch of moving air 20 minutes earlier. */
    private fun isDeveloping(
        frames: List<Frame>,
        motion: Motion?,
        x: Double,
        y: Double,
        radius: Double,
    ): Boolean {
        val latest = frames.last()
        val earlier = frames.lastOrNull { latest.epochSeconds - it.epochSeconds >= 19 * 60 } ?: return false
        val minutes = (latest.epochSeconds - earlier.epochSeconds) / 60.0
        val now = sample(latest.grid, x, y, radius, 0)
        val then = sample(
            earlier.grid,
            x - (motion?.vx ?: 0.0) * minutes,
            y - (motion?.vy ?: 0.0) * minutes,
            radius, 0,
        )
        if (!now.covered || !then.covered) return false
        if (now.chance < 0.02 && then.chance < 0.02) return false
        val ratio = (now.chance + 0.01) / (then.chance + 0.01)
        return ratio > 1.6 || ratio < 0.5
    }
}
