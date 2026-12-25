package com.corewatch.companion.ui

import android.content.ContentValues
import android.provider.MediaStore
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.insights.Coach
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.Metric
import com.corewatch.companion.insights.Trend
import com.corewatch.companion.report.Report
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

// Looking back: trends, calendar, records, badges, challenges, the report, and the coach's answers.

@Composable
internal fun TrendsPage(vm: AppViewModel, x: Insights, start: String = "") {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val all = remember(x, logs) { Metric.entries.associateWith { it.series(x, logs) }.filterValues { it.isNotEmpty() } }
    var pick by rememberSaveable { mutableStateOf(Metric.entries.firstOrNull { it.name == start } ?: Metric.STEPS) }
    var length by rememberSaveable { mutableIntStateOf(30) }
    if (all.isEmpty()) { Text("Nothing to show yet. Trends start with the first full day."); return }
    val m = pick.takeIf { it in all } ?: all.keys.first()
    val t = remember(all, m, length) { Trend.of(all.getValue(m), x.date, length) }
    Choices(all.keys.toList(), m, { it.label }) { pick = it }
    Choices(listOf(7, 30, 90, 365), length, { when (it) { 7 -> "Week"; 30 -> "Month"; 90 -> "3 months"; else -> "Year" } }) { length = it }
    SectionCard {
        Text("${m.label}, average", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigValue(t.average?.let(m::format) ?: "--", if (m == Metric.SLEEP) "" else m.unit, MaterialTheme.colorScheme.onSurface)
        t.change?.let { c ->
            val same = abs(c) < 2
            val good = m.better != 0 && (c > 0) == (m.better > 0)
            Text(
                if (same) "About the same as the $length days before (${m.withUnit(t.before!!)})"
                else "%.0f%% %s than in the %d days before (%s)".format(abs(c), if (c > 0) "higher" else "lower", length, m.withUnit(t.before!!)) + if (m.better == 0) "" else if (good) ", an improvement" else "",
            )
        } ?: Dim("The period before has too few days to compare with.")
        if (t.points.size >= 2) {
            val zone = x.zone
            fun ms(d: LocalDate) = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            // A young history fills the chart instead of hiding in its right corner.
            val from = maxOf(x.date.minusDays(length - 1L), minOf(t.points.first().first, x.date.minusDays(6)))
            val points = remember(t) { t.points.map { ms(it.first) to it.second } }
            val span = x.date.toEpochDay() - from.toEpochDay()
            val marks = (0..3).map { from.plusDays(span * it / 3) }.distinct()
            TimeChart(
                points, m.tint(), ms(from), ms(x.date), "Touch the chart to read a day.", { p -> "${java.time.Instant.ofEpochMilli(p.first).atZone(zone).toLocalDate().format(shortDay)}: ${m.withUnit(p.second)}" },
                marks.map { ms(it) to "${it.dayOfMonth} ${it.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())}" },
                y = { v -> if (m == Metric.SLEEP) "%.0f h".format(v) else if (m == Metric.EFFORT || m == Metric.STRESS || m == Metric.DISTANCE || m == Metric.WATER) "%.1f".format(v) else "%,.0f".format(v) },
                gap = if (length > 90) 8 * 86_400_000L else 3 * 86_400_000L, dots = t.points.size <= 31, line = t.average, height = 200.dp,
            )
            Dim("The dashed line is the average.")
        }
        t.high?.let { SummaryRow("Highest", "${m.withUnit(it.second)}, ${it.first.format(shortDay)}") }
        t.low?.let { SummaryRow("Lowest", "${m.withUnit(it.second)}, ${it.first.format(shortDay)}") }
        SummaryRow("Days with data", "${t.points.size} of $length")
    }
}

private fun Metric.tint() = when (this) {
    Metric.STEPS, Metric.DISTANCE, Metric.ACTIVE, Metric.CALORIES, Metric.EFFORT, Metric.WALKING, Metric.BURN -> ActivityOrange
    Metric.WEIGHT, Metric.STRESS -> BodyPurple
    Metric.SLEEP, Metric.SLEEP_SCORE, Metric.REGULAR, Metric.MOOD -> SleepPurple
    Metric.HEART, Metric.RESTING, Metric.NIGHT, Metric.WALK_HR, Metric.PRESSURE -> HeartRed
    Metric.EATEN -> FoodGreen
    else -> OxygenBlue
}

// ---------------------------------------------------------------- calendar

@Composable
internal fun CalendarPage(x: Insights, open: (String) -> Unit) {
    var month by remember { mutableStateOf(YearMonth.from(x.date)) }
    val by = remember(x) { x.days.associateBy { it.date } }
    val track = MaterialTheme.colorScheme.surfaceVariant
    SectionCard {
        Month(month, { month = it }, x.date, { open("day:$it") }) { d ->
            val f = by[d]
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                if (d <= x.date) Canvas(Modifier.size(38.dp)) {
                    fun ring(inset: Float, share: Float, color: androidx.compose.ui.graphics.Color) {
                        val w = 3.dp.toPx()
                        val at = Offset(inset + w / 2, inset + w / 2)
                        val box = Size(size.width - 2 * inset - w, size.height - 2 * inset - w)
                        drawArc(track, 0f, 360f, false, at, box, style = Stroke(w))
                        if (share > 0) drawArc(color, -90f, 360f * share.coerceIn(0.03f, 1f), false, at, box, style = Stroke(w, cap = StrokeCap.Round))
                    }
                    ring(0f, (f?.steps ?: 0) / x.goals.steps.toFloat(), ActivityOrange)
                    ring(4.dp.toPx(), (f?.sleepMin ?: 0) / x.goals.sleepMin.toFloat(), SleepPurple)
                }
                Text("${d.dayOfMonth}", fontSize = 11.sp, fontWeight = if (d == x.date) FontWeight.Bold else null, color = if (d > x.date) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Legend(ActivityOrange, "Steps, outer ring"); Legend(SleepPurple, "Sleep, inner ring") }
    }
    val m = x.days.filter { YearMonth.from(it.date) == month && it.hasData }
    if (m.isNotEmpty()) SectionCard {
        Title("This month")
        SummaryRow("Steps a day", "%,d".format(m.map { it.steps }.average().toInt()))
        SummaryRow("Step goal reached", "${m.count { it.steps >= x.goals.steps }} of ${m.size} days")
        m.mapNotNull { it.sleepMin }.takeIf { it.isNotEmpty() }?.let { SummaryRow("Sleep a night", com.corewatch.companion.insights.Scores.hm(it.average().toInt())) }
        SummaryRow("Workouts", "${m.sumOf { it.workouts }}")
    }
    Dim("Tap a day to see everything about it.")
}

@Composable
internal fun Legend(color: androidx.compose.ui.graphics.Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { StatusDot(color); Dim(text) }
}

// ---------------------------------------------------------------- records, badges, challenges

@Composable
internal fun BadgesPage(x: Insights) {
    val got = x.badges.filter { it.earned != null }.sortedByDescending { it.earned }
    SectionCard {
        Title("Streaks")
        x.streaks.forEach { s -> SummaryRow(s.name, "${s.now} ${if (s.now == 1) "day" else "days"}, best ${s.best}") }
    }
    SectionCard {
        Title("Your records")
        if (x.records.isEmpty()) Text("They start with the first full day.")
        x.records.forEach { r -> EntryRow(r.name, r.day.format(shortDay), r.value, null) }
    }
    SectionCard {
        Title("Badges, ${got.size} of ${x.badges.size}")
        got.forEach { b ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.EmojiEvents, null, tint = BadgeGold)
                Column(Modifier.weight(1f)) { Text(b.name, fontWeight = FontWeight.SemiBold); Dim("${b.text} · ${b.earned!!.format(shortDay)}") }
            }
        }
    }
    val next = x.badges.filter { it.earned == null }.sortedByDescending { it.progress }
    if (next.isNotEmpty()) SectionCard {
        Title("Still to earn")
        next.forEach { b -> BarRow(b.name, "${(b.progress * 100).toInt()}%", b.progress.toFloat(), BadgeGold, "${b.text} · ${b.state}") }
    }
}

@Composable
internal fun ChallengesPage(x: Insights) {
    if (x.restMode.on) SectionCard { Text("Rest mode is on, so nothing here is asked of you. Get well first.") }
    x.challenges.forEach { c ->
        SectionCard {
            Row {
                Text(c.name, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(if (c.done) "✓ Done" else if (x.restMode.on) "Paused" else c.left, color = if (c.done) ink(GoodGreen) else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BarRow("%,.0f of %,.0f %s".format(c.have, c.goal, c.unit), "${(c.progress * 100).toInt()}%", c.progress.toFloat(), if (c.done) GoodGreen else BadgeGold, c.text)
        }
    }
    Dim("These are challenges against yourself. Competing with friends needs an account and a server that all their data goes to, and this app has neither.")
}

// ---------------------------------------------------------------- report

@Composable
internal fun ReportPage(vm: AppViewModel, x: Insights) {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    var length by rememberSaveable { mutableIntStateOf(7) }
    val r = remember(x, logs, length) { Report.of(x, logs, length) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Choices(listOf(7, 30), length, { if (it == 7) "Week" else "Month" }) { length = it }
    SectionCard {
        Title(r.title)
        r.notes.forEach { (a, b) -> SummaryRow(a, b) }
    }
    if (r.lines.isNotEmpty()) SectionCard {
        Title("Averages")
        r.lines.forEachIndexed { i, l ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            EntryRow(l.metric.label, l.before?.let { "Before: $it" + (l.change?.let { c -> " (%+d%%)".format(c) } ?: "") } ?: "", l.now, null)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            scope.launch {
                val file = withContext(Dispatchers.IO) { runCatching { r.writePdf(context) }.getOrNull() } ?: return@launch vm.hub.say("Couldn't make the PDF")
                runCatching { context.startActivity(r.shareIntent(context, file)) }.onFailure { vm.hub.say("No app can share a PDF") }
            }
        }) { Text("Share as PDF") }
        OutlinedButton(onClick = {
            scope.launch {
                val name = withContext(Dispatchers.IO) {
                    runCatching {
                        val file = r.writePdf(context)
                        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, file.name); put(MediaStore.Downloads.MIME_TYPE, "application/pdf") })!!
                        context.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                        file.name
                    }.getOrNull()
                }
                vm.hub.say(if (name != null) "Saved to Downloads/$name" else "Couldn't save the PDF")
            }
        }) { Text("Save") }
    }
    Dim("The report only goes where you share it.")
}

// ---------------------------------------------------------------- coach

@Composable
internal fun CoachPage(x: Insights) {
    var open by rememberSaveable { mutableIntStateOf(Coach.ORDER.first()) }
    Coach.ORDER.forEach { i ->
        val q = Coach.QUESTIONS[i]
        SectionCard {
            Column(Modifier.fillMaxWidth().clickable { open = if (open == i) -1 else i }.padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(q, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (open == i) Text(Coach.answer(i, x))
            }
        }
    }
    Dim("The answers come from fixed rules on your phone and your own numbers. It isn't an AI, sends nothing out, and doesn't replace a doctor.")
}
