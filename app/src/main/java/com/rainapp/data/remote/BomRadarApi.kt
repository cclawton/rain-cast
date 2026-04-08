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
     * Fetch multiple recent radar frames by scanning timestamps backwards from now.
     * BOM publishes roughly every 6 minutes but exact times vary, so we try every
     * 2 minutes over a wide window to reliably discover available frames.
     */
    suspend fun fetchFrameSequence(
        productCode: String,
        frameCount: Int = 12
    ): Result<List<RadarFrameResponse>> = coroutineScope {
        try {
            val now = Instant.now()
            val nowMinutes = now.epochSecond / 60
            // BOM publishes every ~6 minutes. Scan at 6-min intervals over 2 hours,
            // which covers 20 slots — plenty for 12 frames with room for gaps.
            val scanIntervalMinutes = 6L
            val scanWindowMinutes = 120L
            val candidateCount = (scanWindowMinutes / scanIntervalMinutes).toInt()

            val candidates = (0 until candidateCount).map { i ->
                val minutes = nowMinutes - (i * scanIntervalMinutes)
                // Round down to nearest even minute (BOM timestamps are always even)
                val rounded = minutes - (minutes % 2)
                Instant.ofEpochSecond(rounded * 60)
            }.distinct()

            // Larger batches since we have fewer candidates now
            val batchSize = 30
            val allResults = mutableListOf<RadarFrameResponse>()

            for (batch in candidates.chunked(batchSize)) {
                val batchResults = batch.map { timestamp ->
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

                allResults.addAll(batchResults)

                // Stop scanning once we have enough frames
                if (allResults.size >= frameCount) break
            }

            val frames = allResults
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

            // Try every minute going back to find the most recent frame
            for (i in 0..30) {
                val minutes = nowMinutes - i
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
