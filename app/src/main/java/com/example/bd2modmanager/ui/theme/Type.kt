package com.example.bd2modmanager.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun systemText(size: Int, line: Int, tracking: Double, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = weight, fontSize = size.sp,
        lineHeight = line.sp, letterSpacing = tracking.sp)

val Typography = Typography(
    headlineLarge = systemText(34, 39, -1.0, FontWeight.Bold),
    headlineMedium = systemText(27, 33, -0.7, FontWeight.Bold),
    headlineSmall = systemText(21, 27, -0.4, FontWeight.SemiBold),
    titleLarge = systemText(22, 28, -0.5, FontWeight.Bold),
    titleMedium = systemText(17, 22, -0.25, FontWeight.SemiBold),
    titleSmall = systemText(15, 20, -0.15, FontWeight.SemiBold),
    bodyLarge = systemText(16, 22, -0.18),
    bodyMedium = systemText(15, 20, -0.12),
    bodySmall = systemText(13, 18, -0.05),
    labelLarge = systemText(15, 19, -0.18, FontWeight.SemiBold),
    labelMedium = systemText(13, 17, -0.1, FontWeight.Medium),
    labelSmall = systemText(11, 14, 0.0, FontWeight.Medium)
)
