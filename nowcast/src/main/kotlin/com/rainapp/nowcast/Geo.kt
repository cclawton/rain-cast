package com.rainapp.nowcast

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_KM = 6371.0
private fun rad(deg: Double) = deg * PI / 180

fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val a = sin(rad(lat2 - lat1) / 2).pow(2) +
        cos(rad(lat1)) * cos(rad(lat2)) * sin(rad(lon2 - lon1) / 2).pow(2)
    return 2 * EARTH_KM * asin(sqrt(a))
}

data class Radar(val id: Int, val name: String, val latitude: Double, val longitude: Double) {
    fun productCode(rangeKm: Int): String {
        val digit = when (rangeKm) {
            512 -> 1
            256 -> 2
            128 -> 3
            64 -> 4
            else -> error("Unsupported range $rangeKm")
        }
        return "IDR%02d%d".format(id, digit)
    }

    fun distanceTo(lat: Double, lon: Double) = distanceKm(latitude, longitude, lat, lon)

    /** Image position of a place: the radar is the centre and the half width is [rangeKm]. */
    fun toPixel(lat: Double, lon: Double, rangeKm: Int): Pair<Double, Double> {
        val d = distanceTo(lat, lon)
        val y = sin(rad(lon - longitude)) * cos(rad(lat))
        val x = cos(rad(latitude)) * sin(rad(lat)) -
            sin(rad(latitude)) * cos(rad(lat)) * cos(rad(lon - longitude))
        val bearing = atan2(y, x)
        val px = d * (RainGrid.SIZE / 2) / rangeKm
        return RainGrid.SIZE / 2 + px * sin(bearing) to RainGrid.SIZE / 2 - px * cos(bearing)
    }
}

/** Radars that can see a place, nearest first. */
fun radarsNear(lat: Double, lon: Double, maxKm: Double = 450.0): List<Radar> =
    RADARS.map { it to it.distanceTo(lat, lon) }
        .filter { it.second <= maxKm }
        .sortedBy { it.second }
        .map { it.first }

/** Tightest product that still leaves room upstream of the user for rain to arrive from. */
fun rangeFor(distanceKm: Double): Int = when {
    distanceKm <= 60 -> 128
    distanceKm <= 190 -> 256
    else -> 512
}
