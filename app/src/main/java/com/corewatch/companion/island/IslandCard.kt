package com.corewatch.companion.island

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.corewatch.companion.ui.Accent
import com.corewatch.companion.ui.CoreWatchTheme
import kotlin.math.min

private fun look(kind: IslandKind): Pair<ImageVector, Color> = when (kind) {
    IslandKind.MOVE -> Icons.AutoMirrored.Filled.DirectionsWalk to Color(0xFF30D158)
    IslandKind.WATER -> Icons.Filled.WaterDrop to Color(0xFF64B5FF)
    IslandKind.HEART -> Icons.Filled.Favorite to Color(0xFFFF5C6E)
    IslandKind.WEEK -> Icons.Filled.Assessment to Accent
    IslandKind.GOAL -> Icons.Filled.Flag to Color(0xFF30D158)
    IslandKind.BADGE -> Icons.Filled.EmojiEvents to Color(0xFFFFD60A)
    IslandKind.MEDICINE -> Icons.Filled.Medication to Color(0xFF5ED6C4)
    IslandKind.ALARM -> Icons.Filled.Alarm to Accent
    IslandKind.BATTERY -> Icons.Filled.BatteryAlert to Color(0xFFFF5C6E)
    IslandKind.SLEEP -> Icons.Filled.WbSunny to Color(0xFFFFD60A)
    IslandKind.BEDTIME -> Icons.Filled.Bedtime to Color(0xFFB3A6FF)
}

/**
 * The open message. It starts as the small circle around the camera at [spot] (in this window's pixels), runs down a short
 * neck and spreads into a card below the status bar. [steps] is the ring's share, or null without a ring.
 */
@Composable
internal fun IslandCard(
    m: IslandMessage, spot: Spot, steps: Float?, closing: Boolean, onTap: () -> Unit, onAction: (() -> Unit) -> Unit, onSwipe: () -> Unit, onClosed: () -> Unit,
) {
    val grown = remember { Animatable(0f) }
    LaunchedEffect(closing) {
        if (closing) { grown.animateTo(0f, tween(260, easing = FastOutSlowInEasing)); onClosed() }
        else grown.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 300f))
    }
    val density = LocalDensity.current
    var pulled by remember { mutableFloatStateOf(0f) }
    val up = with(density) { -20.dp.toPx() }
    CoreWatchTheme(dark = true) {
        Box(
            Modifier
                .fillMaxWidth()
                .drawWithContent {
                    val card = island(grown.value, spot, steps)
                    if (grown.value > 0.4f) clipPath(card) { this@drawWithContent.drawContent() }
                }
                .padding(top = with(density) { spot.bar.toDp() })
                .draggable(rememberDraggableState { pulled += it; if (pulled < up) onSwipe() }, Orientation.Vertical, onDragStarted = { pulled = 0f })
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        ) {
            Column(
                Modifier.fillMaxWidth().graphicsLayer { alpha = ((grown.value - 0.5f) * 2).coerceIn(0f, 1f) }.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val (icon, color) = look(m.kind)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(42.dp).background(color.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), tint = color) }
                    Column(Modifier.weight(1f)) {
                        Text(m.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (m.text.isNotEmpty()) Text(m.text, color = Color(0xFFB8B8BE), fontSize = 14.sp, lineHeight = 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (m.actions.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    m.actions.forEachIndexed { i, (label, act) ->
                        val main = i == 0
                        Surface(onClick = { onAction(act) }, Modifier.weight(1f), shape = CircleShape, color = if (main) Accent else Color(0xFF2C2C2E), contentColor = if (main) Color.Black else Color.White) {
                            Box(Modifier.heightIn(min = 44.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }
        }
    }
}

/** Draws the island [t] of the way from the circle to the open card, and returns the outline of the card part. */
private fun DrawScope.island(t: Float, spot: Spot, steps: Float?): Path {
    val line = IslandRules.RING_DP.dp.toPx()
    val r = spot.size / 2 + line
    val edge = 1.dp.toPx()
    val full = size.height - spot.bar - edge
    val width = lerp(2 * r, size.width - 2 * edge, t).coerceIn(0f, size.width - 2 * edge)
    val height = (full * t).coerceIn(0f, full)
    val left = lerp(spot.cx, size.width / 2, t.coerceIn(0f, 1f)) - width / 2
    val card = RoundRect(Rect(Offset(left, spot.bar), Size(width, height)), CornerRadius(min(26.dp.toPx(), height / 2)))
    val curve = 14.dp.toPx() * t.coerceIn(0f, 1f)

    // Once a little larger in dark grey, then in black: on a black screen the edge still shows.
    listOf(EDGE to edge, Color.Black to 0f).forEach { (color, more) ->
        val bottom = lerp(spot.cy + r, spot.bar + min(20.dp.toPx(), height), (t * 4).coerceIn(0f, 1f))
        if (t > 0f || color == Color.Black) drawRoundRect(
            color, Offset(spot.cx - r - more, spot.cy - r - more), Size(2 * (r + more), bottom - (spot.cy - r) + 2 * more), CornerRadius(r + more),
        )
        if (height <= 0f) return@forEach
        drawRoundRect(color, Offset(card.left - more, card.top - more), Size(width + 2 * more, height + 2 * more), CornerRadius(card.topLeftCornerRadius.x + more))
        // The two hollow corners where the neck meets the card.
        listOf(-1f, 1f).forEach { side ->
            val x = spot.cx + side * (r + more)
            val y = spot.bar - more
            drawPath(
                Path().apply {
                    moveTo(x - side * 2, y - curve)
                    lineTo(x, y - curve)
                    quadraticTo(x, y, x + side * curve, y)
                    lineTo(x + side * curve, y + 2)
                    lineTo(x - side * 2, y + 2)
                    close()
                },
                color,
            )
        }
    }
    if (steps != null) {
        val at = Offset(spot.cx - r + line / 2, spot.cy - r + line / 2)
        val box = Size(2 * r - line, 2 * r - line)
        drawArc(Color(Island.RING_TRACK), 0f, 360f, false, at, box, style = Stroke(line))
        if (steps > 0f) drawArc(Color(if (steps >= 1f) Island.RING_DONE else Island.RING_STEPS), -90f, 360 * steps, false, at, box, style = Stroke(line, cap = StrokeCap.Round))
    }
    return Path().apply { addRoundRect(card) }
}

private val EDGE = Color(0xFF38383B)
