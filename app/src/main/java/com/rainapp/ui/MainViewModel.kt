package com.rainapp.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rainapp.data.BomRadarClient
import com.rainapp.data.DeviceLocation
import com.rainapp.data.Place
import com.rainapp.data.PlaceStore
import com.rainapp.data.RadarImage
import com.rainapp.data.RadarLayers
import com.rainapp.data.searchPlaces
import com.rainapp.nowcast.Forecast
import com.rainapp.nowcast.Forecaster
import com.rainapp.nowcast.Radar
import com.rainapp.nowcast.radarsNear
import com.rainapp.nowcast.rangeFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STALE_MINUTES = 25

class Result(
    val forecast: Forecast,
    val radar: Radar,
    val images: List<RadarImage>,
    val layers: RadarLayers,
    val userX: Float,
    val userY: Float,
)

data class UiState(
    val selected: Place? = null,
    val recent: List<Place> = emptyList(),
    val suggestions: List<Place> = emptyList(),
    val searchMessage: String? = null,
    val loading: Boolean = false,
    /** The user pulled down and that refresh has not finished. */
    val pulled: Boolean = false,
    val result: Result? = null,
    val error: String? = null,
    val needsLocationPermission: Boolean = false,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val client = BomRadarClient(app)
    private val store = PlaceStore(app)
    private val location = DeviceLocation(app)

    private val state = MutableStateFlow(UiState(selected = store.selected, recent = store.recent))
    val uiState = state.asStateFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null

    fun refresh(pulled: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            state.update {
                it.copy(
                    loading = true,
                    pulled = it.pulled || pulled,
                    error = null,
                    needsLocationPermission = false,
                    // A forecast left over from a while ago must not pass as current.
                    result = it.result?.takeIf { old -> isFresh(old.forecast.radarTimeEpochSeconds) },
                )
            }
            val place = state.value.selected
            if (place == null && !location.hasPermission()) {
                state.update {
                    it.copy(loading = false, pulled = false, result = null, needsLocationPermission = true)
                }
                return@launch
            }
            try {
                // Something to look at while BoM is asked for anything newer.
                if (state.value.result == null) showSaved(place)
                val (lat, lon) = if (place != null) {
                    place.latitude to place.longitude
                } else {
                    val fix = location.current()
                        ?: error("Couldn't get your location. Turn location on, or search for a place.")
                    fix.latitude to fix.longitude
                }
                val result = load(lat, lon)
                state.update { it.copy(loading = false, pulled = false, result = result) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Recompute rather than keep the old answer, so its times are right for now.
                state.update { it.copy(result = null) }
                runCatching { showSaved(place) }.onFailure { if (it is CancellationException) throw it }
                state.update {
                    it.copy(loading = false, pulled = false, error = e.message ?: "Couldn't load radar data")
                }
            }
        }
    }

    private fun isFresh(radarTime: Long) = System.currentTimeMillis() / 1000 - radarTime <= STALE_MINUTES * 60

    /** Forecasts from images saved on the device, if there are any recent enough. */
    private suspend fun showSaved(place: Place?) {
        val (lat, lon) = if (place != null) {
            place.latitude to place.longitude
        } else {
            val fix = location.lastKnown(30 * 60_000) ?: return
            fix.latitude to fix.longitude
        }
        val radar = radarsNear(lat, lon).firstOrNull() ?: return
        val range = rangeFor(radar.distanceTo(lat, lon))
        val images = client.savedFrames(radar, range)
        val newest = images.lastOrNull() ?: return
        if (images.size < 2 || !isFresh(newest.frame.epochSeconds)) return
        val result = forecast(radar, range, images, client.savedLayers(radar, range), lat, lon)
        state.update { it.copy(result = result) }
    }

    private suspend fun forecast(
        radar: Radar,
        range: Int,
        images: List<RadarImage>,
        layers: RadarLayers,
        lat: Double,
        lon: Double,
    ): Result {
        val forecast = withContext(Dispatchers.Default) {
            Forecaster.forecast(images.map { it.frame }, radar, range, lat, lon, System.currentTimeMillis() / 1000)
        }
        val (x, y) = radar.toPixel(lat, lon, range)
        return Result(forecast, radar, images, layers, x.toFloat(), y.toFloat())
    }

    /** Tries radars from the nearest out, skipping any that are down or out of date. */
    private suspend fun load(lat: Double, lon: Double): Result = coroutineScope {
        val candidates = radarsNear(lat, lon).take(3)
        if (candidates.isEmpty()) error("No Australian radar covers this location.")
        var failure = "No recent radar images from nearby radars."
        for (radar in candidates) {
            val range = rangeFor(radar.distanceTo(lat, lon))
            val layers = async { client.layers(radar, range) }
            val images = try {
                client.frames(radar, range)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                layers.cancel()
                failure = "Couldn't reach BoM. Check your connection."
                continue
            }
            val newest = images.lastOrNull()
            if (newest == null || !isFresh(newest.frame.epochSeconds)) {
                layers.cancel()
                if (newest != null) {
                    val age = (System.currentTimeMillis() / 1000 - newest.frame.epochSeconds) / 60
                    failure = "The latest radar image from ${radar.name} is $age minutes old."
                }
                continue
            }
            return@coroutineScope forecast(radar, range, images, layers.await(), lat, lon)
        }
        error(failure)
    }

    fun search(query: String) {
        searchJob?.cancel()
        if (query.trim().length < 2) {
            state.update { it.copy(suggestions = emptyList(), searchMessage = null) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(350)
            try {
                val found = searchPlaces(query)
                state.update {
                    it.copy(
                        suggestions = found,
                        searchMessage = if (found.isEmpty()) "No matching place name" else null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.update { it.copy(suggestions = emptyList(), searchMessage = "Search unavailable") }
            }
        }
    }

    /** null selects the device's current location. */
    fun select(place: Place?) {
        store.selected = place
        if (place != null) store.remember(place)
        state.update {
            it.copy(selected = place, recent = store.recent, suggestions = emptyList(), searchMessage = null, result = null)
        }
        refresh()
    }
}
