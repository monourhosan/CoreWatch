package com.corewatch.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.SleepStage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DeepColor = Color(0xFF3F51B5)
private val LightColor = Color(0xFF7986CB)
private val RemColor = Color(0xFF26A69A)
private val AwakeColor = Color(0xFFFFB74D)
private val NapColor = Color(0xFFBA68C8)

private fun colorOf(s: SleepStage) = when (s) {
    SleepStage.DEEP -> DeepColor
    SleepStage.LIGHT -> LightColor
    SleepStage.REM -> RemColor
    SleepStage.AWAKE -> AwakeColor
    SleepStage.NAP -> NapColor
}

/** Row of a stage in the hypnogram: awake on top, deep at the bottom. */
private fun levelOf(s: SleepStage) = when (s) {
    SleepStage.AWAKE -> 0
    SleepStage.REM -> 1
    SleepStage.LIGHT, SleepStage.NAP -> 2
    SleepStage.DEEP -> 3
}

private val clock = DateTimeFormatter.ofPattern("HH:mm")
private val day = DateTimeFormatter.ofPattern("EEE d MMM")
private fun hm(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(clock)
private fun dayOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(day)
private fun short(min: Long) = if (min >= 60) "${min / 60}h%02d".format(min % 60) else "${min}m"
private fun dur(min: Long) = if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"

/** Last night's sleep with its stages, plus the earlier nights. [sessions] are SLEEP readings. */
@Composable
fun SleepCard(sessions: List<Reading>, restingHr: Reading?) {
    val nights = sessions.sortedByDescending { it.time }
    var selected by remember { mutableStateOf(0) }
    var showAll by remember { mutableStateOf(false) }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Bedtime, null, tint = SleepPurple)
            Spacer(Modifier.width(8.dp))
            Text("Sleep", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            restingHr?.let { Text("Resting HR ${it.value.toInt()} bpm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        val night = nights.getOrNull(selected.coerceAtMost(nights.lastIndex.coerceAtLeast(0)))
        if (night == null) {
            Text(
                "No sleep recorded yet. Wear the watch overnight; the night appears here after the next sync.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        val stages = night.stageMinutes()
        val asleep = (night.value * 60).toLong()
        Text(
            (if (night.isNap) "Nap · " else "") + dayOf(night.endTime ?: night.time) + " · " + hm(night.time) + " – " + hm(night.endTime ?: night.time),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${asleep / 60}", fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Text(" h ", modifier = Modifier.padding(bottom = 8.dp))
            Text("${asleep % 60}", fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Text(" min asleep", modifier = Modifier.padding(bottom = 8.dp))
        }
        val segs = night.segments.orEmpty()
        if (segs.isNotEmpty()) {
            Hypnogram(night, Modifier.fillMaxWidth().height(96.dp))
            Row {
                Text(hm(segs.first().start), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                Text(hm(segs.last().end), style = MaterialTheme.typography.labelSmall)
            }
            val order = listOf(SleepStage.DEEP, SleepStage.LIGHT, SleepStage.REM, SleepStage.AWAKE, SleepStage.NAP)
            val total = stages.values.sum().coerceAtLeast(1)
            order.filter { (stages[it] ?: 0) > 0 }.forEach { s ->
                val m = stages[s] ?: 0
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(colorOf(s), CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(s.label, Modifier.width(64.dp), style = MaterialTheme.typography.bodyMedium)
                    Box(Modifier.weight(1f).height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)) {
                        Box(Modifier.fillMaxWidth(m.toFloat() / total).height(8.dp).background(colorOf(s), CircleShape))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("${dur(m)} · ${m * 100 / total}%", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(112.dp))
                }
            }
        } else {
            Text("This night has no stage detail from the watch.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (nights.size > 1) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("Earlier", style = MaterialTheme.typography.titleSmall)
            val shown = if (showAll) nights else nights.take(7)
            shown.forEachIndexed { i, n ->
                val m = n.stageMinutes()
                Row(
                    Modifier.fillMaxWidth().clickable { selected = i }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        (if (n.isNap) "Nap " else "") + dayOf(n.endTime ?: n.time),
                        Modifier.width(110.dp),
                        fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(dur((n.value * 60).toLong()), Modifier.width(92.dp), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        listOfNotNull(
                            m[SleepStage.DEEP]?.let { "deep ${short(it)}" },
                            m[SleepStage.REM]?.let { "REM ${short(it)}" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (nights.size > 7) TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Show less" else "Show all ${nights.size}") }
        }
    }
}

@Composable
private fun Hypnogram(night: Reading, modifier: Modifier) {
    val segs = night.segments.orEmpty()
    Canvas(modifier) {
        val t0 = segs.first().start.toFloat()
        val t1 = segs.last().end.toFloat().coerceAtLeast(t0 + 1)
        val rowH = size.height / 4
        for (s in segs) {
            val x = (s.start - t0) / (t1 - t0) * size.width
            val w = ((s.end - s.start) / (t1 - t0) * size.width).coerceAtLeast(1.5f)
            val y = levelOf(s.stage) * rowH
            drawRoundRect(colorOf(s.stage), Offset(x, y + 2), Size(w, rowH - 4), CornerRadius(3f, 3f))
        }
    }
}
