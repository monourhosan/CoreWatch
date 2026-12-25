package com.corewatch.companion.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.Logs
import com.corewatch.companion.data.Medicine
import com.corewatch.companion.data.toDay
import com.corewatch.companion.insights.Cycle
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.Journal
import com.corewatch.companion.sleep.SleepAnalysis
import com.corewatch.companion.train.Breathing
import com.corewatch.companion.train.Food
import com.corewatch.companion.train.Foods
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import kotlin.math.roundToInt

// Things the watch can't know, written down by hand: water, food, weight, mood, habits, medicines, blood sugar, cycle.

private const val DAY = 86_400_000L
internal val MOODS = listOf("Bad", "Poor", "Okay", "Good", "Great")
internal val MEALS = listOf("Breakfast", "Lunch", "Dinner", "Snack")
private const val MG = 18.016

internal fun glucoseText(mmol: Double, mg: Boolean) = if (mg) "%.0f mg/dL".format(mmol * MG) else "%.1f mmol/L".format(mmol)

/** An entry for [day] at this time of day, so a note for yesterday also lands on yesterday. */
private fun at(day: LocalDate): Long = if (day == LocalDate.now()) System.currentTimeMillis() else day.atTime(20, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** What was logged on a day, in short. */
internal fun dayLog(logs: Logs, day: LocalDate, zone: ZoneId): List<Pair<String, String>> = buildList {
    logs.on(LogKind.WATER, day, zone).takeIf { it.isNotEmpty() }?.let { add("Water" to "%.2f l".format(it.sumOf { e -> e.value } / 1000)) }
    logs.on(LogKind.FOOD, day, zone).takeIf { it.isNotEmpty() }?.let { add("Eaten" to "%,.0f kcal".format(it.sumOf { e -> e.value })) }
    logs.on(LogKind.WEIGHT, day, zone).lastOrNull()?.let { add("Weight" to "%.1f kg".format(it.value)) }
    logs.on(LogKind.MOOD, day, zone).lastOrNull()?.let { add("Mood" to MOODS[(it.value.toInt() - 1).coerceIn(0, 4)]) }
    logs.on(LogKind.HABIT, day, zone).filter { it.value > 0 }.takeIf { it.isNotEmpty() }?.let { add("Habits" to it.joinToString { e -> e.text.lowercase() }) }
    logs.on(LogKind.MEDICINE, day, zone).takeIf { it.isNotEmpty() }?.let { add("Medicines taken" to "${it.size}") }
    logs.on(LogKind.GLUCOSE, day, zone).lastOrNull()?.let { add("Blood sugar" to glucoseText(it.value, false)) }
    logs.on(LogKind.GUIDED, day, zone).forEach { add(it.text to "${it.value.roundToInt()} min") }
    logs.on(LogKind.BREATHE, day, zone).takeIf { it.isNotEmpty() }?.let { add("Breathing" to "${it.sumOf { e -> e.value }.roundToInt()} min") }
    logs.on(LogKind.STRENGTH, day, zone).takeIf { it.isNotEmpty() }?.let { add("Strength sets" to "${it.size}") }
}

@Composable
private fun logsOf(vm: AppViewModel): Logs { val l by vm.logs.data.collectAsStateWithLifecycle(); return l }

/** Today, kept right when the page stays open past midnight. */
@Composable
private fun today(): LocalDate { val now = rememberNow(); return remember(now / 60_000) { LocalDate.now() } }

@Composable
private fun WeekLog(title: String, color: Color, logs: Logs, today: LocalDate, goal: Double?, format: (Double) -> String, sum: (LocalDate) -> Double) {
    val dates = remember(today) { (6 downTo 0).map { today.minusDays(it.toLong()) } }
    val values = remember(logs, today) { dates.map(sum) }
    if (values.all { it == 0.0 }) return
    SectionCard {
        Title(title)
        BarChart(values, color, "Last 7 days. Touch a bar to see its value.", { "${dates[it].format(shortDay)}: ${format(values[it])}" }, { dates[it].letter() }, goal = goal)
    }
}

// ---------------------------------------------------------------- water

@Composable
internal fun WaterPage(vm: AppViewModel) {
    val logs = logsOf(vm)
    val g by vm.goals.collectAsStateWithLifecycle()
    val day = today()
    val list = logs.on(LogKind.WATER, day)
    val have = list.sumOf { it.value }
    val times = rememberTimes()
    var asking by remember { mutableStateOf(false) }
    fun add(ml: Int) = vm.logs.add(LogEntry(LogKind.WATER, System.currentTimeMillis(), ml.toDouble()))
    SectionCard {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Dial((have / g.waterMl).toFloat(), OxygenBlue, "%.2f l".format(have / 1000), "of %.1f litres".format(g.waterMl / 1000.0), if (have >= g.waterMl) "Goal reached" else "%.0f ml to go".format(g.waterMl - have), size = 150.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(150, 250, 500).forEach { ml -> FilledTonalButton(onClick = { add(ml) }, Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) { Text("+$ml ml") } }
        }
        TextButton(onClick = { asking = true }) { Text("Another amount") }
    }
    GoalCard("Daily water goal", "%.2f".format(g.waterMl / 1000.0), "litres", { vm.setWaterGoal(g.waterMl - 250) }, { vm.setWaterGoal(g.waterMl + 250) }, null)
    if (g.body.weightKg > 0) Dim("About 30 ml per kg is a common rule of thumb, for you %.1f litres including what is in tea, fruit and soup. In the heat and with sport you need more.".format(g.body.weightKg * 0.03))
    if (list.isNotEmpty()) SectionCard {
        Title("Today")
        list.asReversed().forEach { e -> EntryRow(times.clock(e.time), "", "%.0f ml".format(e.value)) { vm.logs.remove(e.id) } }
    }
    WeekLog("Water by day", OxygenBlue, logs, day, g.waterMl.toDouble(), { "%.1f litres".format(it / 1000) }) { d -> logs.on(LogKind.WATER, d).sumOf { it.value } }
    if (asking) NumberDialog("How much did you drink?", "Millilitres", "", 10.0..3000.0, whole = true, onDismiss = { asking = false }) { add(it.toInt()); asking = false }
}

// ---------------------------------------------------------------- weight

@Composable
internal fun WeightPage(vm: AppViewModel) {
    val logs = logsOf(vm)
    val g by vm.goals.collectAsStateWithLifecycle()
    val goal by vm.weightGoal.collectAsStateWithLifecycle()
    val list = logs.of(LogKind.WEIGHT)
    val last = list.lastOrNull()
    val times = rememberTimes()
    val now = rememberNow()
    var adding by remember { mutableStateOf(false) }
    var goalAsk by remember { mutableStateOf(false) }
    val kg = last?.value ?: g.body.weightKg.toDouble().takeIf { it > 0 }
    SectionCard {
        Text(last?.let { "Latest · ${times.at(it.time, now)}" } ?: "Your weight", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigValue(kg?.let { "%.1f".format(it) } ?: "--", "kg", MaterialTheme.colorScheme.onSurface)
        g.body.bmi?.let { SummaryRow("BMI", "%.1f (healthy: 18.5 to 25)".format(it)) }
        last?.value2?.let { SummaryRow("Body fat", "%.1f%%".format(it)) }
        list.lastOrNull { last != null && it.time < last.time - 25 * DAY }?.let { SummaryRow("Since ${times.day(it.time)}", "%+.1f kg".format(last!!.value - it.value)) }
        if (goal > 0 && kg != null) SummaryRow("Goal", "%.1f kg, ${if (kotlin.math.abs(kg - goal) < 0.05) "reached" else "%.1f to go".format(kotlin.math.abs(kg - goal))}".format(goal))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { adding = true }) { Text("Add") }
            OutlinedButton(onClick = { goalAsk = true }) { Text(if (goal > 0) "Change goal" else "Set a goal") }
        }
    }
    if (list.size >= 2) SectionCard {
        Title("Over time")
        val from = list.first().time
        val to = list.last().time
        val points = remember(list) { list.map { it.time to it.value } }
        TimeChart(points, StepGreen, from, to, "Touch the chart to read a value.", { "${times.day(it.first)}: %.1f kg".format(it.second) }, listOf(from to times.day(from), to to times.day(to)), y = { "%.1f".format(it) }, gap = Long.MAX_VALUE, dots = list.size < 40, line = goal.toDouble().takeIf { it > 0 })
    }
    if (list.isNotEmpty()) SectionCard {
        Title("Entries")
        list.asReversed().take(20).forEach { e -> EntryRow(times.full(e.time), e.value2?.let { "%.1f%% body fat".format(it) } ?: "", "%.1f kg".format(e.value)) { vm.logs.remove(e.id) } }
    }
    Dim("The watch can't measure body fat. Enter it if your scale shows it. Weigh yourself at the same time of day, best in the morning.")
    if (goalAsk) NumberDialog("Goal weight", "Kilograms", if (goal > 0) "%.1f".format(goal) else "", 20.0..400.0, onDismiss = { goalAsk = false }) { vm.setWeightGoal(it.toFloat()); goalAsk = false }
    if (adding) {
        var w by remember { mutableStateOf(kg?.let { "%.1f".format(it) } ?: "") }
        var fat by remember { mutableStateOf("") }
        val v = w.number()?.takeIf { it in 20.0..400.0 }
        AlertDialog(
            onDismissRequest = { adding = false }, title = { Text("Weight") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { NumberField(w, { w = it }, "Kilograms"); NumberField(fat, { fat = it }, "Body fat in %, if you know it") } },
            confirmButton = { TextButton(enabled = v != null, onClick = { vm.logWeight(v!!, fat.number()?.takeIf { it in 2.0..75.0 }); adding = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
}

// ---------------------------------------------------------------- food

private fun LogEntry.macros(): List<Int> = extra?.split(';')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 } ?: listOf(0, 0, 0)

@Composable
internal fun FoodPage(vm: AppViewModel, x: Insights?) {
    val logs = logsOf(vm)
    val goal by vm.kcalGoal.collectAsStateWithLifecycle()
    val g by vm.goals.collectAsStateWithLifecycle()
    val day = today()
    val list = logs.on(LogKind.FOOD, day)
    val eaten = list.sumOf { it.value }.roundToInt()
    val macros = list.map { it.macros() }.fold(listOf(0, 0, 0)) { a, b -> a.zip(b, Int::plus) }
    var meal by remember { mutableStateOf<Int?>(null) }
    SectionCard {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Dial(eaten / goal.toFloat(), CalorieOrange, "%,d".format(eaten), "of %,d kcal".format(goal), if (eaten <= goal) "%,d left".format(goal - eaten) else "%,d over".format(eaten - goal), size = 150.dp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { Stat("Protein", "${macros[0]} g"); Stat("Carbs", "${macros[1]} g"); Stat("Fat", "${macros[2]} g") }
        if (g.body.weightKg > 0) Dim("Protein: about %.0f to %.0f g a day suit your weight, the higher number if you train.".format(g.body.weightKg * 0.8, g.body.weightKg * 1.6))
    }
    SectionCard {
        MEALS.forEachIndexed { i, name ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val items = list.filter { it.value2?.toInt() == i }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                if (items.isNotEmpty()) Text("%.0f kcal".format(items.sumOf { it.value }), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { meal = i }) { Text("Add") }
            }
            items.forEach { e -> val m = e.macros(); EntryRow(e.text, "P ${m[0]} · C ${m[1]} · F ${m[2]} g", "%.0f".format(e.value)) { vm.logs.remove(e.id) } }
        }
    }
    val rest = g.body.restKcal
    if (rest != null && x != null) SectionCard {
        Title("Energy in and out today")
        SummaryRow("Eaten", "%,d kcal".format(eaten))
        SummaryRow("Your body at rest, whole day", "%,d kcal".format(rest))
        SummaryRow("Active, from the watch", "%,d kcal".format(x.today.kcal))
        Dim("To lose weight slowly, eat 300 to 500 kcal less than the last two together. Less than 1,200 to 1,500 a day should be discussed with a doctor.")
    }
    GoalCard("Daily calorie goal", "%,d".format(goal), "kcal", { vm.setKcalGoal(goal - 100) }, { vm.setKcalGoal(goal + 100) }, null)
    WeekLog("Eaten by day", CalorieOrange, logs, day, goal.toDouble(), { "%,.0f kcal".format(it) }) { d -> logs.on(LogKind.FOOD, d).sumOf { it.value } }
    Dim("The built-in list has rough values for usual portions. For packed food, type in what the label says.")
    meal?.let { m -> FoodDialog(logs, MEALS[m], { meal = null }) { f, n ->
        vm.logs.add(LogEntry(LogKind.FOOD, System.currentTimeMillis(), (f.kcal * n).roundToInt().toDouble(), m.toDouble(), f.name + if (n == 1.0) "" else " × ${if (n % 1 == 0.0) "%.0f".format(n) else "%.1f".format(n)}", listOf(f.protein, f.carbs, f.fat).joinToString(";") { "${(it * n).roundToInt()}" }))
        meal = null
    } }
}

@Composable
private fun FoodDialog(logs: Logs, meal: String, onDismiss: () -> Unit, onAdd: (Food, Double) -> Unit) {
    var query by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Food?>(null) }
    var portions by remember { mutableStateOf(1.0) }
    var kcal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var carbs by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    var own by remember { mutableStateOf(false) }
    // Own foods used before come first, the newest at the top.
    val mine = remember(logs) {
        val known = Foods.all.map { it.name }.toSet()
        logs.of(LogKind.FOOD).asReversed().filter { " × " !in it.text && it.text !in known }.distinctBy { it.text }.map { e -> val m = e.macros(); Food(e.text, e.value.toInt(), m[0], m[1], m[2]) }
    }
    val hits = remember(query, mine) { mine.filter { query.lowercase() in it.name.lowercase() } + Foods.search(query) }
    val f = chosen
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(f?.name ?: if (own) "Own food" else "Add to ${meal.lowercase()}") },
        text = {
            when {
                f != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { portions = (portions - 0.5).coerceAtLeast(0.5) }) { Text("−") }
                        Text("%.1f portions".format(portions), Modifier.weight(1f), textAlign = TextAlign.Center)
                        OutlinedButton(onClick = { portions = (portions + 0.5).coerceAtMost(10.0) }) { Text("+") }
                    }
                    Text("%.0f kcal".format(f.kcal * portions), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Dim("Protein %.0f g · carbs %.0f g · fat %.0f g".format(f.protein * portions, f.carbs * portions, f.fat * portions))
                }
                own -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(query, { query = it.take(40) }, label = { Text("Name") }, singleLine = true)
                    NumberField(kcal, { kcal = it }, "Calories (kcal)", whole = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NumberField(protein, { protein = it }, "Protein", Modifier.weight(1f)); NumberField(carbs, { carbs = it }, "Carbs", Modifier.weight(1f)); NumberField(fat, { fat = it }, "Fat", Modifier.weight(1f))
                    }
                }
                else -> Column {
                    OutlinedTextField(query, { query = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Search") }, singleLine = true)
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(hits) { h -> Row(Modifier.fillMaxWidth().clickable { chosen = h }.padding(vertical = 10.dp)) { Text(h.name, Modifier.weight(1f)); Text("${h.kcal}", color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                    }
                    TextButton(onClick = { own = true }) { Text("Not in the list? Enter it yourself") }
                }
            }
        },
        confirmButton = {
            if (f != null) TextButton(onClick = { onAdd(f, portions) }) { Text("Add") }
            else if (own) {
                val k = kcal.toIntOrNull()?.takeIf { it in 1..5000 }
                fun g(s: String) = s.number()?.roundToInt()?.coerceIn(0, 500) ?: 0
                TextButton(enabled = k != null && query.isNotBlank(), onClick = { onAdd(Food(query.trim().replace(" × ", " x "), k!!, g(protein), g(carbs), g(fat)), 1.0) }) { Text("Add") }
            }
        },
        dismissButton = { TextButton(onClick = { when { f != null -> chosen = null; own -> own = false; else -> onDismiss() } }) { Text(if (f != null || own) "Back" else "Cancel") } },
    )
}

// ---------------------------------------------------------------- mood and habits

@Composable
internal fun JournalPage(vm: AppViewModel, x: Insights?) {
    val logs = logsOf(vm)
    val habits by vm.habits.collectAsStateWithLifecycle()
    val today = today()
    var back by rememberSaveable { mutableIntStateOf(0) }
    val day = today.minusDays(back.toLong())
    val mood = logs.on(LogKind.MOOD, day).lastOrNull()
    val done = logs.on(LogKind.HABIT, day).associateBy { it.text }
    var editing by remember { mutableStateOf(false) }
    var note by remember(day, mood?.text) { mutableStateOf(mood?.text ?: "") }
    fun setMood(v: Int, text: String) = vm.logs.add(LogEntry(LogKind.MOOD, mood?.time ?: at(day), v.toDouble(), text = text.trim(), id = "mood-$day"))
    Choices(listOf(0, 1), back, { if (it == 0) "Today" else "Yesterday" }) { back = it }
    SectionCard {
        Title("How ${if (back == 0) "are you" else "were you"}?")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MOODS.forEachIndexed { i, w ->
                val on = mood?.value?.toInt() == i + 1
                Column(
                    Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).clickable { if (on && note.isBlank()) vm.logs.remove(mood!!.id) else setMood(i + 1, note) }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { Text(listOf("😞", "😕", "😐", "🙂", "😄")[i], fontSize = 26.sp); Text(w, fontSize = 12.sp) }
            }
        }
        if (mood != null) {
            OutlinedTextField(note, { note = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Note") })
            if (note.trim() != mood.text) TextButton(onClick = { setMood(mood.value.toInt(), note) }) { Text("Save note") }
        }
    }
    SectionCard {
        Title(if (back == 0) "What was today like?" else "What was yesterday like?")
        Dim("Say no as well. The app compares the nights after a yes with the nights after a no.")
        habits.forEach { h ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h, Modifier.weight(1f))
                Choices2(done[h]?.value?.let { it > 0 }) { yes ->
                    if (done[h]?.value?.let { it > 0 } == yes) vm.logs.remove("habit-$day-$h")
                    else vm.logs.add(LogEntry(LogKind.HABIT, done[h]?.time ?: at(day), if (yes) 1.0 else 0.0, text = h, id = "habit-$day-$h"))
                }
            }
        }
        TextButton(onClick = { editing = true }) { Text("Change the list") }
    }
    val effects = x?.effects.orEmpty()
    SectionCard {
        Title("What it does to your sleep")
        val known = effects.filter { it.known }
        if (known.isEmpty()) Text("After ${Journal.MIN_DAYS} nights with and ${Journal.MIN_DAYS} without a habit, you see here how your sleep score differs.")
        known.forEach { e ->
            val d = e.sleepDiff!!
            EntryRow(e.habit, "${e.yes} times yes, ${e.no} times no" + (e.readinessDiff?.let { " · readiness %+d".format(it) } ?: ""), "%+d".format(d), null)
        }
        if (known.isNotEmpty()) Dim("Points of the sleep score on average. A few nights can also differ by chance.")
        effects.filter { !it.known }.take(4).forEach { Dim("${it.habit}: ${it.yes} yes, ${it.no} no so far") }
    }
    if (editing) {
        var text by remember { mutableStateOf(habits.joinToString("\n")) }
        AlertDialog(
            onDismissRequest = { editing = false }, title = { Text("One habit per line") },
            text = { OutlinedTextField(text, { text = it.take(1000) }, Modifier.fillMaxWidth().heightIn(max = 320.dp)) },
            confirmButton = { TextButton(onClick = { vm.setHabits(text.lines()); editing = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { text = Journal.DEFAULT_HABITS.joinToString("\n") }) { Text("Reset") } },
        )
    }
}

@Composable
private fun Choices2(value: Boolean?, onPick: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(true to "Yes", false to "No").forEach { (v, s) ->
            androidx.compose.material3.FilterChip(selected = value == v, onClick = { onPick(v) }, label = { Text(s) })
        }
    }
}

// ---------------------------------------------------------------- medicines

@Composable
internal fun MedicinePage(vm: AppViewModel) {
    val logs = logsOf(vm)
    val list by vm.medicines.collectAsStateWithLifecycle()
    val day = today()
    val times = rememberTimes()
    var editing by remember { mutableStateOf<Medicine?>(null) }
    val taken = logs.on(LogKind.MEDICINE, day).associateBy { it.extra to it.value2?.toInt() }
    val plan = list.filter { it.on }.flatMap { m -> m.times.map { it to m } }.sortedBy { it.first }
    if (plan.isNotEmpty()) SectionCard {
        Title("Today")
        plan.forEach { (minute, m) ->
            val e = taken[m.id to minute]
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(e != null, { on -> if (on) vm.hub.takeMedicine(m.id, minute) else e?.let { vm.logs.remove(it.id) } })
                Column(Modifier.weight(1f)) { Text(m.name); Dim(listOf(m.dose, e?.let { "taken at ${times.clock(it.time)}" } ?: "").filter { it.isNotBlank() }.joinToString(" · ")) }
                Text(SleepAnalysis.clockOfMinutes(minute), fontWeight = FontWeight.SemiBold)
            }
        }
    }
    SectionCard {
        Title("Your medicines")
        if (list.isEmpty()) Text("Add a medicine or vitamin with the times you take it, and the phone reminds you. It can make the watch buzz too.")
        list.forEach { m ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { editing = m }) {
                    Text(m.name)
                    Dim(listOf(m.dose, m.times.joinToString { SleepAnalysis.clockOfMinutes(it) }).filter { it.isNotBlank() }.joinToString(" · "))
                    // How well it went in the last 7 full days, once there are any entries.
                    val week = logs.of(LogKind.MEDICINE).filter { it.extra == m.id && it.time.toDay() in day.minusDays(7)..day.minusDays(1) }.size
                    if (week > 0) Dim("Taken $week of ${m.times.size * 7} times in the last 7 days")
                }
                Switch(m.on, { on -> vm.setMedicines(list.map { if (it.id == m.id) it.copy(on = on) else it }) })
            }
        }
        Button(onClick = { editing = Medicine(UUID.randomUUID().toString(), "", "", listOf(8 * 60)) }) { Text("Add") }
    }
    Dim("The app only reminds. It doesn't know about side effects or medicines that don't go together. Ask your doctor or pharmacist about that.")
    editing?.let { start ->
        var name by remember(start) { mutableStateOf(start.name) }
        var dose by remember(start) { mutableStateOf(start.dose) }
        var at by remember(start) { mutableStateOf(start.times) }
        var pick by remember { mutableStateOf<Int?>(null) }
        val exists = list.any { it.id == start.id }
        AlertDialog(
            onDismissRequest = { editing = null }, title = { Text(if (exists) "Change" else "New medicine") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(dose, { dose = it.take(40) }, label = { Text("Dose, for example 1 tablet") }, singleLine = true)
                    at.forEachIndexed { i, t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(SleepAnalysis.clockOfMinutes(t), Modifier.weight(1f).clickable { pick = i }, fontSize = 18.sp)
                            if (at.size > 1) TextButton(onClick = { at = at.filterIndexed { j, _ -> j != i } }) { Text("Remove") }
                            TextButton(onClick = { pick = i }) { Text("Change") }
                        }
                    }
                    if (at.size < 6) TextButton(onClick = { at = (at + ((at.last() + 12 * 60) % 1440)).distinct().sorted() }) { Text("Add a time") }
                    if (exists) TextButton(onClick = { vm.setMedicines(list.filter { it.id != start.id }); editing = null }) { Text("Delete this medicine", color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    val m = start.copy(name = name.trim(), dose = dose.trim(), times = at.distinct().sorted())
                    vm.setMedicines(if (exists) list.map { if (it.id == m.id) m else it } else list + m)
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
        pick?.let { i -> TimeDialog("When?", at[i], { pick = null }) { t -> at = at.mapIndexed { j, o -> if (j == i) t else o }; pick = null } }
    }
}

// ---------------------------------------------------------------- blood sugar

private val WHEN = listOf("Fasting", "Before a meal", "2 h after a meal", "Bedtime", "Other")

@Composable
internal fun GlucosePage(vm: AppViewModel) {
    val logs = logsOf(vm)
    val mg by vm.glucoseMg.collectAsStateWithLifecycle()
    val list = logs.of(LogKind.GLUCOSE)
    val times = rememberTimes()
    val now = rememberNow()
    var adding by remember { mutableStateOf(false) }
    SectionCard {
        val l = list.lastOrNull()
        Text(l?.let { "${it.text} · ${times.at(it.time, now)}" } ?: "Blood sugar", color = MaterialTheme.colorScheme.onSurfaceVariant)
        val t = l?.let { glucoseText(it.value, mg) } ?: "-- "
        BigValue(t.substringBefore(' '), t.substringAfter(' '), MaterialTheme.colorScheme.onSurface)
        Button(onClick = { adding = true }) { Text("Add") }
        Choices(listOf(false, true), mg, { if (it) "mg/dL" else "mmol/L" }, vm::setGlucoseMg)
    }
    val recent = list.filter { it.time > now - 30 * DAY }
    if (recent.size >= 2) SectionCard {
        Title("Last 30 days")
        val points = remember(recent, mg) { recent.map { it.time to if (mg) it.value * MG else it.value } }
        TimeChart(points, SleepPurple, points.first().first, points.last().first, "Touch the chart to read a value.", { "${times.full(it.first)}: ${if (mg) "%.0f" else "%.1f"}".format(it.second) }, listOf(points.first().first to times.day(points.first().first), points.last().first to times.day(points.last().first)), y = { (if (mg) "%.0f" else "%.1f").format(it) }, gap = Long.MAX_VALUE, dots = true)
    }
    if (list.isNotEmpty()) SectionCard {
        Title("Entries")
        list.asReversed().take(30).forEach { e -> EntryRow(e.text, times.full(e.time), glucoseText(e.value, mg)) { vm.logs.remove(e.id) } }
    }
    Dim("The watch can't measure blood sugar; no watch can do that reliably. Enter what your meter shows. For adults without diabetes 3.9 to 5.5 mmol/L (70 to 99 mg/dL) fasting is normal. Your doctor sets the targets that count for you.")
    if (adding) {
        var text by remember { mutableStateOf("") }
        var kind by remember { mutableStateOf(WHEN[0]) }
        val v = text.number()?.let { if (mg) it / MG else it }?.takeIf { it in 1.0..35.0 }
        AlertDialog(
            onDismissRequest = { adding = false }, title = { Text("Blood sugar") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { NumberField(text, { text = it }, if (mg) "mg/dL" else "mmol/L"); Choices(WHEN, kind, { it }) { kind = it } } },
            confirmButton = { TextButton(enabled = v != null, onClick = { vm.logs.add(LogEntry(LogKind.GLUCOSE, System.currentTimeMillis(), v!!, text = kind)); adding = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
}

// ---------------------------------------------------------------- cycle

@Composable
internal fun CyclePage(vm: AppViewModel) {
    val logs = logsOf(vm)
    val today = today()
    val days = remember(logs) { logs.of(LogKind.PERIOD).associateBy { it.time.toDay() } }
    val c = remember(days, today) { Cycle.of(days.keys, today) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    SectionCard {
        if (c.starts.isEmpty()) Text("Tap the days of your last period in the calendar below. After two periods the app knows your own cycle length.")
        else {
            Text("Day of your cycle", color = MaterialTheme.colorScheme.onSurfaceVariant)
            BigValue(c.dayOfCycle?.toString() ?: "--", "of about ${c.length}", MaterialTheme.colorScheme.onSurface)
            c.next?.let { n -> val d = n.toEpochDay() - today.toEpochDay(); SummaryRow("Next period", if (d >= 0) "${n.format(shortDay)} (in $d days)" else "expected ${n.format(shortDay)}, ${-d} days ago") }
            c.fertile?.let { SummaryRow("Fertile days, estimated", "${it.start.format(shortDay)} to ${it.endInclusive.format(shortDay)}") }
            SummaryRow("Cycle length", "${c.length} days" + if (c.measured) "" else " (typical value)")
        }
    }
    SectionCard {
        Month(month, { month = it }, today, { d ->
            // Every tap is a step: light, medium, heavy, none.
            val flow = days[d]?.value?.toInt() ?: 0
            if (flow >= 3) vm.logs.remove("period-$d") else vm.logs.add(LogEntry(LogKind.PERIOD, d.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), flow + 1.0, id = "period-$d"))
        }) { d ->
            val flow = days[d]?.value?.toInt() ?: 0
            val expected = c.next?.let { n -> d >= n && d < n.plusDays(5) && d > today } == true
            Box(Modifier.size(36.dp).clip(CircleShape).background(when { flow > 0 -> HeartRed.copy(alpha = 0.3f + 0.23f * flow); expected -> HeartRed.copy(alpha = 0.12f); else -> Color.Transparent }), contentAlignment = Alignment.Center) {
                Text("${d.dayOfMonth}", fontWeight = if (d == today) FontWeight.Bold else null, color = if (d > today) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            }
        }
        Dim("Tap a day once for light, again for medium and heavy, and once more to clear it.")
    }
    Dim("These dates are averages and can be a week off. Don't use them for contraception. The app sends nothing from this page anywhere, also not to Health Connect. Only Android's own phone backup, if you use it, includes the app's data.")
}

// ---------------------------------------------------------------- breathing

@Composable
internal fun BreathePage(vm: AppViewModel) {
    val logs = logsOf(vm)
    val today = today()
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var minutes by rememberSaveable { mutableIntStateOf(2) }
    var running by remember { mutableStateOf(false) }
    val b = Breathing.all[kind]
    if (running) { BreatheNow(b, minutes) { done -> running = false; if (done >= 1.0) vm.logs.add(LogEntry(LogKind.BREATHE, System.currentTimeMillis(), Math.round(done * 10) / 10.0, text = b.name)) }; return }
    Breathing.all.forEachIndexed { i, o ->
        SectionCard(container = if (i == kind) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().clickable { kind = i }) {
                Text(o.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(o.text, fontSize = 13.sp)
                Dim(o.phases.mapIndexedNotNull { p, s -> if (s == 0) null else "${Breathing.PHASES[p].lowercase()} $s" }.joinToString(", ") + " seconds")
            }
        }
    }
    Choices(listOf(1, 2, 3, 5, 10), minutes, { "$it min" }) { minutes = it }
    Button(onClick = { running = true }, Modifier.fillMaxWidth()) { Text("Start") }
    val week = logs.of(LogKind.BREATHE).filter { it.time.toDay() > today.minusDays(7) }.sumOf { it.value }
    if (week > 0) Dim("%.0f minutes in the last 7 days.".format(week))
    Dim("Stop if you get dizzy, and breathe normally.")
}

@Composable
private fun BreatheNow(b: Breathing, minutes: Int, onEnd: (Double) -> Unit) {
    val view = LocalView.current
    val total = (minutes * 60.0 / b.cycle).roundToInt().coerceAtLeast(1) * b.cycle
    var ms by remember { mutableLongStateOf(0L) }
    val phase = b.at(ms / 1000.0)
    KeepAwake()
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (ms < total * 1000L) ms = withFrameMillis { it } - start
        onEnd(total / 60.0)
    }
    // A tick at every change, so it also works with closed eyes.
    LaunchedEffect(phase.first) { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
        val ring = MaterialTheme.colorScheme.surfaceVariant
        Canvas(Modifier.size(280.dp)) {
            drawCircle(ring, size.minDimension / 2)
            drawCircle(OxygenBlue, size.minDimension / 2 * (0.5f + 0.45f * phase.third))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Breathing.PHASES[phase.first], fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("${kotlin.math.ceil(phase.second).toInt()}", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
    val left = (total - ms / 1000).coerceAtLeast(0)
    Text("%d:%02d left".format(left / 60, left % 60), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedButton(onClick = { onEnd(ms / 60_000.0) }, Modifier.fillMaxWidth()) { Text("Stop") }
}

/** The screen stays on while this is shown. */
@Composable
internal fun KeepAwake() {
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
}
