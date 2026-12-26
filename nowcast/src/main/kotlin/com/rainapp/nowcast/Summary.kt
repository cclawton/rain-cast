package com.rainapp.nowcast

import kotlin.math.roundToInt

enum class Intensity(val label: String, val fromMmPerHour: Double) {
    LIGHT("Light", 0.0),
    MODERATE("Moderate", 2.5),
    HEAVY("Heavy", 10.0);

    companion object {
        fun of(mmPerHour: Double) = entries.last { mmPerHour >= it.fromMmPerHour }
    }
}

/** Below this the headline does not mention rain at all. */
private const val POSSIBLE = 0.2

/** One sentence answering "when will it rain, and how hard?". */
fun Forecast.headline(): String {
    val known = steps.takeWhile { it.covered }
    if (known.isEmpty()) return "Outside radar coverage"
    val horizon = known.last().minutes

    fun strength(from: Int): String {
        val wet = known.filter { it.minutes >= from && it.chance >= Forecast.LIKELY }.take(6)
        val peak = wet.maxOfOrNull { it.rateIfRaining } ?: 0.0
        return Intensity.of(peak).label
    }

    if (rainingNow) {
        val stop = stopsInMinutes
        val now = "${strength(0)} rain now"
        return if (stop == null) "$now, continuing for $horizon min or more"
        else "$now, easing in about ${stop.coerceAtLeast(5)} min"
    }
    startsInMinutes?.let {
        return if (it == 0) "${strength(0)} rain arriving now" else "${strength(it)} rain in about $it min"
    }
    val possible = known.firstOrNull { it.chance >= POSSIBLE }
    if (possible != null) {
        val best = (known.maxOf { it.chance } * 10).roundToInt() * 10
        return "Showers possible from about ${possible.minutes} min (up to $best%)"
    }
    return "No rain expected for $horizon min"
}

/** Caveats worth reading alongside the headline. */
fun Forecast.notes(): List<String> = buildList {
    val m = motion
    if (m == null) {
        add("Not enough rain on radar to measure which way it is moving.")
    } else {
        val speed = m.speedKmH(rangeKm)
        add(
            if (speed < 5) "Rain is barely moving."
            else "Rain is moving from the ${compass(m.fromDegrees())} at about ${speed.roundToInt()} km/h."
        )
    }
    if (developing) add("Showers are forming or fading nearby, so timing is less certain.")
    val known = steps.takeWhile { it.covered }
    if (known.size < steps.size && known.isNotEmpty()) {
        add("Beyond ${known.last().minutes} min the rain would come from outside this radar's view.")
    }
}

fun compass(degrees: Double): String {
    val names = listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")
    return names[((degrees + 22.5) / 45).toInt() % 8]
}
