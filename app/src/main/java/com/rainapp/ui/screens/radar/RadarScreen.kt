package com.rainapp.ui.screens.radar

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.rainapp.domain.model.RadarRange
import com.rainapp.ui.components.IntensityScaleLegend
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadarScreen(
    onNavigateBack: () -> Unit,
    viewModel: RadarViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Radar Map") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                uiState.error != null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(uiState.error!!)
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { viewModel.refresh() }) {
                                Text("Retry")
                            }
                        }
                    }
                }
                else -> {
                    RadarContent(
                        uiState = uiState,
                        onPlayPause = { viewModel.toggleAnimation() },
                        onRangeChange = { viewModel.setRange(it) },
                        onFrameChange = { viewModel.seekToFrame(it) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RadarContent(
    uiState: RadarUiState,
    onPlayPause: () -> Unit,
    onRangeChange: (RadarRange) -> Unit,
    onFrameChange: (Int) -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Radar info bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiState.stationName ?: "Unknown",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = uiState.currentTimestamp ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Range selector — full width row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RadarRange.entries.reversed().forEach { range ->
                        FilterChip(
                            selected = uiState.selectedRange == range,
                            onClick = { onRangeChange(range) },
                            label = { Text(range.description) }
                        )
                    }
                }
            }
        }

        // Radar image
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(0.5f, 4f)
                        offset = Offset(
                            x = offset.x + pan.x,
                            y = offset.y + pan.y
                        )
                    }
                }
        ) {
            val userOffset = uiState.userPixelPosition?.let { (x, y) ->
                Offset(x.toFloat() / 512f, y.toFloat() / 512f)
            }

            RadarImageCanvas(
                backgroundBitmap = uiState.backgroundImage,
                topographyBitmap = uiState.topographyOverlay,
                radarBitmap = uiState.currentFrame,
                locationsBitmap = uiState.locationsOverlay,
                userLocation = userOffset,
                rainDirectionDegrees = uiState.rainDirectionDegrees,
                scale = scale,
                offset = offset,
                modifier = Modifier.fillMaxSize()
            )

            // Sync indicator
            if (uiState.isSyncing) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Updating...",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            // User location indicator legend
            if (uiState.userPixelPosition != null) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(Color.Red, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Your location",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }

        // Playback controls
        Surface(
            modifier = Modifier.fillMaxWidth(),
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                // Frame slider
                if (uiState.totalFrames > 1) {
                    Slider(
                        value = uiState.currentFrameIndex.toFloat(),
                        onValueChange = { onFrameChange(it.toInt()) },
                        valueRange = 0f..(uiState.totalFrames - 1).toFloat(),
                        steps = uiState.totalFrames - 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Frame counter
                    Text(
                        text = "Frame ${uiState.currentFrameIndex + 1}/${uiState.totalFrames}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Play/Pause button
                    FilledIconButton(onClick = onPlayPause) {
                        Icon(
                            imageVector = if (uiState.isAnimating) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (uiState.isAnimating) "Pause" else "Play"
                        )
                    }

                    // Animation speed indicator
                    Text(
                        text = "${uiState.animationSpeedMs}ms",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Intensity legend
                IntensityScaleLegend(modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // Animation loop - track frame index locally to avoid stale closure capture
    LaunchedEffect(uiState.isAnimating, uiState.totalFrames, uiState.animationSpeedMs) {
        if (uiState.isAnimating && uiState.totalFrames > 1) {
            var frameIndex = uiState.currentFrameIndex
            while (true) {
                delay(uiState.animationSpeedMs.toLong())
                frameIndex = (frameIndex + 1) % uiState.totalFrames
                onFrameChange(frameIndex)
            }
        }
    }
}

@Composable
private fun RadarImageCanvas(
    backgroundBitmap: Bitmap?,
    topographyBitmap: Bitmap?,
    radarBitmap: Bitmap?,
    locationsBitmap: Bitmap?,
    userLocation: Offset?,
    rainDirectionDegrees: Double?,
    scale: Float,
    offset: Offset,
    modifier: Modifier = Modifier
) {
    val paint = remember { Paint() }

    Canvas(modifier = modifier) {
        val canvasWidth = size.width
        val canvasHeight = size.height
        val imageSize = minOf(canvasWidth, canvasHeight)

        val centerX = canvasWidth / 2 + offset.x
        val centerY = canvasHeight / 2 + offset.y
        val scaledSize = imageSize * scale

        val destOffset = IntOffset(
            (centerX - scaledSize / 2).toInt(),
            (centerY - scaledSize / 2).toInt()
        )
        val destSize = IntSize(scaledSize.toInt(), scaledSize.toInt())

        drawIntoCanvas { canvas ->
            // Draw background map
            backgroundBitmap?.let { bitmap ->
                canvas.drawImageRect(
                    image = bitmap.asImageBitmap(),
                    dstOffset = destOffset,
                    dstSize = destSize,
                    paint = paint
                )
            }

            // Draw topography layer
            topographyBitmap?.let { bitmap ->
                canvas.drawImageRect(
                    image = bitmap.asImageBitmap(),
                    dstOffset = destOffset,
                    dstSize = destSize,
                    paint = paint
                )
            }

            // Draw radar data
            radarBitmap?.let { bitmap ->
                canvas.drawImageRect(
                    image = bitmap.asImageBitmap(),
                    dstOffset = destOffset,
                    dstSize = destSize,
                    paint = paint
                )
            }

            // Draw locations overlay
            locationsBitmap?.let { bitmap ->
                canvas.drawImageRect(
                    image = bitmap.asImageBitmap(),
                    dstOffset = destOffset,
                    dstSize = destSize,
                    paint = paint
                )
            }
        }

        // Draw user location marker
        userLocation?.let { loc ->
            val markerX = destOffset.x + (loc.x * destSize.width)
            val markerY = destOffset.y + (loc.y * destSize.height)

            // Outer ring
            drawCircle(
                color = Color.Red,
                radius = 12.dp.toPx(),
                center = Offset(markerX, markerY),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx())
            )
            // Inner dot
            drawCircle(
                color = Color.Red,
                radius = 4.dp.toPx(),
                center = Offset(markerX, markerY)
            )
        }

        // Draw rain direction arrow pointing FROM the rain source toward center
        rainDirectionDegrees?.let { degrees ->
            userLocation?.let { loc ->
                val markerX = destOffset.x + (loc.x * destSize.width)
                val markerY = destOffset.y + (loc.y * destSize.height)
                val arrowLength = 60.dp.toPx() * scale
                val headLength = 14.dp.toPx() * scale

                // Direction rain is coming FROM — arrow starts at edge, points to center
                val rad = Math.toRadians(degrees).toFloat()
                val startX = markerX + kotlin.math.sin(rad) * arrowLength
                val startY = markerY - kotlin.math.cos(rad) * arrowLength
                val endX = markerX + kotlin.math.sin(rad) * 20.dp.toPx()
                val endY = markerY - kotlin.math.cos(rad) * 20.dp.toPx()

                val arrowColor = Color(0xFF2196F3)

                // Arrow shaft
                drawLine(
                    color = arrowColor,
                    start = Offset(startX, startY),
                    end = Offset(endX, endY),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Arrowhead
                val headAngle = 0.45f  // ~25 degrees
                val dx = endX - startX
                val dy = endY - startY
                val len = kotlin.math.sqrt(dx * dx + dy * dy)
                val ux = dx / len
                val uy = dy / len

                val leftX = endX - headLength * (ux * kotlin.math.cos(headAngle) - uy * kotlin.math.sin(headAngle))
                val leftY = endY - headLength * (uy * kotlin.math.cos(headAngle) + ux * kotlin.math.sin(headAngle))
                val rightX = endX - headLength * (ux * kotlin.math.cos(headAngle) + uy * kotlin.math.sin(headAngle))
                val rightY = endY - headLength * (uy * kotlin.math.cos(headAngle) - ux * kotlin.math.sin(headAngle))

                val headPath = Path().apply {
                    moveTo(endX, endY)
                    lineTo(leftX, leftY)
                    moveTo(endX, endY)
                    lineTo(rightX, rightY)
                }
                drawPath(
                    path = headPath,
                    color = arrowColor,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                )
            }
        }
    }
}
