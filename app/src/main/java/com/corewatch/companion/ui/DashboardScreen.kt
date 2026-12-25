package com.corewatch.companion.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 0 normally, jumps to 1 and decays back to 0 whenever [key] changes (not on first composition) — the "a fresh
 * reading just came in" pulse used across the dashboard to make new watch data feel live as it arrives.
 */
@Composable
internal fun rememberFlashFraction(key: Any?): Float {
    val flash = remember { Animatable(0f) }
    var first by remember { mutableStateOf(true) }
    var last by remember { mutableStateOf(key) }
    androidx.compose.runtime.LaunchedEffect(key) {
        if (first) {
            first = false; last = key
        } else if (key != last) {
            last = key
            flash.snapTo(1f)
            flash.animateTo(0f, tween(900))
        }
    }
    return flash.value
}

/** A small dot that marks "connected". It doesn't move: an endless animation redraws the whole screen 60 times a second. */
@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    Box(modifier.size(size).background(color, CircleShape))
}

@Composable
fun SectionCard(
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    /** When this changes, the card flashes briefly — a visual cue that new data just arrived from the watch. */
    flashKey: Any? = null,
    content: @Composable () -> Unit,
) {
    val f = rememberFlashFraction(flashKey)
    val bg = if (f <= 0f) container else lerp(container, LinkGreen.copy(alpha = 0.45f), f)
    Card(colors = CardDefaults.cardColors(containerColor = bg), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun MetricTile(icon: ImageVector, tint: Color, label: String, value: String?, modifier: Modifier, flashKey: Any? = null) {
    val f = rememberFlashFraction(flashKey)
    val bg = if (f <= 0f) MaterialTheme.colorScheme.surfaceContainerHigh else lerp(MaterialTheme.colorScheme.surfaceContainerHigh, tint.copy(alpha = 0.35f), f)
    Card(colors = CardDefaults.cardColors(containerColor = bg), modifier = modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
            Text(value ?: "--", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun LineChart(points: List<Pair<Long, Double>>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val minT = points.first().first.toFloat()
        val maxT = points.last().first.toFloat().coerceAtLeast(minT + 1)
        val minV = points.minOf { it.second }.toFloat() - 5
        val maxV = points.maxOf { it.second }.toFloat() + 5
        fun pt(p: Pair<Long, Double>) = Offset(
            (p.first - minT) / (maxT - minT) * size.width,
            size.height - (p.second.toFloat() - minV) / (maxV - minV) * size.height,
        )
        val path = Path()
        points.forEachIndexed { i, p -> val o = pt(p); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
        drawPath(path, color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}
