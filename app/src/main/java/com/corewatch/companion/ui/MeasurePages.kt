package com.corewatch.companion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.insights.Fasting
import com.corewatch.companion.insights.Sex
import com.corewatch.companion.scale.BodyReport
import com.corewatch.companion.scale.Bounds
import com.corewatch.companion.scale.Part
import com.corewatch.companion.sleep.SleepAnalysis
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

// Body measurements with a tape, and the clock for intermittent fasting.

// ---------------------------------------------------------------- tape measure

/** Waist divided by height: up to half is healthy (NICE, Ashwell 2012). */
private val WAIST_TO_HEIGHT = Bounds(0.40, 0.50, 0.60)

@Composable
internal fun MeasuresPage(vm: AppViewModel, open: (String) -> Unit) {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val g by vm.goals.collectAsStateWithLifecycle()
    val all = logs.of(LogKind.MEASURE)
    val byPart = remember(all) { all.groupBy { it.text } }
    val times = rememberTimes()
    var asking by remember { mutableStateOf<Part?>(null) }
    var picked by rememberSaveable { mutableStateOf(Part.WAIST) }
    fun last(p: Part) = byPart[p.key]?.lastOrNull()?.value
    val waist = last(Part.WAIST)
    val height = g.body.heightCm.toDouble()
    SectionCard {
        Title("Belly fat")
        if (waist != null && height > 0) {
            val r = waist / height
            val level = WAIST_TO_HEIGHT.level(r)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your waist is %.0f%% of your height".format(r * 100), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text(level.word, color = ink(level.tint()), fontWeight = FontWeight.SemiBold)
            }
            LevelBand(r, WAIST_TO_HEIGHT) { "%.0f cm".format(it * height) }
            last(Part.HIPS)?.let { SummaryRow("Waist divided by hips", "%.2f (healthy: up to %s)".format(waist / it, if (g.body.sex == Sex.MALE) "0.90" else "0.85")) }
        } else Text("Fat around the organs is the kind that harms the heart. A tape around your waist shows it better than any scale: it should be less than half your height" + if (height > 0) ", for you %.0f cm.".format(height / 2) else ".")
        Dim("This takes the place of the \"visceral fat\" level that scale apps show. No scale can measure that.")
        if (waist == null) Button(onClick = { asking = Part.WAIST }) { Text("Measure my waist") }
    }
    SectionCard {
        Title("Your body fat by tape")
        val man = g.body.sex == Sex.MALE
        val needed = if (man) listOf(Part.NECK, Part.BELLY) else listOf(Part.NECK, Part.WAIST, Part.HIPS)
        val fat = g.body.takeIf { it.age >= BodyReport.ADULT && it.sex != Sex.UNSET }?.let { BodyReport.tapeFat(Part.tape(all, System.currentTimeMillis()), it) }
        if (fat != null) {
            SummaryRow("Body fat", "about %.0f%%".format(fat.coerceAtLeast(3.0)))
            Dim("The method of the US Navy, give or take 4 points. The weight page uses it for two months after you measured.")
        } else if (g.body.age < BodyReport.ADULT || g.body.sex == Sex.UNSET || height <= 0) { Text("Needs your age, height and sex."); TextButton(onClick = { open("profile") }) { Text("Add my details") } }
        else Text("Measure ${needed.filter { last(it) == null }.ifEmpty { needed }.joinToString(" and ") { it.label.lowercase() }} to see it. More personal than what weight and height alone can say.")
    }
    SectionCard {
        Title("Measurements")
        Part.entries.forEachIndexed { i, p ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val l = byPart[p.key].orEmpty()
            Row(Modifier.fillMaxWidth().clickable { asking = p }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(p.label); l.lastOrNull()?.let { Dim(times.day(it.time)) } }
                Column(horizontalAlignment = Alignment.End) {
                    Text(l.lastOrNull()?.let { "%.1f cm".format(it.value) } ?: "Add", fontWeight = FontWeight.SemiBold, color = if (l.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    if (l.size > 1) { val d = l.last().value - l[l.size - 2].value; Dim(if (abs(d) < 0.05) "no change" else "%+.1f cm".format(d)) }
                }
            }
        }
    }
    val withLine = Part.entries.filter { (byPart[it.key]?.size ?: 0) >= 2 }
    if (withLine.isNotEmpty()) SectionCard {
        Title("Over time")
        val p = picked.takeIf { it in withLine } ?: withLine.first()
        Choices(withLine, p, { it.label }) { picked = it }
        val points = byPart[p.key]!!.map { it.time to it.value }
        TimeChart(points, BadgeGold, points.first().first, points.last().first, "Touch the chart to read a value.", { "${times.day(it.first)}: %.1f cm".format(it.second) }, listOf(points.first().first to times.day(points.first().first), points.last().first to times.day(points.last().first)), y = { "%.0f".format(it) }, gap = Long.MAX_VALUE, dots = points.size < 40)
    }
    if (all.isNotEmpty()) SectionCard {
        Title("Latest entries")
        all.asReversed().take(10).forEach { e -> EntryRow(Part.entries.firstOrNull { it.key == e.text }?.label ?: e.text, times.full(e.time), "%.1f cm".format(e.value)) { vm.logs.remove(e.id) } }
    }
    Dim("Measure in the morning, without pulling the tape tight. Every two to four weeks is enough: muscle and fat change slowly.")
    asking?.let { p ->
        var text by remember(p) { mutableStateOf("") }
        val v = text.number()?.takeIf { it in 10.0..250.0 }
        AlertDialog(
            onDismissRequest = { asking = null }, title = { Text(p.label) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(p.how); NumberField(text, { text = it }, last(p)?.let { "Centimetres, last time %.1f".format(it) } ?: "Centimetres") } },
            confirmButton = { TextButton(enabled = v != null, onClick = { vm.logs.add(LogEntry(LogKind.MEASURE, System.currentTimeMillis(), v!!, text = p.key)); asking = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("Cancel") } },
        )
    }
}

// ---------------------------------------------------------------- fasting

private fun hm(ms: Long): String { val m = (ms / 60_000).coerceAtLeast(0); return "%d:%02d".format(m / 60, m % 60) }

@Composable
internal fun FastingPage(vm: AppViewModel) {
    val fast by vm.hub.fast.collectAsStateWithLifecycle()
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val g by vm.goals.collectAsStateWithLifecycle()
    val n by vm.nudges.collectAsStateWithLifecycle()
    val times = rememberTimes()
    val now = rememberNow()
    var hours by rememberSaveable { mutableStateOf(vm.hub.prefs.fastHours) }
    var own by remember { mutableStateOf(false) }
    var began by remember { mutableStateOf(false) }
    var remind by remember { mutableStateOf(false) }
    val done = logs.of(LogKind.FAST)
    val f = fast
    SectionCard {
        if (f != null) {
            // The page's clock ticks once a minute, so just after the start it is still a little behind.
            val gone = (now - f.start).coerceAtLeast(0)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Dial(gone / (f.hours * 3_600_000f), BadgeGold, hm(gone), "of ${f.hours} hours", if (gone >= f.end - f.start) "Goal reached" else "${hm(f.end - f.start - gone)} to go", size = 170.dp)
            }
            SummaryRow("Started", times.at(f.start, now))
            SummaryRow("Goal reached at", times.at(f.end, now))
            val s = Fasting.stage(gone / 3_600_000.0)
            Text(s.title, fontWeight = FontWeight.SemiBold)
            Dim(s.text)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.hub.endFast() }) { Text("I'm eating now") }
                OutlinedButton(onClick = { began = true }) { Text("Change the start") }
            }
        } else {
            Title("How long without food?")
            val plan = Fasting.plans.firstOrNull { it.hours == hours }
            Choices(Fasting.plans.map { it.hours } + 0, if (plan == null) 0 else hours, { h -> if (h == 0) if (plan == null) "$hours h" else "Other" else Fasting.plans.first { it.hours == h }.label }) { if (it == 0) own = true else hours = it }
            Text(plan?.note ?: "$hours hours without food, ${24 - hours} hours to eat in.")
            Text("Start now and you reach it at ${times.at(now + hours * 3_600_000L, now)}.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Button(onClick = { vm.hub.startFast(hours) }) { Text("Start fasting") }
        }
    }
    g.body.bmi?.takeIf { it < 18.5 && g.body.age >= 18 }?.let { SectionCard { Text("You weigh little for your height. Fasting isn't a good idea now; please talk to a doctor first.", color = MaterialTheme.colorScheme.error) } }
    SectionCard {
        SwitchRow("Remind me to start", "Every day at ${SleepAnalysis.clockOfMinutes(n.fastMinute)}. When the goal is reached the app tells you too.", n.fast) { vm.setNudges(n.copy(fast = it)) }
        if (n.fast) TextButton(onClick = { remind = true }) { Text("Change the time") }
    }
    if (done.isNotEmpty()) SectionCard {
        Title("Your fasts")
        val last = done.takeLast(14)
        BarChart(last.map { it.value / 60 }, BadgeGold, "The last ${last.size}, in hours. Touch a bar to see it.", { "${times.day(last[it].time)}: ${hm((last[it].value * 60_000).toLong())} hours" }, { i -> if (last.size <= 7 || i % 3 == 0) times.day(last[i].time).split(' ').let { p -> p.getOrElse(1) { "" } } else null }, y = { "%.0f".format(it) }, goal = last.last().value2)
        SummaryRow("Average", "${hm((last.map { it.value }.average() * 60_000).toLong())} hours")
        SummaryRow("Goals reached in a row", "${Fasting.streak(done)}")
        done.asReversed().take(7).forEach { e -> EntryRow(times.full(e.time), if (Fasting.reached(e)) "Goal of %.0f hours reached".format(e.value2 ?: 0.0) else "Goal was %.0f hours".format(e.value2 ?: 0.0), hm((e.value * 60_000).toLong())) { vm.logs.remove(e.id) } }
    }
    SectionCard {
        Title("What happens meanwhile")
        Fasting.stages.forEach { s -> Text("From hour ${s.from}: ${s.title.replaceFirstChar(Char::lowercase)}"); Dim(s.text) }
        Dim("The hours differ from person to person. In a one-year study with 139 people, eating only from 8 to 16 o'clock while counting calories took off about as much weight as counting calories alone (Liu, 2022). Choose it if it makes eating less easier for you.")
    }
    Dim("Water, tea and coffee without sugar are fine. Don't fast if you are under 18, pregnant, breastfeeding, have had an eating disorder, or take medicine for diabetes, unless your doctor agrees. Stop when you feel dizzy or unwell.")
    if (own) NumberDialog("Hours without food", "${Fasting.MIN} to ${Fasting.MAX}", "$hours", Fasting.MIN.toDouble()..Fasting.MAX.toDouble(), whole = true, onDismiss = { own = false }) { hours = it.toInt(); own = false }
    if (began && f != null) TimeDialog("Last ate at", Instant.ofEpochMilli(f.start).atZone(ZoneId.systemDefault()).let { it.hour * 60 + it.minute }, { began = false }) { m ->
        // The last time the clock showed this.
        var t = java.time.LocalDate.now().atTime(m / 60, m % 60).atZone(ZoneId.systemDefault())
        if (t.toInstant().toEpochMilli() > System.currentTimeMillis()) t = t.minusDays(1)
        vm.hub.startFast(f.hours, t.toInstant().toEpochMilli()); began = false
    }
    if (remind) TimeDialog("Remind me at", n.fastMinute, { remind = false }) { vm.setNudges(n.copy(fastMinute = it)); remind = false }
}
