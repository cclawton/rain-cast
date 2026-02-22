package com.rainapp.ui.components

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rainapp.domain.model.RainPrediction
import com.rainapp.ui.theme.RainAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class RainIntensityChartTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun createTestPredictions(vararg intensities: Int): List<RainPrediction> {
        return intensities.mapIndexed { index, intensity ->
            RainPrediction(
                timestamp = Instant.now().plusSeconds(index * 300L),
                minutesFromNow = index * 5,
                intensity = intensity,
                rainRateMmHr = intensity * 0.5,
                confidence = 0.8
            )
        }
    }

    @Test
    fun rainIntensityChart_rendersWithPredictions() {
        val predictions = createTestPredictions(0, 2, 5, 8, 3, 1, 0, 0, 4, 6, 2, 0)
        composeTestRule.setContent {
            RainAppTheme {
                RainIntensityChart(
                    predictions = predictions,
                    modifier = Modifier.width(300.dp).height(200.dp)
                )
            }
        }
        // Chart should render without crashing
        composeTestRule.onRoot().assertExists()
    }

    @Test
    fun rainIntensityChart_rendersWithEmptyPredictions() {
        composeTestRule.setContent {
            RainAppTheme {
                RainIntensityChart(
                    predictions = emptyList(),
                    modifier = Modifier.width(300.dp).height(200.dp)
                )
            }
        }
        composeTestRule.onRoot().assertExists()
    }

    @Test
    fun rainIntensityChart_rendersWithSinglePrediction() {
        val predictions = createTestPredictions(5)
        composeTestRule.setContent {
            RainAppTheme {
                RainIntensityChart(
                    predictions = predictions,
                    modifier = Modifier.width(300.dp).height(200.dp)
                )
            }
        }
        composeTestRule.onRoot().assertExists()
    }

    @Test
    fun rainIntensityChart_rendersWithMaxIntensity() {
        val predictions = createTestPredictions(15, 15, 15, 15)
        composeTestRule.setContent {
            RainAppTheme {
                RainIntensityChart(
                    predictions = predictions,
                    modifier = Modifier.width(300.dp).height(200.dp)
                )
            }
        }
        composeTestRule.onRoot().assertExists()
    }

    @Test
    fun rainIntensityChart_rendersWithZeroIntensity() {
        val predictions = createTestPredictions(0, 0, 0, 0)
        composeTestRule.setContent {
            RainAppTheme {
                RainIntensityChart(
                    predictions = predictions,
                    modifier = Modifier.width(300.dp).height(200.dp)
                )
            }
        }
        composeTestRule.onRoot().assertExists()
    }

    @Test
    fun intensityScaleLegend_renders() {
        composeTestRule.setContent {
            RainAppTheme {
                IntensityScaleLegend(modifier = Modifier.width(300.dp))
            }
        }
        composeTestRule.onRoot().assertExists()
    }
}
