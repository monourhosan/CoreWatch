package com.corewatch.companion.island

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.corewatch.companion.ui.CoreWatchTheme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val Blue = Color(0xFF185FA5)
private val OnBlue = Color(0xFFE6F1FB)
private val Coral = Color(0xFFF09595)
private val Green = Color(0xFF7ED98F)
private val Yellow = Color(0xFFFAC775)

private fun look(kind: IslandKind): Pair<ImageVector, Color> = when (kind) {
    IslandKind.MOVE -> Icons.AutoMirrored.Outlined.DirectionsWalk to Green
    IslandKind.WATER -> Icons.Outlined.WaterDrop to Color(0xFF85B7EB)
    IslandKind.HEART -> Icons.Outlined.FavoriteBorder to Coral
    IslandKind.WORKOUT -> Icons.AutoMirrored.Outlined.DirectionsRun to Green
    IslandKind.WEEK -> Icons.Outlined.Assessment to Yellow
    IslandKind.GOAL -> Icons.Outlined.Flag to Green
    IslandKind.BADGE -> Icons.Outlined.EmojiEvents to Yellow
    IslandKind.MEDICINE -> Icons.Outlined.Medication to Color(0xFF5ED6C4)
    IslandKind.ALARM -> Icons.Outlined.Alarm to Yellow
    IslandKind.BATTERY -> Icons.Outlined.BatteryAlert to Coral
    IslandKind.SLEEP -> Icons.Outlined.WbSunny to Yellow
    IslandKind.BEDTIME -> Icons.Outlined.Bedtime to Color(0xFFAFA9EC)
    IslandKind.FACE -> Icons.Outlined.Watch to Color(0xFF85B7EB)
    IslandKind.WEIGHT -> Icons.Outlined.MonitorWeight to Color(0xFFD9A8F0)
    IslandKind.FAST -> Icons.Outlined.Timer to Yellow
}

/**
 * The island itself: one black shape that grows out of the camera at [spot] into the pill or on into the card, and back.
 * The number behind it all runs from 0 (closed, hidden by the camera) over 1 (pill) to 2 (card).
 */
@Composable
internal fun IslandShape(
    shown: Shown?, spot: Spot, screen: Int, onTap: () -> Unit, onAction: (() -> Unit) -> Unit, onUp: () -> Unit, onDown: () -> Unit, onClosed: () -> Unit,
) {
    val density = LocalDensity.current
    val pillW = with(density) { min(200.dp.toPx(), screen * 0.56f) }
    val pillH = with(density) { max(34.dp.toPx(), min(spot.size, 40.dp.toPx())) }
    val cardW = with(density) { min(screen * 0.8f, 340.dp.toPx()) }
    val top = (spot.cy - pillH / 2).coerceAtLeast(with(density) { 2.dp.toPx() })
    val edge = with(density) { 1.dp.toPx() }

    // What was last in each size stays there while that size fades away.
    var pill by remember { mutableStateOf<Shown?>(null) }
    var card by remember { mutableStateOf<Shown?>(null) }
    val goal = if (shown == null) 0f else if (shown.big) 2f else 1f
    val grown = remember { Animatable(0f) }
    LaunchedEffect(shown) { if (shown != null) { if (shown.big) card = shown else pill = shown } }
    LaunchedEffect(goal) {
        if (goal == 0f) {
            // From the card straight back into the camera, without the pill's text in between.
            if (grown.value > 1.2f) pill = null
            grown.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
            onClosed()
        } else grown.animateTo(goal, spring(dampingRatio = 0.82f, stiffness = 320f))
    }
    // The window is as large as the card only while there is one, so it doesn't catch touches meant for others.
    val roomy = goal == 2f || grown.value > 1.001f

    var pulled by remember { mutableFloatStateOf(0f) }
    var done by remember { mutableStateOf(false) }
    val far = with(density) { 14.dp.toPx() }
    val drag = rememberDraggableState {
        pulled += it
        if (!done && pulled < -far) { done = true; onUp() }
        if (!done && pulled > far && !roomy) { done = true; onDown() }
    }
    CoreWatchTheme(dark = true) {
        Layout(
            content = {
                Box(Modifier.graphicsLayer { alpha = (if (grown.value <= 1f) (grown.value - 0.6f) / 0.4f else 1 - (grown.value - 1) * 3).coerceIn(0f, 1f) }) { pill?.let { Pill(it) } }
                Box(Modifier.graphicsLayer { alpha = ((grown.value - 1.4f) / 0.6f).coerceIn(0f, 1f) }) { if (roomy) (if (shown?.big == true) shown else card)?.let { Card(it, with(density) { pillH.toDp() }, onAction) } }
            },
            modifier = Modifier
                .draggable(drag, Orientation.Vertical, onDragStarted = { pulled = 0f; done = false })
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = if (roomy) "Open Core Health" else "Show more", onClick = onTap)
                .drawWithContent {
                    val g = grown.value.coerceIn(0f, 2f)
                    val dot = spot.size * 0.6f
                    val fullH = size.height - top - edge
                    val w = if (g < 1) lerp(dot, pillW, g) else lerp(pillW, cardW, g - 1)
                    val h = if (g < 1) lerp(dot, pillH, g) else lerp(pillH, max(pillH, fullH), g - 1)
                    val y = if (g < 1) lerp(spot.cy - dot / 2, top, g) else top
                    val r = if (g < 1) h / 2 else min(h / 2, lerp(pillH / 2, 30.dp.toPx(), g - 1))
                    val x = (size.width - w) / 2
                    // A hair of dark grey around it, so it can still be seen on a black screen.
                    if (g > 0.3f) drawRoundRect(Color(0xFF2C2C2E), Offset(x - edge / 2, y - edge / 2), Size(w + edge, h + edge), CornerRadius(r + edge / 2))
                    drawRoundRect(Color.Black, Offset(x, y), Size(w, h), CornerRadius(r))
                    clipPath(Path().apply { addRoundRect(RoundRect(Rect(Offset(x, y), Size(w, h)), CornerRadius(r))) }) { this@drawWithContent.drawContent() }
                },
        ) { items, _ ->
            val cards = if (roomy) items[1].measure(Constraints(minWidth = cardW.roundToInt(), maxWidth = cardW.roundToInt())) else null
            val pills = items[0].measure(Constraints.fixed(pillW.roundToInt(), pillH.roundToInt()))
            val width = ((if (cards != null) cardW else pillW) + 2 * edge).roundToInt()
            layout(width, (top + (cards?.height ?: pills.height) + edge).roundToInt()) {
                pills.place((width - pills.width) / 2, top.roundToInt())
                cards?.place((width - cards.width) / 2, top.roundToInt())
            }
        }
    }
}

/** The small island: an icon left of the camera, a word or number right of it. */
@Composable
private fun Pill(s: Shown) {
    val (icon, color) = look(s.m.kind)
    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Icon(icon, s.m.title, Modifier.size(19.dp), tint = color)
        Text(s.m.short, color = Color.White, fontSize = 15.sp, maxLines = 1)
    }
}

/** The big island. [camera] is the height of the strip that has to stay empty for the camera. */
@Composable
private fun Card(s: Shown, camera: androidx.compose.ui.unit.Dp, onAction: (() -> Unit) -> Unit) {
    val (icon, color) = look(s.m.kind)
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = camera + 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon, null, Modifier.size(30.dp), tint = color)
            Column(Modifier.weight(1f)) {
                Text(if (s.locked) s.m.lockedTitle else s.m.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (s.m.text.isNotEmpty()) Text(s.m.text, color = Color(0xFFD1D1D1), fontSize = 15.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        if (s.m.actions.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            s.m.actions.forEachIndexed { i, (label, act) ->
                Surface(onClick = { onAction(act) }, shape = CircleShape, color = if (i == 0) Blue else Color(0xFF2C2C2E), contentColor = if (i == 0) OnBlue else Color.White) {
                    Box(Modifier.heightIn(min = 38.dp).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) { Text(label, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}
