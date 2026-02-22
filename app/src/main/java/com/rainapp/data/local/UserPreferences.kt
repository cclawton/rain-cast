package com.rainapp.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

/**
 * Manages user preferences using DataStore.
 */
@Singleton
class UserPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val ALERT_LEAD_TIME_MINUTES = intPreferencesKey("alert_lead_time_minutes")
        val UPDATE_FREQUENCY_MINUTES = intPreferencesKey("update_frequency_minutes")
        val PREFERRED_RADAR_RANGE = stringPreferencesKey("preferred_radar_range")
        val USE_CURRENT_LOCATION = booleanPreferencesKey("use_current_location")
        val SAVED_LATITUDE = doublePreferencesKey("saved_latitude")
        val SAVED_LONGITUDE = doublePreferencesKey("saved_longitude")
        val SAVED_LOCATION_NAME = stringPreferencesKey("saved_location_name")
        val PREFERRED_RADAR_ID = intPreferencesKey("preferred_radar_id")
        val DARK_MODE = stringPreferencesKey("dark_mode")  // "system", "light", "dark"
        val SHOW_BACKGROUND_ON_RADAR = booleanPreferencesKey("show_background_on_radar")
        val SHOW_LOCATIONS_ON_RADAR = booleanPreferencesKey("show_locations_on_radar")
        val SHOW_TOPOGRAPHY_ON_RADAR = booleanPreferencesKey("show_topography_on_radar")
        val ANIMATION_SPEED_MS = intPreferencesKey("animation_speed_ms")
        val LAST_STATION_ID = intPreferencesKey("last_station_id")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            alertLeadTimeMinutes = prefs[Keys.ALERT_LEAD_TIME_MINUTES] ?: 30,
            updateFrequencyMinutes = prefs[Keys.UPDATE_FREQUENCY_MINUTES] ?: 10,
            preferredRadarRange = prefs[Keys.PREFERRED_RADAR_RANGE] ?: "KM_128",
            useCurrentLocation = prefs[Keys.USE_CURRENT_LOCATION] ?: true,
            savedLatitude = prefs[Keys.SAVED_LATITUDE],
            savedLongitude = prefs[Keys.SAVED_LONGITUDE],
            savedLocationName = prefs[Keys.SAVED_LOCATION_NAME],
            preferredRadarId = prefs[Keys.PREFERRED_RADAR_ID],
            darkMode = prefs[Keys.DARK_MODE] ?: "system",
            showBackgroundOnRadar = prefs[Keys.SHOW_BACKGROUND_ON_RADAR] ?: true,
            showLocationsOnRadar = prefs[Keys.SHOW_LOCATIONS_ON_RADAR] ?: true,
            showTopographyOnRadar = prefs[Keys.SHOW_TOPOGRAPHY_ON_RADAR] ?: false,
            animationSpeedMs = prefs[Keys.ANIMATION_SPEED_MS] ?: 200,
            lastStationId = prefs[Keys.LAST_STATION_ID]
        )
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun setAlertLeadTime(minutes: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ALERT_LEAD_TIME_MINUTES] = minutes
        }
    }

    suspend fun setUpdateFrequency(minutes: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.UPDATE_FREQUENCY_MINUTES] = minutes
        }
    }

    suspend fun setPreferredRadarRange(range: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PREFERRED_RADAR_RANGE] = range
        }
    }

    suspend fun setUseCurrentLocation(use: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.USE_CURRENT_LOCATION] = use
        }
    }

    suspend fun setSavedLocation(latitude: Double, longitude: Double, name: String?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SAVED_LATITUDE] = latitude
            prefs[Keys.SAVED_LONGITUDE] = longitude
            if (name != null) {
                prefs[Keys.SAVED_LOCATION_NAME] = name
            } else {
                prefs.remove(Keys.SAVED_LOCATION_NAME)
            }
        }
    }

    suspend fun setPreferredRadar(radarId: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PREFERRED_RADAR_ID] = radarId
        }
    }

    suspend fun setDarkMode(mode: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DARK_MODE] = mode
        }
    }

    suspend fun setRadarOverlays(
        showBackground: Boolean,
        showLocations: Boolean,
        showTopography: Boolean
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SHOW_BACKGROUND_ON_RADAR] = showBackground
            prefs[Keys.SHOW_LOCATIONS_ON_RADAR] = showLocations
            prefs[Keys.SHOW_TOPOGRAPHY_ON_RADAR] = showTopography
        }
    }

    suspend fun setAnimationSpeed(speedMs: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ANIMATION_SPEED_MS] = speedMs
        }
    }

    suspend fun setLastStationId(stationId: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_STATION_ID] = stationId
        }
    }
}

data class AppSettings(
    val notificationsEnabled: Boolean = true,
    val alertLeadTimeMinutes: Int = 30,
    val updateFrequencyMinutes: Int = 10,
    val preferredRadarRange: String = "KM_128",
    val useCurrentLocation: Boolean = true,
    val savedLatitude: Double? = null,
    val savedLongitude: Double? = null,
    val savedLocationName: String? = null,
    val preferredRadarId: Int? = null,
    val darkMode: String = "system",
    val showBackgroundOnRadar: Boolean = true,
    val showLocationsOnRadar: Boolean = true,
    val showTopographyOnRadar: Boolean = false,
    val animationSpeedMs: Int = 200,
    val lastStationId: Int? = null
)
