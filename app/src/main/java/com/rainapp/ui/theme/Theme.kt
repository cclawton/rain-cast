package com.rainapp.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// Rain-themed colors
private val RainBlue = Color(0xFF2196F3)
private val RainBlueDark = Color(0xFF1976D2)
private val RainBlueLight = Color(0xFF64B5F6)
private val CloudGray = Color(0xFF78909C)
private val StormPurple = Color(0xFF7B1FA2)
private val SunYellow = Color(0xFFFFC107)

// Intensity colors for the rain scale
val IntensityColors = listOf(
    Color(0xFFE3F2FD),  // 0 - No rain
    Color(0xFFBBDEFB),  // 1
    Color(0xFF90CAF9),  // 2
    Color(0xFF64B5F6),  // 3
    Color(0xFF42A5F5),  // 4
    Color(0xFF4CAF50),  // 5 - Green
    Color(0xFF8BC34A),  // 6
    Color(0xFFCDDC39),  // 7
    Color(0xFFFFEB3B),  // 8 - Yellow
    Color(0xFFFFC107),  // 9
    Color(0xFFFF9800),  // 10 - Orange
    Color(0xFFFF5722),  // 11
    Color(0xFFF44336),  // 12 - Red
    Color(0xFFE91E63),  // 13
    Color(0xFF9C27B0),  // 14 - Purple
    Color(0xFF673AB7),  // 15 - Deep purple
)

private val LightColorScheme = lightColorScheme(
    primary = RainBlue,
    onPrimary = Color.White,
    primaryContainer = RainBlueLight,
    onPrimaryContainer = Color(0xFF001D35),
    secondary = CloudGray,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFD8DC),
    onSecondaryContainer = Color(0xFF263238),
    tertiary = StormPurple,
    onTertiary = Color.White,
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF1C1B1F),
    surface = Color.White,
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454F),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

private val DarkColorScheme = darkColorScheme(
    primary = RainBlueLight,
    onPrimary = Color(0xFF003258),
    primaryContainer = RainBlueDark,
    onPrimaryContainer = Color(0xFFD1E4FF),
    secondary = Color(0xFFB0BEC5),
    onSecondary = Color(0xFF263238),
    secondaryContainer = Color(0xFF455A64),
    onSecondaryContainer = Color(0xFFECEFF1),
    tertiary = Color(0xFFCE93D8),
    onTertiary = Color(0xFF4A0072),
    background = Color(0xFF1C1B1F),
    onBackground = Color(0xFFE6E1E5),
    surface = Color(0xFF1C1B1F),
    onSurface = Color(0xFFE6E1E5),
    surfaceVariant = Color(0xFF49454F),
    onSurfaceVariant = Color(0xFFCAC4D0),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
)

@Composable
fun RainAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.surface.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

@Composable
fun getIntensityColor(intensity: Int): Color {
    return IntensityColors.getOrElse(intensity.coerceIn(0, 15)) { IntensityColors[0] }
}
