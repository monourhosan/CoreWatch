package com.corewatch.companion.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Teal = Color(0xFF00A98E)
val HeartRed = Color(0xFFE2435A)
val StepGreen = Color(0xFF2BB673)
val OxygenBlue = Color(0xFF2A82E4)
val SleepPurple = Color(0xFF7A66E0)
val CalorieOrange = Color(0xFFF08A1E)

private val scheme = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    secondary = Color(0xFF4A7A8C),
    background = Color.White,
    surface = Color.White,
    surfaceVariant = Color(0xFFF1F3F5),
    surfaceContainer = Color(0xFFF7F8FA),
    surfaceContainerHigh = Color(0xFFF0F2F4),
    onSurface = Color(0xFF14181C),
    onSurfaceVariant = Color(0xFF5B6670),
    outline = Color(0xFFD8DEE4),
)

@Composable
fun CoreWatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
