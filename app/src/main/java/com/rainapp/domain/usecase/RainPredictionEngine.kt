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
        // BOM radar color palette to intensity mapping (approximate)
        // Colors are from light blue (light rain) to purple/red (heavy rain)
        private val INTENSITY_COLORS = listOf(
            ColorRange(0xFFF0F0F0.toInt(), 0xFFFFFFFF.toInt(), 0),   // No rain (transparent/white)
            ColorRange(0xFFCCFFFF.toInt(), 0xFFE0FFFF.toInt(), 1),   // Very light
            ColorRange(0xFF99FFFF.toInt(), 0xFFCCFFFF.toInt(), 2),   // Light
            ColorRange(0xFF00FFFF.toInt(), 0xFF99FFFF.toInt(), 3),   // Light-moderate
            ColorRange(0xFF00FF00.toInt(), 0xFF99FF99.toInt(), 4),   // Moderate
            ColorRange(0xFF99FF00.toInt(), 0xFFCCFF00.toInt(), 5),   // Moderate
            ColorRange(0xFFFFFF00.toInt(), 0xFFFFFF99.toInt(), 6),   // Moderate-heavy
            ColorRange(0xFFFFCC00.toInt(), 0xFFFFE000.toInt(), 7),   // Heavy
            ColorRange(0xFFFF9900.toInt(), 0xFFFFCC00.toInt(), 8),   // Heavy
            ColorRange(0xFFFF6600.toInt(), 0xFFFF9900.toInt(), 9),   // Very heavy
            ColorRange(0xFFFF0000.toInt(), 0xFFFF6600.toInt(), 10),  // Very heavy
            ColorRange(0xFFCC0000.toInt(), 0xFFFF0000.toInt(), 11),  // Intense
            ColorRange(0xFF990000.toInt(), 0xFFCC0000.toInt(), 12),  // Intense
            ColorRange(0xFFFF00FF.toInt(), 0xFFFF66FF.toInt(), 13),  // Extreme
            ColorRange(0xFFCC00CC.toInt(), 0xFFFF00FF.toInt(), 14),  // Extreme
            ColorRange(0xFF9900CC.toInt(), 0xFFCC00CC.toInt(), 15)   // Maximum
        )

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
     */
    private fun locationToPixel(
        location: LocationPoint,
        station: RadarStation,
        range: RadarRange
    ): Pair<Int, Int> {
        // Standard BOM radar images are 512x512 pixels
        val imageSize = 512
        val centerPixel = imageSize / 2

        // Calculate distance and bearing from radar to location
        val distance = haversineDistance(
            station.latitude, station.longitude,
            location.latitude, location.longitude
        )

        val bearing = calculateBearing(
            station.latitude, station.longitude,
            location.latitude, location.longitude
        )

        // Convert distance to pixels (range.kilometers covers half the image width)
        val pixelsPerKm = centerPixel.toDouble() / range.kilometers
        val distancePixels = distance * pixelsPerKm

        // Convert bearing to x,y offset
        val bearingRad = Math.toRadians(bearing)
        val xOffset = sin(bearingRad) * distancePixels
        val yOffset = -cos(bearingRad) * distancePixels  // Negative because y increases downward

        val x = (centerPixel + xOffset).toInt().coerceIn(0, imageSize - 1)
        val y = (centerPixel + yOffset).toInt().coerceIn(0, imageSize - 1)

        return Pair(x, y)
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
     * Sample intensity at a pixel location with averaging over nearby pixels.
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

        // Return maximum in sample area (captures approaching rain edge)
        return samples.maxOrNull() ?: 0
    }

    /**
     * Convert a pixel color to BOM intensity scale (0-15).
     */
    private fun getIntensityFromColor(color: Int): Int {
        val alpha = Color.alpha(color)
        if (alpha < 50) return 0  // Transparent

        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)

        // Simple heuristic based on BOM color palette
        return when {
            r < 50 && g < 50 && b < 50 -> 0          // Black/dark
            r > 200 && g > 200 && b > 200 -> 0       // White/background
            b > r && b > g -> ((b - 100) / 20).coerceIn(1, 4)  // Blues = light rain
            g > r && g > b -> ((g - 100) / 25 + 3).coerceIn(3, 6)  // Greens = moderate
            r > 200 && g > 200 && b < 100 -> 6       // Yellow
            r > 200 && g > 100 && b < 100 -> ((r - g) / 20 + 7).coerceIn(7, 10)  // Orange-red
            r > 150 && b > 100 -> ((r + b) / 40).coerceIn(11, 15)  // Purple/magenta = intense
            r > 100 -> (r / 20).coerceIn(8, 12)      // Red shades
            else -> 0
        }
    }

    /**
     * Convert BOM intensity (0-15) to approximate rain rate in mm/hour.
     */
    private fun intensityToRainRate(intensity: Int): Double {
        // Approximate mapping based on BOM documentation
        return when (intensity) {
            0 -> 0.0
            1 -> 0.2
            2 -> 0.5
            3 -> 1.0
            4 -> 2.0
            5 -> 4.0
            6 -> 8.0
            7 -> 12.0
            8 -> 20.0
            9 -> 30.0
            10 -> 45.0
            11 -> 65.0
            12 -> 90.0
            13 -> 120.0
            14 -> 160.0
            15 -> 200.0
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

private data class ColorRange(
    val minColor: Int,
    val maxColor: Int,
    val intensity: Int
)
