package com.viralintelligence.os.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Navy = Color(0xFF0A1128)
val PanelBg = Color(0xFF131B3A)
val Electric = Color(0xFF4D7CFF)
val Violet = Color(0xFF8B5CF6)
val Muted = Color(0xFF9AA4C7)
val Good = Color(0xFF3DDC97)
val Bad = Color(0xFFFF6B6B)
val TextMain = Color(0xFFE8ECFF)

private val Scheme = darkColorScheme(
    primary = Electric,
    onPrimary = Color.White,
    secondary = Violet,
    background = Navy,
    onBackground = TextMain,
    surface = PanelBg,
    onSurface = TextMain,
    surfaceVariant = PanelBg,
    onSurfaceVariant = Muted,
    error = Bad
)

@Composable
fun ViralTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
