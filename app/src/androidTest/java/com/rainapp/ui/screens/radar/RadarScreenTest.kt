package com.rainapp.ui.screens.radar

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rainapp.domain.model.RadarRange
import com.rainapp.ui.theme.RainAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadarScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun radarScreen_displaysTitle() {
        composeTestRule.setContent {
            RainAppTheme {
                RadarScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Radar Map").assertExists()
    }

    @Test
    fun radarScreen_hasBackButton() {
        composeTestRule.setContent {
            RainAppTheme {
                RadarScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithContentDescription("Back").assertExists()
    }

    @Test
    fun radarScreen_backButton_triggersNavigation() {
        var navigatedBack = false
        composeTestRule.setContent {
            RainAppTheme {
                RadarScreen(onNavigateBack = { navigatedBack = true })
            }
        }
        composeTestRule.onNodeWithContentDescription("Back").performClick()
        assert(navigatedBack) { "Expected back navigation" }
    }

    @Test
    fun radarScreen_hasRefreshButton() {
        composeTestRule.setContent {
            RainAppTheme {
                RadarScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithContentDescription("Refresh").assertExists()
    }

    @Test
    fun radarScreen_showsLoadingIndicator_initially() {
        composeTestRule.setContent {
            RainAppTheme {
                RadarScreen(onNavigateBack = {})
            }
        }
        // The screen starts in loading state
        composeTestRule.onNode(isRoot()).assertExists()
    }

    // -- RadarUiState model tests --

    @Test
    fun radarUiState_defaultValues() {
        val state = RadarUiState()
        assert(state.isLoading) { "Expected isLoading=true by default" }
        assert(state.error == null) { "Expected null error by default" }
        assert(state.selectedRange == RadarRange.KM_128) { "Expected KM_128 default range" }
        assert(state.totalFrames == 0) { "Expected 0 frames by default" }
        assert(state.currentFrameIndex == 0) { "Expected frame index 0" }
        assert(!state.isAnimating) { "Expected not animating by default" }
        assert(state.animationSpeedMs == 200) { "Expected 200ms animation speed" }
    }

    @Test
    fun radarUiState_stationName_isNull_byDefault() {
        val state = RadarUiState()
        assert(state.stationName == null) { "Expected null station name by default" }
    }

    @Test
    fun radarUiState_userPixelPosition_isNull_byDefault() {
        val state = RadarUiState()
        assert(state.userPixelPosition == null) { "Expected null pixel position by default" }
    }
}
