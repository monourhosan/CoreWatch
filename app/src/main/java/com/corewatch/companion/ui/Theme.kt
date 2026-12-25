package com.corewatch.companion.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

// One colour for each kind of data, on every page: in icons, rings and charts. For text in these colours use [ink].

/** The app's own colour, also of its icon: tabs, buttons and links. */
val Accent = Color(0xFFFF2D55)
val HeartRed = Color(0xFFFF2D55)

/** Everything about moving: steps, distance, calories, effort and workouts. */
val ActivityOrange = Color(0xFFFF5A1F)
val SleepPurple = Color(0xFF5E5CE6)
val OxygenBlue = Color(0xFF2AA5E0)
val FoodGreen = Color(0xFF34B44F)
val BodyPurple = Color(0xFFAF52DE)
val BadgeGold = Color(0xFFFF9500)

/** The watch is connected. */
val LinkGreen = Color(0xFF34C759)

/** Sleep stages. Checked to be told apart next to each other on white and on black, also by colour-blind people. */
val DeepSleep = Color(0xFF6257E8)
val LightSleep = Color(0xFF4A9CF5)
val RemSleep = Color(0xFF17A398)
val AwakeTime = Color(0xFFF0703F)

private val lightScheme = lightColorScheme(
    primary = Color(0xFFD70036),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE1E8),
    onPrimaryContainer = Color(0xFF7A0021),
    tertiaryContainer = Color(0xFFFFE1E8),
    onTertiaryContainer = Color(0xFF7A0021),
    secondary = Color(0xFF5B5B66),
    secondaryContainer = Color(0xFFFFE1E8),
    onSecondaryContainer = Color(0xFF7A0021),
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
    primary = Color(0xFFFF6482),
    onPrimary = Color(0xFF2B0009),
    primaryContainer = Color(0xFF4A1020),
    onPrimaryContainer = Color(0xFFFFD9E0),
    tertiaryContainer = Color(0xFF4A1020),
    onTertiaryContainer = Color(0xFFFFD9E0),
    secondary = Color(0xFFB9B9C2),
    secondaryContainer = Color(0xFF4A1020),
    onSecondaryContainer = Color(0xFFFFD9E0),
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

/** [tint] for text on a card or on the page: the same colour, only as much darker or lighter as reading needs. */
@Composable
internal fun ink(tint: Color): Color {
    val c = MaterialTheme.colorScheme
    // The harder one of page and card.
    return tint.readableOn(if (c.background.luminance() > 0.4f) c.background else c.surfaceContainerHigh)
}

internal fun contrast(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

/** The first step from this colour toward black (or white) that has a contrast of 4.5 on [back]. */
internal fun Color.readableOn(back: Color): Color {
    val end = if (back.luminance() > 0.4f) Color.Black else Color.White
    return (0..20).map { lerp(this, end, it / 20f) }.firstOrNull { contrast(it, back) >= 4.5f } ?: end
}
