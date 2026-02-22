package com.rainapp.ui.screens.home

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rainapp.HiltTestActivity
import com.rainapp.domain.model.*
import com.rainapp.ui.theme.RainAppTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HomeScreenTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    // -- Loading State Tests --

    @Test
    fun homeScreen_showsLoadingOrErrorState_initially() {
        composeTestRule.setContent {
            RainAppTheme {
                HomeScreen(
                    onNavigateToRadar = {},
                    onNavigateToSettings = {}
                )
            }
        }
        // The screen starts loading, then may quickly transition to error
        // if location is unavailable. Either state is valid on launch.
        composeTestRule.waitForIdle()
        val loadingNodes = composeTestRule.onAllNodesWithText("Loading", substring = true)
        val errorNodes = composeTestRule.onAllNodesWithText("location", substring = true, ignoreCase = true)
        val retryNodes = composeTestRule.onAllNodesWithText("Retry")
        val found = loadingNodes.fetchSemanticsNodes().isNotEmpty() ||
                errorNodes.fetchSemanticsNodes().isNotEmpty() ||
                retryNodes.fetchSemanticsNodes().isNotEmpty()
        assert(found) { "Expected loading indicator or error state on launch" }
    }

    @Test
    fun homeScreen_displaysAppTitle() {
        composeTestRule.setContent {
            RainAppTheme {
                HomeScreen(
                    onNavigateToRadar = {},
                    onNavigateToSettings = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Rain Radar AU").assertExists()
    }

    @Test
    fun homeScreen_hasRefreshButton() {
        composeTestRule.setContent {
            RainAppTheme {
                HomeScreen(
                    onNavigateToRadar = {},
                    onNavigateToSettings = {}
                )
            }
        }
        composeTestRule.onNodeWithContentDescription("Refresh").assertExists()
    }

    @Test
    fun homeScreen_hasSettingsButton() {
        composeTestRule.setContent {
            RainAppTheme {
                HomeScreen(
                    onNavigateToRadar = {},
                    onNavigateToSettings = {}
                )
            }
        }
        composeTestRule.onNodeWithContentDescription("Settings").assertExists()
    }

    @Test
    fun homeScreen_settingsButton_triggersNavigation() {
        var navigatedToSettings = false
        composeTestRule.setContent {
            RainAppTheme {
                HomeScreen(
                    onNavigateToRadar = {},
                    onNavigateToSettings = { navigatedToSettings = true }
                )
            }
        }
        composeTestRule.onNodeWithContentDescription("Settings").performClick()
        assert(navigatedToSettings) { "Expected navigation to settings" }
    }

    // -- UI State model tests --

    @Test
    fun homeUiState_statusText_showsNoRain_whenNoForecast() {
        val state = HomeUiState(forecast = null)
        assert(state.statusText == "Loading...") {
            "Expected 'Loading...' but got '${state.statusText}'"
        }
    }

    @Test
    fun homeUiState_statusText_showsCurrentlyRaining() {
        val predictions = listOf(
            RainPrediction(
                timestamp = Instant.now(),
                minutesFromNow = 0,
                intensity = 5,
                rainRateMmHr = 2.0,
                confidence = 0.8
            )
        )
        val forecast = RainForecast(
            location = LocationPoint(-33.8688, 151.2093),
            radarStation = RadarStation(71, "Sydney (Terrey Hills)", -33.7, 151.2, "NSW"),
            generatedAt = Instant.now(),
            predictions = predictions,
            rainMovement = null
        )
        val state = HomeUiState(forecast = forecast)
        assert(state.statusText == "Currently raining") {
            "Expected 'Currently raining' but got '${state.statusText}'"
        }
    }

    @Test
    fun homeUiState_statusText_showsMinutesUntilRain() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 0, 0.0, 0.9),
            RainPrediction(Instant.now(), 5, 0, 0.0, 0.8),
            RainPrediction(Instant.now(), 10, 3, 1.0, 0.7)
        )
        val forecast = RainForecast(
            location = LocationPoint(-33.8688, 151.2093),
            radarStation = RadarStation(71, "Sydney", -33.7, 151.2, "NSW"),
            generatedAt = Instant.now(),
            predictions = predictions,
            rainMovement = null
        )
        val state = HomeUiState(forecast = forecast)
        assert(state.statusText.contains("10 minutes")) {
            "Expected status to contain '10 minutes' but got '${state.statusText}'"
        }
    }

    @Test
    fun homeUiState_statusText_showsNoRainExpected() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 0, 0.0, 0.9),
            RainPrediction(Instant.now(), 30, 0, 0.0, 0.8),
            RainPrediction(Instant.now(), 60, 0, 0.0, 0.7)
        )
        val forecast = RainForecast(
            location = LocationPoint(-33.8688, 151.2093),
            radarStation = RadarStation(71, "Sydney", -33.7, 151.2, "NSW"),
            generatedAt = Instant.now(),
            predictions = predictions,
            rainMovement = null
        )
        val state = HomeUiState(forecast = forecast)
        assert(state.statusText == "No rain expected") {
            "Expected 'No rain expected' but got '${state.statusText}'"
        }
    }

    @Test
    fun homeUiState_hasData_isFalse_whenNoForecast() {
        val state = HomeUiState()
        assert(!state.hasData) { "Expected hasData to be false" }
    }

    @Test
    fun homeUiState_currentIntensity_returnsZero_whenNoForecast() {
        val state = HomeUiState()
        assert(state.currentIntensity == 0) {
            "Expected currentIntensity 0 but got ${state.currentIntensity}"
        }
    }

    @Test
    fun homeUiState_predictions_isEmpty_whenNoForecast() {
        val state = HomeUiState()
        assert(state.predictions.isEmpty()) { "Expected empty predictions" }
    }
}
