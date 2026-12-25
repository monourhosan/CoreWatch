package com.corewatch.companion.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.toDay
import com.corewatch.companion.insights.Body
import com.corewatch.companion.report.shareFile
import com.corewatch.companion.scale.BodyReport
import com.corewatch.companion.scale.BodyType
import com.corewatch.companion.scale.Bounds
import com.corewatch.companion.scale.FatSource
import com.corewatch.companion.scale.Level
import com.corewatch.companion.scale.Part
import com.corewatch.companion.scale.Person
import com.corewatch.companion.scale.Resistance
import com.corewatch.companion.scale.ScaleReader
import com.corewatch.companion.scale.Weighing
import com.corewatch.companion.scale.WeightTable
import com.corewatch.companion.scale.Whose
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

// Weight, the bathroom scale that sends it, and what it says about the body. For the user and for others on the same scale.

private const val DAY = 86_400_000L

internal fun Level.tint() = when (this) { Level.LOW -> OxygenBlue; Level.HEALTHY -> GoodGreen; Level.HIGH -> FairAmber; Level.VERY_HIGH -> PoorRed }

private fun kg(v: Double) = "%.1f kg".format(v)
/** The difference of two values as they are shown, so 79.7 and 80.8 are always 1.1 apart. */
private fun diff(from: Double, to: Double) = ((to * 10).roundToInt() - (from * 10).roundToInt()) / 10.0
private fun change(from: Double, to: Double) = diff(from, to).let { if (it == 0.0) "no change" else "%+.1f kg".format(it) }

/** The day of an earlier weight, or its time when it was the same day. */
private fun since(times: Times, t: Long, now: Long) = if (t.toDay() == now.toDay()) times.at(t, now) else times.day(t)

/** One person's weights, oldest first, and what each says about the body. */
@Immutable
internal class WeightView(val list: List<Weighing>, val body: Body, /** The resistance the scale makes up, null when it measures. */ val madeUp: Double?, private val measures: List<LogEntry>) {
    private val done = HashMap<String, BodyReport>()
    val last get() = list.lastOrNull()
    fun report(w: Weighing) = done.getOrPut(w.id) { report(w.kg, w.typedFat, w.ohm, w.time) }
    fun report(kg: Double, fat: Double?, ohm: Double?, time: Long) = BodyReport.of(kg, fat, ohm.takeIf { madeUp == null }, body.copy(weightKg = kg.toFloat()), Part.tape(measures, time))
    fun before(w: Weighing) = list.lastOrNull { it.time < w.time }
    val complete get() = body.age > 0 && body.heightCm > 0 && body.sex != com.corewatch.companion.insights.Sex.UNSET
}

/** The weights of [who]: [Whose.ME] or the id of another person. */
@Composable
internal fun weightsOf(vm: AppViewModel, who: String = Whose.ME): WeightView {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val g by vm.goals.collectAsStateWithLifecycle()
    val people by vm.hub.people.collectAsStateWithLifecycle()
    return remember(logs, g.body, people, who) {
        val mine = logs.of(LogKind.WEIGHT).map(::Weighing)
        val others = logs.of(LogKind.GUEST_WEIGHT).map(::Weighing)
        val fake = Resistance.madeUp(mine + others)
        if (who == Whose.ME) WeightView(mine, g.body, fake, logs.of(LogKind.MEASURE))
        else WeightView(others.filter { it.entry.text == who }, people.firstOrNull { it.id == who }?.body(0.0, LocalDate.now().year) ?: Body(), fake, emptyList())
    }
}

/** Listens closely to the scale while the page is on the screen. */
@Composable
private fun ListenHere(vm: AppViewModel) = LifecycleResumeEffect(Unit) {
    vm.hub.scale.open()
    onPauseOrDispose { vm.hub.scale.close() }
}

// ---------------------------------------------------------------- the page

@Composable
internal fun WeightPage(vm: AppViewModel, open: (String) -> Unit) {
    val v = weightsOf(vm)
    val goal by vm.weightGoal.collectAsStateWithLifecycle()
    val address by vm.hub.scaleAddress.collectAsStateWithLifecycle()
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val people by vm.hub.people.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    var goalAsk by remember { mutableStateOf(false) }
    if (address.isEmpty()) SectionCard {
        CardTitle(Icons.Filled.Bluetooth, BodyPurple, "Bathroom scale")
        Text("Do you have a Bluetooth scale that works with the OKOK app? Then your weight can come here on its own.")
        Button(onClick = { open("scale") }) { Text("Connect my scale") }
    } else { ListenHere(vm); LiveCard(vm) }
    logs.of(LogKind.GUEST_WEIGHT).filter { e -> people.none { it.id == e.text } }.asReversed().take(3).forEach { WhoseCard(vm, it, people) }
    LatestCard(vm, v, open, goal.toDouble()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { adding = true }) { Text("Type it in") }
            OutlinedButton(onClick = { goalAsk = true }) { Text(if (goal > 0) "Change goal" else "Set a goal") }
        }
    }
    v.last?.let { BodyCard(v, it, open, me = true) }
    TrendCard(v, goal.toDouble())
    SettingGroup(
        buildList {
            if (v.list.isNotEmpty()) add(SettingRow("All weights", "${v.list.size} ${if (v.list.size == 1) "entry" else "entries"}, as a calendar and a list", Icons.Filled.History, BodyPurple) { open("weighings") })
            if (v.list.size >= 2) add(SettingRow("Compare two", "What changed from one day to another", Icons.AutoMirrored.Filled.CompareArrows, BodyPurple) { open("compare") })
            add(SettingRow("Body measurements", "Waist, chest, arms and more, with a tape", Icons.Filled.Straighten, BadgeGold) { open("measures") })
            add(SettingRow("Others on this scale", if (people.isEmpty()) "So their weight never mixes with yours" else people.joinToString { it.name }, Icons.Filled.Group, EnergyBlue) { open("people") })
            if (address.isNotEmpty()) add(SettingRow("Your scale", "What it sends, and when the app listens", Icons.Filled.Bluetooth, EnergyBlue) { open("scale") })
            if (v.list.isNotEmpty()) add(SettingRow("Share as a table", "A CSV file for Excel, Google Sheets or your doctor", Icons.Filled.IosShare, Color(0xFF8E8E93)) {
                runCatching {
                    val file = File(File(context.cacheDir, "reports").apply { mkdirs() }, "weight.csv")
                    file.writeText(WeightTable.csv(v.list.map { it to v.report(it) }, ZoneId.systemDefault()))
                    context.startActivity(shareFile(context, file, "text/csv", "Share weights"))
                }.onFailure { vm.hub.say("No app can take the table") }
            })
        },
    )
    Dim("Weigh yourself at the same time of day, best in the morning before breakfast. Up to 2 kg up and down within a day is water and food, not fat.")
    if (goalAsk) NumberDialog("Goal weight", "Kilograms", if (goal > 0) "%.1f".format(goal) else "", 20.0..400.0, onDismiss = { goalAsk = false }) { vm.setWeightGoal(it.toFloat()); goalAsk = false }
    if (adding) TypeWeight(v.last?.kg ?: v.body.weightKg.toDouble().takeIf { it > 0 }, { adding = false }) { kg, fat -> vm.logWeight(kg, fat); adding = false }
}

@Composable
private fun TypeWeight(start: Double?, onDismiss: () -> Unit, onSave: (Double, Double?) -> Unit) {
    var w by remember { mutableStateOf(start?.let { "%.1f".format(it) } ?: "") }
    var fat by remember { mutableStateOf("") }
    val v = w.number()?.takeIf { it in 20.0..400.0 }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Weight") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { NumberField(w, { w = it }, "Kilograms"); NumberField(fat, { fat = it }, "Body fat in %, if you know it") } },
        confirmButton = { TextButton(enabled = v != null, onClick = { onSave(v!!, fat.number()?.takeIf { it in 2.0..75.0 }) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** What the scale shows right now, or that the app is waiting for it. */
@Composable
private fun LiveCard(vm: AppViewModel) {
    val live by vm.hub.scale.live.collectAsStateWithLifecycle()
    val trouble by vm.hub.scale.trouble.collectAsStateWithLifecycle()
    SectionCard {
        val kg = live
        when {
            trouble != null -> TroubleText(vm, trouble!!)
            kg != null && kg > 0 -> { Text("On the scale now", color = MaterialTheme.colorScheme.onSurfaceVariant); BigValue("%.1f".format(kg), "kg", MaterialTheme.colorScheme.onSurface) }
            else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusDot(GoodGreen)
                Column { Text(if (kg == null) "Ready for your scale" else "The scale is awake", fontWeight = FontWeight.SemiBold); Dim("Step on it with bare feet and stand still.") }
            }
        }
    }
}

/** Why the scale can't be heard, with the button that solves it. */
@Composable
private fun TroubleText(vm: AppViewModel, t: ScaleReader.Trouble) {
    val again = { vm.hub.scale.restart() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { again() }
    val on = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { again() }
    when (t) {
        ScaleReader.Trouble.PERMISSION -> {
            Text("The app needs your permission to look for Bluetooth devices nearby.")
            Button(onClick = { ask.launch(if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)) }) { Text("Allow") }
        }
        ScaleReader.Trouble.BLUETOOTH_OFF -> {
            Text("Bluetooth is off, so the scale can't be heard.")
            Button(onClick = { runCatching { on.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) } }) { Text("Turn it on") }
        }
        ScaleReader.Trouble.SCRAMBLED -> Text("This scale sends its weight scrambled. Only its maker's app can read it, so please type your weight in here.")
        ScaleReader.Trouble.FAILED -> { Text("The phone couldn't start listening for the scale."); OutlinedButton(onClick = again) { Text("Try again") } }
    }
}

/** A weight that fits nobody. */
@Composable
private fun WhoseCard(vm: AppViewModel, e: LogEntry, people: List<Person>) {
    val times = rememberTimes()
    val now = rememberNow()
    SectionCard {
        Text("Whose weight is this?", fontWeight = FontWeight.SemiBold)
        Text("${kg(e.value)}, ${times.at(e.time, now)}. It doesn't fit anybody's last weight.")
        Choices(listOf(Whose.ME to "Mine") + people.map { it.id to it.name }, null, { it.second }) { vm.hub.giveWeight(e, it.first) }
        TextButton(onClick = { vm.hub.removeWeight(e.id) }) { Text("Nobody's, delete it") }
    }
}

@Composable
private fun LatestCard(vm: AppViewModel, v: WeightView, open: (String) -> Unit, goal: Double, buttons: @Composable () -> Unit = {}) {
    val times = rememberTimes()
    val now = rememberNow()
    val w = v.last
    SectionCard(flashKey = w?.time) {
        Text(w?.let { "Latest · ${times.at(it.time, now)}" } ?: "No weight yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (w == null) { BigValue("--", "kg", MaterialTheme.colorScheme.onSurface); buttons(); return@SectionCard }
        val r = v.report(w)
        Row(Modifier.fillMaxWidth().clickable { open("weighing:${w.id}") }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { BigValue("%.1f".format(w.kg), "kg", MaterialTheme.colorScheme.onSurface) }
            r.bmiLevel?.let { LevelWord(it) }
            Icon(Icons.Filled.ChevronRight, "Open", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        r.healthyKg?.let { h ->
            val m = h.start / BodyReport.BMI.low
            LevelBand(w.kg, Bounds(h.start, h.endInclusive, BodyReport.BMI.veryHigh * m)) { "%.1f".format(it) }
        }
        v.before(w)?.let { SummaryRow("Since ${since(times, it.time, w.time)}", change(it.kg, w.kg)) }
        val month = v.list.filter { it.time > now - 30 * DAY }
        if (month.size >= 3) SummaryRow("In 30 days", "%.1f to %.1f kg".format(month.minOf { it.kg }, month.maxOf { it.kg }))
        if (goal > 0) SummaryRow("Goal", "%.1f kg, ${if (abs(w.kg - goal) < 0.05) "reached" else "%.1f kg to %s".format(abs(w.kg - goal), if (w.kg > goal) "lose" else "gain")}".format(goal))
        if (w.entry.kind == LogKind.WEIGHT && w.entry.text.isNotBlank()) Dim("“${w.entry.text}”")
        buttons()
    }
}

@Composable
private fun LevelWord(l: Level) = Text(l.word, Modifier.clip(CircleShape).background(l.tint().copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 5.dp), color = ink(l.tint()), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)

/** Where a value stands from low to very high. The borders are written above, the names below. */
@Composable
internal fun LevelBand(value: Double, b: Bounds, text: (Double) -> String) {
    val m = rememberTextMeasurer()
    val style = TextStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val ink = MaterialTheme.colorScheme.onSurface
    val level = b.level(value)
    Canvas(Modifier.fillMaxWidth().height(50.dp).semantics { contentDescription = "${text(value)}: ${level.word}. Healthy is ${text(b.low)} to ${text(b.high)}." }) {
        val part = size.width / 4
        val y = size.height / 2
        val tall = 7.dp.toPx()
        Level.entries.forEachIndexed { i, l ->
            drawRoundRect(l.tint(), Offset(part * i + 1.dp.toPx(), y - tall / 2), Size(part - 2.dp.toPx(), tall), CornerRadius(tall / 2))
            val t = m.measure(l.word, style)
            drawText(t, topLeft = Offset(part * i + (part - t.size.width) / 2, size.height - t.size.height))
        }
        listOf(b.low, b.high, b.veryHigh).forEachIndexed { i, x -> val t = m.measure(text(x), style); drawText(t, topLeft = Offset(part * (i + 1) - t.size.width / 2, 0f)) }
        val wide = b.high - b.low
        val from = when (level) { Level.LOW -> b.low - wide; Level.HEALTHY -> b.low; Level.HIGH -> b.high; Level.VERY_HIGH -> b.veryHigh }
        val to = when (level) { Level.LOW -> b.low; Level.HEALTHY -> b.high; Level.HIGH -> b.veryHigh; Level.VERY_HIGH -> b.veryHigh + (b.veryHigh - b.high) * 2 }
        val x = part * (level.ordinal + ((value - from) / (to - from)).coerceIn(0.06, 0.94).toFloat())
        drawCircle(surface, 9.dp.toPx(), Offset(x, y))
        drawCircle(ink, 7.dp.toPx(), Offset(x, y))
        drawCircle(level.tint(), 5.dp.toPx(), Offset(x, y))
    }
}

/** The few values that matter most, with a way to all others. */
@Composable
private fun BodyCard(v: WeightView, w: Weighing, open: (String) -> Unit, me: Boolean) {
    val r = v.report(w)
    SectionCard {
        Title("What it says about ${if (me) "your" else "the"} body")
        if (!v.complete) {
            Text(if (me) "With your age, height and sex the app can work out body fat, muscle and more." else "Age, height and sex are missing.")
            if (me) Button(onClick = { open("profile") }) { Text("Add my details") }
            return@SectionCard
        }
        r.bmi?.let { ValueRow("BMI", "%.1f".format(it), r.bmiLevel) }
        r.fat?.let { ValueRow("Body fat", fatText(it), r.fatLevel) }
        r.muscleKg?.let { ValueRow("Muscle", "about %.0f kg".format(it), null) }
        r.fat?.let { Dim(if (it.source == FatSource.SIZE) "Worked out from ${it.source.word}. ${if (me) "A tape measure around neck and belly makes it more personal." else ""}" else "Worked out from ${it.source.word}.") }
        TextButton(onClick = { open("weighing:${w.id}") }) { Text("All values and what they mean") }
    }
}

private fun fatText(f: com.corewatch.companion.scale.FatEstimate) = if (f.source == FatSource.TYPED) "%.1f%%".format(f.percent) else "about %.0f%%".format(f.percent)

@Composable
private fun ValueRow(label: String, value: String, level: Level?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(value, fontWeight = FontWeight.SemiBold)
            level?.let { Text(it.word, color = ink(it.tint()), fontSize = 13.sp) }
        }
    }
}

private enum class Line(val label: String, val unit: String, val pick: (BodyReport) -> Double?) {
    WEIGHT("Weight", "kg", { it.kg }), BMI("BMI", "", { it.bmi }), FAT("Body fat", "%", { it.fat?.percent }), MUSCLE("Muscle", "kg", { it.muscleKg }), WATER("Water", "kg", { it.waterKg });
    fun text(v: Double) = "%.1f".format(v) + if (unit == "%") "%" else if (unit.isEmpty()) "" else " $unit"
}

@Composable
private fun TrendCard(v: WeightView, goal: Double) {
    if (v.list.size < 2) return
    val times = rememberTimes()
    val now = rememberNow()
    var days by rememberSaveable { mutableStateOf(90) }
    var line by rememberSaveable { mutableStateOf(Line.WEIGHT) }
    SectionCard {
        Title("Over time")
        Choices(listOf(30, 90, 365, 0), days, { when (it) { 30 -> "Month"; 90 -> "3 months"; 365 -> "Year"; else -> "All" } }) { days = it }
        Choices(Line.entries.filter { l -> v.list.any { l.pick(v.report(it)) != null } }, line, { it.label }) { line = it }
        val points = remember(v, days, line) { v.list.filter { days == 0 || it.time > now - days * DAY }.mapNotNull { w -> line.pick(v.report(w))?.let { w.time to it } } }
        if (points.size < 2) { Dim("Not enough weights in this time for a line."); return@SectionCard }
        val from = points.first().first
        val to = points.last().first
        TimeChart(points, BodyPurple, from, to, "Touch the chart to read a value.", { "${times.day(it.first)}: ${line.text(it.second)}" }, listOf(from to times.day(from), to to times.day(to)), y = { "%.1f".format(it) }, gap = Long.MAX_VALUE, dots = points.size < 40, line = goal.takeIf { it > 0 && line == Line.WEIGHT })
        SummaryRow("Average", line.text(points.map { it.second }.average()))
        SummaryRow("Lowest", points.minBy { it.second }.let { "${line.text(it.second)}, ${times.day(it.first)}" })
        SummaryRow("Highest", points.maxBy { it.second }.let { "${line.text(it.second)}, ${times.day(it.first)}" })
        SummaryRow("Change", "%+.1f".format(diff(points.first().second, points.last().second)) + if (line.unit == "%") " points" else " ${line.unit}")
        if (line.ordinal >= 2 && v.list.all { v.report(it).fat?.source.let { s -> s == FatSource.SIZE || s == null } }) Dim("Worked out from your weight, so this line always moves along with it.")
    }
}

// ---------------------------------------------------------------- one weight, all values

@Composable
internal fun WeighingPage(vm: AppViewModel, id: String, open: (String) -> Unit, onGone: () -> Unit) {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val people by vm.hub.people.collectAsStateWithLifecycle()
    val e = (logs.of(LogKind.WEIGHT) + logs.of(LogKind.GUEST_WEIGHT)).firstOrNull { it.id == id }
    if (e == null) { Dim("This weight was deleted."); return }
    val mine = e.kind == LogKind.WEIGHT
    val v = weightsOf(vm, if (mine) Whose.ME else e.text)
    val w = v.list.firstOrNull { it.id == id } ?: return
    val r = v.report(w)
    val times = rememberTimes()
    var note by remember { mutableStateOf<String?>(null) }
    var sure by remember { mutableStateOf(false) }
    SectionCard {
        Text(times.full(w.time), color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigValue("%.1f".format(w.kg), "kg", MaterialTheme.colorScheme.onSurface)
        v.before(w)?.let { SummaryRow("Since ${since(times, it.time, w.time)}", change(it.kg, w.kg)) }
        r.healthyKg?.let { SummaryRow("Healthy for this height", "%.0f to %.0f kg".format(it.start, it.endInclusive)) }
        if (mine) {
            if (e.text.isNotBlank()) Text("“${e.text}”")
            TextButton(onClick = { note = e.text }) { Text(if (e.text.isBlank()) "Add a note" else "Change the note") }
        }
    }
    if (r.fat != null) {
        PartsCard(r)
        ValuesCard(v, r, mine, open)
        r.type?.let { TypeCard(it) }
        SourcesCard(v, w, r, mine, open)
    } else if (!v.complete) SectionCard {
        Text(if (mine) "With your age, height and sex the app can work out body fat, muscle and more." else "Age, height and sex are missing.")
        if (mine) Button(onClick = { open("profile") }) { Text("Add my details") }
    } else r.bmi?.let { SectionCard { ValueRow("BMI", "%.1f".format(it), r.bmiLevel); Dim("Body fat and muscle are only worked out for adults.") } }
    SectionCard {
        if (people.isNotEmpty()) {
            Text("Not ${if (mine) "yours" else "theirs"}? Give it to:")
            Choices((listOf(Whose.ME to "Me") + people.map { it.id to it.name }).filter { it.first != if (mine) Whose.ME else e.text }, null, { it.second }) { vm.hub.giveWeight(e, it.first) }
        }
        TextButton(onClick = { sure = true }) { Text("Delete this weight", color = MaterialTheme.colorScheme.error) }
    }
    note?.let { start ->
        var text by remember { mutableStateOf(start) }
        AlertDialog(
            onDismissRequest = { note = null }, title = { Text("Note") },
            text = { OutlinedTextField(text, { text = it.take(200) }, Modifier.fillMaxWidth(), placeholder = { Text("After sport, on holiday, not well …") }) },
            confirmButton = { TextButton(onClick = { vm.logs.add(e.copy(text = text.trim())); note = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { note = null }) { Text("Cancel") } },
        )
    }
    if (sure) AlertDialog(
        onDismissRequest = { sure = false }, title = { Text("Delete ${kg(w.kg)}?") }, text = { Text("From ${times.full(w.time)}. This can't be undone.") },
        confirmButton = { TextButton(onClick = { sure = false; vm.hub.removeWeight(id); onGone() }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { sure = false }) { Text("Cancel") } },
    )
}

/** Water, fat, protein and minerals as one bar. */
@Composable
private fun PartsCard(r: BodyReport) {
    val parts = listOf(Triple("Water", r.waterKg!!, OxygenBlue), Triple("Fat", r.fatKg!!, BadgeGold), Triple("Protein", r.proteinKg!!, HeartRed), Triple("Minerals, mostly bone", r.mineralKg!!, Color(0xFF8E8E93)))
    SectionCard {
        Title("What this weight is made of")
        Canvas(Modifier.fillMaxWidth().height(22.dp).semantics { contentDescription = parts.joinToString { "${it.first} ${kg(it.second)}" } }) {
            var x = 0f
            val gap = 2.dp.toPx()
            parts.forEach { (_, v, c) -> val wide = (v / r.kg * size.width).toFloat(); drawRoundRect(c, Offset(x, 0f), Size((wide - gap).coerceAtLeast(1f), size.height), CornerRadius(4.dp.toPx())); x += wide }
        }
        parts.forEach { (name, v, c) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(c, CircleShape))
                Text(name, Modifier.weight(1f).padding(start = 10.dp))
                Text("%.1f kg".format(v), fontWeight = FontWeight.SemiBold)
                Text("%.0f%%".format(v / r.kg * 100), Modifier.padding(start = 10.dp).heightIn(min = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Dim("Everything here follows from the estimate of body fat: what isn't fat is usually 73% water, 20% protein and 7% minerals.")
    }
}

private class Shown(val label: String, val value: String, val level: Level?, val text: String)

@Composable
private fun ValuesCard(v: WeightView, r: BodyReport, mine: Boolean, open: (String) -> Unit) {
    var picked by remember { mutableStateOf<String?>(null) }
    val fat = r.fat!!
    val list = buildList {
        r.bmi?.let { add(Shown("BMI", "%.1f".format(it), r.bmiLevel, "Weight for your height. Healthy for adults is 18.5 to 25. For many people with roots in Asia the risk of diabetes starts to rise from 23. It can't tell muscle from fat.")) }
        add(Shown("Body fat", fatText(fat), r.fatLevel, (if (fat.margin > 0) "Most likely between %.0f and %.0f%%. ".format((fat.percent - fat.margin).coerceAtLeast(3.0), fat.percent + fat.margin) else "") + (r.fatBounds?.let { "Healthy at this age is %.0f to %.0f%%.".format(it.low, it.high) } ?: "")))
        add(Shown("Weight of the fat", kg(r.fatKg!!), null, "Some of it you need: fat protects organs, stores energy and makes hormones."))
        add(Shown("Weight without fat", kg(r.leanKg!!), null, "Muscles, organs, bones and water. When you lose weight, this should stay."))
        r.muscleKg?.let { add(Shown("Muscle", "%.1f kg, %.0f%%".format(it, it / r.kg * 100), null, "The muscles that move you, give or take %.0f kg. For people with roots in Asia it is often about 1 kg less. Strength training twice a week keeps them, at any age.".format(r.muscleMargin))) }
        add(Shown("Water", "%.1f kg, %.0f%%".format(r.waterKg!!, r.waterKg / r.kg * 100), null, "In your cells and blood. It doesn't tell whether you drank enough."))
        add(Shown("Bone and minerals", kg(r.mineralKg!!), null, "The usual share for this weight. A scale can't see bones, and this says nothing about how strong they are."))
        r.restKcal?.let { add(Shown("Energy at rest", "%,d kcal a day".format(it), null, "What your body burns lying still all day. The same number is behind Calories burned.")) }
    }
    SectionCard {
        Title("All values")
        list.forEachIndexed { i, s ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.fillMaxWidth().clickable { picked = if (picked == s.label) null else s.label }.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { ValueRow(s.label, s.value, s.level); if (picked == s.label) Dim(s.text) }
        }
        Dim("Tap a value to see what it means.")
        if (mine) { val m = r.toHealthy; if (m != null && m != 0.0) Text(if (m > 0) "%.1f kg more would bring you into the healthy range for your height.".format(m) else "Losing %.1f kg would bring you into the healthy range. Already 5%% less weight helps blood pressure and blood sugar.".format(-m)) }
        if (mine) TextButton(onClick = { open("measures") }) { Text("Belly fat: measure your waist") }
    }
}

/** Weight against fat, nine kinds of body. */
@Composable
private fun TypeCard(t: BodyType) = SectionCard {
    Title("Body type")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BodyType.GRID.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { x ->
                    val on = x == t
                    Box(
                        Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(10.dp)).background(if (on) BodyPurple.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .then(if (on) Modifier.border(2.dp, BodyPurple, RoundedCornerShape(10.dp)) else Modifier).padding(4.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(x.label, fontSize = 12.sp, textAlign = TextAlign.Center, fontWeight = if (on) FontWeight.Bold else null, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
    Dim("More weight upwards, more fat to the right.")
    Text(t.text)
}

@Composable
private fun SourcesCard(v: WeightView, w: Weighing, r: BodyReport, mine: Boolean, open: (String) -> Unit) = SectionCard {
    Title("Where body fat comes from")
    r.estimates.forEach { f -> SummaryRow(f.source.label, "%.0f%%".format(f.percent) + if (f.margin > 0) " ± %.0f".format(f.margin) else "") }
    if (r.estimates.size > 1) Dim("The first one is used.")
    if (w.ohm != null && v.madeUp != null) MadeUpText(v.madeUp)
    if (mine && r.estimates.none { it.source == FatSource.TAPE }) TextButton(onClick = { open("measures") }) { Text("Measure neck and belly with a tape") }
    if (mine && r.type == null) Dim("With a tape measurement the app also shows your body type.")
    Dim("No scale and no app can measure fat, water or muscle; they work them out. That is why another app shows other numbers for the same weight. Watch the direction over weeks, not a single value. Equations: Deurenberg 1991, Sun 2003, Lee 2000, Janssen 2000, Hodgdon and Beckett 1984. Healthy ranges: Gallagher 2000.")
}

@Composable
private fun MadeUpText(ohm: Double) = Text(
    "Your scale has sent exactly the same body resistance every time so far (%.0f Ω). A real one changes a little from day to day, so the scale most likely doesn't measure it. The app therefore leaves it out. Its weight is not affected.".format(ohm), fontSize = 14.sp,
)

// ---------------------------------------------------------------- all weights, and two of them side by side

@Composable
internal fun WeighingsPage(vm: AppViewModel, open: (String) -> Unit) {
    val v = weightsOf(vm)
    val times = rememberTimes()
    val today = LocalDate.now()
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var part by rememberSaveable { mutableStateOf("All") }
    val byDay = remember(v) { v.list.groupBy { it.time.toDay() } }
    SectionCard {
        Month(month, { month = it }, today, { d -> byDay[d]?.lastOrNull()?.let { open("weighing:${it.id}") } }) { d ->
            val w = byDay[d]?.lastOrNull()
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${d.dayOfMonth}", fontSize = 13.sp, color = if (w == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                Text(w?.let { "%.1f".format(it.kg) } ?: "", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ink(BodyPurple))
            }
        }
    }
    Choices(listOf("All", "Morning", "Afternoon", "Evening"), part, { it }) { part = it }
    val shown = remember(v, part) {
        v.list.asReversed().filter { w ->
            when (Instant.ofEpochMilli(w.time).atZone(ZoneId.systemDefault()).hour) { in 4..11 -> part == "Morning"; in 12..17 -> part == "Afternoon"; else -> part == "Evening" } || part == "All"
        }
    }
    if (shown.isEmpty()) Dim("No weights in this part of the day.") else SectionCard { shown.take(100).forEachIndexed { i, w -> if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); WeightRow(v, w, times, open) } }
    if (shown.size > 100) Dim("The latest 100 of ${shown.size}. The calendar has them all.")
}

@Composable
private fun WeightRow(v: WeightView, w: Weighing, times: Times, open: (String) -> Unit) {
    val r = v.report(w)
    Row(Modifier.fillMaxWidth().clickable { open("weighing:${w.id}") }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(times.full(w.time))
            Dim(listOfNotNull(r.fat?.let { "body fat ${fatText(it)}" }, if (w.fromScale) "from the scale" else "typed in", w.entry.text.takeIf { w.entry.kind == LogKind.WEIGHT && it.isNotBlank() }).joinToString(" · "))
        }
        Column(horizontalAlignment = Alignment.End) { Text(kg(w.kg), fontWeight = FontWeight.SemiBold); v.before(w)?.let { b -> Dim(change(b.kg, w.kg)) } }
        Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ComparePage(vm: AppViewModel) {
    val v = weightsOf(vm)
    val times = rememberTimes()
    if (v.list.size < 2) { Dim("Two weights are needed to compare."); return }
    val list = v.list.asReversed().take(60)
    var a by rememberSaveable { mutableStateOf(v.list.lastOrNull { it.time < v.list.last().time - 25 * DAY }?.id ?: v.list.first().id) }
    var b by rememberSaveable { mutableStateOf(v.list.last().id) }
    val one = list.firstOrNull { it.id == a } ?: list.last()
    val two = list.firstOrNull { it.id == b } ?: list.first()
    SectionCard {
        Text("From", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Choices(list, one, { "${times.day(it.time)}, ${"%.1f".format(it.kg)}" }) { a = it.id }
        Text("To", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Choices(list, two, { "${times.day(it.time)}, ${"%.1f".format(it.kg)}" }) { b = it.id }
    }
    val x = v.report(one)
    val y = v.report(two)
    SectionCard {
        val days = abs(two.time.toDay().toEpochDay() - one.time.toDay().toEpochDay())
        Title(if (days == 0L) "On the same day" else "$days ${if (days == 1L) "day" else "days"} apart")
        @Composable
        fun row(label: String, p: String, q: String, d: String, bold: Boolean = false) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Text(label, Modifier.weight(1.8f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(p, q).forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.End) }
            Text(d, Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = if (bold) null else FontWeight.SemiBold)
        }
        row("", times.day(one.time).substringAfter(' '), times.day(two.time).substringAfter(' '), "Change", bold = true)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        fun of(p: Double?, q: Double?, unit: String = "") = if (p == null || q == null) null else Triple("%.1f$unit".format(p), "%.1f$unit".format(q), diff(p, q).let { if (it == 0.0) "0" else "%+.1f".format(it) })
        listOf(
            "Weight" to of(x.kg, y.kg), "BMI" to of(x.bmi, y.bmi), "Body fat" to of(x.fat?.percent, y.fat?.percent, "%%"), "Fat, kg" to of(x.fatKg, y.fatKg), "Without fat, kg" to of(x.leanKg, y.leanKg),
            "Muscle, kg" to of(x.muscleKg, y.muscleKg), "Water, kg" to of(x.waterKg, y.waterKg),
        ).forEach { (l, t) -> t?.let { row(l, it.first, it.second, it.third) } }
        if (x.fat != null && y.fat != null && x.fat.source != y.fat.source) Dim("Body fat was worked out in two different ways on these days, so part of the change isn't real.")
    }
}

// ---------------------------------------------------------------- the scale itself

@Composable
internal fun ScalePage(vm: AppViewModel) {
    val address by vm.hub.scaleAddress.collectAsStateWithLifecycle()
    val found by vm.hub.scale.found.collectAsStateWithLifecycle()
    val trouble by vm.hub.scale.trouble.collectAsStateWithLifecycle()
    val always by vm.hub.scaleAlways.collectAsStateWithLifecycle()
    val v = weightsOf(vm)
    val times = rememberTimes()
    val now = rememberNow()
    ListenHere(vm)
    if (address.isEmpty()) {
        SectionCard {
            Title("Connect your scale")
            val t = trouble
            val f = found
            when {
                t != null -> TroubleText(vm, t)
                f == null -> {
                    Text("Step on your scale with bare feet and stand still. Its weight shows up here a moment later.")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { StatusDot(EnergyBlue); Dim("Listening for a scale nearby …") }
                }
                else -> {
                    BigValue("%.1f".format(f.kg), "kg", MaterialTheme.colorScheme.onSurface)
                    Text("Is this what your scale shows?")
                    Button(onClick = { vm.hub.setScale(f.address); vm.hub.say("Scale connected") }) { Text("Yes, use this scale") }
                }
            }
        }
        Dim("Works with scales made for the OKOK app that send their weight openly. No pairing and no account are needed, nothing goes to the internet, and OKOK can stay on your phone.")
        return
    }
    LiveCard(vm)
    SectionCard {
        val last = v.list.lastOrNull { it.fromScale }
        SummaryRow("Last weight from it", last?.let { "${kg(it.kg)}, ${times.at(it.time, now)}" } ?: "None yet")
        SummaryRow("Weight", "Yes")
        SummaryRow("Body resistance", if (last == null) "Not known yet" else if (last.ohm == null) "Not sent" else if (v.madeUp != null) "Not measured" else "%.0f Ω".format(last.ohm))
        v.madeUp?.let { MadeUpText(it); Dim("To make sure, weigh yourself once with bare, slightly damp feet on the metal plates. If the number changes, the app starts to use it on its own.") }
    }
    SectionCard {
        SwitchRow("Take in weights on its own", "Also while the app is closed: just step on the scale. A message tells you the new weight. Needs a little battery, and the app has to be running for your watch.", always) { vm.hub.setScaleAlways(it) }
    }
    TextButton(onClick = { vm.hub.setScale("") }) { Text("Use another scale") }
}

// ---------------------------------------------------------------- others on the same scale

@Composable
internal fun PeoplePage(vm: AppViewModel, open: (String) -> Unit) {
    val people by vm.hub.people.collectAsStateWithLifecycle()
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Person?>(null) }
    Text("The app knows from the last weight who is on the scale, and asks when it isn't sure. The weights of others never count for your own numbers.")
    if (people.isNotEmpty()) SettingGroup(people.map { p -> SettingRow(p.name, logs.of(LogKind.GUEST_WEIGHT).lastOrNull { it.text == p.id }?.let { kg(it.value) } ?: "No weight yet", Icons.Filled.Group, EnergyBlue) { open("person:${p.id}") } })
    Button(onClick = { editing = Person(UUID.randomUUID().toString(), "", 0, true, 0f) }) { Text("Add a person") }
    editing?.let { p -> PersonDialog(p, { editing = null }) { n -> vm.hub.setPeople(people.filterNot { it.id == n.id } + n); editing = null } }
}

@Composable
private fun PersonDialog(p: Person, onDismiss: () -> Unit, onSave: (Person) -> Unit) {
    val year = LocalDate.now().year
    var name by remember { mutableStateOf(p.name) }
    var age by remember { mutableStateOf(if (p.born > 0) "${year - p.born}" else "") }
    var height by remember { mutableStateOf(if (p.heightCm > 0) "%.0f".format(p.heightCm) else "") }
    var male by remember { mutableStateOf(p.male) }
    val a = age.toIntOrNull()?.takeIf { it in 2..110 }
    val h = height.number()?.takeIf { it in 70.0..230.0 }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(if (p.name.isEmpty()) "Add a person" else "Change") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(24) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
                NumberField(age, { age = it }, "Age", whole = true)
                NumberField(height, { height = it }, "Height in cm")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(male, { male = true }, { Text("Male") }); FilterChip(!male, { male = false }, { Text("Female") }) }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank() && a != null && h != null, onClick = { onSave(p.copy(name = name.trim(), born = year - a!!, male = male, heightCm = h!!.toFloat())) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun PersonPage(vm: AppViewModel, id: String, open: (String) -> Unit, onGone: () -> Unit) {
    val people by vm.hub.people.collectAsStateWithLifecycle()
    val p = people.firstOrNull { it.id == id } ?: return
    val v = weightsOf(vm, id)
    val times = rememberTimes()
    var editing by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    ListenHere(vm)
    LiveCard(vm)
    LatestCard(vm, v, open, 0.0)
    v.last?.let { BodyCard(v, it, open, me = false) }
    TrendCard(v, 0.0)
    if (v.list.isNotEmpty()) SectionCard { Title("Weights"); v.list.asReversed().take(30).forEach { WeightRow(v, it, times, open) } }
    else Dim("Let ${p.name} step on the scale. The app asks whose weight it is, and knows it from then on.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { editing = true }) { Text("Change details") }
        TextButton(onClick = { sure = true }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
    }
    if (editing) PersonDialog(p, { editing = false }) { n -> vm.hub.setPeople(people.map { if (it.id == id) n else it }); editing = false }
    if (sure) AlertDialog(
        onDismissRequest = { sure = false }, title = { Text("Remove ${p.name}?") }, text = { Text("The weights of ${p.name} are deleted too. This can't be undone.") },
        confirmButton = { TextButton(onClick = { sure = false; vm.hub.setPeople(people.filterNot { it.id == id }); onGone() }) { Text("Remove") } }, dismissButton = { TextButton(onClick = { sure = false }) { Text("Cancel") } },
    )
}
