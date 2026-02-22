package com.rainapp.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rainapp.data.local.LocationProvider
import com.rainapp.data.local.UserPreferences
import com.rainapp.data.repository.RadarFetchProgress
import com.rainapp.data.repository.RadarRepository
import com.rainapp.domain.model.*
import com.rainapp.domain.usecase.RainPredictionEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val radarRepository: RadarRepository,
    private val locationProvider: LocationProvider,
    private val predictionEngine: RainPredictionEngine,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _settings = userPreferences.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        loadData()
    }

    fun loadData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }

            // Get location
            val location = locationProvider.getCurrentLocation()
                ?: locationProvider.getLastLocation()

            if (location == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "Unable to determine location. Please enable location services.",
                        needsLocationPermission = !locationProvider.hasLocationPermission()
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(currentLocation = location) }

            // Find nearest radar
            val station = radarRepository.getNearestStation(location.latitude, location.longitude)
            val distance = radarRepository.getDistanceToStation(
                location.latitude, location.longitude, station
            )

            _uiState.update {
                it.copy(
                    radarStation = station,
                    distanceToRadar = distance
                )
            }

            // Persist for pre-emptive background downloads
            userPreferences.setLastStationId(station.id)

            // Fetch radar data centered on user's location
            val range = RadarRange.KM_128
            radarRepository.fetchRadarSequence(
                station, range,
                latitude = location.latitude, longitude = location.longitude
            )
                .collect { progress ->
                    when (progress) {
                        is RadarFetchProgress.Loading -> {
                            _uiState.update { it.copy(loadingMessage = progress.message) }
                        }
                        is RadarFetchProgress.Success -> {
                            // Generate forecast
                            val forecast = predictionEngine.generateForecast(
                                progress.sequence, location
                            )

                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    radarSequence = progress.sequence,
                                    forecast = forecast,
                                    loadingMessage = null
                                )
                            }
                        }
                        is RadarFetchProgress.Error -> {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    error = progress.message,
                                    loadingMessage = null
                                )
                            }
                        }
                    }
                }
        }
    }

    fun refresh() {
        loadData()
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }
}

data class HomeUiState(
    val isLoading: Boolean = true,
    val loadingMessage: String? = null,
    val error: String? = null,
    val needsLocationPermission: Boolean = false,
    val currentLocation: LocationPoint? = null,
    val radarStation: RadarStation? = null,
    val distanceToRadar: Double? = null,
    val radarSequence: RadarSequence? = null,
    val forecast: RainForecast? = null
) {
    val hasData: Boolean get() = forecast != null

    val statusText: String get() = when {
        forecast == null -> "Loading..."
        forecast.isCurrentlyRaining -> "Currently raining"
        forecast.minutesUntilRain != null -> "Rain expected in ${forecast.minutesUntilRain} minutes"
        else -> "No rain expected"
    }

    val currentIntensity: Int get() = forecast?.currentIntensity ?: 0

    val predictions: List<RainPrediction> get() = forecast?.predictions ?: emptyList()
}
