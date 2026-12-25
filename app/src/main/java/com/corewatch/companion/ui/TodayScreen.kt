package com.corewatch.companion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Apps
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
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.corewatch.companion.insights.Baseline
import com.corewatch.companion.insights.Cycle
import com.corewatch.companion.insights.DayFactsBuilder
import com.corewatch.companion.insights.Energy
import com.corewatch.companion.insights.Headlines
import com.corewatch.companion.insights.HeartMath
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.RestMode
import com.corewatch.companion.insights.Scores
import com.corewatch.companion.insights.Sex
import com.corewatch.companion.insights.SignLevel
import com.corewatch.companion.sleep.SleepAnalysis
import com.corewatch.companion.sleep.SleepRegularity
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
    SIGNS("signs", "Body signs", BODY, Icons.Filled.HealthAndSafety, HeartRed),
    REGULAR("regular", "Regular sleep", BODY, Icons.Filled.Schedule, SleepPurple),
    BURN("burn", "Calories burned", BODY, Icons.Filled.LocalFireDepartment, ActivityOrange),
    ENERGY("energy", "Energy", BODY, Icons.Filled.BatteryChargingFull, EnergyBlue),
    STRESS("stress", "Stress", BODY, Icons.Filled.Psychology, BodyPurple),
    VITALS("vitals", "Vitals", BODY, Icons.Filled.MonitorHeart, HeartRed),
    PLAN("plan", "Tonight's sleep", BODY, Icons.Filled.Bedtime, SleepPurple),
    FITNESS("fitness", "Fitness age", BODY, Icons.Filled.Spa, FoodGreen),
    CYCLE("cycle", "Cycle", BODY, Icons.Filled.EventRepeat, HeartRed),

    WALKING("walking", "Walking", TRAIN, Icons.Filled.Hiking, ActivityOrange),
    LOAD("load", "Training load", TRAIN, Icons.Filled.TrendingUp, ActivityOrange),
    GUIDED("guided", "Guided workouts", TRAIN, Icons.Filled.SelfImprovement, ActivityOrange),
    PLANS("plans", "Training plans", TRAIN, Icons.Filled.DirectionsRun, ActivityOrange),
    TIMER("timer", "Interval timer", TRAIN, Icons.Filled.Timer, BadgeGold),
    STRENGTH("strength", "Strength log", TRAIN, Icons.Filled.FitnessCenter, Color(0xFF8E8E93)),
    WORKOUTS("workouts", "Your workouts", TRAIN, Icons.Filled.DirectionsWalk, ActivityOrange),

    WATER("water", "Water", TRACK, Icons.Filled.LocalDrink, OxygenBlue),
    FOOD("food", "Food", TRACK, Icons.Filled.Restaurant, FoodGreen),
    WEIGHT("weight", "Weight", TRACK, Icons.Filled.MonitorWeight, BodyPurple),
    MEASURES("measures", "Body measurements", TRACK, Icons.Filled.Straighten, BadgeGold),
    FASTING("fasting", "Fasting", TRACK, Icons.Filled.Timelapse, BadgeGold),
    JOURNAL("journal", "Journal", TRACK, Icons.Filled.AutoStories, SleepPurple),
    MEDICINE("medicine", "Medicines", TRACK, Icons.Filled.Medication, OxygenBlue),
    GLUCOSE("glucose", "Blood sugar", TRACK, Icons.Filled.Bloodtype, HeartRed),
    BREATHE("breathe", "Breathing", TRACK, Icons.Filled.Air, EnergyBlue),

    TRENDS("trends", "Trends", LOOK_BACK, Icons.Filled.BarChart, EnergyBlue),
    CALENDAR("calendar", "Calendar", LOOK_BACK, Icons.Filled.CalendarMonth, PoorRed),
    BADGES("badges", "Records and badges", LOOK_BACK, Icons.Filled.EmojiEvents, BadgeGold),
    CHALLENGES("challenges", "Challenges", LOOK_BACK, Icons.Filled.Flag, FoodGreen),
    REPORT("report", "Report", LOOK_BACK, Icons.Filled.Description, Color(0xFF8E8E93)),
    COACH("coach", "Ask the coach", LOOK_BACK, Icons.Filled.Forum, SleepPurple),
}

/** The keys of all pages: those in the lists and those that only other pages open. */
private val PAGES = Tool.entries.map { it.key }.toSet() + setOf("readiness", "move", "profile", "session", "workout", "day", "tools", "all", "weighing", "weighings", "compare", "scale", "people", "person")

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
    LaunchedEffect(page) {
        if (page == null) return@LaunchedEffect
        if (!known(page)) back() else page.substringBefore(':').let { key -> if (Tool.entries.any { it.key == key }) vm.usedTool(key) }
    }

    val value = page?.substringAfter(':', "").orEmpty()
    when (page?.substringBefore(':')) {
        null -> Front(vm, x, modifier, scroll, ::open, onHealthPage)
        "readiness" -> with("Readiness") { ReadinessPage(it, ::open) }
        "walking" -> with("Walking") { WalkingPage(vm, it, ::open) }
        "burn" -> with("Calories burned") { BurnPage(vm, it, ::open) }
        "load" -> with("Training load") { LoadPage(it) }
        "move" -> with("Movement") { MovePage(it, stepGoal, vm::setStepGoal) }
        "energy" -> with("Energy") { EnergyPage(it) }
        "stress" -> with("Stress") { StressPage(it, ::open) }
        "vitals" -> with("Vitals") { VitalsPage(vm, it) }
        "signs" -> with("Body signs") { SignsPage(vm, it) }
        "regular" -> with("Regular sleep") { RegularPage(vm, it) }
        "fitness" -> with("Fitness age") { FitnessPage(it, ::open) }
        "plan" -> with("Tonight's sleep") { PlanPage(vm, it) }
        "profile" -> shown("About you") { AboutYouPage(vm) }
        "cycle" -> shown("Cycle") { CyclePage(vm) }
        "water" -> shown("Water") { WaterPage(vm) }
        "food" -> shown("Food") { FoodPage(vm, x) }
        "weight" -> shown("Weight") { WeightPage(vm, ::open) }
        "weighing" -> shown("Your body") { WeighingPage(vm, value, ::open, ::back) }
        "weighings" -> shown("All weights") { WeighingsPage(vm, ::open) }
        "compare" -> shown("Compare") { ComparePage(vm) }
        "scale" -> shown("Your scale") { ScalePage(vm) }
        "people" -> shown("Others on this scale") { PeoplePage(vm, ::open) }
        "person" -> { val people by vm.hub.people.collectAsStateWithLifecycle(); shown(people.firstOrNull { it.id == value }?.name ?: "Removed") { PersonPage(vm, value, ::open, ::back) } }
        "measures" -> shown("Body measurements") { MeasuresPage(vm, ::open) }
        "fasting" -> shown("Fasting") { FastingPage(vm) }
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
        "workout" -> with("Workout") { WorkoutPageOf(vm, it, value, ::open) }
        "trends" -> with("Trends") { TrendsPage(vm, it, value) }
        "calendar" -> with("Calendar") { CalendarPage(it, ::open) }
        "day" -> { val d = LocalDate.parse(value); with(d.format(shortDay)) { DayPage(it, d, vm) } }
        "badges" -> with("Records and badges") { BadgesPage(it) }
        "challenges" -> with("Challenges") { ChallengesPage(it) }
        "report" -> with("Report") { ReportPage(vm, it) }
        "coach" -> with("Ask the coach") { CoachPage(it) }
        "all" -> shown("All tools") { AllToolsPage(vm, x, ::open) }
        "tools" -> shown("What to show") { ToolsPage(vm) }
        else -> LaunchedEffect(page) { back() }
    }
}

/** The cycle page is offered to everyone who didn't say that they are male. Any row can be switched on or off. */
private fun visible(t: Tool, hidden: Set<String>, sex: Sex) = if (t == Tool.CYCLE && sex == Sex.MALE) "+cycle" in hidden else t.key !in hidden

/** How long a page stays on the Today tab after it was last used. */
private const val USED_DAYS = 30L

/** The pages that were opened, or that something was written down for, in the last 30 days. The rest waits under "All tools". */
private fun inUse(used: Map<String, String>, logs: Logs, x: Insights?, medicines: List<Medicine>, today: LocalDate): Set<String> {
    val from = today.minusDays(USED_DAYS)
    val since = from.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    fun logged(vararg k: LogKind) = k.any { (logs.latest(it)?.time ?: 0L) >= since }
    return buildSet {
        addAll(used.filterValues { it >= from.toString() }.keys)
        if (logged(LogKind.WATER)) add(Tool.WATER.key)
        if (logged(LogKind.FOOD)) add(Tool.FOOD.key)
        if (logged(LogKind.WEIGHT)) add(Tool.WEIGHT.key)
        if (logged(LogKind.MEASURE)) add(Tool.MEASURES.key)
        if (logged(LogKind.FAST)) add(Tool.FASTING.key)
        if (logged(LogKind.MOOD, LogKind.HABIT)) add(Tool.JOURNAL.key)
        if (logged(LogKind.GLUCOSE)) add(Tool.GLUCOSE.key)
        if (logged(LogKind.BREATHE)) add(Tool.BREATHE.key)
        if (logged(LogKind.STRENGTH)) add(Tool.STRENGTH.key)
        if (logged(LogKind.GUIDED)) add(Tool.GUIDED.key)
        if (logged(LogKind.PLAN)) add(Tool.PLANS.key)
        if (logged(LogKind.PERIOD)) add(Tool.CYCLE.key)
        if (medicines.any { it.on }) add(Tool.MEDICINE.key)
        if (x != null && x.days.any { it.workouts > 0 && it.date >= from }) add(Tool.WORKOUTS.key)
    }
}

@Composable
private fun ToolLists(tools: List<Tool>, x: Insights?, logs: Logs, medicines: List<Medicine>, open: (String) -> Unit) = listOf(BODY, TRAIN, TRACK, LOOK_BACK).forEach { g ->
    val rows = tools.filter { it.group == g }
    if (rows.isNotEmpty()) {
        Text(g, Modifier.padding(top = 4.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        SettingGroup(rows.map { t -> SettingRow(t.label, status(t, x, logs, medicines), t.icon, t.tint) { open(t.key) } })
    }
}

/** A line that opens a page when it has one. */
@Composable
private fun LinkRow(text: String, page: String?, open: (String) -> Unit, dot: Color? = null, dim: Boolean = false) {
    Row(Modifier.fillMaxWidth().then(page?.let { p -> Modifier.clickable { open(p) } } ?: Modifier).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (dot != null) { Box(Modifier.size(8.dp).background(dot, CircleShape)); Spacer(Modifier.width(10.dp)) }
        Text(text, Modifier.weight(1f), fontSize = if (dim) 14.sp else 15.sp, color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
        if (page != null) Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Rest mode, or body signs worth knowing. Nothing on an ordinary day. */
@Composable
private fun StateCard(vm: AppViewModel, x: Insights, resting: Boolean, open: (String) -> Unit) {
    val level = x.signs.level ?: SignLevel.NONE
    if (resting) SectionCard {
        CardTitle(Icons.Filled.HealthAndSafety, HeartRed, "Rest mode is on")
        if (x.restMode.ask) Text("Your last two nights were back to normal. Do you feel well again?")
        else Text("Your step goal, reminders to move, challenges and plans wait for you.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.setResting(false) }) { Text("End rest mode") }
            TextButton(onClick = { open("signs") }) { Text("Body signs") }
        }
    } else if (level != SignLevel.NONE) SectionCard {
        Column(Modifier.fillMaxWidth().clickable { open("signs") }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(level.word, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = ink(level.tint()))
            x.signs.reasons.forEach { Text(it, fontSize = 15.sp) }
            if (x.causes.isNotEmpty()) Dim("This can do the same: ${x.causes.joinToString(", ") { it.replaceFirstChar(Char::lowercase) }}.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (level == SignLevel.MAJOR) OutlinedButton(onClick = { vm.setResting(true) }) { Text("I'm ill: rest mode") }
            TextButton(onClick = { open("signs") }) { Text("What this means") }
        }
    }
}

@Composable
private fun Front(vm: AppViewModel, x: Insights?, modifier: Modifier, scroll: androidx.compose.foundation.ScrollState, open: (String) -> Unit, onHealthPage: (String) -> Unit) {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val hidden by vm.hiddenTools.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val medicines by vm.medicines.collectAsStateWithLifecycle()
    val used by vm.toolsUsed.collectAsStateWithLifecycle()
    val seen by vm.headlinesSeen.collectAsStateWithLifecycle()
    val battery by vm.battery.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Today", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text((x?.date ?: LocalDate.now()).format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PersonButton { open("profile") }
        }
        if (x == null) {
            SectionCard { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { CircularProgressIndicator(); Text("Working out your numbers…") } }
        } else {
            val r = x.readiness
            // Straight from the log, so a switch answers at once and not only when all numbers are worked out again.
            val resting = remember(logs, x.date) { RestMode.on(logs, x.date, x.zone) }
            SectionCard {
                Text(x.focus.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(x.focus.text)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Dial((r?.score ?: 0) / 100f, EnergyBlue, r?.word ?: "--", "Readiness", r?.let { "${it.score} of 100" } ?: "No night yet") { open("readiness") }
                    Dial((x.today.effort / 21).toFloat(), ActivityOrange, "%.1f".format(x.today.effort), "Effort", "Aim for ${x.focus.effort.start.toInt()}–${x.focus.effort.endInclusive.toInt()}") { open("load") }
                    val s = x.today.sleepScore
                    Dial((s ?: 0) / 100f, SleepPurple, s?.toString() ?: "--", "Sleep", x.today.sleepMin?.let { Scores.hm(it) } ?: "No night yet") { onHealthPage("sleepreport") }
                }
            }
            StateCard(vm, x, resting, open)
            if (Tool.WALKING.key !in hidden) WalkingCard(vm, x, open)
            if (Tool.BURN.key !in hidden) BurnCard(x, open)
            val news = remember(x, seen) { Headlines.pick(x.headlines, seen, x.date) }
            LaunchedEffect(news.map { it.id }, x.date) { if (news.isNotEmpty()) vm.sawHeadlines(news.map { it.id }, x.date) }
            if (news.isNotEmpty()) SectionCard {
                Title("What stands out")
                news.forEach { h -> LinkRow(h.text, h.page, open, when (h.good) { true -> GoodGreen; false -> FairAmber; null -> MaterialTheme.colorScheme.outline }) }
            }
            val charge = remember(battery, x) { vm.hub.reminders.chargeNow() }
            if (charge || x.focus.tips.isNotEmpty()) SectionCard {
                Title("For today")
                if (charge) LinkRow("Charge the watch now, for about 30 minutes. At ${battery ?: vm.hub.prefs.lastBattery}% it won't last the night.", null, open, dim = true)
                x.focus.tips.forEach { LinkRow(it.text, it.page, open, dim = true) }
            }
            QuickLog(vm, open)
            val steps = x.today.steps
            SectionCard {
                Row(Modifier.clickable { open("move") }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        CardTitle(Icons.Filled.DirectionsWalk, ActivityOrange, "Steps")
                        Row(verticalAlignment = Alignment.Bottom) { Text("%,d".format(steps), fontSize = 26.sp, fontWeight = FontWeight.Bold); Text(if (resting) " · goal paused" else " of %,d".format(x.goals.steps), Modifier.padding(bottom = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Dim("${x.today.activeHours} of 12 hours active, %.1f km".format(x.today.meters / 1000.0))
                    }
                    Icon(Icons.Filled.ChevronRight, "Movement", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            x.energy.lastOrNull()?.let { e ->
                SectionCard {
                    Row(Modifier.clickable { open("energy") }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            CardTitle(Icons.Filled.BatteryChargingFull, EnergyBlue, "Energy")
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
        val today = x?.date ?: LocalDate.now()
        val recent = remember(used, logs, x, medicines, today) { inUse(used, logs, x, medicines, today) }
        val (near, far) = Tool.entries.filter { visible(it, hidden, goals.body.sex) }.partition { it.key in recent }
        ToolLists(near, x, logs, medicines, open)
        Spacer(Modifier.height(2.dp))
        SettingGroup(listOf(SettingRow("All tools", if (far.isEmpty()) "Everything the app can do" else "${far.size} more: " + far.take(3).joinToString { it.label.lowercase() } + if (far.size > 3) " …" else "", Icons.Filled.Apps, Color(0xFF8E8E93)) { open("all") }))
        Dim("Scores are estimates from a wrist watch. They are not medical advice.")
        Spacer(Modifier.height(8.dp))
    }
}

/** The line under a row's name: the most useful thing to know without opening it. */
private fun status(t: Tool, x: Insights?, logs: Logs, medicines: List<Medicine>): String? {
    val today = x?.date ?: LocalDate.now()
    val zone = java.time.ZoneId.systemDefault()
    return when (t) {
        Tool.SIGNS -> x?.signs?.let { s -> s.level?.word ?: if (s.usual == null) "Learning, ${s.nights} of ${Baseline.MIN} nights" else "Not enough of last night to say" }
        Tool.REGULAR -> x?.let { i -> i.regular?.let { "${it.index} of 100, ${it.word.lowercase()}" } ?: "Learning, ${i.regularity.days} of ${SleepRegularity.MIN_DAYS} days" }
        Tool.ENERGY -> x?.energy?.lastOrNull()?.let { "${it.level.roundToInt()} of 100, ${Energy.word(it.level).lowercase()}" }
        Tool.STRESS -> x?.today?.stress?.let { "%.1f of 3, ${HeartMath.stressWord(it).lowercase()}".format(it) } ?: "Not enough samples yet today"
        Tool.VITALS -> x?.vitals?.let { v -> val out = v.count { it.stands }; if (v.isEmpty()) "No recent readings" else if (v.none { it.inRange != null }) "Learning your usual range" else if (out == 0) "All in your usual range" else "$out outside your usual range" }
        Tool.PLAN -> x?.sleepLeft?.let { "Past your bedtime, ${Scores.hm(it)} left" } ?: x?.sleepPlan?.let { "Asleep by ${SleepAnalysis.clockOfMinutes(it.bedMinute)} for ${Scores.hm(it.needMin)}" }
        Tool.FITNESS -> x?.fitness?.let { "${it.fitnessAge}, VO₂max about ${it.vo2max.roundToInt()}" } ?: "Needs your details"
        Tool.CYCLE -> logs.of(LogKind.PERIOD).takeIf { it.isNotEmpty() }?.let { l -> Cycle.of(l.map { it.time.toDay(zone) }, today).next?.let { "Next period about ${it.format(shortDay)}" } } ?: "Period calendar and prediction"
        Tool.WALKING -> x?.walking?.let { k -> if (k.walks.isEmpty()) "Pace, heart rate and trend of your walks" else "${Scores.hm(k.week.minutes)} in 7 days, ${k.week.brisk} min brisk" }
        Tool.BURN -> x?.let { i -> i.burn?.let { "%,d kcal so far, ${it.average} an hour".format(it.soFar) } ?: "Needs your details" }
        Tool.LOAD -> x?.training?.let { "${it.status}, ${it.activeMinWeek} active minutes this week" }
        Tool.GUIDED -> "${Routines.all.size} workouts without equipment"
        Tool.PLANS -> logs.of(LogKind.PLAN).lastOrNull()?.let { l -> Plans.all.firstOrNull { it.id == l.extra }?.let { p -> "${p.name}: ${logs.of(LogKind.PLAN).count { it.extra == p.id }} of ${p.sessions.size} done" } } ?: "Run 5 km, strength, flexibility"
        Tool.TIMER -> "Work, rest and rounds as you like"
        Tool.STRENGTH -> logs.on(LogKind.STRENGTH, today, zone).size.let { if (it > 0) "$it sets today" else "Sets, weights and your best lifts" }
        Tool.WORKOUTS -> x?.let { i -> "${i.days.takeLast(30).sumOf { it.workouts }} in the last 30 days" }
        Tool.WATER -> "%.1f of %.1f litres".format(logs.on(LogKind.WATER, today, zone).sumOf { it.value } / 1000, (x?.goals?.waterMl ?: 2000) / 1000.0)
        Tool.FOOD -> logs.on(LogKind.FOOD, today, zone).takeIf { it.isNotEmpty() }?.let { "%,.0f kcal today".format(it.sumOf { e -> e.value }) } ?: "Calories, protein, carbs and fat"
        Tool.WEIGHT -> logs.of(LogKind.WEIGHT).takeLast(2).takeIf { it.isNotEmpty() }?.let { l -> "%.1f kg".format(l.last().value) + if (l.size == 2) ", %+.1f since %s".format((Math.round(l[1].value * 10) - Math.round(l[0].value * 10)) / 10.0, l[0].time.toDay(zone).let { d -> if (d == l[1].time.toDay(zone)) "earlier" else d.format(shortDay) }) else "" } ?: "Bluetooth scale, body fat and goal"
        Tool.MEASURES -> logs.of(LogKind.MEASURE).lastOrNull { it.text == "waist" }?.let { "Waist %.0f cm".format(it.value) } ?: "Waist, chest, arms and more"
        Tool.FASTING -> logs.of(LogKind.FAST).lastOrNull()?.let { "Last one %.0f hours".format(it.value / 60) } ?: "A clock for hours without food"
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
        AssistChip({ open("food") }, { Text("Food") }, leadingIcon = { Icon(Icons.Filled.Restaurant, null, tint = FoodGreen) })
        AssistChip({ open("journal") }, { Text("Mood") }, leadingIcon = { Icon(Icons.Filled.AssignmentTurnedIn, null, tint = SleepPurple) })
        AssistChip({ open("breathe") }, { Text("Breathe") }, leadingIcon = { Icon(Icons.Filled.Air, null, tint = EnergyBlue) })
        AssistChip({ open("weight") }, { Text("Weight") }, leadingIcon = { Icon(Icons.Filled.MonitorWeight, null, tint = BodyPurple) })
    }
}

@Composable
private fun AllToolsPage(vm: AppViewModel, x: Insights?, open: (String) -> Unit) {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val hidden by vm.hiddenTools.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val medicines by vm.medicines.collectAsStateWithLifecycle()
    Dim("What you open here also shows on the Today tab for the next $USED_DAYS days.")
    ToolLists(Tool.entries.filter { visible(it, hidden, goals.body.sex) }, x, logs, medicines, open)
    TextButton(onClick = { open("tools") }) { Text("Choose what to show") }
}

@Composable
private fun ToolsPage(vm: AppViewModel) {
    val hidden by vm.hiddenTools.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.material3.OutlinedButton(onClick = { com.corewatch.companion.widget.TodayWidget.offer(context) }) { Text("Add a widget to the home screen") }
    Dim("What you switch off disappears from the Today tab and from all tools. Nothing is deleted.")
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
