package com.corewatch.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.insights.Baseline
import com.corewatch.companion.insights.DayFacts
import com.corewatch.companion.insights.DayFactsBuilder
import com.corewatch.companion.insights.Energy
import com.corewatch.companion.insights.HeartMath
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.Part
import com.corewatch.companion.insights.Scores
import com.corewatch.companion.insights.Sex
import com.corewatch.companion.insights.SignLevel
import com.corewatch.companion.insights.Wear
import com.corewatch.companion.sleep.Profile
import com.corewatch.companion.sleep.SleepAnalysis
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

// What the body is up to: readiness, energy, stress, vitals, movement, load, fitness and the plan for tonight.

internal val shortDay: DateTimeFormatter get() = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
internal fun LocalDate.letter(): String = dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())

internal fun Insights.midnight(): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

@Composable
internal fun NotMedical() = Dim("An estimate from a wrist watch, for your own interest. It can't find or rule out an illness.")

/** Bars for the last 7 days of one value. */
@Composable
internal fun WeekBars(x: Insights, title: String, color: androidx.compose.ui.graphics.Color, goal: Double? = null, format: (Double) -> String, pick: (DayFacts) -> Double?) {
    val dates = (6 downTo 0).map { x.date.minusDays(it.toLong()) }
    val by = remember(x) { x.days.associateBy { it.date } }
    val values = remember(x) { dates.map { d -> by[d]?.let(pick) } }
    if (values.all { it == null || it == 0.0 }) return
    SectionCard {
        Title(title)
        BarChart(values, color, "Last 7 days. Touch a bar to see its value.", { i -> "${dates[i].format(shortDay)}: ${values[i]?.let(format) ?: "no data"}" }, { dates[it].letter() }, y = { "%,.0f".format(it) }, goal = goal)
    }
}

// ---------------------------------------------------------------- readiness

@Composable
internal fun ReadinessPage(x: Insights, open: (String) -> Unit) {
    val r = x.readiness
    SectionCard {
        if (r == null) {
            Title("No readiness for today")
            Text("It is worked out from the night that ended this morning. Wear the watch while you sleep, and let it sync in the morning.")
        } else {
            Text("Today", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(r.word, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text("${r.score} of 100", fontWeight = FontWeight.SemiBold)
            Text(x.focus.text)
            r.pull?.let { SummaryRow(if (it.points >= 75) "Lifts it most" else "Lowers it most", it.name) }
            if (r.held) Dim("The number alone would allow more, but ${if (x.restMode.on) "you are in rest mode" else if ((x.signs.level ?: SignLevel.NONE) != SignLevel.NONE) "this morning's body signs come first" else "this week was already much harder than usual"}.")
            Dim(if (r.nights >= Baseline.TRUSTED) "Based on last night and your ${r.nights} nights before it." else "Based on last night and only ${r.nights} earlier ${if (r.nights == 1) "night" else "nights"}. From ${Baseline.TRUSTED} nights on it is surer.")
        }
    }
    if ((x.signs.level ?: SignLevel.NONE) != SignLevel.NONE) OutlinedButton(onClick = { open("signs") }) { Text("See your body signs") }
    if (r != null) SectionCard {
        Title("What it is made of")
        r.parts.forEachIndexed { i, p -> if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); BarRow(p.name, p.value, p.points / 100f, scoreTint(p.points), p.explain) }
    }
    WeekBars(x, "Readiness by day", EnergyBlue, format = { "%.0f".format(it) }) { it.readiness?.toDouble() }
    OutlinedButton(onClick = { open("plan") }) { Text("Plan tonight's sleep") }
    Dim("Google and Garmin call this readiness, WHOOP recovery and Samsung energy score. They also use heart-rate variability, which this watch can't measure, so the numbers can differ.")
    NotMedical()
}

// ---------------------------------------------------------------- load, zones, training status

@Composable
internal fun LoadPage(x: Insights) {
    val t = x.training
    SectionCard {
        Text("Effort today", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigValue("%.1f".format(x.today.effort), "of 21 · ${HeartMath.effortWord(x.today.effort)}", MaterialTheme.colorScheme.onSurface)
        Text("A good range for today is ${x.focus.effort.start.toInt()} to ${x.focus.effort.endInclusive.toInt()}.")
        Dim("Effort adds up every minute in which your heart works clearly harder than at rest. Every further point is harder to get.")
    }
    SectionCard {
        Text("Training status", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(t.status, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(t.explain)
        SummaryRow("Load, last 7 days", "%.0f".format(t.week))
        t.usual?.let { SummaryRow("Your usual week", "%.0f".format(it)) }
        t.target?.let { SummaryRow("Good range for a week", "%.0f to %.0f".format(it.start, it.endInclusive)) }
        SummaryRow("Recovery time left", if (t.recoveryHours == 0) "none" else "${t.recoveryHours} h")
    }
    SectionCard {
        BarRow("Active minutes, last 7 days", "${t.activeMinWeek} of 150", t.activeMinWeek / 150f, ActivityOrange, "The WHO advises 150 a week. A vigorous minute counts double.")
    }
    SectionCard {
        Title("Heart-rate zones today")
        val starts = HeartMath.zoneStarts(x.rest, x.maxHr)
        val most = x.today.zones.max().coerceAtLeast(1)
        x.today.zones.indices.reversed().forEach { i ->
            val range = if (i == 3) "from ${starts[i]} bpm" else "${starts[i]} to ${starts[i + 1] - 1} bpm"
            BarRow(HeartMath.ZONE_NAMES[i], "${x.today.zones[i]} min", x.today.zones[i] / most.toFloat(), ZoneTints[i], range)
        }
        Dim("From your resting rate of ${x.rest} and highest rate of ${x.maxHr} bpm. Outside workouts the watch measures only every 10 minutes, so short efforts can be missed.")
    }
    WeekBars(x, "Effort by day", ActivityOrange, format = { "%.1f of 21".format(it) }) { it.effort }
}

// ---------------------------------------------------------------- movement

@Composable
internal fun MovePage(x: Insights, stepGoal: Int, onGoal: (Int) -> Unit) {
    val times = rememberTimes()
    fun hour(h: Int) = times.clock(x.midnight() + h * 3_600_000L).replace(":00", "")
    SectionCard {
        Text("Steps today", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigValue("%,d".format(x.today.steps), "of %,d".format(stepGoal), MaterialTheme.colorScheme.onSurface)
        SummaryRow("Distance", "%.2f km".format(x.today.meters / 1000.0))
        x.burn?.let { SummaryRow("Calories burned so far", "%,d kcal".format(it.soFar)) }
        SummaryRow("Active hours", "${x.today.activeHours} of 12")
    }
    if (x.hourlySteps.any { it > 0 }) SectionCard {
        Title("Hour by hour")
        BarChart(
            x.hourlySteps.map { it.toDouble() }, ActivityOrange, "Steps in each hour. 250 make it an active hour.", { h -> "${hour(h)} to ${hour(h + 1)}: %,d steps".format(x.hourlySteps[h]) },
            { h -> if (h % 6 == 0) hour(h) else null }, goal = DayFacts.HOUR_STEPS.toDouble(),
        )
    }
    GoalCard("Daily step goal", "%,d".format(stepGoal), "steps", { onGoal(stepGoal - 1000) }, { onGoal(stepGoal + 1000) }, null)
    val usual = x.days.dropLast(1).takeLast(14).map { it.steps }.filter { it > 0 }
    if (usual.size >= 7) {
        // Garmin's auto goal: a little above what is normal for this person.
        val auto = ((usual.average() * 1.1) / 500).roundToInt() * 500
        if (auto != stepGoal && auto >= 2000) TextButton(onClick = { onGoal(auto) }) { Text("Set a goal that fits you: %,d".format(auto)) }
        Dim("Your average of the last ${usual.size} days is %,d. A goal about 10%% above that is within reach and still makes a difference.".format(usual.average().toInt()))
    }
    WeekBars(x, "Steps by day", ActivityOrange, stepGoal.toDouble(), { "%,.0f steps".format(it) }) { it.steps.toDouble() }
}

// ---------------------------------------------------------------- energy and stress

@Composable
internal fun EnergyPage(x: Insights) {
    val times = rememberTimes()
    val now = x.energy.lastOrNull()
    val start = x.midnight()
    val axis = dayAxis(start)
    SectionCard {
        Text("Energy now", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigValue(now?.level?.roundToInt()?.toString() ?: "--", "of 100 · ${now?.let { Energy.word(it.level) } ?: ""}", MaterialTheme.colorScheme.onSurface)
        SummaryRow("Charged today", "+${x.energyCharged}")
        SummaryRow("Used today", "−${x.energyDrained}")
    }
    if (x.energy.size > 1) SectionCard {
        Title("Today")
        TimeChart(
            x.energy.map { it.time to it.level }, EnergyBlue, start, start + DayFactsBuilder.DAY_MS, "Shaded: asleep. Touch the chart to read a value.",
            { "${times.clock(it.first)}: ${it.second.roundToInt()}" }, axis, lo = 0.0, hi = 100.0, shade = asleep(x),
        )
    }
    SectionCard {
        Title("How it works")
        Text("Sleep fills it, deep and REM sleep fastest. Being awake empties it slowly, effort empties it quickly. A full night after an easy day brings it back to the top.")
        Dim("Garmin calls something like this Body Battery. Without heart-rate variability the app can't see a stressful night or how well rest works for you, so take it as a rough guide.")
    }
}

/** Stretches of sleep in today's energy curve. */
internal fun asleep(x: Insights): List<LongRange> {
    val out = mutableListOf<LongRange>()
    var from: Long? = null
    x.energy.forEach { p -> if (p.asleep && from == null) from = p.time; if (!p.asleep) from?.let { out += it..p.time; from = null } }
    from?.let { out += it..x.energy.last().time }
    return out
}

@Composable
internal fun StressPage(x: Insights, open: (String) -> Unit) {
    val times = rememberTimes()
    val s = x.today.stress ?: x.stressToday.takeIf { it.isNotEmpty() }?.map { it.second }?.average()
    val start = x.midnight()
    SectionCard {
        Text("Today on average", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigValue(s?.let { "%.1f".format(it) } ?: "--", s?.let { "of 3 · ${HeartMath.stressWord(it)}" } ?: "", MaterialTheme.colorScheme.onSurface)
        if (s == null) Text("There are no samples yet from today while you were awake and sitting still.")
    }
    if (x.stressToday.size >= 2) SectionCard {
        Title("Through the day")
        TimeChart(
            x.stressToday, BodyPurple, start, start + DayFactsBuilder.DAY_MS, "Only moments at rest. Touch the chart to read a value.",
            { "${times.clock(it.first)}: %.1f, ${HeartMath.stressWord(it.second).lowercase()}".format(it.second) }, dayAxis(start), y = { "%.0f".format(it) }, lo = 0.0, hi = 3.0, dots = true,
        )
        val n = x.stressToday.size.toFloat()
        val groups = x.stressToday.groupingBy { HeartMath.stressWord(it.second) }.eachCount()
        listOf("High", "Medium", "Low", "Calm").forEach { w -> val c = groups[w] ?: 0; BarRow(w, "${(c / n * 100).roundToInt()}%", c / n, BodyPurple) }
    }
    SectionCard {
        Title("Calm down in two minutes")
        Text("Slow breathing brings the heart rate down for most people.")
        Button(onClick = { open("breathe") }) { Text("Breathing exercises") }
    }
    Dim("Worked out from how far your heart rate is above rest while you hardly move. Coffee, a meal, heat or a cold raise it too. The big apps also use heart-rate variability, which this watch can't measure.")
    NotMedical()
}

// ---------------------------------------------------------------- vitals and fitness

@Composable
internal fun VitalsPage(vm: AppViewModel, x: Insights) {
    val out = x.vitals.count { it.stands }
    val data by vm.repo.data.collectAsStateWithLifecycle()
    SectionCard {
        Title(if (x.vitals.isEmpty()) "No recent readings" else if (x.vitals.none { it.inRange != null }) "Still learning" else if (out == 0) "All in your usual range" else "$out outside your usual range")
        Text(
            when {
                x.vitals.isEmpty() -> "Wear the watch for a day and a night."
                out >= 2 -> "Several at once can mean that you are getting ill, that you trained hard, or that you slept badly. Take it easy and see how you feel."
                out == 1 -> "One value alone is often nothing. Look at it again tomorrow."
                else -> "Your newest values, next to what is normal for you over the last four weeks."
            },
        )
    }
    if (x.vitals.isNotEmpty()) SectionCard {
        x.vitals.forEachIndexed { i, v ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            fun f(d: Double) = if (v.unit == "h") Scores.hm((d * 60).roundToInt()) else "%.0f %s".format(d, v.unit)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(v.name)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when (v.inRange.takeIf { v.calibrated }) { null -> {} ; else -> { Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (v.inRange == true) GoodGreen else FairAmber)); Spacer(Modifier.width(6.dp)) } }
                        Dim(v.status + (v.usual?.let { " (${if (v.unit == "h") f(it.start) else "%.0f".format(it.start)} to ${f(it.endInclusive)}), from ${v.days} days" } ?: ""))
                    }
                    if (!v.calibrated) Dim("Not calibrated: only a hint")
                }
                Text(f(v.value), Modifier.padding(start = 12.dp), fontWeight = FontWeight.SemiBold)
            }
        }
    }
    val pace = remember(data) {
        // In a workout the watch measures the heart rate every minute.
        val sport = data.of(ReadingType.EXERCISE).map { it.time..(it.endTime ?: it.time) }
        listOf("Heart rate, outside workouts" to ReadingType.HEART_RATE, "Blood oxygen" to ReadingType.SPO2, "Blood pressure" to ReadingType.BLOOD_PRESSURE)
            .mapNotNull { (n, type) -> Wear.pace(data.of(type).takeLast(600).map { it.time }.filter { t -> sport.none { t in it } })?.let { n to it } }
    }
    if (pace.isNotEmpty()) SectionCard {
        Title("How often the watch measures")
        pace.forEach { (n, min) -> SummaryRow(n, if (min < 60) "every $min min" else "every ${Scores.hm(min)}") }
    }
    Dim("The app needs ${Baseline.MIN} earlier days before it knows your usual range. Days with the watch mostly off, and days in rest mode, are left out. Without a cuff to compare with, blood pressure from a wrist can be far off, so it never counts here. Skin temperature and breathing rate are missing, because the watch has no sensor for them.")
    NotMedical()
}

@Composable
internal fun FitnessPage(x: Insights, open: (String) -> Unit) {
    val f = x.fitness
    val b = x.goals.body
    SectionCard {
        if (f != null) {
            Text("Fitness age", color = MaterialTheme.colorScheme.onSurfaceVariant)
            BigValue("${f.fitnessAge}", if (b.age > 0) "you are ${b.age}" else "", MaterialTheme.colorScheme.onSurface)
            SummaryRow("VO₂max, estimated", "${f.vo2max.roundToInt()} ml/kg/min")
            SummaryRow("Resting heart rate", "${f.rest} bpm")
            Dim("The age at which your VO₂max is typical for ${if (b.sex == Sex.FEMALE) "women" else "men"}. Estimated without an exercise test from age, BMI, resting heart rate and activity, so it can be off by 10 to 15%.")
        } else if (b.age == 0 || b.sex == Sex.UNSET || b.bmi == null) {
            Title("Your details are missing")
            Text("Fitness age and VO₂max need your age, sex, height and weight. The app doesn't send them anywhere.")
            Button(onClick = { open("profile") }) { Text("Add details") }
        } else {
            Title("Not enough data yet")
            Text("Wear the watch for three days, also at rest.")
        }
    }
    if (x.habits.isNotEmpty()) SectionCard {
        Title("Habits for a long healthy life")
        Dim("Averages of the last 30 days.")
        x.habits.forEach { HabitBar(it) }
    }
    WeekBars(x, "Resting heart rate by day", HeartRed, format = { "%.0f bpm".format(it) }) { it.restingHr?.toDouble() }
    NotMedical()
}

@Composable
private fun HabitBar(p: Part) = BarRow(p.name, p.value, p.points / 100f, scoreTint(p.points), p.explain)

// ---------------------------------------------------------------- tonight

@Composable
internal fun PlanPage(vm: AppViewModel, x: Insights) {
    val p = x.sleepPlan
    val s by vm.reminders.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    SectionCard {
        Text("Be asleep by", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(SleepAnalysis.clockOfMinutes(p.bedMinute), fontSize = 44.sp, fontWeight = FontWeight.Bold)
        val left = x.sleepLeft
        Text(
            if (left != null) "That time has passed. If you fall asleep now, you still get ${Scores.hm(left)} before you get up at ${SleepAnalysis.clockOfMinutes(p.wakeMinute)}."
            else "That gives you ${Scores.hm(p.needMin)} before you get up at ${SleepAnalysis.clockOfMinutes(p.wakeMinute)}.",
        )
        OutlinedButton(onClick = { picking = true }) { Text("Change the time I get up") }
    }
    SectionCard {
        Title("What you need tonight")
        SummaryRow("Your sleep goal", Scores.hm(p.goalMin))
        if (p.debtMin > 0) SummaryRow("To catch up on this week", "+${p.debtMin} min")
        if (p.effortMin > 0) SummaryRow("After a hard day", "+${p.effortMin} min")
        if (p.napMin > 0) SummaryRow("You had a nap", "−${p.napMin} min")
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SummaryRow("Together", Scores.hm(p.needMin))
        Dim(if (p.weekDebtMin < 30) "You have hardly missed any sleep in the last 7 days." else "Over the last 7 days you slept ${Scores.hm(p.weekDebtMin)} less than your goal. It is best made up in small steps, not in one long night.")
    }
    SectionCard {
        SwitchRow("Remind me to wind down", "Half an hour before you should be asleep for your sleep goal.", s.bedtime) { vm.setReminders(s.copy(bedtime = it)) }
    }
    WeekBars(x, "Sleep by night", SleepPurple, x.goals.sleepMin / 60.0, { Scores.hm((it * 60).roundToInt()) }) { it.sleepMin?.div(60.0) }
    if (picking) TimeDialog("I get up at", s.wakeMinute, { picking = false }) { vm.setReminders(s.copy(wakeMinute = it)); picking = false }
}

// ---------------------------------------------------------------- about you

@Composable
internal fun AboutYouPage(vm: AppViewModel) {
    val g by vm.goals.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    val b = g.body
    SectionCard {
        SummaryRow("Age", if (b.age > 0) "${b.age}" else "--")
        SummaryRow("Sex", when (b.sex) { Sex.MALE -> "Male"; Sex.FEMALE -> "Female"; else -> "--" })
        SummaryRow("Height", if (b.heightCm > 0) "%.0f cm".format(b.heightCm) else "--")
        SummaryRow("Weight", if (b.weightKg > 0) "%.1f kg".format(b.weightKg) else "--")
        b.bmi?.let { SummaryRow("BMI", "%.1f".format(it)) }
        b.restKcal?.let { SummaryRow("Calories a day at rest", "%,d kcal".format(it)) }
        SummaryRow("Highest heart rate", "${b.maxHr} bpm" + if (b.ownMaxHr == 0) " (from your age)" else "")
        Button(onClick = { editing = true }) { Text("Edit") }
    }
    Dim("The formulas for zones, calories, VO₂max and fitness age were made for men and women separately, that's why the app asks. It doesn't send them anywhere.")
    if (editing) AboutYouDialog(vm) { editing = false }
}

@Composable
internal fun AboutYouDialog(vm: AppViewModel, onDone: () -> Unit) {
    val b = vm.goals.value.body
    var age by remember { mutableStateOf(if (b.age > 0) "${b.age}" else "") }
    var sex by remember { mutableStateOf(b.sex) }
    var height by remember { mutableStateOf(if (b.heightCm > 0) "%.0f".format(b.heightCm) else "") }
    var weight by remember { mutableStateOf(if (b.weightKg > 0) "%.1f".format(b.weightKg) else "") }
    var max by remember { mutableStateOf(if (b.ownMaxHr > 0) "${b.ownMaxHr}" else "") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("About you") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choices(listOf(Sex.FEMALE, Sex.MALE), sex, { if (it == Sex.MALE) "Male" else "Female" }) { sex = if (sex == it) Sex.UNSET else it }
                NumberField(age, { age = it }, "Age (years)", whole = true)
                NumberField(height, { height = it }, "Height (cm)")
                NumberField(weight, { weight = it }, "Weight (kg)")
                NumberField(max, { max = it }, "Highest heart rate, if you know it", whole = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.setProfile(
                    Profile(age.toIntOrNull()?.takeIf { it in 5..120 } ?: 0, (height.number() ?: 0.0).takeIf { it in 80.0..250.0 }?.toFloat() ?: 0f, (weight.number() ?: 0.0).takeIf { it in 20.0..400.0 }?.toFloat() ?: 0f),
                    sex, max.toIntOrNull()?.takeIf { it in 120..230 } ?: 0,
                )
                onDone()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

/** All of one day, for the calendar. */
@Composable
internal fun DayPage(x: Insights, day: LocalDate, vm: AppViewModel) {
    val d = x.days.firstOrNull { it.date == day }
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val data by vm.repo.data.collectAsStateWithLifecycle()
    val times = rememberTimes()
    if (d == null || !d.hasData) SectionCard { Text("The watch recorded nothing on this day.") }
    else {
        SectionCard {
            Title("Movement")
            SummaryRow("Steps", "%,d".format(d.steps) + if (d.steps >= x.goals.steps) "  ✓" else "")
            SummaryRow("Distance", "%.2f km".format(d.meters / 1000.0))
            if (d.walkMin > 0) SummaryRow("Walking", Scores.hm(d.walkMin) + if (d.briskMin > 0) ", ${d.briskMin} min brisk" else "")
            d.burn?.let { SummaryRow(if (day == x.date) "Calories burned so far" else "Calories burned", "%,d kcal".format(it)) }
            SummaryRow("Active calories, from the watch", "${d.kcal} kcal")
            SummaryRow("Active minutes", "${d.activeMin}")
            SummaryRow("Effort", "%.1f of 21".format(d.effort))
        }
        SectionCard {
            Title("Night before")
            if (d.sleepMin == null) Text("No sleep recorded.") else {
                SummaryRow("Sleep", Scores.hm(d.sleepMin) + if (d.sleepMin >= x.goals.sleepMin) "  ✓" else "")
                d.sleepScore?.let { SummaryRow("Sleep score", "$it") }
                d.readiness?.let { SummaryRow("Readiness", "$it") }
            }
            d.sri?.let { SummaryRow("Regular sleep, two weeks", "$it of 100") }
            if (d.napMin > 0) SummaryRow("Naps", Scores.hm(d.napMin))
        }
        SectionCard {
            Title("Heart and body")
            if (d.ill) SummaryRow("Rest mode", "on")
            d.signs?.let { SummaryRow("Body signs", SignLevel.entries[it.coerceIn(0, 2)].word.removeSuffix(" signs").lowercase()) }
            d.night?.let { SummaryRow("Heart rate at night", "%.0f bpm".format(it)) }
            d.restingHr?.let { SummaryRow("Resting heart rate", "$it bpm") }
            if (d.hrMin != null && d.hrMax != null) SummaryRow("Heart rate, range", "${d.hrMin} to ${d.hrMax} bpm")
            d.walkHr?.let { SummaryRow("Heart rate at walking pace", "$it bpm") }
            d.stress?.let { SummaryRow("Stress", "%.1f of 3, ${HeartMath.stressWord(it).lowercase()}".format(it)) }
            d.spo2?.let { SummaryRow("Blood oxygen", "$it%") }
            if (d.sys != null && d.dia != null) SummaryRow("Blood pressure", "${d.sys}/${d.dia}")
            d.worn?.let { w ->
                // Today isn't over yet, so its share is of the hours that have passed.
                SummaryRow("Watch worn", if (day == x.date) "$w% of the day so far" else "${(w * 0.24).roundToInt()} h")
                if (w < Wear.ENOUGH && day != x.date) Dim("Too little to count for what is usual for you.")
            }
        }
        val hr = remember(data, day) {
            val from = day.atStartOfDay(x.zone).toInstant().toEpochMilli()
            data.of(ReadingType.HEART_RATE).filter { it.time in from until from + DayFactsBuilder.DAY_MS }.map { it.time to it.value }
        }
        if (hr.size >= 3) SectionCard {
            val from = day.atStartOfDay(x.zone).toInstant().toEpochMilli()
            Title("Heart rate")
            TimeChart(hr, HeartRed, from, from + DayFactsBuilder.DAY_MS, "Touch the chart to read a value.", { "${times.clock(it.first)}: ${it.second.toInt()} bpm" }, dayAxis(from))
        }
    }
    val lines = remember(logs, day) { dayLog(logs, day, x.zone) }
    if (lines.isNotEmpty()) SectionCard {
        Title("Your notes")
        lines.forEach { (a, b) -> SummaryRow(a, b) }
    }
}
