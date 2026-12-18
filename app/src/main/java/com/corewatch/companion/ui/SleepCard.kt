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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bloodtype
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Thermostat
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
import com.corewatch.companion.data.ReadingType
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

/** A score this app works out from the stage minutes the watch recorded — not a number the watch itself reports. */
private enum class SleepQuality(val label: String, val color: Color) {
    GOOD("Good", StepGreen), FAIR("Fair", CalorieOrange), POOR("Needs attention", HeartRed), UNKNOWN("Not enough detail", Color.Gray)
}

/**
 * A transparent, locally-computed estimate: rewards total time asleep and a healthy deep+REM share,
 * penalises time spent awake. There is no proprietary "sleep score" on this watch — this is the app's
 * own simple formula over the stage minutes it already decoded.
 */
private fun qualityOf(night: Reading): SleepQuality {
    val stages = night.stageMinutes()
    val total = stages.values.sum()
    if (total <= 0) return SleepQuality.UNKNOWN
    val hours = total / 60.0
    val restorative = (stages[SleepStage.DEEP] ?: 0) + (stages[SleepStage.REM] ?: 0)
    val restorativeShare = restorative.toDouble() / total
    val awakeShare = (stages[SleepStage.AWAKE] ?: 0).toDouble() / total
    return when {
        hours >= 6.5 && restorativeShare >= 0.35 && awakeShare <= 0.08 -> SleepQuality.GOOD
        hours >= 5.0 && restorativeShare >= 0.22 && awakeShare <= 0.15 -> SleepQuality.FAIR
        else -> SleepQuality.POOR
    }
}

private const val BUCKET_MS = 10 * 60_000L
private fun bucketStart(t: Long) = (t / BUCKET_MS) * BUCKET_MS

/** Averages [readings] of the given value selector into 10-minute buckets inside [from, until]. */
private fun bucket10Min(readings: List<Reading>, from: Long, until: Long, value: (Reading) -> Double): List<Pair<Long, Double>> =
    readings.filter { it.time in from..until }
        .groupBy { bucketStart(it.time) }
        .toSortedMap()
        .map { (t, rs) -> t to rs.map(value).average() }

/** Last night's sleep with its stages, plus the earlier nights. [allReadings] is the full reading history. */
@Composable
fun SleepCard(allReadings: List<Reading>, restingHr: Reading?) {
    val nights = allReadings.filter { it.type == ReadingType.SLEEP }.sortedByDescending { it.time }
    var selected by remember { mutableStateOf(0) }
    var showAll by remember { mutableStateOf(false) }
    var showHrDetail by remember { mutableStateOf(false) }

    SectionCard(flashKey = nights.firstOrNull()?.id) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Bedtime, null, tint = SleepPurple, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Text("Sleep", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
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
        val from = night.time
        val until = night.endTime ?: night.time
        Text(
            (if (night.isNap) "Nap · " else "") + dayOf(until) + " · " + hm(from) + " – " + hm(until),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${asleep / 60}", fontSize = 48.sp, fontWeight = FontWeight.Bold)
            Text(" h ", modifier = Modifier.padding(bottom = 10.dp))
            Text("${asleep % 60}", fontSize = 48.sp, fontWeight = FontWeight.Bold)
            Text(" min asleep", modifier = Modifier.padding(bottom = 10.dp))
        }

        // ---- Sleep quality (an app-computed estimate, clearly labelled as such) ----
        val quality = qualityOf(night)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(quality.color, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text("Sleep quality: ${quality.label}", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            "Estimated by this app from the time asleep and the deep/REM share the watch recorded — not a score the watch itself reports.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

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

        HorizontalDivider(Modifier.padding(vertical = 4.dp))

        // ---- Heart rate overnight, bucketed every 10 minutes ----
        val hrNight = allReadings.filter { it.type == ReadingType.HEART_RATE }
        val hrBuckets = bucket10Min(hrNight, from, until) { it.value }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Favorite, null, tint = HeartRed, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Heart rate overnight", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        }
        if (hrBuckets.size >= 2) {
            val vals = hrBuckets.map { it.second }
            Text(
                "avg ${vals.average().toInt()} bpm · min ${vals.min().toInt()} · max ${vals.max().toInt()} · ${hrBuckets.size} ten-minute readings",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LineChart(hrBuckets, HeartRed, Modifier.fillMaxWidth().height(80.dp))
            TextButton(onClick = { showHrDetail = !showHrDetail }) { Text(if (showHrDetail) "Hide every reading" else "Show every 10-minute reading") }
            if (showHrDetail) {
                hrBuckets.forEach { (t, v) -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(hm(t), style = MaterialTheme.typography.bodySmall)
                    Text("${v.toInt()} bpm", style = MaterialTheme.typography.bodySmall)
                } }
            }
        } else {
            Text(
                "No heart-rate samples from the watch fall inside this sleep period yet.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---- Blood pressure during sleep ----
        val bpNight = allReadings.filter { it.type == ReadingType.BLOOD_PRESSURE && it.time in from..until }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Bloodtype, null, tint = OxygenBlue, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Blood pressure during sleep", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        }
        if (bpNight.isNotEmpty()) {
            val sys = bpNight.map { it.value }.average().toInt()
            val dia = bpNight.mapNotNull { it.value2 }.takeIf { it.isNotEmpty() }?.average()?.toInt()
            Text(
                "avg $sys${dia?.let { "/$it" } ?: ""} mmHg from ${bpNight.size} reading${if (bpNight.size == 1) "" else "s"} taken overnight",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            bpNight.sortedBy { it.time }.forEach { r ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(hm(r.time), style = MaterialTheme.typography.bodySmall)
                    Text("${r.value.toInt()}${r.value2?.let { "/${it.toInt()}" } ?: ""} mmHg", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            Text(
                "The watch didn't take a blood-pressure reading during this sleep period.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---- Body temperature: honest limitation, not fabricated ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Thermostat, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Body temperature", style = MaterialTheme.typography.titleSmall)
        }
        Text(
            "Not available — the XINJI-C1/CORE C1 has no body-temperature sensor, so CoreWatch can't show this (it would have to be made up).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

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
