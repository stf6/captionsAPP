package com.captionsapp.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0F0F13)
val PanelDark = Color(0xFF17171E)
val PanelAlt = Color(0xFF1F1F29)
val BorderDark = Color(0xFF2C2C3A)
val TextPrimary = Color(0xFFF3F3F7)
val TextMuted = Color(0xFF9898AD)
val PinkAccent = Color(0xFFF47AD4)
val PurpleAccent = Color(0xFF9B6BFF)
val DangerRed = Color(0xFFFF5C77)

private val CaptionsDarkColorScheme = darkColorScheme(
    primary = PinkAccent,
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

@Composable
fun CaptionsAppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CaptionsDarkColorScheme,
        content = content
    )
}
