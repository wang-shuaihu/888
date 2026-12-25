package com.workbuddy.sectorradar

import androidx.compose.material.MaterialTheme
import androidx.compose.material.darkColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF0B1220)
val Panel = Color(0xFF121C2E)
val CardBg = Color(0xFF142036)
val Border = Color(0xFF263753)
val TextPrimary = Color(0xFFE8F0FF)
val TextMuted = Color(0xFF8DA2C4)
val Accent = Color(0xFF4D8DFF)
val UpRed = Color(0xFFFF5B5B)
val DownGreen = Color(0xFF24C17A)
val Gold = Color(0xFFF4C95D)

@Composable
fun RadarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colors = darkColors(
            primary = Accent,
            primaryVariant = Accent,
            secondary = Gold,
            background = Bg,
            surface = Panel,
            onPrimary = Color.White,
            onSecondary = Bg,
            onBackground = TextPrimary,
            onSurface = TextPrimary
        ),
        content = content
    )
}

fun scoreColor(score: Double): Color = when {
    score >= 78 -> UpRed
    score >= 65 -> Gold
    score >= 50 -> Accent
    else -> Color(0xFF647A9E)
}

fun pctColor(pct: Double): Color = when {
    pct > 0 -> UpRed
    pct < 0 -> DownGreen
    else -> TextMuted
}

fun tierColor(tier: String): Color = when (tier) {
    "strong" -> UpRed
    "watch" -> Gold
    "observe" -> Accent
    else -> TextMuted
}
