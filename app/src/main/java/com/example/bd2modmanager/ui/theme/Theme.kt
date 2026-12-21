package com.example.bd2modmanager.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val studio = darkColorScheme(
    background = Ink, onBackground = Paper, surface = Panel, onSurface = Paper,
    surfaceVariant = Tile, onSurfaceVariant = Ash, outline = Color(0xff868a82), outlineVariant = Edge,
    primary = Copper, onPrimary = Well, primaryContainer = Tint, onPrimaryContainer = Hot,
    secondary = Hot, onSecondary = Ink, secondaryContainer = Tint, onSecondaryContainer = Hot,
    tertiary = Moss, error = Rose, surfaceTint = Color.Transparent
)

@Composable
fun BD2ModManagerTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window
    if (!view.isInEditMode && window != null) SideEffect {
        window.statusBarColor = Ink.toArgb()
        window.navigationBarColor = Panel.toArgb()
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }
    MaterialTheme(colorScheme = studio, typography = Typography) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Paper) {
            content()
        }
    }
}
