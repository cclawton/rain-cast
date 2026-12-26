package com.rainapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rainapp.nowcast.Intensity
import com.rainapp.nowcast.Step
import com.rainapp.nowcast.headline
import com.rainapp.nowcast.Forecast
import kotlin.math.ln
import kotlin.math.roundToInt

private const val CEILING_MM_H = 50.0
private const val HIDDEN_CHANCE = 0.1

/** Log scale, so drizzle stays visible next to a downpour. */
private fun height(mmPerHour: Double) = (ln(1 + mmPerHour) / ln(1 + CEILING_MM_H)).coerceIn(0.0, 1.0).toFloat()

/**
 * Bar height is how hard it would rain; how solid the bar is shows how likely that is.
 * The row underneath gives the chance in numbers.
 */
@Composable
fun RainGraph(forecast: Forecast, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val rain = MaterialTheme.colorScheme.primary
    val label = TextStyle(color = ink, fontSize = 11.sp)
    val description = "Rain graph. ${forecast.headline()}"

    Canvas(modifier.fillMaxWidth().height(220.dp).semantics { contentDescription = description }) {
        val left = 62.dp.toPx()
        val bottom = size.height - 40.dp.toPx()
        val width = size.width - left
        val slot = width / forecast.steps.size

        val bands = listOf(Intensity.LIGHT to 0.0, Intensity.MODERATE to 2.5, Intensity.HEAVY to 10.0)
        bands.forEachIndexed { i, (band, from) ->
            val y = bottom - height(from) * bottom
            val top = bands.getOrNull(i + 1)?.let { bottom - height(it.second) * bottom } ?: 0f
            drawLine(grid, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
            val text = measurer.measure(band.label, label)
            drawText(text, topLeft = Offset(0f, (y + top) / 2 - text.size.height / 2))
        }

        forecast.steps.forEachIndexed { i, step ->
            val x = left + i * slot
            if (!step.covered) {
                drawRect(grid.copy(alpha = 0.35f), Offset(x, 0f), Size(slot, bottom))
            } else if (step.chance >= HIDDEN_CHANCE) {
                val h = (height(step.rateIfRaining) * bottom).coerceAtLeast(14.dp.toPx())
                drawRoundRect(
                    rain.copy(alpha = (0.15 + 0.85 * step.chance).toFloat()),
                    Offset(x + slot * 0.08f, bottom - h),
                    Size(slot * 0.84f, h),
                    CornerRadius(3.dp.toPx()),
                )
            }
            if (step.minutes % 15 == 0) {
                drawLine(
                    grid, Offset(x + slot / 2, 0f), Offset(x + slot / 2, bottom), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 8f)),
                )
                centred(measurer.measure(if (step.minutes == 0) "Now" else "${step.minutes}m", label), x + slot / 2, bottom + 4.dp.toPx())
                centred(measurer.measure(chanceText(step), label), x + slot / 2, bottom + 21.dp.toPx())
            }
        }
        drawText(measurer.measure("chance", label), topLeft = Offset(0f, bottom + 21.dp.toPx()))
    }
}

private fun chanceText(step: Step) =
    if (!step.covered) "?" else "${(step.chance * 20).roundToInt() * 5}%"

private fun androidx.compose.ui.graphics.drawscope.DrawScope.centred(
    text: androidx.compose.ui.text.TextLayoutResult,
    x: Float,
    y: Float,
) {
    drawText(text, color = Color.Unspecified, topLeft = Offset((x - text.size.width / 2).coerceIn(0f, size.width - text.size.width), y))
}
