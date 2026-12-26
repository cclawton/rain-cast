package com.rainapp.nowcast

import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.random.Random

fun loadGrid(file: File): RainGrid {
    val image = ImageIO.read(file)
    return RainGrid.fromArgb(image.getRGB(0, 0, 512, 512, null, 0, 512))
}

private class Score {
    var n = 0
    var brier = 0.0
    var mae = 0.0
    var hits = 0
    var misses = 0
    var falseAlarms = 0

    fun add(step: Step, actual: Step) {
        val wet = if (actual.chance >= 0.5) 1.0 else 0.0
        val said = step.chance >= 0.5
        n++
        brier += (step.chance - wet) * (step.chance - wet)
        mae += abs(step.expectedRate - actual.expectedRate)
        if (said && wet == 1.0) hits++
        if (!said && wet == 1.0) misses++
        if (said && wet == 0.0) falseAlarms++
    }

    override fun toString() = "brier %.4f  csi %.3f  mae %.3f  (n=%d)".format(
        brier / n, hits.toDouble() / (hits + misses + falseAlarms).coerceAtLeast(1), mae / n, n,
    )
}

/** Forecasts points where rain was about at earlier times and compares with what then fell. */
fun main(args: Array<String>) {
    val byProduct = File(args[0]).listFiles { f -> f.name.endsWith(".png") }.orEmpty()
        .groupBy { it.name.substringBefore('.') }
    val variants = linkedMapOf(
        "stay-put, single spot" to Tuning(useMotion = false, baseRadiusKm = 1.0, spreadKmPerMinute = 0.0, doubtKmPerMinute = 0.0),
        "traced, single spot" to Tuning(baseRadiusKm = 1.0, spreadKmPerMinute = 0.0, doubtKmPerMinute = 0.0),
        "shipped" to Tuning(),
        "shipped, without motion" to Tuning(useMotion = false),
        "narrower" to Tuning(spreadKmPerMinute = 0.10, doubtKmPerMinute = 0.20),
        "wider" to Tuning(spreadKmPerMinute = 0.35, doubtKmPerMinute = 0.70, maxRadiusKm = 40.0),
    )
    val leads = listOf(10, 20, 30, 45, 60)
    val scores = variants.keys.associateWith { leads.associateWith { Score() } }

    byProduct.entries.toList().parallelStream().forEach { (code, files) ->
        val random = Random(code.hashCode())
        val names = FrameName.findAll(files.joinToString(" ") { it.name }, code)
        val dir = files.first().parentFile
        val frames = names.map { Frame(it.epochSeconds, loadGrid(File(dir, it.fileName))) }
        val latest = frames.lastOrNull() ?: return@forEach
        if (latest.grid.levels.count { it > 0 } < 4000) return@forEach
        val range = when (code.last()) { '2' -> 256; '3' -> 128; else -> return@forEach }
        val radar = RADARS.firstOrNull { it.productCode(range) == code } ?: return@forEach
        val kmPerPixel = range / 256.0

        var issue = 8
        while (issue + 2 < frames.size) {
            val history = frames.subList(0, issue + 1)
            val now = history.last().epochSeconds
            // Places within reach of rain: random spots within ~20 km of a current echo.
            val wet = history.last().grid.levels.indices.filter { history.last().grid.levels[it] > 0 }
            var made = 0
            var tries = 0
            while (made < 16 && tries++ < 500 && wet.isNotEmpty()) {
                val at = wet[random.nextInt(wet.size)]
                val spread = (20 / kmPerPixel).toInt()
                val x = at % 512 + random.nextInt(-spread, spread + 1)
                val y = at / 512 + random.nextInt(-spread, spread + 1)
                if (x !in 64..448 || y !in 64..448) continue
                made++
                val dxKm = (x - 256) * kmPerPixel
                val dyKm = (256 - y) * kmPerPixel
                val lat = radar.latitude + dyKm / 111.2
                val lon = radar.longitude + dxKm / (111.2 * kotlin.math.cos(Math.toRadians(lat)))
                val local = Forecaster.motion(history, radar, range, lat, lon)
                val wide = Forecaster.motion(history, radar, range, lat, lon, Tuning(localMotionRadiusKm = null))
                for ((name, tuning) in variants) {
                    val motion = when {
                        !tuning.useMotion -> null
                        tuning.localMotionRadiusKm == null -> wide
                        else -> local
                    }
                    val forecast = Forecaster.forecast(history, radar, range, lat, lon, now, tuning, motion)
                    for (lead in leads) {
                        val target = frames.firstOrNull { abs(it.epochSeconds - now - lead * 60) <= 90 } ?: continue
                        val step = forecast.steps.first { it.minutes == lead }
                        val actual = Forecaster.sample(target.grid, x.toDouble(), y.toDouble(), 1.0 / kmPerPixel, lead)
                        if (step.covered) synchronized(scores) { scores.getValue(name).getValue(lead).add(step, actual) }
                    }
                }
            }
            issue += 3
        }
        println("done $code")
    }
    for ((name, byLead) in scores) {
        println("\n== $name")
        byLead.forEach { (lead, score) -> println("  +%2d min  %s".format(lead, score)) }
    }
}
