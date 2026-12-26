package com.rainapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.hypot
import kotlin.math.roundToInt

private val clock = DateTimeFormatter.ofPattern("h:mm a")

fun timeOfDay(epochSeconds: Long): String =
    clock.format(Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()))

/** Animated radar with the user's position and the path the rain is taking towards them. */
@Composable
fun RadarLoop(result: Result, modifier: Modifier = Modifier) {
    val images = result.images
    var index by remember(result) { mutableStateOf(images.lastIndex) }
    var playing by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(true) }

    LaunchedEffect(result, playing) {
        while (playing) {
            delay(if (index == images.lastIndex) 1500 else 300)
            index = (index + 1) % images.size
        }
    }
    val shown = images[index.coerceIn(0, images.lastIndex)]

    Column(modifier) {
        // The map layers are drawn for a white page in both themes.
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clipToBounds()
                .background(Color(0xFFE8ECEF))
                .semantics { contentDescription = "Radar animation for ${result.radar.name}" }
        ) {
            val px = size.width / 512f
            val zoom = if (zoomed) 2f else 1f
            val user = Offset(result.userX * px, result.userY * px)
            // Keep the user central when zoomed without showing past the image edge.
            val margin = size.width / (2 * zoom)
            val focus = if (zoomed) {
                Offset(user.x.coerceIn(margin, size.width - margin), user.y.coerceIn(margin, size.height - margin))
            } else {
                center
            }
            fun screen(p: Offset) = center + (p - focus) * zoom

            scale(zoom, zoom, pivot = Offset.Zero) {
                drawContext.transform.translate(size.width / (2 * zoom) - focus.x, size.height / (2 * zoom) - focus.y)
                val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
                listOfNotNull(result.layers.background, shown.bitmap, result.layers.locations).forEach {
                    drawImage(it.asImageBitmap(), dstSize = dst, filterQuality = FilterQuality.None)
                }
            }

            val me = screen(user)
            result.forecast.motion?.let { m ->
                if (hypot(m.vx, m.vy) * 30 > 4) {
                    // Where the rain now due here in 30 and 60 minutes currently sits.
                    listOf(30, 60).forEach { minutes ->
                        val from = screen(Offset((result.userX - m.vx * minutes).toFloat() * px, (result.userY - m.vy * minutes).toFloat() * px))
                        drawLine(Color.Black, from, me, 2.dp.toPx())
                        drawCircle(Color.Black, 4.dp.toPx(), from)
                    }
                }
            }
            drawCircle(Color.White, 8.dp.toPx(), me)
            drawCircle(Color(0xFFD81B60), 5.5.dp.toPx(), me)
            drawCircle(Color.Black, 8.dp.toPx(), me, style = Stroke(1.dp.toPx()))
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { playing = !playing }) { Text(if (playing) "Pause" else "Play") }
            Slider(
                value = index.toFloat(),
                onValueChange = { playing = false; index = it.roundToInt() },
                valueRange = 0f..images.lastIndex.coerceAtLeast(1).toFloat(),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { zoomed = !zoomed }) { Text(if (zoomed) "Wide" else "Zoom") }
        }
        Text(
            "${result.radar.name} ${result.forecast.rangeKm} km · ${timeOfDay(shown.frame.epochSeconds)}" +
                " · dots show 30 and 60 min upstream",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
