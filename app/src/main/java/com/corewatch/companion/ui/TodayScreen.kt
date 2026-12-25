package com.corewatch.companion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AssignmentTurnedIn
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bloodtype
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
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
import com.corewatch.companion.insights.DayFactsBuilder
import com.corewatch.companion.insights.Energy
import com.corewatch.companion.insights.HeartMath
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.Scores
import com.corewatch.companion.insights.Sex
import com.corewatch.companion.sleep.SleepAnalysis
import com.corewatch.companion.train.Plans
import com.corewatch.companion.train.Routines
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private const val BODY = "Body"
private const val TRAIN = "Train"
private const val TRACK = "Track"
private const val LOOK_BACK = "Progress"

/** Everything the Today tab can open from its lists. */
private enum class Tool(val key: String, val label: String, val group: String, val icon: ImageVector, val tint: Color) {
    ENERGY("energy", "Energy", BODY, Icons.Filled.BatteryChargingFull, Color(0xFF0A84FF)),
    STRESS("stress", "Stress", BODY, Icons.Filled.Psychology, Color(0xFF7A66E0)),
    VITALS("vitals", "Vitals", BODY, Icons.Filled.MonitorHeart, Color(0xFFFF375F)),
    PLAN("plan", "Tonight's sleep", BODY, Icons.Filled.Bedtime, Color(0xFF5E5CE6)),
    FITNESS("fitness", "Fitness age", BODY, Icons.Filled.Spa, Color(0xFF2BB673)),
    CYCLE("cycle", "Cycle", BODY, Icons.Filled.EventRepeat, Color(0xFFE2435A)),

    LOAD("load", "Training load", TRAIN, Icons.Filled.TrendingUp, Color(0xFFF08A1E)),
    GUIDED("guided", "Guided workouts", TRAIN, Icons.Filled.SelfImprovement, Color(0xFF30D158)),
    PLANS("plans", "Training plans", TRAIN, Icons.Filled.DirectionsRun, Color(0xFF00A98E)),
    TIMER("timer", "Interval timer", TRAIN, Icons.Filled.Timer, Color(0xFF0A84FF)),
    STRENGTH("strength", "Strength log", TRAIN, Icons.Filled.FitnessCenter, Color(0xFF8E8E93)),
    WORKOUTS("workouts", "Your workouts", TRAIN, Icons.Filled.DirectionsWalk, Color(0xFF2BB673)),

    WATER("water", "Water", TRACK, Icons.Filled.LocalDrink, Color(0xFF2A82E4)),
    FOOD("food", "Food", TRACK, Icons.Filled.Restaurant, Color(0xFFF08A1E)),
    WEIGHT("weight", "Weight", TRACK, Icons.Filled.MonitorWeight, Color(0xFF2BB673)),
    JOURNAL("journal", "Journal", TRACK, Icons.Filled.AutoStories, Color(0xFF7A66E0)),
    MEDICINE("medicine", "Medicines", TRACK, Icons.Filled.Medication, Color(0xFF00A98E)),
    GLUCOSE("glucose", "Blood sugar", TRACK, Icons.Filled.Bloodtype, Color(0xFFE2435A)),
    BREATHE("breathe", "Breathing", TRACK, Icons.Filled.Air, Color(0xFF0A84FF)),

    TRENDS("trends", "Trends", LOOK_BACK, Icons.Filled.BarChart, Color(0xFF0A84FF)),
    CALENDAR("calendar", "Calendar", LOOK_BACK, Icons.Filled.CalendarMonth, Color(0xFFFF453A)),
    BADGES("badges", "Records and badges", LOOK_BACK, Icons.Filled.EmojiEvents, Color(0xFFFF9F0A)),
    CHALLENGES("challenges", "Challenges", LOOK_BACK, Icons.Filled.Flag, Color(0xFF30D158)),
    REPORT("report", "Report", LOOK_BACK, Icons.Filled.Description, Color(0xFF8E8E93)),
    COACH("coach", "Ask the coach", LOOK_BACK, Icons.Filled.Forum, Color(0xFF5E5CE6)),
}

/** The keys of all pages: those in the lists and those that only other pages open. */
private val PAGES = Tool.entries.map { it.key }.toSet() + setOf("readiness", "move", "profile", "session", "workout", "day", "tools")

/**
 * The Today tab: how you are, what the day is good for, and one tap to everything else. Pages are named by a key, some
 * with a value after a colon ("day:2026-12-24"). [openPage] is a page a notification or the widget asks for.
 */
@Composable
fun TodayScreen(
    vm: AppViewModel, modifier: Modifier = Modifier, openPage: String? = null, onPageOpened: () -> Unit = {}, onHealthPage: (String) -> Unit, goHome: Boolean = false, onHome: () -> Unit = {},
) {
    // The pages that are open on top of each other, joined with line breaks so they survive a restart of the activity.
    var stack by rememberSaveable { mutableStateOf("") }
    fun open(p: String) { stack = if (stack.isEmpty()) p else "$stack\n$p" }
    // Leaving a guided workout also ends its recording, or the watch would go on for hours.
    fun leave(to: String) { vm.endGuided(); stack = to }
    fun back() = leave(stack.substringBeforeLast('\n', ""))
    val page = stack.substringAfterLast('\n').ifEmpty { null }
    val scroll = rememberScrollState()
    BackHandler(enabled = page != null) { back() }
    GoHome(goHome, onHome) { if (stack.isNotEmpty()) leave("") else scroll.animateScrollTo(0) }
    LaunchedEffect(openPage) { if (openPage != null) { leave(if (openPage == com.corewatch.companion.MainActivity.PAGE_TODAY) "" else openPage); onPageOpened() } }

    val x by vm.insights.collectAsStateWithLifecycle()
    val stepGoal by vm.stepGoal.collectAsStateWithLifecycle()

    @Composable
    fun shown(title: String, content: @Composable () -> Unit) = androidx.compose.runtime.key(page) { Page(title, modifier, ::back, content = content) }

    @Composable
    fun with(title: String, content: @Composable (Insights) -> Unit) = shown(title) { x?.let { content(it) } ?: CircularProgressIndicator() }

    // A page that doesn't exist (any more) would leave the screen empty.
    fun known(p: String) = when (val key = p.substringBefore(':')) {
        "routine" -> Routines.byId(p.substringAfter(':')) != null
        "planned" -> Plans.all.any { it.id == p.substringAfter(':') }
        else -> key in PAGES
    }
    LaunchedEffect(page) { if (page != null && !known(page)) back() }

    val value = page?.substringAfter(':', "").orEmpty()
    when (page?.substringBefore(':')) {
        null -> Front(vm, x, modifier, scroll, ::open, onHealthPage)
        "readiness" -> with("Readiness") { ReadinessPage(it, ::open) }
        "load" -> with("Training load") { LoadPage(it) }
        "move" -> with("Movement") { MovePage(it, stepGoal, vm::setStepGoal) }
        "energy" -> with("Energy") { EnergyPage(it) }
        "stress" -> with("Stress") { StressPage(it, ::open) }
        "vitals" -> with("Vitals") { VitalsPage(it) }
        "fitness" -> with("Fitness age") { FitnessPage(it, ::open) }
        "plan" -> with("Tonight's sleep") { PlanPage(vm, it) }
        "profile" -> shown("About you") { AboutYouPage(vm) }
        "cycle" -> shown("Cycle") { CyclePage(vm) }
        "water" -> shown("Water") { WaterPage(vm) }
        "food" -> shown("Food") { FoodPage(vm, x) }
        "weight" -> shown("Weight") { WeightPage(vm) }
        "journal" -> shown("Journal") { JournalPage(vm, x) }
        "medicine" -> shown("Medicines") { MedicinePage(vm) }
        "glucose" -> shown("Blood sugar") { GlucosePage(vm) }
        "breathe" -> shown("Breathing") { BreathePage(vm) }
        "guided" -> shown("Guided workouts") { GuidedPage(::open) }
        "timer" -> shown("Interval timer") { TimerPage(vm) }
        "routine" -> Routines.byId(value)?.let { r -> shown(r.name) { RoutinePage(vm, r, null, 0) } }
        "plans" -> shown("Training plans") { PlansPage(vm, ::open) }
        "planned" -> Plans.all.firstOrNull { it.id == value }?.let { p -> shown(p.name) { PlanDetailPage(vm, p, ::open) } }
        "session" -> {
            val n = value.substringAfter(':').toIntOrNull() ?: 1
            Plans.all.firstOrNull { it.id == value.substringBefore(':') }?.let { p -> p.sessions.getOrNull(n - 1)?.let { r -> shown("Session $n") { RoutinePage(vm, r, p.id, n) } } }
        }
        "strength" -> shown("Strength log") { StrengthPage(vm) }
        "workouts" -> with("Your workouts") { WorkoutListPage(vm, it, ::open) }
        "workout" -> with("Workout") { WorkoutPageOf(vm, it, value) }
        "trends" -> with("Trends") { TrendsPage(vm, it) }
        "calendar" -> with("Calendar") { CalendarPage(it, ::open) }
        "day" -> { val d = LocalDate.parse(value); with(d.format(shortDay)) { DayPage(it, d, vm) } }
        "badges" -> with("Records and badges") { BadgesPage(it) }
        "challenges" -> with("Challenges") { ChallengesPage(it) }
        "report" -> with("Report") { ReportPage(vm, it) }
        "coach" -> with("Ask the coach") { CoachPage(it) }
        "tools" -> shown("What to show") { ToolsPage(vm) }
        else -> LaunchedEffect(page) { back() }
    }
}

/** The cycle page is offered to everyone who didn't say that they are male. Any row can be switched on or off. */
private fun visible(t: Tool, hidden: Set<String>, sex: Sex) = if (t == Tool.CYCLE && sex == Sex.MALE) "+cycle" in hidden else t.key !in hidden

@Composable
private fun Front(vm: AppViewModel, x: Insights?, modifier: Modifier, scroll: androidx.compose.foundation.ScrollState, open: (String) -> Unit, onHealthPage: (String) -> Unit) {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val hidden by vm.hiddenTools.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val medicines by vm.medicines.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Today", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text((x?.date ?: LocalDate.now()).format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.IconButton(onClick = { open("profile") }) { Icon(Icons.Filled.Person, "About you", tint = MaterialTheme.colorScheme.primary) }
        }
        if (x == null) {
            SectionCard { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { CircularProgressIndicator(); Text("Working out your numbers…") } }
        } else {
            val r = x.readiness
            SectionCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Dial((r?.score ?: 0) / 100f, EnergyBlue, r?.score?.toString() ?: "--", "Readiness", r?.word ?: "No night yet") { open("readiness") }
                    Dial((x.today.effort / 21).toFloat(), CalorieOrange, "%.1f".format(x.today.effort), "Effort", "Aim for ${x.focus.effort.start.toInt()}–${x.focus.effort.endInclusive.toInt()}") { open("load") }
                    val s = x.today.sleepScore
                    Dial((s ?: 0) / 100f, SleepPurple, s?.toString() ?: "--", "Sleep", x.today.sleepMin?.let { Scores.hm(it) } ?: "No night yet") { onHealthPage("sleepreport") }
                }
            }
            SectionCard {
                Text(x.focus.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(x.focus.text)
                x.focus.tips.forEach { t ->
                    Row(Modifier.fillMaxWidth().then(t.page?.let { p -> Modifier.clickable { open(p) } } ?: Modifier).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.text, Modifier.weight(1f), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (t.page != null) Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            QuickLog(vm, open)
            val steps = x.today.steps
            SectionCard {
                Row(Modifier.clickable { open("move") }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Steps", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                        Row(verticalAlignment = Alignment.Bottom) { Text("%,d".format(steps), fontSize = 26.sp, fontWeight = FontWeight.Bold); Text(" of %,d".format(x.goals.steps), Modifier.padding(bottom = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Icon(Icons.Filled.ChevronRight, "Movement", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val times = rememberTimes()
                fun hour(h: Int) = times.clock(x.midnight() + h * 3_600_000L).replace(":00", "")
                BarChart(x.hourlySteps.map { it.toDouble() }, StepGreen, "${x.today.activeHours} active hours of 12, %.1f km".format(x.today.meters / 1000.0), { h -> "${hour(h)} to ${hour(h + 1)}: %,d steps".format(x.hourlySteps[h]) }, { h -> if (h % 6 == 0) hour(h) else null }, height = 90.dp)
            }
            x.energy.lastOrNull()?.let { e ->
                SectionCard {
                    Row(Modifier.clickable { open("energy") }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Energy", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                            Row(verticalAlignment = Alignment.Bottom) { Text("${e.level.roundToInt()}", fontSize = 26.sp, fontWeight = FontWeight.Bold); Text(" of 100 · ${Energy.word(e.level)}", Modifier.padding(bottom = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        Icon(Icons.Filled.ChevronRight, "Energy", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (x.energy.size > 1) {
                        val times = rememberTimes()
                        TimeChart(x.energy.map { it.time to it.level }, EnergyBlue, x.midnight(), x.midnight() + DayFactsBuilder.DAY_MS, "+${x.energyCharged} charged, −${x.energyDrained} used", { "${times.clock(it.first)}: ${it.second.roundToInt()}" }, dayAxis(x.midnight()), lo = 0.0, hi = 100.0, height = 110.dp, shade = asleep(x))
                    }
                }
            }
        }
        listOf(BODY, TRAIN, TRACK, LOOK_BACK).forEach { g ->
            val rows = Tool.entries.filter { it.group == g && visible(it, hidden, goals.body.sex) }
            if (rows.isNotEmpty()) {
                Text(g, Modifier.padding(top = 4.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                SettingGroup(rows.map { t -> SettingRow(t.label, status(t, x, logs, medicines), t.icon, t.tint) { open(t.key) } })
            }
        }
        TextButton(onClick = { open("tools") }) { Text("Choose what to show") }
        Dim("Scores are estimates from a wrist watch. They are not medical advice.")
        Spacer(Modifier.height(8.dp))
    }
}

/** The line under a row's name: the most useful thing to know without opening it. */
private fun status(t: Tool, x: Insights?, logs: Logs, medicines: List<Medicine>): String? {
    val today = x?.date ?: LocalDate.now()
    val zone = java.time.ZoneId.systemDefault()
    return when (t) {
        Tool.ENERGY -> x?.energy?.lastOrNull()?.let { "${it.level.roundToInt()} of 100, ${Energy.word(it.level).lowercase()}" }
        Tool.STRESS -> x?.today?.stress?.let { "%.1f of 3, ${HeartMath.stressWord(it).lowercase()}".format(it) } ?: "Not enough samples yet today"
        Tool.VITALS -> x?.vitals?.let { v -> val out = v.count { it.inRange == false }; if (v.isEmpty()) "No recent readings" else if (v.none { it.inRange != null }) "Learning your usual range" else if (out == 0) "All in your usual range" else "$out outside your usual range" }
        Tool.PLAN -> x?.sleepLeft?.let { "Past your bedtime, ${Scores.hm(it)} left" } ?: x?.sleepPlan?.let { "Asleep by ${SleepAnalysis.clockOfMinutes(it.bedMinute)} for ${Scores.hm(it.needMin)}" }
        Tool.FITNESS -> x?.fitness?.let { "${it.fitnessAge}, VO₂max about ${it.vo2max.roundToInt()}" } ?: "Needs your details"
        Tool.CYCLE -> logs.of(LogKind.PERIOD).takeIf { it.isNotEmpty() }?.let { l -> Cycle.of(l.map { it.time.toDay(zone) }, today).next?.let { "Next period about ${it.format(shortDay)}" } } ?: "Period calendar and prediction"
        Tool.LOAD -> x?.training?.let { "${it.status}, ${it.activeMinWeek} active minutes this week" }
        Tool.GUIDED -> "${Routines.all.size} workouts without equipment"
        Tool.PLANS -> logs.of(LogKind.PLAN).lastOrNull()?.let { l -> Plans.all.firstOrNull { it.id == l.extra }?.let { p -> "${p.name}: ${logs.of(LogKind.PLAN).count { it.extra == p.id }} of ${p.sessions.size} done" } } ?: "Run 5 km, strength, flexibility"
        Tool.TIMER -> "Work, rest and rounds as you like"
        Tool.STRENGTH -> logs.on(LogKind.STRENGTH, today, zone).size.let { if (it > 0) "$it sets today" else "Sets, weights and your best lifts" }
        Tool.WORKOUTS -> x?.let { i -> "${i.days.takeLast(30).sumOf { it.workouts }} in the last 30 days" }
        Tool.WATER -> "%.1f of %.1f litres".format(logs.on(LogKind.WATER, today, zone).sumOf { it.value } / 1000, (x?.goals?.waterMl ?: 2000) / 1000.0)
        Tool.FOOD -> logs.on(LogKind.FOOD, today, zone).takeIf { it.isNotEmpty() }?.let { "%,.0f kcal today".format(it.sumOf { e -> e.value }) } ?: "Calories, protein, carbs and fat"
        Tool.WEIGHT -> logs.latest(LogKind.WEIGHT)?.let { "%.1f kg".format(it.value) } ?: "Weight, body fat and goal"
        Tool.JOURNAL -> logs.on(LogKind.MOOD, today, zone).lastOrNull()?.let { "Today: ${MOODS[(it.value.toInt() - 1).coerceIn(0, 4)].lowercase()}" } ?: "Mood, habits and what they do to your sleep"
        Tool.MEDICINE -> medicines.filter { it.on }.sumOf { it.times.size }.let { n -> if (n == 0) "Reminders for medicines and vitamins" else "${logs.on(LogKind.MEDICINE, today, zone).size} of $n taken today" }
        Tool.GLUCOSE -> logs.latest(LogKind.GLUCOSE)?.let { glucoseText(it.value, false) } ?: "Readings from your meter"
        Tool.BREATHE -> logs.on(LogKind.BREATHE, today, zone).takeIf { it.isNotEmpty() }?.let { "%.0f min today".format(it.sumOf { e -> e.value }) } ?: "Calm down or fall asleep"
        Tool.TRENDS -> "Week, month, 3 months and year"
        Tool.CALENDAR -> "Every day at a glance"
        Tool.BADGES -> x?.badges?.let { b -> "${b.count { it.earned != null }} of ${b.size} badges" }
        Tool.CHALLENGES -> x?.challenges?.let { c -> "${c.count { it.done }} of ${c.size} done" }
        Tool.REPORT -> "Week or month, also as PDF"
        Tool.COACH -> "Should I train today? How was my week?"
    }
}

/** One tap for what is written down most often. */
@Composable
private fun QuickLog(vm: AppViewModel, open: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip({ vm.logs.add(LogEntry(LogKind.WATER, System.currentTimeMillis(), 250.0)); vm.hub.say("250 ml of water added") }, { Text("250 ml") }, leadingIcon = { Icon(Icons.Filled.LocalDrink, "Add water", tint = OxygenBlue) })
        AssistChip({ open("food") }, { Text("Food") }, leadingIcon = { Icon(Icons.Filled.Restaurant, null, tint = CalorieOrange) })
        AssistChip({ open("journal") }, { Text("Mood") }, leadingIcon = { Icon(Icons.Filled.AssignmentTurnedIn, null, tint = SleepPurple) })
        AssistChip({ open("breathe") }, { Text("Breathe") }, leadingIcon = { Icon(Icons.Filled.Air, null, tint = EnergyBlue) })
        AssistChip({ open("weight") }, { Text("Weight") }, leadingIcon = { Icon(Icons.Filled.MonitorWeight, null, tint = StepGreen) })
    }
}

@Composable
private fun ToolsPage(vm: AppViewModel) {
    val hidden by vm.hiddenTools.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.material3.OutlinedButton(onClick = { com.corewatch.companion.widget.TodayWidget.offer(context) }) { Text("Add a widget to the home screen") }
    Dim("What you switch off disappears from the Today tab. Nothing is deleted.")
    listOf(BODY, TRAIN, TRACK, LOOK_BACK).forEach { g ->
        SectionCard {
            Title(g)
            Tool.entries.filter { it.group == g }.forEach { t ->
                val on = visible(t, hidden, goals.body.sex)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.label, Modifier.weight(1f))
                    androidx.compose.material3.Switch(on, { want -> vm.setHiddenTools(if (want) hidden - t.key + (if (t == Tool.CYCLE) setOf("+cycle") else emptySet()) else hidden + t.key - "+cycle") })
                }
            }
        }
    }
}
