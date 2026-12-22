package com.example.bd2modmanager.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val dark = darkColorScheme(
    background = Ink, onBackground = Paper, surface = Panel, onSurface = Paper,
    surfaceVariant = Tile, onSurfaceVariant = Ash, outline = Muted, outlineVariant = Edge,
    primary = Accent, onPrimary = Ink, primaryContainer = Tint, onPrimaryContainer = Hot,
    secondary = Gold, onSecondary = Ink, secondaryContainer = Tile, onSecondaryContainer = Paper,
    tertiary = Moss, error = Rose, surfaceTint = Color.Transparent,
    surfaceContainerLowest = Ink, surfaceContainerLow = Well, surfaceContainer = Panel,
    surfaceContainerHigh = Color(0xff25252b), surfaceContainerHighest = Color(0xff313137)
)

private val rounded = Shapes(
    extraSmall = RoundedCornerShape(9.dp), small = RoundedCornerShape(13.dp),
    medium = RoundedCornerShape(17.dp), large = RoundedCornerShape(23.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BD2ModManagerTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window
    if (!view.isInEditMode && window != null) SideEffect {
        window.statusBarColor = Ink.toArgb()
        window.navigationBarColor = Ink.toArgb()
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }
    MaterialTheme(colorScheme = dark, typography = Typography, shapes = rounded) {
        CompositionLocalProvider(LocalContentColor provides Paper) { content() }
    }
}
