package com.rainapp.domain.model

import java.time.Instant

/**
 * Represents a rain prediction at a specific point in time.
 *
 * @param timestamp When this prediction applies to
 * @param minutesFromNow Minutes from the current time
 * @param intensity Rain intensity on BOM scale (0-15)
 * @param rainRateMmHr Estimated rain rate in mm/hour
 * @param confidence Prediction confidence (0.0 to 1.0)
 */
data class RainPrediction(
    val timestamp: Instant,
    val minutesFromNow: Int,
    val intensity: Int,
    val rainRateMmHr: Double,
    val confidence: Double
) {
    val isRaining: Boolean get() = intensity > 0

    val intensityDescription: String get() = when {
        intensity == 0 -> "No rain"
        intensity <= 2 -> "Light rain"
        intensity <= 5 -> "Moderate rain"
        intensity <= 10 -> "Heavy rain"
        else -> "Intense rain"
    }
}

/**
 * Container for a full rain forecast including historical and predicted data.
 */
data class RainForecast(
    val location: LocationPoint,
    val radarStation: RadarStation,
    val generatedAt: Instant,
    val predictions: List<RainPrediction>,
    val rainMovement: RainMovement?
) {
    val currentIntensity: Int get() = predictions.firstOrNull()?.intensity ?: 0

    val isCurrentlyRaining: Boolean get() = currentIntensity > 0

    val minutesUntilRain: Int? get() {
        if (isCurrentlyRaining) return 0
        return predictions.firstOrNull { it.isRaining }?.minutesFromNow
    }

    val minutesUntilRainStops: Int? get() {
        if (!isCurrentlyRaining) return null
        return predictions.firstOrNull { !it.isRaining }?.minutesFromNow
    }

    val maxIntensityNext30Min: Int get() =
        predictions.filter { it.minutesFromNow <= 30 }.maxOfOrNull { it.intensity } ?: 0

    val maxIntensityNext60Min: Int get() =
        predictions.filter { it.minutesFromNow <= 60 }.maxOfOrNull { it.intensity } ?: 0
}

/**
 * Represents the detected movement of rain across the radar.
 */
data class RainMovement(
    val directionDegrees: Double,  // Direction rain is coming FROM (meteorological convention)
    val speedKmH: Double,          // Speed of rain movement
    val confidence: Double         // Confidence in the movement detection
) {
    val directionDescription: String get() {
        val normalized = ((directionDegrees % 360) + 360) % 360
        return when {
            normalized < 22.5 || normalized >= 337.5 -> "North"
            normalized < 67.5 -> "Northeast"
            normalized < 112.5 -> "East"
            normalized < 157.5 -> "Southeast"
            normalized < 202.5 -> "South"
            normalized < 247.5 -> "Southwest"
            normalized < 292.5 -> "West"
            else -> "Northwest"
        }
    }
}

/**
 * Simple location point.
 */
data class LocationPoint(
    val latitude: Double,
    val longitude: Double
)
