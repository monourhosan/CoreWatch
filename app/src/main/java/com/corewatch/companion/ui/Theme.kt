package com.corewatch.companion.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Teal = Color(0xFF00C2A8)
val HeartRed = Color(0xFFFF5A6E)
val StepGreen = Color(0xFF3DDC97)
val OxygenBlue = Color(0xFF4FA8FF)
val SleepPurple = Color(0xFF9D8CFF)
val CalorieOrange = Color(0xFFFF9F43)

private val scheme = darkColorScheme(
    primary = Teal,
    onPrimary = Color(0xFF00201B),
    secondary = Color(0xFF8FB8C9),
    background = Color(0xFF101418),
    surface = Color(0xFF101418),
    surfaceVariant = Color(0xFF1C232A),
    surfaceContainer = Color(0xFF181E24),
    surfaceContainerHigh = Color(0xFF1E262E),
    onSurface = Color(0xFFE3E8ED),
    onSurfaceVariant = Color(0xFF9AA5B1),
    outline = Color(0xFF3A4652),
)

@Composable
fun CoreWatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
