package com.corewatch.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.sleep.Factor
import com.corewatch.companion.sleep.Profile
import com.corewatch.companion.sleep.SleepAnalysis
import com.corewatch.companion.sleep.SleepReport
import com.corewatch.companion.sleep.Verdict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Good = GoodGreen
private val Okay = FairAmber
private val Poor = PoorRed
private val DeepC = DeepSleep
private val LightC = LightSleep
private val RemC = RemSleep
private val AwakeC = AwakeTime

private fun verdictColor(v: Verdict) = when (v) { Verdict.GOOD -> Good; Verdict.OK -> Okay; Verdict.POOR -> Poor }
private fun scoreColor(s: Int) = if (s >= 70) Good else if (s >= 50) Okay else Poor

@Composable
private fun Box2(content: @Composable () -> Unit) = Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    shape = RoundedCornerShape(20.dp),
    modifier = Modifier.fillMaxWidth(),
) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } }

@Composable
private fun Heading(text: String) = Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Body(text: String, dim: Boolean = false) = Text(
    text, fontSize = 14.sp, lineHeight = 20.sp,
    color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
)

/** The report shown last: there at once when the page comes back, so it also keeps its scroll position. */
private var lastShown: SleepReport? = null

/** The full analysis of last night's sleep. Shown inside a [Page]. */
@Composable
fun SleepReportPage(readings: List<Reading>, profile: Profile, goalMin: Int, onProfile: (Profile) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    // Worked out in the background: it goes through all readings several times.
    var ready by remember { mutableStateOf(lastShown != null) }
    val report by produceState(lastShown, readings, profile, goalMin) {
        value = withContext(Dispatchers.Default) { SleepAnalysis.analyse(readings, profile, goalMin) }
        lastShown = value
        ready = true
    }

    val shown = report
    if (!ready) {
        Unit
    } else if (shown == null) {
        Box2 {
            Heading("No night to analyse yet")
            Body("Wear the watch to bed, then open the Health tab and tap Refresh in the morning. The report appears as soon as a night of sleep has been synced from the watch.")
        }
        ProfileCard(profile) { editing = true }
    } else {
        ReportBody(shown, profile, goalMin) { editing = true }
    }
    if (editing) ProfileDialog(profile, { editing = false }, { onProfile(it); editing = false })
}

@Composable
private fun ReportBody(r: SleepReport, profile: Profile, goalMin: Int, onEdit: () -> Unit) {
    val day = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())
    val date = Instant.ofEpochMilli(r.end).atZone(ZoneId.systemDefault()).format(day)

    // 1. Title, score and summary.
    Box2 {
        Text("Night ending $date", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp)
                Spacer(Modifier.height(4.dp))
                Text("Sleep score ${r.headline}", color = ink(scoreColor(r.score)), fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(12.dp))
            ScoreRing(r.score)
        }
        Body(r.summary)
    }

    // 1b. The last week, and what repeats in it.
    if (r.history.size >= 2) {
        Box2 {
            Heading("Your last ${r.history.size} nights")
            TrendChart(r, goalMin)
            Body(
                "Bar height is time asleep, the number above is the sleep score, and the time below is when the sleep began. The line marks your ${SleepAnalysis.hm(goalMin)} goal.",
                dim = true,
            )
        }
    }
    if (r.patterns.isNotEmpty()) {
        Box2 {
            Heading("Patterns in your sleep")
            r.patterns.forEach { Bullet(it, SleepPurple) }
        }
    }

    // 2. Key numbers.
    Box2 {
        Heading("The night in numbers")
        StatRow("Sleep period" to SleepAnalysis.hm(r.inBedMin), "Asleep" to SleepAnalysis.hm(r.asleepMin))
        StatRow("Awake in between" to SleepAnalysis.hm(r.awakeMin), "Efficiency" to "${r.efficiency}%")
        if (r.hasStages) {
            StatRow("Sleep began" to SleepAnalysis.clock(r.start), "Night wakings" to "${r.awakenings ?: 0}")
        }
        if (r.nightHrAvg != null) StatRow("Night heart rate" to "${r.nightHrAvg} bpm", "Lowest" to "${r.nightHrMin} bpm")
        if (r.spo2Min != null) StatRow("Oxygen average" to "${r.spo2Avg}%", "Oxygen low" to "${r.spo2Min}%")
    }

    // 2b. The heart through the night.
    if (r.nightPulse.size >= 6) {
        val times = rememberTimes()
        val mid = (r.start + r.end) / 2
        Box2 {
            Heading("Your heart through the night")
            TimeChart(
                r.nightPulse, HeartRed, r.start, r.end, "Touch the chart to read a value.", { "${times.clock(it.first)}: ${it.second.toInt()} bpm" },
                listOf(r.start to times.clock(r.start), mid to times.clock(mid), r.end to times.clock(r.end)), height = 150.dp,
            )
            r.shape?.let { s ->
                StatRow("First 3 hours" to "%.0f bpm".format(s.first), "Rest of the night" to "%.0f bpm".format(s.later))
                Body("${s.lowWord} it was lowest. ${r.shapeText.orEmpty()}")
                Body("The watch measures every 10 minutes, so the lowest point is only known to about half an hour.", dim = true)
            }
        }
    }

    // 3. Stages.
    if (r.hasStages) {
        Box2 {
            Heading("Sleep stages")
            Hypnogram(r)
            val total = r.asleepMin.coerceAtLeast(1)
            StageBar("Deep", r.deepMin, total, DeepC)
            StageBar("REM", r.remMin, total, RemC)
            StageBar("Light", r.lightMin, total, LightC)
            Body("Healthy adults cycle through light, deep and REM sleep about every 90 minutes, four to six times a night. Deep sleep dominates the first half and REM the second half.", dim = true)
        }
    } else {
        Box2 {
            Heading("Sleep stages")
            Body("The watch gave no stage breakdown for this night, so the score uses duration and efficiency only.", dim = true)
        }
    }

    // 4. Score breakdown.
    Box2 {
        Heading("How the score was worked out")
        Body("Each part is compared with the ranges sleep experts use (American Academy of Sleep Medicine and Sleep Foundation guidance).", dim = true)
    }
    r.factors.forEach { FactorCard(it) }

    // 5. Going well / to improve.
    if (r.wentWell.isNotEmpty()) {
        Box2 {
            Heading("What went well")
            r.wentWell.forEach { Bullet(it, Good) }
        }
    }
    Box2 {
        Heading("How to improve tonight")
        r.improve.forEach { Bullet(it, Okay) }
    }

    // 6. Compared with recent nights.
    Box2 {
        Heading("Compared with your recent nights")
        val avg = r.recentAvgAsleepMin
        if (avg == null) {
            Body("No earlier nights yet. Once the watch has recorded more nights this compares them.", dim = true)
        } else {
            val diff = r.asleepMin - avg
            Body("Over the previous ${r.recentNights} night${if (r.recentNights == 1) "" else "s"} you slept ${SleepAnalysis.hm(avg)} on average. Last night was ${SleepAnalysis.hm(kotlin.math.abs(diff))} ${if (diff >= 0) "longer" else "shorter"}.")
        }
        r.bedtimeShiftMin?.let {
            Body(if (kotlin.math.abs(it) < 30) "Your bedtime was very regular (within 30 minutes of your usual)." else "You went to bed ${kotlin.math.abs(it)} minutes ${if (it > 0) "later" else "earlier"} than usual.")
        }
        if (r.debtMin > 30) Body("Sleep debt against your ${SleepAnalysis.hm(goalMin)} goal: ${SleepAnalysis.hm(r.debtMin)}. Pay it back with an earlier night rather than a long lie-in.")
    }

    // 7. About you.
    ProfileCard(profile, r.yourNotes, onEdit)

    // 8. General habits.
    Box2 {
        Heading("Habits that improve sleep")
        listOf(
            "Keep the same sleep and wake time every day, including weekends.",
            "Get outside in daylight within an hour of waking. It sets your body clock.",
            "Stop caffeine 8 hours before bed and avoid alcohol close to bedtime. It fragments the second half of the night.",
            "Keep the bedroom dark, quiet and cool (about 16–19 °C).",
            "Dim lights and put screens away 30–60 minutes before bed.",
            "Exercise regularly, but keep the last 3 hours before bed calm.",
            "Finish big meals 2–3 hours before bed.",
            "Limit naps to 20–30 minutes before mid-afternoon.",
        ).forEach { Bullet(it, DeepC) }
    }

    Box2 {
        Body(
            "This report is a wellness estimate from a wrist watch. Sleep stages and oxygen from a wrist sensor are less accurate than a sleep lab. " +
                "It is not a medical diagnosis. If you often feel exhausted despite enough sleep, snore loudly, or stop breathing at night, see a doctor.",
            dim = true,
        )
    }
}

@Composable
private fun TrendChart(r: SleepReport, goalMin: Int) {
    val maxMin = maxOf(600, r.history.maxOf { it.asleepMin }).toFloat()
    val chartH = 120.dp
    val labelH = 24.dp
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    val day = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            r.history.forEach { n ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(labelH), contentAlignment = Alignment.Center) {
                        Text("${n.score}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ink(scoreColor(n.score)))
                    }
                    Box(Modifier.height(chartH).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier.fillMaxWidth(0.7f).height(chartH * (n.asleepMin / maxMin))
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(if (n.current) SleepPurple else SleepPurple.copy(alpha = 0.45f)),
                        )
                    }
                    Text(Instant.ofEpochMilli(n.end).atZone(ZoneId.systemDefault()).format(day), fontSize = 11.sp, fontWeight = if (n.current) FontWeight.Bold else FontWeight.Normal)
                    Text(SleepAnalysis.clockOfMinutes(n.bedMin + 18 * 60).replace(" AM", "a").replace(" PM", "p"), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        // Goal line, drawn over the bars (offset past the score label above each bar).
        Canvas(Modifier.fillMaxWidth().height(chartH + labelH)) {
            val y = labelH.toPx() + chartH.toPx() * (1f - (goalMin / maxMin).coerceAtMost(1f))
            drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        }
    }
}

@Composable
private fun ScoreRing(score: Int) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val c = scoreColor(score)
    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(84.dp)) {
            val w = 9.dp.toPx()
            val s = Size(size.width - w, size.height - w)
            drawArc(track, -90f, 360f, false, Offset(w / 2, w / 2), s, style = Stroke(w))
            drawArc(c, -90f, 360f * score / 100f, false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round))
        }
        Text("$score", fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatRow(a: Pair<String, String>, b: Pair<String, String>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(a, b).forEach { (label, value) ->
            Column(Modifier.weight(1f)) {
                Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Hypnogram(r: SleepReport) {
    val order = listOf(SleepStage.AWAKE, SleepStage.REM, SleepStage.LIGHT, SleepStage.DEEP)
    val fmt = DateTimeFormatter.ofPattern("h:mm a")
    val zone = ZoneId.systemDefault()
    Row {
        Column(Modifier.height(110.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            order.forEach { Text(it.label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Spacer(Modifier.width(8.dp))
        Canvas(Modifier.weight(1f).height(110.dp)) {
            val span = (r.end - r.start).coerceAtLeast(1).toFloat()
            val rowH = size.height / order.size
            r.segments.forEach { s ->
                val row = order.indexOf(s.stage)
                if (row >= 0) {
                    val x = (s.start - r.start) / span * size.width
                    val w = ((s.end - s.start) / span * size.width).coerceAtLeast(1.5f)
                    val col = when (s.stage) { SleepStage.DEEP -> DeepC; SleepStage.LIGHT -> LightC; SleepStage.REM -> RemC; else -> AwakeC }
                    drawRoundRect(col, Offset(x, row * rowH + rowH * 0.15f), Size(w, rowH * 0.7f), androidx.compose.ui.geometry.CornerRadius(3f, 3f))
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(Instant.ofEpochMilli(r.start).atZone(zone).format(fmt), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Instant.ofEpochMilli(r.end).atZone(zone).format(fmt), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StageBar(label: String, min: Int, total: Int, color: Color) {
    val pct = min * 100f / total
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, Modifier.width(56.dp).padding(start = 8.dp), fontSize = 13.sp)
        LinearProgressIndicator(
            progress = { (pct / 100f).coerceIn(0f, 1f) }, color = color, trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)),
        )
        Text("%d%% · %s".format(pct.toInt(), SleepAnalysis.hm(min)), Modifier.width(110.dp).padding(start = 8.dp), fontSize = 12.sp)
    }
}

@Composable
private fun FactorCard(f: Factor) {
    val c = verdictColor(f.verdict)
    Box2 {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(f.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                when (f.verdict) { Verdict.GOOD -> "Good"; Verdict.OK -> "Fair"; Verdict.POOR -> "Needs work" },
                color = ink(c), fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
            )
        }
        LinearProgressIndicator(
            progress = { (f.points / f.max).toFloat().coerceIn(0f, 1f) }, color = c, trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(f.value, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("Good: ${f.target}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Body(f.explain, dim = true)
    }
}

@Composable
private fun Bullet(text: String, color: Color) {
    Row {
        Box(Modifier.padding(top = 7.dp).size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(10.dp))
        Body(text)
    }
}

@Composable
private fun ProfileCard(p: Profile, notes: List<String> = emptyList(), onEdit: () -> Unit) {
    Box2 {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading("About you")
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onEdit) { Text(if (p.isSet) "Edit" else "Add details") }
        }
        if (p.isSet) {
            StatRow(
                "Age" to (if (p.age > 0) "${p.age}" else "--"),
                "BMI" to (p.bmi?.let { "%.1f".format(it) } ?: "--"),
            )
            StatRow(
                "Height" to (if (p.heightCm > 0) "%.0f cm".format(p.heightCm) else "--"),
                "Weight" to (if (p.weightKg > 0) "%.1f kg".format(p.weightKg) else "--"),
            )
        } else {
            Body("Your age sets your recommended sleep time. Height and weight give your BMI, which matters for snoring and breathing at night. Stored only on this phone.", dim = true)
        }
        notes.forEach { Bullet(it, OxygenBlue) }
    }
}

@Composable
private fun ProfileDialog(p: Profile, onDismiss: () -> Unit, onSave: (Profile) -> Unit) {
    var age by remember { mutableStateOf(if (p.age > 0) "${p.age}" else "") }
    var height by remember { mutableStateOf(if (p.heightCm > 0) "%.0f".format(p.heightCm) else "") }
    var weight by remember { mutableStateOf(if (p.weightKg > 0) "%.1f".format(p.weightKg) else "") }
    val kb = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("About you") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(age, { age = it.filter(Char::isDigit).take(3) }, label = { Text("Age (years)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(height, { height = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("Height (cm)") }, singleLine = true, keyboardOptions = kb)
                OutlinedTextField(weight, { weight = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("Weight (kg)") }, singleLine = true, keyboardOptions = kb)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    Profile(
                        age.toIntOrNull()?.coerceIn(0, 120) ?: 0,
                        (height.toFloatOrNull() ?: 0f).coerceIn(0f, 250f),
                        (weight.toFloatOrNull() ?: 0f).coerceIn(0f, 400f),
                    ),
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
