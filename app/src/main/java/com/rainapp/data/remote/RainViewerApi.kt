package com.rainapp.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.rainapp.domain.model.RadarRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * API client for fetching radar images from RainViewer.
 *
 * RainViewer provides free global radar data:
 * - Timestamps: https://api.rainviewer.com/public/weather-maps.json
 * - Tiles: {host}{path}/{size}/{z}/{lat}/{lon}/{color}/{options}.png
 */
@Singleton
class RainViewerApi @Inject constructor(
    private val httpClient: OkHttpClient
) {
    companion object {
        private const val MAPS_URL = "https://api.rainviewer.com/public/weather-maps.json"
        private const val TILE_SIZE = 512
        private const val COLOR_SCHEME = 2  // Classic color scheme
        private const val SMOOTH = 1
        private const val SNOW = 1
    }

    /**
     * Fetch multiple recent radar frames for animation and analysis.
     */
    suspend fun fetchFrameSequence(
        latitude: Double,
        longitude: Double,
        range: RadarRange,
        frameCount: Int = 12
    ): Result<List<RadarFrameResponse>> = withContext(Dispatchers.IO) {
        try {
            val maps = fetchWeatherMaps().getOrThrow()
            val host = maps.host
            val pastFrames = maps.pastFrames.takeLast(frameCount)
            val zoom = rangeToZoom(range)

            val frames = mutableListOf<RadarFrameResponse>()

            for (frame in pastFrames) {
                val url = buildTileUrl(host, frame.path, zoom, latitude, longitude)
                val result = fetchImage(url)
                if (result.isSuccess) {
                    frames.add(
                        RadarFrameResponse(
                            productCode = "rainviewer",
                            timestamp = Instant.ofEpochSecond(frame.time),
                            bitmap = result.getOrThrow()
                        )
                    )
                }
            }

            if (frames.isEmpty()) {
                Result.failure(IOException("No radar frames available for this location"))
            } else {
                Result.success(frames.sortedBy { it.timestamp })
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetch the latest radar frame for a location.
     */
    suspend fun fetchLatestFrame(
        latitude: Double,
        longitude: Double,
        range: RadarRange
    ): Result<RadarFrameResponse> = withContext(Dispatchers.IO) {
        try {
            val maps = fetchWeatherMaps().getOrThrow()
            val host = maps.host
            val latestFrame = maps.pastFrames.lastOrNull()
                ?: return@withContext Result.failure(IOException("No radar data available"))

            val zoom = rangeToZoom(range)
            val url = buildTileUrl(host, latestFrame.path, zoom, latitude, longitude)

            val result = fetchImage(url)
            if (result.isSuccess) {
                Result.success(
                    RadarFrameResponse(
                        productCode = "rainviewer",
                        timestamp = Instant.ofEpochSecond(latestFrame.time),
                        bitmap = result.getOrThrow()
                    )
                )
            } else {
                Result.failure(result.exceptionOrNull() ?: IOException("Failed to fetch frame"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchWeatherMaps(): Result<WeatherMaps> {
        return try {
            val request = Request.Builder()
                .url(MAPS_URL)
                .build()

            val response = httpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                return Result.failure(IOException("RainViewer API returned HTTP ${response.code}"))
            }

            val body = response.body?.string()
                ?: return Result.failure(IOException("Empty response from RainViewer"))

            val json = JSONObject(body)
            val host = json.getString("host")
            val radar = json.getJSONObject("radar")
            val pastArray = radar.getJSONArray("past")

            val pastFrames = mutableListOf<TimeFrame>()
            for (i in 0 until pastArray.length()) {
                val obj = pastArray.getJSONObject(i)
                pastFrames.add(TimeFrame(obj.getLong("time"), obj.getString("path")))
            }

            Result.success(WeatherMaps(host, pastFrames))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildTileUrl(
        host: String,
        path: String,
        zoom: Int,
        latitude: Double,
        longitude: Double
    ): String {
        return "$host$path/$TILE_SIZE/$zoom/$latitude/$longitude/$COLOR_SCHEME/${SMOOTH}_${SNOW}.png"
    }

    /**
     * Fetch an OpenStreetMap background tile for the given location and zoom.
     */
    suspend fun fetchMapTile(
        latitude: Double,
        longitude: Double,
        range: RadarRange
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val zoom = rangeToZoom(range)
        val (tileX, tileY) = latLonToTileCoords(latitude, longitude, zoom)
        val url = "https://tile.openstreetmap.org/$zoom/$tileX/$tileY.png"
        fetchImage(url, userAgent = "RainCast/1.0 Android")
    }

    private fun latLonToTileCoords(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
        val n = 1 shl zoom
        val x = ((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
        val latRad = Math.toRadians(lat)
        val y = ((1.0 - kotlin.math.ln(
            kotlin.math.tan(latRad) + 1.0 / kotlin.math.cos(latRad)
        ) / Math.PI) / 2.0 * n).toInt().coerceIn(0, n - 1)
        return Pair(x, y)
    }

    private fun rangeToZoom(range: RadarRange): Int = when (range) {
        RadarRange.KM_512 -> 4
        RadarRange.KM_256 -> 5
        RadarRange.KM_128 -> 6
        RadarRange.KM_64 -> 7
    }

    private fun fetchImage(url: String, userAgent: String = "RainCast/1.0"): Result<Bitmap> {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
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

    private data class WeatherMaps(val host: String, val pastFrames: List<TimeFrame>)
    private data class TimeFrame(val time: Long, val path: String)
}

data class RadarFrameResponse(
    val productCode: String,
    val timestamp: Instant,
    val bitmap: Bitmap
)

