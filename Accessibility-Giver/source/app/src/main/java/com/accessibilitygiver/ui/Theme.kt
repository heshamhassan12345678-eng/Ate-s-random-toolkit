package com.accessibilitygiver.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Colors taken from the sketch: near-black screen, grey rounded cards. */
object GiverColors {
    val Background = Color(0xFF1F1F1F)
    val Card = Color(0xFF3A3A3A)
    val CardSelected = Color(0xFF2F4A3A)
    val TextPrimary = Color(0xFFF2F2F2)
    val TextSecondary = Color(0xFFB4B4B4)
    val Outline = Color(0xFF8A8A8A)
    val Accent = Color(0xFF5BE08A)
    val OnAccent = Color(0xFF0E2418)
    val Warning = Color(0xFFFFC857)
}

@Composable
fun GiverTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = GiverColors.Accent,
            onPrimary = GiverColors.OnAccent,
            background = GiverColors.Background,
            onBackground = GiverColors.TextPrimary,
            surface = GiverColors.Card,
            onSurface = GiverColors.TextPrimary,
        ),
        content = content,
    )
}
