package com.rainapp.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.rainapp.data.local.UserPreferences
import com.rainapp.data.local.RadarStations
import com.rainapp.data.remote.BomRadarApi
import com.rainapp.domain.model.RadarRange
import com.rainapp.domain.model.RadarStation
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Background worker that maintains a local cache of the last 12 BOM radar frames
 * for all 4 ranges (64/128/256/512 km) for the current station.
 */
@HiltWorker
class RadarSyncWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters,
    private val bomRadarApi: BomRadarApi,
    private val userPreferences: UserPreferences
) : CoroutineWorker(context, workerParams) {

    companion object {
        private const val TAG = "RadarSyncWorker"
        private const val WORK_NAME = "radar_sync_work"
        private const val FRAMES_TO_KEEP = 12

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val workRequest = PeriodicWorkRequestBuilder<RadarSyncWorker>(
                5, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                workRequest
            )
        }

        private const val KEY_ACTIVE_RANGE_ONLY = "active_range_only"

        fun runOnce(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            // One-shot sync only fetches the active range for fast startup
            val workRequest = OneTimeWorkRequestBuilder<RadarSyncWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_ACTIVE_RANGE_ONLY to true))
                .build()

            WorkManager.getInstance(context).enqueue(workRequest)
        }
    }

    private val cacheDir: File by lazy {
        File(context.cacheDir, "radar").also { it.mkdirs() }
    }

    override suspend fun doWork(): Result {
        val settings = userPreferences.settings.first()

        // Determine which station to sync
        val station = resolveStation(settings)
        if (station == null) {
            Log.d(TAG, "No station to sync — no last-used location")
            return Result.success()
        }

        val activeRangeOnly = inputData.getBoolean(KEY_ACTIVE_RANGE_ONLY, false)
        val preferredRange = try {
            RadarRange.valueOf(settings.preferredRadarRange)
        } catch (_: Exception) {
            RadarRange.KM_128
        }

        // On one-shot startup sync, only fetch the active range for speed
        val rangesToSync = if (activeRangeOnly) listOf(preferredRange) else RadarRange.entries

        Log.d(TAG, "Syncing radar cache for ${station.name} (ID ${station.id}), ranges: ${rangesToSync.size}")

        var synced = 0
        for (range in rangesToSync) {
            val productCode = station.getProductCode(range)
            try {
                // Download frames
                val framesResult = bomRadarApi.fetchFrameSequence(productCode, FRAMES_TO_KEEP)
                if (framesResult.isSuccess) {
                    val frames = framesResult.getOrThrow()
                    for (frame in frames) {
                        cacheFrameToDisk(frame.productCode, frame.timestamp.epochSecond, frame.bitmap)
                    }
                    synced += frames.size
                    pruneOldFrames(productCode, FRAMES_TO_KEEP)
                }

                // Download overlays in parallel (only if missing)
                coroutineScope {
                    listOf("background", "locations", "topography").map { layer ->
                        async {
                            val overlayFile = File(cacheDir, "${productCode}.$layer.png")
                            if (!overlayFile.exists()) {
                                bomRadarApi.fetchOverlay(productCode, layer).getOrNull()?.let { bitmap ->
                                    saveBitmap(bitmap, overlayFile)
                                }
                            }
                        }
                    }.awaitAll()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to sync $productCode: ${e.message}")
            }
        }

        Log.d(TAG, "Sync complete: $synced frames cached")
        return Result.success()
    }

    private fun resolveStation(settings: com.rainapp.data.local.AppSettings): RadarStation? {
        val stationId = settings.lastStationId
        if (stationId != null) {
            return RadarStations.findById(stationId)
        }
        // Fall back to saved location
        val lat = settings.savedLatitude ?: return null
        val lon = settings.savedLongitude ?: return null
        return RadarStations.findNearest(lat, lon)
    }

    private fun cacheFrameToDisk(productCode: String, epochSecond: Long, bitmap: Bitmap) {
        val file = File(cacheDir, "${productCode}_${epochSecond}.png")
        if (!file.exists()) {
            saveBitmap(bitmap, file)
        }
    }

    private fun pruneOldFrames(productCode: String, keepCount: Int) {
        val prefix = "${productCode}_"
        val frameFiles = cacheDir.listFiles { f ->
            f.name.startsWith(prefix) && f.name.endsWith(".png") && !f.name.contains(".")
                .let { f.name.count { c -> c == '.' } == 1 }
        }?.sortedByDescending { it.name } ?: return

        if (frameFiles.size > keepCount) {
            frameFiles.drop(keepCount).forEach { it.delete() }
        }
    }

    private fun saveBitmap(bitmap: Bitmap, file: File) {
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
        }
    }
}
