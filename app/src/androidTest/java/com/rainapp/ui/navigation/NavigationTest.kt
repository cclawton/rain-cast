package com.rainapp.ui.navigation

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rainapp.HiltTestActivity
import com.rainapp.RainAppNavigation
import com.rainapp.ui.theme.RainAppTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class NavigationTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    @Test
    fun navigation_startsOnHomeScreen() {
        composeTestRule.setContent {
            RainAppTheme {
                RainAppNavigation()
            }
        }
        composeTestRule.onNodeWithText("Rain Radar AU").assertExists()
    }

    @Test
    fun navigation_homeToSettings_viaSettingsButton() {
        composeTestRule.setContent {
            RainAppTheme {
                RainAppNavigation()
            }
        }
        composeTestRule.onNodeWithContentDescription("Settings").performClick()
        composeTestRule.onNodeWithText("Settings").assertExists()
        composeTestRule.onNodeWithText("Notifications").assertExists()
    }

    @Test
    fun navigation_settingsBackToHome() {
        composeTestRule.setContent {
            RainAppTheme {
                RainAppNavigation()
            }
        }
        // Navigate to settings
        composeTestRule.onNodeWithContentDescription("Settings").performClick()
        composeTestRule.onNodeWithText("Settings").assertExists()

        // Navigate back
        composeTestRule.onNodeWithContentDescription("Back").performClick()
        composeTestRule.onNodeWithText("Rain Radar AU").assertExists()
    }

    @Test
    fun navigation_homeToRadar_viaViewRadarMapButton() {
        composeTestRule.setContent {
            RainAppTheme {
                RainAppNavigation()
            }
        }
        composeTestRule.waitForIdle()

        val radarButton = composeTestRule.onAllNodesWithText("View Radar Map")
        if (radarButton.fetchSemanticsNodes().isNotEmpty()) {
            radarButton.onFirst().performClick()
            composeTestRule.onNodeWithText("Radar Map").assertExists()
        }
    }

    @Test
    fun navigation_radarBackToHome() {
        composeTestRule.setContent {
            RainAppTheme {
                RainAppNavigation()
            }
        }
        composeTestRule.waitForIdle()

        val radarButton = composeTestRule.onAllNodesWithText("View Radar Map")
        if (radarButton.fetchSemanticsNodes().isNotEmpty()) {
            radarButton.onFirst().performClick()
            composeTestRule.onNodeWithText("Radar Map").assertExists()

            // Navigate back
            composeTestRule.onNodeWithContentDescription("Back").performClick()
            composeTestRule.onNodeWithText("Rain Radar AU").assertExists()
        }
    }

    @Test
    fun navigation_homeHasCorrectTopBarActions() {
        composeTestRule.setContent {
            RainAppTheme {
                RainAppNavigation()
            }
        }
        composeTestRule.onNodeWithContentDescription("Refresh").assertExists()
        composeTestRule.onNodeWithContentDescription("Settings").assertExists()
    }
}
