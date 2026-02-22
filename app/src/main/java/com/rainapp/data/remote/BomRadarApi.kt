package com.rainapp.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * API client for fetching radar images directly from BOM servers.
 *
 * BOM radar PNGs are 512x512 indexed images served at:
 * - Frames: https://reg.bom.gov.au/radar/{productCode}.T.{YYYYMMDDHHmm}.png
 * - Background: https://reg.bom.gov.au/products/radar_transparencies/{productCode}.background.png
 * - Locations: https://reg.bom.gov.au/products/radar_transparencies/{productCode}.locations.png
 * - Topography: https://reg.bom.gov.au/products/radar_transparencies/{productCode}.topography.png
 *
 * Frames are published every ~6 minutes.
 */
@Singleton
class BomRadarApi @Inject constructor(
    private val httpClient: OkHttpClient
) {
    companion object {
        private const val RADAR_BASE = "https://reg.bom.gov.au/radar"
        private const val OVERLAY_BASE = "https://reg.bom.gov.au/products/radar_transparencies"
        private const val FRAME_INTERVAL_MINUTES = 6L
    }

    private val timestampFormatter = DateTimeFormatter
        .ofPattern("yyyyMMddHHmm")
        .withZone(ZoneOffset.UTC)

    /**
     * Fetch multiple recent radar frames by computing timestamps backwards from now.
     * Generates 2x candidates to tolerate missing frames (404s).
     */
    suspend fun fetchFrameSequence(
        productCode: String,
        frameCount: Int = 12
    ): Result<List<RadarFrameResponse>> = coroutineScope {
        try {
            val now = Instant.now()
            val nowMinutes = now.epochSecond / 60
            val roundedMinutes = nowMinutes - (nowMinutes % FRAME_INTERVAL_MINUTES)
            val candidateCount = frameCount * 2

            val candidates = (0 until candidateCount).map { i ->
                val minutes = roundedMinutes - (i * FRAME_INTERVAL_MINUTES)
                Instant.ofEpochSecond(minutes * 60)
            }

            val results = candidates.map { timestamp ->
                async(Dispatchers.IO) {
                    val ts = timestampFormatter.format(timestamp)
                    val url = "$RADAR_BASE/$productCode.T.$ts.png"
                    val bitmap = fetchImage(url).getOrNull()
                    if (bitmap != null) {
                        RadarFrameResponse(
                            productCode = productCode,
                            timestamp = timestamp,
                            bitmap = bitmap
                        )
                    } else null
                }
            }.awaitAll().filterNotNull()

            val frames = results
                .sortedBy { it.timestamp }
                .takeLast(frameCount)

            if (frames.isEmpty()) {
                Result.failure(IOException("No radar frames available for $productCode"))
            } else {
                Result.success(frames)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetch the most recent radar frame.
     */
    suspend fun fetchLatestFrame(
        productCode: String
    ): Result<RadarFrameResponse> = withContext(Dispatchers.IO) {
        try {
            val now = Instant.now()
            val nowMinutes = now.epochSecond / 60
            val roundedMinutes = nowMinutes - (nowMinutes % FRAME_INTERVAL_MINUTES)

            // Try a few recent timestamps in case the latest isn't available yet
            for (i in 0..4) {
                val minutes = roundedMinutes - (i * FRAME_INTERVAL_MINUTES)
                val timestamp = Instant.ofEpochSecond(minutes * 60)
                val ts = timestampFormatter.format(timestamp)
                val url = "$RADAR_BASE/$productCode.T.$ts.png"
                val bitmap = fetchImage(url).getOrNull()
                if (bitmap != null) {
                    return@withContext Result.success(
                        RadarFrameResponse(
                            productCode = productCode,
                            timestamp = timestamp,
                            bitmap = bitmap
                        )
                    )
                }
            }
            Result.failure(IOException("No recent radar frame available for $productCode"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetch an overlay layer (background, locations, or topography).
     */
    suspend fun fetchOverlay(
        productCode: String,
        layer: String
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val url = "$OVERLAY_BASE/$productCode.$layer.png"
        fetchImage(url)
    }

    private fun fetchImage(url: String): Result<Bitmap> {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "RainCast/1.0 Android")
                .build()

            val response = httpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                return Result.failure(IOException("HTTP ${response.code} for $url"))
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
