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

    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            state.update { it.copy(loading = true, error = null, needsLocationPermission = false) }
            try {
                val place = state.value.selected
                val (lat, lon) = if (place != null) {
                    place.latitude to place.longitude
                } else {
                    if (!location.hasPermission()) {
                        state.update { it.copy(loading = false, result = null, needsLocationPermission = true) }
                        return@launch
                    }
                    val fix = location.current()
                        ?: error("Couldn't get your location. Turn location on, or search for a place.")
                    fix.latitude to fix.longitude
                }
                val result = load(lat, lon)
                state.update { it.copy(loading = false, result = result) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.update { it.copy(loading = false, result = null, error = e.message ?: "Couldn't load radar data") }
            }
        }
    }

    /** Tries radars from the nearest out, skipping any that are down or out of date. */
    private suspend fun load(lat: Double, lon: Double): Result {
        val candidates = radarsNear(lat, lon).take(3)
        if (candidates.isEmpty()) error("No Australian radar covers this location.")
        var failure = "No recent radar images from nearby radars."
        for (radar in candidates) {
            val range = rangeFor(radar.distanceTo(lat, lon))
            val images = try {
                client.frames(radar, range)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = "Couldn't reach BoM: ${e.message}"
                continue
            }
            val newest = images.lastOrNull() ?: continue
            val now = System.currentTimeMillis() / 1000
            val age = (now - newest.frame.epochSeconds) / 60
            if (age > STALE_MINUTES) {
                failure = "The latest radar image from ${radar.name} is $age minutes old."
                continue
            }
            val layers = client.layers(radar, range)
            val forecast = withContext(Dispatchers.Default) {
                Forecaster.forecast(images.map { it.frame }, radar, range, lat, lon, now)
            }
            val (x, y) = radar.toPixel(lat, lon, range)
            return Result(forecast, radar, images, layers, x.toFloat(), y.toFloat())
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
