package com.corewatch.companion.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Teal = Color(0xFF00A98E)
val HeartRed = Color(0xFFE2435A)
val StepGreen = Color(0xFF2BB673)
val OxygenBlue = Color(0xFF2A82E4)
val SleepPurple = Color(0xFF7A66E0)
val CalorieOrange = Color(0xFFF08A1E)

/** The accent used for tabs, buttons and links (the same orange the iPhone watch app uses). */
val Accent = Color(0xFFFF9F0A)

private val lightScheme = lightColorScheme(
    primary = Color(0xFFF08A00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE6C2),
    onPrimaryContainer = Color(0xFF3A2400),
    tertiaryContainer = Color(0xFFFFE6C2),
    onTertiaryContainer = Color(0xFF3A2400),
    secondary = Color(0xFF4A7A8C),
    secondaryContainer = Color(0xFFFFE6C2),
    onSecondaryContainer = Color(0xFF3A2400),
    background = Color(0xFFF2F2F7),
    surface = Color(0xFFF2F2F7),
    surfaceVariant = Color(0xFFE5E5EA),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE9E9EE),
    onSurface = Color(0xFF111114),
    onSurfaceVariant = Color(0xFF6C6C72),
    outline = Color(0xFFD1D1D6),
    outlineVariant = Color(0xFFE0E0E5),
)

private val darkScheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF4A3410),
    onPrimaryContainer = Color(0xFFFFE6C2),
    tertiaryContainer = Color(0xFF4A3410),
    onTertiaryContainer = Color(0xFFFFE6C2),
    secondary = Color(0xFF8FB5C4),
    secondaryContainer = Color(0xFF4A3410),
    onSecondaryContainer = Color(0xFFFFE6C2),
    background = Color.Black,
    surface = Color.Black,
    surfaceVariant = Color(0xFF2C2C2E),
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF2C2C2E),
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFF9A9AA0),
    outline = Color(0xFF3A3A3C),
    outlineVariant = Color(0xFF2C2C2E),
)

@Composable
fun CoreWatchTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) darkScheme else lightScheme, content = content)
}
