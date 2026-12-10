package com.robotdil.fire.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object FireColors {
    val Violet = Color(0xFF9B4DFF)
    val VioletBright = Color(0xFFC08CFF)
    val VioletDeep = Color(0xFF4C1D95)
    val Black = Color(0xFF05020A)
    val Shell = Color(0xFF0E0818)
    val Panel = Color(0xFF150C24)
    val Lavender = Color(0xFFF1E6FF)
    val Muted = Color(0xFF9A8DB3)
}

@Composable
fun FireTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = FireColors.Violet,
            onPrimary = Color.White,
            secondary = FireColors.VioletBright,
            background = FireColors.Black,
            onBackground = FireColors.Lavender,
            surface = FireColors.Panel,
            onSurface = FireColors.Lavender,
            surfaceVariant = FireColors.Shell,
            onSurfaceVariant = FireColors.Muted
        ),
        content = content
    )
}
