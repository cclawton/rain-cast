package com.rainapp.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.rainapp.domain.model.RadarRange
import com.rainapp.domain.model.RadarStation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * API client for fetching radar images from the Bureau of Meteorology.
 *
 * BOM provides radar images via HTTP at:
 * - Radar frames: http://www.bom.gov.au/radar/IDRxxx.T.yyyyMMddHHmm.png
 * - Background: http://www.bom.gov.au/products/radar_transparencies/IDRxxx.background.png
 * - Locations: http://www.bom.gov.au/products/radar_transparencies/IDRxxx.locations.png
 * - Topography: http://www.bom.gov.au/products/radar_transparencies/IDRxxx.topography.png
 */
@Singleton
class BomRadarApi @Inject constructor(
    private val httpClient: OkHttpClient
) {
    companion object {
        private const val BASE_URL = "http://www.bom.gov.au"
        private const val RADAR_PATH = "/radar"
        private const val TRANSPARENCIES_PATH = "/products/radar_transparencies"

        // BOM updates radar images every 6-10 minutes
        private const val FRAME_INTERVAL_MINUTES = 6L
        private const val MAX_FRAMES = 12  // About 1 hour of history
    }

    /**
     * Fetch the latest radar frame for a station and range.
     */
    suspend fun fetchLatestFrame(
        station: RadarStation,
        range: RadarRange
    ): Result<RadarFrameResponse> = withContext(Dispatchers.IO) {
        try {
            val productCode = station.getProductCode(range)
            val timestamps = generateRecentTimestamps()

            // Try recent timestamps until we find a valid frame
            for (timestamp in timestamps) {
                val url = buildFrameUrl(productCode, timestamp)
                val result = fetchImage(url)
                if (result.isSuccess) {
                    return@withContext Result.success(
                        RadarFrameResponse(
                            productCode = productCode,
                            timestamp = timestamp,
                            bitmap = result.getOrThrow()
                        )
                    )
                }
            }

            Result.failure(IOException("No recent radar frames available"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetch multiple recent radar frames for animation and analysis.
     */
    suspend fun fetchFrameSequence(
        station: RadarStation,
        range: RadarRange,
        frameCount: Int = MAX_FRAMES
    ): Result<List<RadarFrameResponse>> = withContext(Dispatchers.IO) {
        try {
            val productCode = station.getProductCode(range)
            val timestamps = generateRecentTimestamps(frameCount * 2)  // Extra for retries
            val frames = mutableListOf<RadarFrameResponse>()

            for (timestamp in timestamps) {
                if (frames.size >= frameCount) break

                val url = buildFrameUrl(productCode, timestamp)
                val result = fetchImage(url)
                if (result.isSuccess) {
                    frames.add(
                        RadarFrameResponse(
                            productCode = productCode,
                            timestamp = timestamp,
                            bitmap = result.getOrThrow()
                        )
                    )
                }
            }

            if (frames.isEmpty()) {
                Result.failure(IOException("No radar frames available"))
            } else {
                Result.success(frames.sortedBy { it.timestamp })
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetch the background image for a radar station/range.
     */
    suspend fun fetchBackground(
        station: RadarStation,
        range: RadarRange
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val productCode = station.getProductCode(range)
        val url = "$BASE_URL$TRANSPARENCIES_PATH/$productCode.background.png"
        fetchImage(url)
    }

    /**
     * Fetch the locations overlay for a radar station/range.
     */
    suspend fun fetchLocationsOverlay(
        station: RadarStation,
        range: RadarRange
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val productCode = station.getProductCode(range)
        val url = "$BASE_URL$TRANSPARENCIES_PATH/$productCode.locations.png"
        fetchImage(url)
    }

    /**
     * Fetch the topography overlay for a radar station/range.
     */
    suspend fun fetchTopographyOverlay(
        station: RadarStation,
        range: RadarRange
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val productCode = station.getProductCode(range)
        val url = "$BASE_URL$TRANSPARENCIES_PATH/$productCode.topography.png"
        fetchImage(url)
    }

    /**
     * Fetch all overlay layers for compositing.
     */
    suspend fun fetchAllOverlays(
        station: RadarStation,
        range: RadarRange
    ): OverlayImages = withContext(Dispatchers.IO) {
        OverlayImages(
            background = fetchBackground(station, range).getOrNull(),
            locations = fetchLocationsOverlay(station, range).getOrNull(),
            topography = fetchTopographyOverlay(station, range).getOrNull()
        )
    }

    private fun buildFrameUrl(productCode: String, timestamp: Instant): String {
        val formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmm")
        val formatted = ZonedDateTime.ofInstant(timestamp, ZoneId.of("UTC"))
            .format(formatter)
        return "$BASE_URL$RADAR_PATH/$productCode.T.$formatted.png"
    }

    private fun generateRecentTimestamps(count: Int = 24): List<Instant> {
        val now = Instant.now()
        val timestamps = mutableListOf<Instant>()

        // Round down to nearest 6 minutes
        val epochMinutes = now.epochSecond / 60
        val roundedMinutes = (epochMinutes / FRAME_INTERVAL_MINUTES) * FRAME_INTERVAL_MINUTES
        val baseTime = Instant.ofEpochSecond(roundedMinutes * 60)

        for (i in 0 until count) {
            timestamps.add(baseTime.minusSeconds(i * FRAME_INTERVAL_MINUTES * 60))
        }

        return timestamps
    }

    private fun fetchImage(url: String): Result<Bitmap> {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "RainRadarAU/1.0")
                .build()

            val response = httpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                return Result.failure(IOException("HTTP ${response.code}"))
            }

            val body = response.body ?: return Result.failure(IOException("Empty response"))
            val bitmap = BitmapFactory.decodeStream(body.byteStream())
                ?: return Result.failure(IOException("Failed to decode image"))

            Result.success(bitmap)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

data class RadarFrameResponse(
    val productCode: String,
    val timestamp: Instant,
    val bitmap: Bitmap
)

data class OverlayImages(
    val background: Bitmap?,
    val locations: Bitmap?,
    val topography: Bitmap?
)
