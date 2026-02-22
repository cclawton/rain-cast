package com.rainapp.ui.screens.settings

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rainapp.HiltTestActivity
import com.rainapp.ui.theme.RainAppTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    @Test
    fun settingsScreen_displaysTitle() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Settings").assertExists()
    }

    @Test
    fun settingsScreen_hasBackButton() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithContentDescription("Back").assertExists()
    }

    @Test
    fun settingsScreen_backButton_triggersNavigation() {
        var navigatedBack = false
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = { navigatedBack = true })
            }
        }
        composeTestRule.onNodeWithContentDescription("Back").performClick()
        assert(navigatedBack) { "Expected back navigation" }
    }

    // -- Section headers --

    @Test
    fun settingsScreen_displaysNotificationsSection() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Notifications").assertExists()
    }

    @Test
    fun settingsScreen_displaysLocationSection() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Location").assertExists()
    }

    @Test
    fun settingsScreen_displaysBackgroundUpdatesSection() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Background Updates").assertExists()
    }

    @Test
    fun settingsScreen_displaysRadarDisplaySection() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Radar Display").assertExists()
    }

    @Test
    fun settingsScreen_displaysAppearanceSection() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Appearance").assertExists()
    }

    @Test
    fun settingsScreen_displaysAboutSection() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("About").assertExists()
    }

    // -- Notification settings --

    @Test
    fun settingsScreen_displaysRainAlertsToggle() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Rain Alerts").assertExists()
    }

    @Test
    fun settingsScreen_displaysRainAlertsSubtitle() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Get notified before rain arrives").assertExists()
    }

    // -- Location settings --

    @Test
    fun settingsScreen_displaysUseCurrentLocationToggle() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Use Current Location").assertExists()
    }

    @Test
    fun settingsScreen_displaysLocationSubtitle() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Automatically detect your location").assertExists()
    }

    // -- Radar display settings --

    @Test
    fun settingsScreen_displaysDefaultRange() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Default Range").assertExists()
    }

    @Test
    fun settingsScreen_displaysShowBackground() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Show Background").assertExists()
    }

    @Test
    fun settingsScreen_displaysShowLocations() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Show Locations").assertExists()
    }

    @Test
    fun settingsScreen_displaysAnimationSpeed() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Animation Speed").assertExists()
    }

    // -- Appearance settings --

    @Test
    fun settingsScreen_displaysThemeSetting() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Theme").assertExists()
    }

    // -- About section --

    @Test
    fun settingsScreen_displaysVersionInfo() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Version").assertExists()
        composeTestRule.onNodeWithText("1.0.0").assertExists()
    }

    @Test
    fun settingsScreen_displaysDataSource() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("Data Source").assertExists()
        composeTestRule.onNodeWithText("Australian Bureau of Meteorology").assertExists()
    }

    // -- Scrollability --

    @Test
    fun settingsScreen_isScrollable() {
        composeTestRule.setContent {
            RainAppTheme {
                SettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.onNodeWithText("About").performScrollTo()
        composeTestRule.onNodeWithText("About").assertIsDisplayed()
    }

    // -- SettingsUiState model tests --

    @Test
    fun settingsUiState_defaultValues() {
        val state = SettingsUiState()
        assert(state.notificationsEnabled) { "Expected notifications enabled by default" }
        assert(state.alertLeadTimeMinutes == 30) { "Expected 30 min alert lead time" }
        assert(state.updateFrequencyMinutes == 10) { "Expected 10 min update frequency" }
        assert(state.preferredRadarRange == "KM_128") { "Expected KM_128 default range" }
        assert(state.useCurrentLocation) { "Expected use current location by default" }
        assert(state.darkMode == "system") { "Expected system dark mode by default" }
        assert(state.showBackgroundOnRadar) { "Expected show background by default" }
        assert(state.showLocationsOnRadar) { "Expected show locations by default" }
        assert(!state.showTopographyOnRadar) { "Expected no topography by default" }
        assert(state.animationSpeedMs == 200) { "Expected 200ms animation speed" }
    }
}
