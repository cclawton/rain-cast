package com.rainapp.ui.screens.radar

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rainapp.data.local.LocationProvider
import com.rainapp.data.local.UserPreferences
import com.rainapp.data.repository.RadarFetchProgress
import com.rainapp.data.repository.RadarRepository
import com.rainapp.domain.model.LocationPoint
import com.rainapp.domain.model.RadarRange
import com.rainapp.domain.model.RadarSequence
import com.rainapp.domain.model.RadarStation
import com.rainapp.domain.usecase.RainPredictionEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

@HiltViewModel
class RadarViewModel @Inject constructor(
    private val radarRepository: RadarRepository,
    private val locationProvider: LocationProvider,
    private val userPreferences: UserPreferences,
    private val predictionEngine: RainPredictionEngine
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

            // Persist for pre-emptive background downloads
            userPreferences.setLastStationId(station.id)

            // Fetch radar data — cache-first, then network
            radarRepository.fetchRadarSequence(
                station, _uiState.value.selectedRange,
                latitude = location.latitude, longitude = location.longitude
            )
                .collect { progress ->
                    when (progress) {
                        is RadarFetchProgress.Loading -> {
                            // Already showing loading
                        }
                        is RadarFetchProgress.Success -> {
                            radarSequence = progress.sequence
                            val isSyncing = progress.isSyncing
                            val frames = progress.sequence.frames

                            // BOM images are centered on the station; compute user offset
                            val userPixel = predictionEngine.locationToPixel(
                                location, station, _uiState.value.selectedRange
                            )

                            // Compute rain direction from frame analysis
                            val forecast = predictionEngine.generateForecast(
                                progress.sequence, location
                            )
                            val rainDirection = forecast.rainMovement?.let {
                                if (it.speedKmH > 1.0) it.directionDegrees else null
                            }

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
                                    topographyOverlay = progress.sequence.topographyOverlay,
                                    userPixelPosition = userPixel,
                                    rainDirectionDegrees = rainDirection,
                                    isSyncing = isSyncing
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
    val topographyOverlay: Bitmap? = null,
    val userPixelPosition: Pair<Int, Int>? = null,
    val rainDirectionDegrees: Double? = null,
    val isAnimating: Boolean = false,
    val animationSpeedMs: Int = 200,
    val isSyncing: Boolean = false
)
