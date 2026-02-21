package com.rainapp.ui.screens.radar

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rainapp.data.local.LocationProvider
import com.rainapp.data.local.RadarStations
import com.rainapp.data.local.UserPreferences
import com.rainapp.data.repository.RadarFetchProgress
import com.rainapp.data.repository.RadarRepository
import com.rainapp.domain.model.LocationPoint
import com.rainapp.domain.model.RadarRange
import com.rainapp.domain.model.RadarSequence
import com.rainapp.domain.model.RadarStation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.math.*

@HiltViewModel
class RadarViewModel @Inject constructor(
    private val radarRepository: RadarRepository,
    private val locationProvider: LocationProvider,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(RadarUiState())
    val uiState: StateFlow<RadarUiState> = _uiState.asStateFlow()

    private var radarSequence: RadarSequence? = null
    private var currentLocation: LocationPoint? = null
    private var currentStation: RadarStation? = null

    init {
        viewModelScope.launch {
            userPreferences.settings.collect { settings ->
                _uiState.update {
                    it.copy(animationSpeedMs = settings.animationSpeedMs)
                }
            }
        }
        loadRadar()
    }

    fun setRange(range: RadarRange) {
        if (range != _uiState.value.selectedRange) {
            _uiState.update { it.copy(selectedRange = range) }
            loadRadar()
        }
    }

    fun refresh() {
        loadRadar()
    }

    fun toggleAnimation() {
        _uiState.update { it.copy(isAnimating = !it.isAnimating) }
    }

    fun nextFrame() {
        val state = _uiState.value
        if (state.totalFrames > 0) {
            val nextIndex = (state.currentFrameIndex + 1) % state.totalFrames
            seekToFrame(nextIndex)
        }
    }

    fun seekToFrame(index: Int) {
        val sequence = radarSequence ?: return
        if (index in sequence.frames.indices) {
            val frame = sequence.frames[index]
            val timestamp = frame.timestamp
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("HH:mm"))

            _uiState.update {
                it.copy(
                    currentFrameIndex = index,
                    currentFrame = frame.bitmap,
                    currentTimestamp = timestamp
                )
            }
        }
    }

    private fun loadRadar() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }

            // Get location
            val location = locationProvider.getCurrentLocation()
                ?: locationProvider.getLastLocation()

            if (location == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "Unable to determine location"
                    )
                }
                return@launch
            }

            currentLocation = location

            // Find nearest radar
            val station = radarRepository.getNearestStation(location.latitude, location.longitude)
            currentStation = station

            _uiState.update { it.copy(stationName = station.name) }

            // Fetch radar data
            radarRepository.fetchRadarSequence(station, _uiState.value.selectedRange)
                .collect { progress ->
                    when (progress) {
                        is RadarFetchProgress.Loading -> {
                            // Already showing loading
                        }
                        is RadarFetchProgress.Success -> {
                            radarSequence = progress.sequence
                            val frames = progress.sequence.frames

                            // Calculate user position on radar
                            val userPixel = calculateUserPixel(
                                location, station, _uiState.value.selectedRange
                            )

                            val latestFrame = frames.lastOrNull()
                            val timestamp = latestFrame?.timestamp
                                ?.atZone(ZoneId.systemDefault())
                                ?.format(DateTimeFormatter.ofPattern("HH:mm"))

                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    totalFrames = frames.size,
                                    currentFrameIndex = frames.size - 1,
                                    currentFrame = latestFrame?.bitmap,
                                    currentTimestamp = timestamp,
                                    backgroundImage = progress.sequence.backgroundImage,
                                    locationsOverlay = progress.sequence.locationsOverlay,
                                    userPixelPosition = userPixel
                                )
                            }
                        }
                        is RadarFetchProgress.Error -> {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    error = progress.message
                                )
                            }
                        }
                    }
                }
        }
    }

    private fun calculateUserPixel(
        location: LocationPoint,
        station: RadarStation,
        range: RadarRange
    ): Pair<Int, Int> {
        val imageSize = 512
        val centerPixel = imageSize / 2

        val distance = haversineDistance(
            station.latitude, station.longitude,
            location.latitude, location.longitude
        )

        val bearing = calculateBearing(
            station.latitude, station.longitude,
            location.latitude, location.longitude
        )

        val pixelsPerKm = centerPixel.toDouble() / range.kilometers
        val distancePixels = distance * pixelsPerKm

        val bearingRad = Math.toRadians(bearing)
        val xOffset = sin(bearingRad) * distancePixels
        val yOffset = -cos(bearingRad) * distancePixels

        val x = (centerPixel + xOffset).toInt().coerceIn(0, imageSize - 1)
        val y = (centerPixel + yOffset).toInt().coerceIn(0, imageSize - 1)

        return Pair(x, y)
    }

    private fun haversineDistance(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusKm * c
    }

    private fun calculateBearing(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        val lat1Rad = Math.toRadians(lat1)
        val lat2Rad = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)

        val y = sin(dLon) * cos(lat2Rad)
        val x = cos(lat1Rad) * sin(lat2Rad) -
                sin(lat1Rad) * cos(lat2Rad) * cos(dLon)

        val bearing = Math.toDegrees(atan2(y, x))
        return (bearing + 360) % 360
    }
}

data class RadarUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val selectedRange: RadarRange = RadarRange.KM_128,
    val stationName: String? = null,
    val totalFrames: Int = 0,
    val currentFrameIndex: Int = 0,
    val currentFrame: Bitmap? = null,
    val currentTimestamp: String? = null,
    val backgroundImage: Bitmap? = null,
    val locationsOverlay: Bitmap? = null,
    val userPixelPosition: Pair<Int, Int>? = null,
    val isAnimating: Boolean = false,
    val animationSpeedMs: Int = 200
)
