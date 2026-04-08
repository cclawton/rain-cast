package com.rainapp

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rainapp.data.local.RadarStations
import com.rainapp.data.remote.BomRadarApi
import com.rainapp.data.repository.RadarFetchProgress
import com.rainapp.data.repository.RadarRepository
import com.rainapp.domain.model.RadarRange
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

/**
 * Performance tests that measure real network timing for radar data loading.
 * Run on a device/emulator with network access.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class RadarPerformanceTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var bomRadarApi: BomRadarApi
    @Inject lateinit var radarRepository: RadarRepository

    companion object {
        private const val TAG = "RadarPerfTest"
        // Sydney (Terrey Hills) — a reliable BOM radar station
        private const val TEST_STATION_ID = 71
    }

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @Test
    fun timeFrameDiscovery_12frames() = runBlocking {
        val station = RadarStations.findById(TEST_STATION_ID)!!
        val productCode = station.getProductCode(RadarRange.KM_128)

        Log.d(TAG, "=== Frame Discovery Test (12 frames, $productCode) ===")

        val start = System.currentTimeMillis()
        val result = bomRadarApi.fetchFrameSequence(productCode, 12)
        val elapsed = System.currentTimeMillis() - start

        if (result.isSuccess) {
            val frames = result.getOrThrow()
            Log.d(TAG, "RESULT: ${frames.size} frames fetched in ${elapsed}ms")
            Log.d(TAG, "  Average per frame: ${elapsed / frames.size.coerceAtLeast(1)}ms")
            frames.forEachIndexed { i, f ->
                Log.d(TAG, "  Frame $i: ${f.timestamp} (${f.bitmap.width}x${f.bitmap.height})")
            }
        } else {
            Log.e(TAG, "FAILED in ${elapsed}ms: ${result.exceptionOrNull()?.message}")
        }

        assert(result.isSuccess) { "Frame discovery failed: ${result.exceptionOrNull()?.message}" }
        assert(elapsed < 30_000) { "Frame discovery too slow: ${elapsed}ms (target <30s)" }
    }

    @Test
    fun timeOverlayFetch_allThree(): Unit = runBlocking {
        val station = RadarStations.findById(TEST_STATION_ID)!!
        val productCode = station.getProductCode(RadarRange.KM_128)

        // Clear any cached overlays first
        radarRepository.clearCache()

        Log.d(TAG, "=== Overlay Fetch Test ($productCode) ===")

        val layers = listOf("background", "locations", "topography")
        val totalStart = System.currentTimeMillis()

        for (layer in layers) {
            val start = System.currentTimeMillis()
            val result = bomRadarApi.fetchOverlay(productCode, layer)
            val elapsed = System.currentTimeMillis() - start

            if (result.isSuccess) {
                val bmp = result.getOrThrow()
                Log.d(TAG, "  $layer: ${elapsed}ms (${bmp.width}x${bmp.height})")
            } else {
                Log.e(TAG, "  $layer: FAILED in ${elapsed}ms")
            }
        }

        val totalElapsed = System.currentTimeMillis() - totalStart
        Log.d(TAG, "RESULT: All 3 overlays fetched sequentially in ${totalElapsed}ms")
    }

    @Test
    fun timeFullRadarLoad_cacheEmpty() = runBlocking {
        val station = RadarStations.findById(TEST_STATION_ID)!!

        // Clear cache to measure cold-start performance
        radarRepository.clearCache()

        Log.d(TAG, "=== Full Radar Load Test (cold cache, ${station.name}) ===")

        val start = System.currentTimeMillis()
        val progressEvents = radarRepository.fetchRadarSequence(
            station, RadarRange.KM_128,
            latitude = station.latitude, longitude = station.longitude
        ).toList()
        val elapsed = System.currentTimeMillis() - start

        Log.d(TAG, "RESULT: Full load in ${elapsed}ms with ${progressEvents.size} progress events")
        for (event in progressEvents) {
            when (event) {
                is RadarFetchProgress.Loading -> Log.d(TAG, "  Event: Loading - ${event.message}")
                is RadarFetchProgress.Success -> {
                    val seq = event.sequence
                    Log.d(TAG, "  Event: Success - ${seq.frames.size} frames, syncing=${event.isSyncing}")
                    Log.d(TAG, "    background=${seq.backgroundImage != null}, locations=${seq.locationsOverlay != null}, topography=${seq.topographyOverlay != null}")
                }
                is RadarFetchProgress.Error -> Log.d(TAG, "  Event: Error - ${event.message}")
            }
        }

        val success = progressEvents.any { it is RadarFetchProgress.Success }
        assert(success) { "Full radar load failed — no Success event" }
        assert(elapsed < 60_000) { "Full radar load too slow: ${elapsed}ms (target <60s)" }
    }

    @Test
    fun timeFullRadarLoad_cacheWarm() = runBlocking {
        val station = RadarStations.findById(TEST_STATION_ID)!!

        // Prime the cache first
        Log.d(TAG, "=== Full Radar Load Test (warm cache, ${station.name}) ===")
        Log.d(TAG, "  Priming cache...")

        radarRepository.clearCache()
        radarRepository.fetchRadarSequence(
            station, RadarRange.KM_128,
            latitude = station.latitude, longitude = station.longitude
        ).toList()

        Log.d(TAG, "  Cache primed. Now timing cached load...")

        // Now measure the cache-first load
        val start = System.currentTimeMillis()
        val progressEvents = radarRepository.fetchRadarSequence(
            station, RadarRange.KM_128,
            latitude = station.latitude, longitude = station.longitude
        ).toList()
        val elapsed = System.currentTimeMillis() - start

        Log.d(TAG, "RESULT: Warm cache load in ${elapsed}ms")
        for (event in progressEvents) {
            when (event) {
                is RadarFetchProgress.Loading -> Log.d(TAG, "  Event: Loading")
                is RadarFetchProgress.Success -> Log.d(TAG, "  Event: Success - ${event.sequence.frames.size} frames, syncing=${event.isSyncing}")
                is RadarFetchProgress.Error -> Log.d(TAG, "  Event: Error - ${event.message}")
            }
        }

        // Cache-first emit should be near instant; the full flow includes network refresh
        val firstSuccess = progressEvents.indexOfFirst { it is RadarFetchProgress.Success }
        assert(firstSuccess >= 0) { "No Success event from warm cache" }
    }

    @Test
    fun timeLatestFrameFetch() = runBlocking {
        val station = RadarStations.findById(TEST_STATION_ID)!!
        val productCode = station.getProductCode(RadarRange.KM_128)

        Log.d(TAG, "=== Latest Frame Fetch Test ($productCode) ===")

        val start = System.currentTimeMillis()
        val result = bomRadarApi.fetchLatestFrame(productCode)
        val elapsed = System.currentTimeMillis() - start

        if (result.isSuccess) {
            val frame = result.getOrThrow()
            Log.d(TAG, "RESULT: Latest frame in ${elapsed}ms (${frame.timestamp})")
        } else {
            Log.e(TAG, "FAILED in ${elapsed}ms: ${result.exceptionOrNull()?.message}")
        }

        assert(result.isSuccess) { "Latest frame fetch failed" }
        assert(elapsed < 10_000) { "Latest frame fetch too slow: ${elapsed}ms (target <10s)" }
    }

    @Test
    fun timeFrameDiscovery_allRanges(): Unit = runBlocking {
        val station = RadarStations.findById(TEST_STATION_ID)!!

        Log.d(TAG, "=== Frame Discovery All Ranges Test (${station.name}) ===")

        val totalStart = System.currentTimeMillis()
        for (range in RadarRange.entries) {
            val productCode = station.getProductCode(range)
            val start = System.currentTimeMillis()
            val result = bomRadarApi.fetchFrameSequence(productCode, 12)
            val elapsed = System.currentTimeMillis() - start

            val frameCount = if (result.isSuccess) result.getOrThrow().size else 0
            Log.d(TAG, "  $range ($productCode): ${frameCount} frames in ${elapsed}ms")
        }

        val totalElapsed = System.currentTimeMillis() - totalStart
        Log.d(TAG, "RESULT: All 4 ranges scanned in ${totalElapsed}ms")
    }
}
