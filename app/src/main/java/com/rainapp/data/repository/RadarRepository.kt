package com.rainapp.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.rainapp.data.local.RadarStations
import com.rainapp.data.remote.BomRadarApi
import com.rainapp.data.remote.RadarFrameResponse
import com.rainapp.domain.model.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for radar data with cache-first loading.
 *
 * The background [RadarSyncWorker] keeps the cache warm. This repository
 * reads from the local cache first and falls back to network when needed.
 */
@Singleton
class RadarRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bomRadarApi: BomRadarApi
) {
    private val cacheDir: File by lazy {
        File(context.cacheDir, "radar").also { it.mkdirs() }
    }

    fun getNearestStation(latitude: Double, longitude: Double): RadarStation {
        return RadarStations.findNearest(latitude, longitude)
    }

    fun getStationsInRange(
        latitude: Double,
        longitude: Double,
        radiusKm: Double = 200.0
    ): List<RadarStation> {
        return RadarStations.findWithinRadius(latitude, longitude, radiusKm)
    }

    fun getDistanceToStation(
        latitude: Double,
        longitude: Double,
        station: RadarStation
    ): Double {
        return RadarStations.distanceTo(latitude, longitude, station)
    }

    /**
     * Fetch a radar sequence. Serves from cache first; falls back to network.
     * Emits [RadarFetchProgress.Syncing] when returning cached data while a
     * background refresh is in progress.
     */
    fun fetchRadarSequence(
        station: RadarStation,
        range: RadarRange = RadarRange.KM_128,
        frameCount: Int = 12,
        latitude: Double = station.latitude,
        longitude: Double = station.longitude
    ): Flow<RadarFetchProgress> = flow {
        val productCode = station.getProductCode(range)

        // Try cache first
        val cachedFrames = loadCachedFrames(productCode, frameCount)
        val cachedBackground = loadCachedOverlay(productCode, "background")
        val cachedLocations = loadCachedOverlay(productCode, "locations")
        val cachedTopography = loadCachedOverlay(productCode, "topography")

        if (cachedFrames.size >= 6) {
            // Serve from cache immediately
            val sequence = RadarSequence(
                station = station,
                range = range,
                frames = cachedFrames,
                backgroundImage = cachedBackground,
                locationsOverlay = cachedLocations,
                topographyOverlay = cachedTopography
            )
            emit(RadarFetchProgress.Success(sequence, isSyncing = true))
        } else {
            emit(RadarFetchProgress.Loading("Fetching radar frames..."))
        }

        // Fetch fresh data from network
        val framesResult = bomRadarApi.fetchFrameSequence(productCode, frameCount)
        if (framesResult.isFailure) {
            // If we already emitted cached data, don't override with error
            if (cachedFrames.size >= 6) return@flow
            emit(RadarFetchProgress.Error(
                framesResult.exceptionOrNull()?.message ?: "Unknown error"
            ))
            return@flow
        }

        val frameResponses = framesResult.getOrThrow()

        // Fetch overlays from network in parallel (use cached if available)
        val (background, locations, topography) = coroutineScope {
            val bg = async {
                cachedBackground
                    ?: bomRadarApi.fetchOverlay(productCode, "background").getOrNull()
                        ?.also { cacheOverlay(productCode, "background", it) }
            }
            val loc = async {
                cachedLocations
                    ?: bomRadarApi.fetchOverlay(productCode, "locations").getOrNull()
                        ?.also { cacheOverlay(productCode, "locations", it) }
            }
            val topo = async {
                cachedTopography
                    ?: bomRadarApi.fetchOverlay(productCode, "topography").getOrNull()
                        ?.also { cacheOverlay(productCode, "topography", it) }
            }
            Triple(bg.await(), loc.await(), topo.await())
        }

        val frames = frameResponses.map { response ->
            val cachedPath = cacheFrame(response)
            RadarFrame(
                productCode = response.productCode,
                timestamp = response.timestamp,
                imagePath = cachedPath,
                bitmap = response.bitmap
            )
        }

        // Prune old frames
        pruneOldFrames(productCode, frameCount)

        val sequence = RadarSequence(
            station = station,
            range = range,
            frames = frames,
            backgroundImage = background,
            locationsOverlay = locations,
            topographyOverlay = topography
        )

        emit(RadarFetchProgress.Success(sequence, isSyncing = false))
    }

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

    suspend fun loadCachedFrame(path: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val file = File(path)
            if (file.exists()) BitmapFactory.decodeFile(path) else null
        } catch (e: Exception) {
            null
        }
    }

    suspend fun clearOldCache(olderThanHours: Int = 24) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - (olderThanHours * 60 * 60 * 1000)
        cacheDir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) file.delete()
        }
    }

    fun getCacheSize(): Long {
        return cacheDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    // --- Cache helpers ---

    private fun loadCachedFrames(productCode: String, maxFrames: Int): List<RadarFrame> {
        val prefix = "${productCode}_"
        val frameFiles = cacheDir.listFiles { f ->
            f.name.startsWith(prefix) && f.name.endsWith(".png")
        }?.sortedByDescending { it.name } ?: return emptyList()

        return frameFiles.take(maxFrames).mapNotNull { file ->
            val epochStr = file.nameWithoutExtension.removePrefix(prefix)
            val epoch = epochStr.toLongOrNull() ?: return@mapNotNull null
            val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return@mapNotNull null
            RadarFrame(
                productCode = productCode,
                timestamp = Instant.ofEpochSecond(epoch),
                imagePath = file.absolutePath,
                bitmap = bitmap
            )
        }.sortedBy { it.timestamp }
    }

    private fun loadCachedOverlay(productCode: String, layer: String): Bitmap? {
        val file = File(cacheDir, "${productCode}.$layer.png")
        return if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }

    private fun cacheOverlay(productCode: String, layer: String, bitmap: Bitmap) {
        val file = File(cacheDir, "${productCode}.$layer.png")
        if (!file.exists()) {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
            }
        }
    }

    private fun cacheFrame(response: RadarFrameResponse): String {
        val fileName = "${response.productCode}_${response.timestamp.epochSecond}.png"
        val file = File(cacheDir, fileName)
        if (!file.exists()) {
            FileOutputStream(file).use { out ->
                response.bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
            }
        }
        return file.absolutePath
    }

    private fun pruneOldFrames(productCode: String, keepCount: Int) {
        val prefix = "${productCode}_"
        val frameFiles = cacheDir.listFiles { f ->
            f.name.startsWith(prefix) && f.name.endsWith(".png")
        }?.sortedByDescending { it.name } ?: return

        if (frameFiles.size > keepCount) {
            frameFiles.drop(keepCount).forEach { it.delete() }
        }
    }
}

sealed class RadarFetchProgress {
    data class Loading(val message: String) : RadarFetchProgress()
    data class Success(
        val sequence: RadarSequence,
        val isSyncing: Boolean = false
    ) : RadarFetchProgress()
    data class Error(val message: String) : RadarFetchProgress()
}
