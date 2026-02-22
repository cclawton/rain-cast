package com.rainapp.data.repository

import android.content.Context
import android.graphics.Bitmap
import com.rainapp.data.local.RadarStations
import com.rainapp.data.remote.BomRadarApi
import com.rainapp.data.remote.RadarFrameResponse
import com.rainapp.domain.model.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for radar data with caching support.
 */
@Singleton
class RadarRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bomRadarApi: BomRadarApi
) {
    private val cacheDir: File by lazy {
        File(context.cacheDir, "radar").also { it.mkdirs() }
    }

    /**
     * Get the nearest radar station to a location.
     */
    fun getNearestStation(latitude: Double, longitude: Double): RadarStation {
        return RadarStations.findNearest(latitude, longitude)
    }

    /**
     * Get all stations within range of a location.
     */
    fun getStationsInRange(
        latitude: Double,
        longitude: Double,
        radiusKm: Double = 200.0
    ): List<RadarStation> {
        return RadarStations.findWithinRadius(latitude, longitude, radiusKm)
    }

    /**
     * Get distance to a radar station.
     */
    fun getDistanceToStation(
        latitude: Double,
        longitude: Double,
        station: RadarStation
    ): Double {
        return RadarStations.distanceTo(latitude, longitude, station)
    }

    /**
     * Fetch a complete radar sequence for a location.
     * Emits progress updates as a Flow.
     */
    fun fetchRadarSequence(
        station: RadarStation,
        range: RadarRange = RadarRange.KM_128,
        frameCount: Int = 12,
        latitude: Double = station.latitude,
        longitude: Double = station.longitude
    ): Flow<RadarFetchProgress> = flow {
        emit(RadarFetchProgress.Loading("Fetching radar frames..."))

        val productCode = station.getProductCode(range)

        val framesResult = bomRadarApi.fetchFrameSequence(productCode, frameCount)
        if (framesResult.isFailure) {
            emit(RadarFetchProgress.Error(framesResult.exceptionOrNull()?.message ?: "Unknown error"))
            return@flow
        }

        val frameResponses = framesResult.getOrThrow()

        emit(RadarFetchProgress.Loading("Fetching overlays..."))

        // Fetch all three BOM overlay layers
        val background = bomRadarApi.fetchOverlay(productCode, "background").getOrNull()
        val locations = bomRadarApi.fetchOverlay(productCode, "locations").getOrNull()
        val topography = bomRadarApi.fetchOverlay(productCode, "topography").getOrNull()

        // Convert to domain model and cache
        val frames = frameResponses.map { response ->
            val cachedPath = cacheFrame(response)
            RadarFrame(
                productCode = response.productCode,
                timestamp = response.timestamp,
                imagePath = cachedPath,
                bitmap = response.bitmap
            )
        }

        val sequence = RadarSequence(
            station = station,
            range = range,
            frames = frames,
            backgroundImage = background,
            locationsOverlay = locations,
            topographyOverlay = topography
        )

        emit(RadarFetchProgress.Success(sequence))
    }

    /**
     * Fetch just the latest frame for quick updates.
     */
    suspend fun fetchLatestFrame(
        station: RadarStation,
        range: RadarRange = RadarRange.KM_128,
        latitude: Double = station.latitude,
        longitude: Double = station.longitude
    ): Result<RadarFrame> = withContext(Dispatchers.IO) {
        val productCode = station.getProductCode(range)
        bomRadarApi.fetchLatestFrame(productCode).map { response ->
            val cachedPath = cacheFrame(response)
            RadarFrame(
                productCode = response.productCode,
                timestamp = response.timestamp,
                imagePath = cachedPath,
                bitmap = response.bitmap
            )
        }
    }

    /**
     * Load a cached frame from disk.
     */
    suspend fun loadCachedFrame(path: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val file = File(path)
            if (file.exists()) {
                android.graphics.BitmapFactory.decodeFile(path)
            } else null
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Clear old cached frames (older than specified hours).
     */
    suspend fun clearOldCache(olderThanHours: Int = 24) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - (olderThanHours * 60 * 60 * 1000)
        cacheDir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) {
                file.delete()
            }
        }
    }

    /**
     * Get total cache size in bytes.
     */
    fun getCacheSize(): Long {
        return cacheDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    /**
     * Clear all cached data.
     */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    private fun cacheFrame(response: RadarFrameResponse): String {
        val fileName = "${response.productCode}_${response.timestamp.epochSecond}.png"
        val file = File(cacheDir, fileName)

        if (!file.exists()) {
            FileOutputStream(file).use { out ->
                response.bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }

        return file.absolutePath
    }
}

sealed class RadarFetchProgress {
    data class Loading(val message: String) : RadarFetchProgress()
    data class Success(val sequence: RadarSequence) : RadarFetchProgress()
    data class Error(val message: String) : RadarFetchProgress()
}
