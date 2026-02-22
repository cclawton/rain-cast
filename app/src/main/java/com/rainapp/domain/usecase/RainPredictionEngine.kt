package com.rainapp.domain.usecase

import android.graphics.Bitmap
import android.graphics.Color
import com.rainapp.domain.model.*
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * Engine for analyzing radar sequences and predicting rain at a specific location.
 *
 * The algorithm:
 * 1. Convert user location to pixel coordinates on the radar image
 * 2. Analyze consecutive frames to detect rain movement (optical flow)
 * 3. Calculate velocity vector of rain movement
 * 4. Project future rain intensity at the user's location
 */
@Singleton
class RainPredictionEngine @Inject constructor() {

    companion object {
        // Prediction parameters
        private const val PREDICTION_MINUTES = 60
        private const val PREDICTION_INTERVAL = 5  // Minutes between predictions
        private const val ANALYSIS_RADIUS_PIXELS = 5  // Pixels to sample around location
    }

    /**
     * Generate a rain forecast for a specific location.
     */
    fun generateForecast(
        sequence: RadarSequence,
        location: LocationPoint
    ): RainForecast {
        // Convert location to pixel coordinates
        val pixelCoords = locationToPixel(location, sequence.station, sequence.range)

        // Analyze movement
        val movement = detectRainMovement(sequence, pixelCoords)

        // Generate predictions
        val predictions = generatePredictions(sequence, pixelCoords, movement)

        return RainForecast(
            location = location,
            radarStation = sequence.station,
            generatedAt = Instant.now(),
            predictions = predictions,
            rainMovement = movement
        )
    }

    /**
     * Get current rain intensity at a location from the latest frame.
     */
    fun getCurrentIntensity(
        bitmap: Bitmap,
        station: RadarStation,
        range: RadarRange,
        location: LocationPoint
    ): Int {
        val pixelCoords = locationToPixel(location, station, range)
        return sampleIntensity(bitmap, pixelCoords.first, pixelCoords.second)
    }

    /**
     * Convert a geographic location to pixel coordinates on the radar image.
     * RainViewer tiles are centered on the user's coordinates, so user is at center.
     */
    private fun locationToPixel(
        @Suppress("UNUSED_PARAMETER") location: LocationPoint,
        @Suppress("UNUSED_PARAMETER") station: RadarStation,
        @Suppress("UNUSED_PARAMETER") range: RadarRange
    ): Pair<Int, Int> {
        // RainViewer tiles are 512x512 and centered on the user's location
        return Pair(256, 256)
    }

    /**
     * Detect the movement of rain using consecutive frames.
     * Uses a simplified optical flow approach.
     */
    private fun detectRainMovement(
        sequence: RadarSequence,
        userPixel: Pair<Int, Int>
    ): RainMovement? {
        if (sequence.frames.size < 2) return null

        val bitmaps = sequence.frames
            .filter { it.bitmap != null }
            .sortedBy { it.timestamp }
            .map { it.bitmap!! }

        if (bitmaps.size < 2) return null

        // Analyze multiple frame pairs for more robust detection
        val movements = mutableListOf<Pair<Double, Double>>()

        for (i in 0 until bitmaps.size - 1) {
            val motion = detectFrameMotion(bitmaps[i], bitmaps[i + 1], userPixel)
            if (motion != null) {
                movements.add(motion)
            }
        }

        if (movements.isEmpty()) return null

        // Average the detected movements
        val avgDx = movements.map { it.first }.average()
        val avgDy = movements.map { it.second }.average()

        // Convert pixel movement to direction and speed
        val direction = Math.toDegrees(atan2(avgDx, -avgDy)).let {
            if (it < 0) it + 360 else it
        }

        // Calculate speed (pixels per frame interval to km/h)
        val pixelSpeed = sqrt(avgDx.pow(2) + avgDy.pow(2))
        val kmPerPixel = sequence.range.kilometers.toDouble() / 256  // Half image is range
        val minutesPerFrame = sequence.durationMinutes / (sequence.frameCount - 1).coerceAtLeast(1)
        val speedKmH = (pixelSpeed * kmPerPixel * 60) / minutesPerFrame.coerceAtLeast(1)

        // Confidence based on consistency of detected movements
        val confidence = if (movements.size >= 3) {
            val stdDx = movements.map { it.first }.standardDeviation()
            val stdDy = movements.map { it.second }.standardDeviation()
            val avgStd = (stdDx + stdDy) / 2
            (1.0 - (avgStd / 10.0).coerceIn(0.0, 1.0))
        } else 0.5

        return RainMovement(
            directionDegrees = direction,
            speedKmH = speedKmH.coerceIn(0.0, 150.0),
            confidence = confidence
        )
    }

    /**
     * Detect motion between two frames using block matching.
     */
    private fun detectFrameMotion(
        frame1: Bitmap,
        frame2: Bitmap,
        userPixel: Pair<Int, Int>
    ): Pair<Double, Double>? {
        val searchRadius = 20
        val blockSize = 8

        val cx = userPixel.first
        val cy = userPixel.second

        // Find rain pixels in frame1 near user location
        val rainPixels = mutableListOf<Pair<Int, Int>>()
        for (dy in -searchRadius..searchRadius) {
            for (dx in -searchRadius..searchRadius) {
                val x = cx + dx
                val y = cy + dy
                if (x >= 0 && x < frame1.width && y >= 0 && y < frame1.height) {
                    if (getIntensityFromColor(frame1.getPixel(x, y)) > 0) {
                        rainPixels.add(Pair(x, y))
                    }
                }
            }
        }

        if (rainPixels.isEmpty()) return null

        // Track movement of rain blocks
        val motions = mutableListOf<Pair<Double, Double>>()

        for ((px, py) in rainPixels.take(50)) {  // Limit for performance
            val bestMatch = findBestMatch(frame1, frame2, px, py, blockSize, searchRadius)
            if (bestMatch != null) {
                motions.add(Pair(bestMatch.first - px.toDouble(), bestMatch.second - py.toDouble()))
            }
        }

        if (motions.isEmpty()) return null

        return Pair(
            motions.map { it.first }.average(),
            motions.map { it.second }.average()
        )
    }

    /**
     * Find best matching block in frame2 for a block in frame1.
     */
    private fun findBestMatch(
        frame1: Bitmap,
        frame2: Bitmap,
        x: Int,
        y: Int,
        blockSize: Int,
        searchRadius: Int
    ): Pair<Int, Int>? {
        var bestScore = Double.MAX_VALUE
        var bestX = x
        var bestY = y

        val half = blockSize / 2

        for (dy in -searchRadius..searchRadius step 2) {
            for (dx in -searchRadius..searchRadius step 2) {
                val nx = x + dx
                val ny = y + dy

                if (nx - half < 0 || nx + half >= frame2.width ||
                    ny - half < 0 || ny + half >= frame2.height) continue

                var score = 0.0
                for (by in -half..half) {
                    for (bx in -half..half) {
                        val i1 = getIntensityFromColor(
                            frame1.getPixel(
                                (x + bx).coerceIn(0, frame1.width - 1),
                                (y + by).coerceIn(0, frame1.height - 1)
                            )
                        )
                        val i2 = getIntensityFromColor(frame2.getPixel(nx + bx, ny + by))
                        score += (i1 - i2).toDouble().pow(2)
                    }
                }

                if (score < bestScore) {
                    bestScore = score
                    bestX = nx
                    bestY = ny
                }
            }
        }

        return if (bestScore < 1000) Pair(bestX, bestY) else null
    }

    /**
     * Generate predictions for future rain intensity.
     */
    private fun generatePredictions(
        sequence: RadarSequence,
        userPixel: Pair<Int, Int>,
        movement: RainMovement?
    ): List<RainPrediction> {
        val predictions = mutableListOf<RainPrediction>()
        val now = Instant.now()
        val latestFrame = sequence.latestFrame?.bitmap ?: return predictions

        // Current intensity
        val currentIntensity = sampleIntensity(latestFrame, userPixel.first, userPixel.second)
        predictions.add(
            RainPrediction(
                timestamp = now,
                minutesFromNow = 0,
                intensity = currentIntensity,
                rainRateMmHr = intensityToRainRate(currentIntensity),
                confidence = 1.0
            )
        )

        // Project future based on movement
        if (movement != null && movement.speedKmH > 1.0) {
            val kmPerPixel = sequence.range.kilometers.toDouble() / 256
            val pixelsPerMinute = (movement.speedKmH / 60.0) / kmPerPixel

            val bearingRad = Math.toRadians(movement.directionDegrees)
            val dxPerMin = sin(bearingRad) * pixelsPerMinute
            val dyPerMin = -cos(bearingRad) * pixelsPerMinute

            for (minutes in PREDICTION_INTERVAL..PREDICTION_MINUTES step PREDICTION_INTERVAL) {
                // Project backwards from rain source
                val projectedX = userPixel.first - (dxPerMin * minutes).toInt()
                val projectedY = userPixel.second - (dyPerMin * minutes).toInt()

                val intensity = if (projectedX in 0 until latestFrame.width &&
                    projectedY in 0 until latestFrame.height) {
                    sampleIntensity(latestFrame, projectedX, projectedY)
                } else 0

                // Confidence decreases with time
                val confidence = (1.0 - (minutes.toDouble() / PREDICTION_MINUTES)) *
                        movement.confidence

                predictions.add(
                    RainPrediction(
                        timestamp = now.plusSeconds(minutes * 60L),
                        minutesFromNow = minutes,
                        intensity = intensity,
                        rainRateMmHr = intensityToRainRate(intensity),
                        confidence = confidence.coerceIn(0.1, 1.0)
                    )
                )
            }
        } else {
            // No movement detected, assume current conditions persist with decreasing confidence
            for (minutes in PREDICTION_INTERVAL..PREDICTION_MINUTES step PREDICTION_INTERVAL) {
                predictions.add(
                    RainPrediction(
                        timestamp = now.plusSeconds(minutes * 60L),
                        minutesFromNow = minutes,
                        intensity = currentIntensity,
                        rainRateMmHr = intensityToRainRate(currentIntensity),
                        confidence = (0.5 - (minutes.toDouble() / PREDICTION_MINUTES / 2)).coerceIn(0.1, 0.5)
                    )
                )
            }
        }

        return predictions
    }

    /**
     * Sample intensity at a pixel location, averaging non-zero nearby pixels.
     */
    private fun sampleIntensity(bitmap: Bitmap, x: Int, y: Int): Int {
        val samples = mutableListOf<Int>()

        for (dy in -ANALYSIS_RADIUS_PIXELS..ANALYSIS_RADIUS_PIXELS) {
            for (dx in -ANALYSIS_RADIUS_PIXELS..ANALYSIS_RADIUS_PIXELS) {
                val sx = (x + dx).coerceIn(0, bitmap.width - 1)
                val sy = (y + dy).coerceIn(0, bitmap.height - 1)
                samples.add(getIntensityFromColor(bitmap.getPixel(sx, sy)))
            }
        }

        // Average non-zero samples for accurate intensity reading
        val nonZero = samples.filter { it > 0 }
        return if (nonZero.isEmpty()) 0 else nonZero.average().toInt()
    }

    /**
     * Convert a pixel color to intensity scale (0-15) using RainViewer color scheme 2.
     *
     * RainViewer scheme 2 progression: Green → Yellow → Orange → Red → Dark red
     * dBZ 10-20: greens, dBZ 20-35: yellow-greens/yellows,
     * dBZ 35-45: oranges, dBZ 45-55+: reds/dark reds
     */
    private fun getIntensityFromColor(color: Int): Int {
        val alpha = Color.alpha(color)
        if (alpha < 30) return 0  // Transparent = no rain

        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)

        // Very dark or very bright with low saturation = no rain
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        if (maxC < 30) return 0

        // Gray (low saturation) = very light rain (dBZ ~10)
        if (maxC - minC < 30 && maxC > 150) return 1

        // Use HSV for robust color classification
        val hsv = FloatArray(3)
        Color.RGBToHSV(r, g, b, hsv)
        val hue = hsv[0]
        val sat = hsv[1]
        val value = hsv[2]

        if (sat < 0.15f) return if (value > 0.6f) 1 else 0

        return when {
            // Green range (dBZ 10-25): intensity 1-5
            hue in 80f..160f -> {
                val progress = (sat * value).coerceIn(0f, 1f)
                (1 + progress * 4).toInt().coerceIn(1, 5)
            }
            // Yellow-green (dBZ 25-30): intensity 5-6
            hue in 50f..80f -> if (value > 0.8f) 6 else 5
            // Yellow (dBZ 30-36): intensity 7-8
            hue in 35f..50f -> if (value > 0.9f) 8 else 7
            // Orange (dBZ 36-45): intensity 8-10
            hue in 15f..35f -> (8 + ((35 - hue) / 10).toInt()).coerceIn(8, 10)
            // Red (dBZ 45-55): intensity 11-13
            hue < 15f || hue >= 350f -> if (value > 0.6f) 11 else 13
            // Purple/magenta (dBZ 55+): intensity 14-15
            hue in 270f..350f -> if (hue > 310) 14 else 15
            // Blue (extreme dBZ): intensity 15
            hue in 200f..270f -> 15
            else -> 0
        }
    }

    /**
     * Convert intensity (0-15) to approximate rain rate in mm/hour.
     * Based on standard dBZ to rain rate relationship: Z = 200 * R^1.6
     */
    private fun intensityToRainRate(intensity: Int): Double {
        return when (intensity) {
            0 -> 0.0
            1 -> 0.2    // ~10 dBZ - drizzle
            2 -> 0.5    // ~14 dBZ
            3 -> 1.0    // ~18 dBZ - light rain
            4 -> 2.0    // ~22 dBZ
            5 -> 4.0    // ~26 dBZ - moderate
            6 -> 6.0    // ~29 dBZ
            7 -> 10.0   // ~32 dBZ
            8 -> 16.0   // ~35 dBZ - heavy
            9 -> 25.0   // ~38 dBZ
            10 -> 40.0  // ~42 dBZ - very heavy
            11 -> 55.0  // ~45 dBZ
            12 -> 75.0  // ~48 dBZ - intense
            13 -> 100.0 // ~52 dBZ
            14 -> 140.0 // ~56 dBZ - extreme
            15 -> 200.0 // ~60 dBZ
            else -> 0.0
        }
    }

    private fun haversineDistance(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusKm * c
    }

    private fun calculateBearing(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        val lat1Rad = Math.toRadians(lat1)
        val lat2Rad = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)

        val y = sin(dLon) * cos(lat2Rad)
        val x = cos(lat1Rad) * sin(lat2Rad) -
                sin(lat1Rad) * cos(lat2Rad) * cos(dLon)

        val bearing = Math.toDegrees(atan2(y, x))
        return (bearing + 360) % 360
    }

    private fun List<Double>.standardDeviation(): Double {
        if (isEmpty()) return 0.0
        val mean = average()
        return sqrt(map { (it - mean).pow(2) }.average())
    }
}
