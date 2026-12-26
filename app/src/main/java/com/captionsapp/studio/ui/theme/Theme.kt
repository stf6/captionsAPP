package com.captionsapp.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0F0F13)
val PanelDark = Color(0xFF17171E)
val PanelAlt = Color(0xFF1F1F29)
val BorderDark = Color(0xFF2C2C3A)
val TextPrimary = Color(0xFFF3F3F7)
val TextMuted = Color(0xFF9898AD)
val PurpleAccent = Color(0xFF9B6BFF)
val DangerRed = Color(0xFFFF5C77)

val APP_ACCENT_PRESETS: List<Pair<String, Int>> = listOf(
    "Pink" to 0xFFF47AD4.toInt(),
    "Cyan" to 0xFF47E8FF.toInt(),
    "Violet" to 0xFFA77BFF.toInt(),
    "Mint" to 0xFF5CE8B5.toInt(),
    "Gold" to 0xFFFFD166.toInt()
)

var AppAccentState by mutableStateOf(Color(0xFFF47AD4))

val PinkAccent: Color
    get() = AppAccentState

@Composable
fun CaptionsAppTheme(content: @Composable () -> Unit) {
    val accent = AppAccentState
    val colorScheme = darkColorScheme(
        primary = accent,
        onPrimary = Color(0xFF130B12),
        secondary = PurpleAccent,
        onSecondary = Color.White,
        background = BgDark,
        onBackground = TextPrimary,
        surface = PanelDark,
        onSurface = TextPrimary,
        surfaceVariant = PanelAlt,
        onSurfaceVariant = TextMuted,
        outline = BorderDark,
        error = DangerRed
    )
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
