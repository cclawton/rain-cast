package com.rainapp.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rainapp.data.local.LocationProvider
import com.rainapp.data.local.UserPreferences
import com.rainapp.data.repository.RadarRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPreferences: UserPreferences,
    private val locationProvider: LocationProvider,
    private val radarRepository: RadarRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            userPreferences.settings.collect { settings ->
                _uiState.update {
                    it.copy(
                        notificationsEnabled = settings.notificationsEnabled,
                        alertLeadTimeMinutes = settings.alertLeadTimeMinutes,
                        updateFrequencyMinutes = settings.updateFrequencyMinutes,
                        preferredRadarRange = settings.preferredRadarRange,
                        useCurrentLocation = settings.useCurrentLocation,
                        darkMode = settings.darkMode,
                        showBackgroundOnRadar = settings.showBackgroundOnRadar,
                        showLocationsOnRadar = settings.showLocationsOnRadar,
                        showTopographyOnRadar = settings.showTopographyOnRadar,
                        animationSpeedMs = settings.animationSpeedMs
                    )
                }
            }
        }

        loadNearestRadar()
    }

    private fun loadNearestRadar() {
        viewModelScope.launch {
            val location = locationProvider.getLastLocation()
            if (location != null) {
                val station = radarRepository.getNearestStation(location.latitude, location.longitude)
                _uiState.update { it.copy(nearestRadar = station.name) }
            }
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferences.setNotificationsEnabled(enabled)
        }
    }

    fun setAlertLeadTime(minutes: Int) {
        viewModelScope.launch {
            userPreferences.setAlertLeadTime(minutes)
        }
    }

    fun setUpdateFrequency(minutes: Int) {
        viewModelScope.launch {
            userPreferences.setUpdateFrequency(minutes)
        }
    }

    fun setPreferredRadarRange(range: String) {
        viewModelScope.launch {
            userPreferences.setPreferredRadarRange(range)
        }
    }

    fun setUseCurrentLocation(use: Boolean) {
        viewModelScope.launch {
            userPreferences.setUseCurrentLocation(use)
        }
    }

    fun setDarkMode(mode: String) {
        viewModelScope.launch {
            userPreferences.setDarkMode(mode)
        }
    }

    fun setShowBackground(show: Boolean) {
        viewModelScope.launch {
            val current = _uiState.value
            userPreferences.setRadarOverlays(
                showBackground = show,
                showLocations = current.showLocationsOnRadar,
                showTopography = current.showTopographyOnRadar
            )
        }
    }

    fun setShowLocations(show: Boolean) {
        viewModelScope.launch {
            val current = _uiState.value
            userPreferences.setRadarOverlays(
                showBackground = current.showBackgroundOnRadar,
                showLocations = show,
                showTopography = current.showTopographyOnRadar
            )
        }
    }

    fun setAnimationSpeed(speedMs: Int) {
        viewModelScope.launch {
            userPreferences.setAnimationSpeed(speedMs)
        }
    }
}

data class SettingsUiState(
    val notificationsEnabled: Boolean = true,
    val alertLeadTimeMinutes: Int = 30,
    val updateFrequencyMinutes: Int = 10,
    val preferredRadarRange: String = "KM_128",
    val useCurrentLocation: Boolean = true,
    val nearestRadar: String? = null,
    val darkMode: String = "system",
    val showBackgroundOnRadar: Boolean = true,
    val showLocationsOnRadar: Boolean = true,
    val showTopographyOnRadar: Boolean = false,
    val animationSpeedMs: Int = 200
)
