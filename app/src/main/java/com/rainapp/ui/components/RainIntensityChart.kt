package com.rainapp.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.rainapp.domain.model.RainPrediction
import com.rainapp.ui.theme.IntensityColors

/**
 * A chart displaying rain intensity predictions over time.
 * X-axis: Time in minutes from now
 * Y-axis: Rain intensity (0-15 BOM scale)
 */
@Composable
fun RainIntensityChart(
    predictions: List<RainPrediction>,
    modifier: Modifier = Modifier
) {
    if (predictions.isEmpty()) return

    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    // Prepare data points
    val dataPoints = remember(predictions) {
        predictions.map { prediction ->
            Pair(prediction.minutesFromNow.toFloat(), prediction.intensity.toFloat())
        }
    }

    val maxMinutes = 60f
    val maxIntensity = 15f

    Column(modifier = modifier) {
        // Y-axis label
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Intensity",
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant
            )
            Text(
                text = "15",
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant
            )
        }

        // Chart canvas
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            val chartWidth = size.width
            val chartHeight = size.height

            // Draw grid lines
            val gridColor = surfaceVariant

            // Horizontal grid lines (intensity levels)
            for (i in 0..3) {
                val y = chartHeight * (1 - i / 3f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(chartWidth, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Vertical grid lines (time intervals)
            for (i in 0..6) {
                val x = chartWidth * (i / 6f)
                drawLine(
                    color = gridColor,
                    start = Offset(x, 0f),
                    end = Offset(x, chartHeight),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Draw the area fill under the curve
            if (dataPoints.size >= 2) {
                val path = Path().apply {
                    val firstPoint = dataPoints.first()
                    val startX = (firstPoint.first / maxMinutes) * chartWidth
                    val startY = chartHeight * (1 - firstPoint.second / maxIntensity)

                    moveTo(startX, chartHeight)
                    lineTo(startX, startY)

                    for (i in 1 until dataPoints.size) {
                        val point = dataPoints[i]
                        val x = (point.first / maxMinutes) * chartWidth
                        val y = chartHeight * (1 - point.second / maxIntensity)
                        lineTo(x, y)
                    }

                    val lastPoint = dataPoints.last()
                    val endX = (lastPoint.first / maxMinutes) * chartWidth
                    lineTo(endX, chartHeight)
                    close()
                }

                drawPath(
                    path = path,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.4f),
                            primaryColor.copy(alpha = 0.1f)
                        )
                    )
                )
            }

            // Draw the line
            if (dataPoints.size >= 2) {
                val linePath = Path().apply {
                    val firstPoint = dataPoints.first()
                    moveTo(
                        (firstPoint.first / maxMinutes) * chartWidth,
                        chartHeight * (1 - firstPoint.second / maxIntensity)
                    )

                    for (i in 1 until dataPoints.size) {
                        val point = dataPoints[i]
                        lineTo(
                            (point.first / maxMinutes) * chartWidth,
                            chartHeight * (1 - point.second / maxIntensity)
                        )
                    }
                }

                drawPath(
                    path = linePath,
                    color = primaryColor,
                    style = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            // Draw data points with intensity colors
            dataPoints.forEach { (minutes, intensity) ->
                val x = (minutes / maxMinutes) * chartWidth
                val y = chartHeight * (1 - intensity / maxIntensity)
                val pointColor = IntensityColors.getOrElse(intensity.toInt()) { primaryColor }

                // Outer circle
                drawCircle(
                    color = pointColor,
                    radius = 6.dp.toPx(),
                    center = Offset(x, y)
                )
                // Inner circle
                drawCircle(
                    color = Color.White,
                    radius = 3.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }

        // X-axis labels
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Now",
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant
            )
            Text(
                text = "30m",
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant
            )
            Text(
                text = "60m",
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceVariant
            )
        }
    }
}

/**
 * A simple horizontal bar showing the intensity scale legend.
 */
@Composable
fun IntensityScaleLegend(
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = "Intensity Scale",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
        ) {
            val segmentWidth = size.width / IntensityColors.size
            IntensityColors.forEachIndexed { index, color ->
                drawRect(
                    color = color,
                    topLeft = Offset(index * segmentWidth, 0f),
                    size = androidx.compose.ui.geometry.Size(segmentWidth, size.height)
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "0",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Light",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Heavy",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "15",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
