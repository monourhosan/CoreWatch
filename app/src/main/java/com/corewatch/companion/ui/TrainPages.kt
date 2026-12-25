package com.corewatch.companion.ui

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.insights.HeartMath
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.Progress
import com.corewatch.companion.insights.Scores
import com.corewatch.companion.insights.Walks
import com.corewatch.companion.insights.WorkoutDetail
import com.corewatch.companion.train.Plan
import com.corewatch.companion.train.Plans
import com.corewatch.companion.train.Routine
import com.corewatch.companion.train.Routines
import com.corewatch.companion.train.Step
import com.corewatch.companion.train.StrengthMath
import com.corewatch.companion.train.Timer
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

// Guided workouts, plans, the interval timer, the strength log, and what a recorded workout did.

@Composable
private fun LinkRow(title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title); Dim(sub) }
        Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun GuidedPage(open: (String) -> Unit) {
    var group by rememberSaveable { mutableStateOf("All") }
    Choices(listOf("All", "Walk", "Strength", "Cardio", "Stretch"), group, { it }) { group = it }
    SectionCard {
        Routines.all.filter { group == "All" || it.group == group }.forEachIndexed { i, r ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LinkRow(r.name, "${r.minutes} min · ${r.group} · ${r.level}") { open("routine:${r.id}") }
        }
    }
    OutlinedButton(onClick = { open("timer") }) { Text("Your own intervals") }
    Dim("No equipment needed. Stop when something hurts, and ask a doctor first if you have a heart condition or haven't trained for a long time.")
}

/** A guided workout: what it contains, then the running timer, then what was done. */
@Composable
internal fun RoutinePage(vm: AppViewModel, r: Routine, planId: String?, session: Int) {
    var running by rememberSaveable(r.id) { mutableStateOf(false) }
    var minutes by rememberSaveable(r.id) { mutableIntStateOf(0) }
    val link by vm.ble.state.collectAsStateWithLifecycle()
    val connected = link == ConnState.CONNECTED
    var onWatch by rememberSaveable { mutableStateOf(true) }
    var voice by rememberSaveable { mutableStateOf(true) }
    val record = onWatch && connected
    if (running) {
        Player(r.steps, voice) { seconds, whole ->
            running = false
            vm.endGuided()
            // Less than a minute was only a look.
            if (seconds >= 60) {
                minutes = (seconds / 60.0).roundToInt()
                val now = System.currentTimeMillis()
                val entries = mutableListOf(LogEntry(LogKind.GUIDED, now, seconds / 60.0, if (record) 1.0 else null, r.name, r.id))
                if (planId != null && whole) entries += LogEntry(LogKind.PLAN, now, session.toDouble(), text = r.name, extra = planId, id = "plan-$planId-$session")
                vm.logs.add(*entries.toTypedArray())
            }
        }
        return
    }
    if (minutes > 0) SectionCard {
        Title("Well done")
        Text("${r.name}, $minutes min, is in your log." + if (record) " Heart rate and effort follow after the next sync with the watch." else "")
    }
    SectionCard {
        Text("${r.minutes} min", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Spoken cues", Modifier.weight(1f)); Switch(voice, { voice = it }) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Record it on the watch")
                Dim(if (connected) "Starts and stops a workout there, so your heart rate is measured every minute." else "The watch isn't connected.")
            }
            Switch(record, { onWatch = it }, enabled = connected)
        }
        Button(onClick = { minutes = 0; running = true; if (record) vm.startGuided(r.sport) }, Modifier.fillMaxWidth()) { Text("Start") }
    }
    SectionCard {
        Title("What's in it")
        // Rounds repeat the same exercises; each is listed once.
        r.steps.filter { !it.rest || r.group == "Run" || r.group == "Walk" }.distinctBy { it.name to it.seconds }.forEach { s ->
            val times = r.steps.count { it.name == s.name && it.seconds == s.seconds }
            EntryRow(s.name, s.hint, (if (times > 1) "$times × " else "") + clock(s.seconds), null)
        }
    }
}

private fun clock(s: Int) = "%d:%02d".format(s / 60, s % 60)

/** Runs through [steps]. [onEnd] gets the seconds done and whether it was finished. */
@Composable
private fun Player(steps: List<Step>, voice: Boolean, onEnd: (Int, Boolean) -> Unit) {
    // Time comes from the phone's clock, so it stays right when the screen redraws or the phone is turned.
    var before by rememberSaveable { mutableLongStateOf(0L) }
    var since by rememberSaveable { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val paused = since == 0L
    // What was really done, in ms. Skipping a step moves [before] on, but not this.
    var active by rememberSaveable { mutableLongStateOf(0L) }
    val done = ((active + if (paused) 0 else (now - since).coerceAtLeast(0)) / 1000).toInt()
    val elapsed = ((before + if (paused) 0 else (now - since).coerceAtLeast(0)) / 1000).toInt()
    val p = Timer.at(steps, elapsed)
    val s = steps[p.index]
    fun jump(index: Int) {
        now = SystemClock.elapsedRealtime()
        before = Timer.startOf(steps, index.coerceIn(0, steps.size)) * 1000L
        if (!paused) { active += now - since; since = now }
    }
    KeepAwake()
    LaunchedEffect(paused) { while (!paused) { now = SystemClock.elapsedRealtime(); delay(200) } }

    val context = LocalContext.current
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80) }.getOrNull() }
    var ready by remember { mutableStateOf(false) }
    val tts = remember { if (voice) TextToSpeech(context.applicationContext) { ready = it == TextToSpeech.SUCCESS } else null }
    DisposableEffect(Unit) { onDispose { tone?.release(); tts?.stop(); tts?.shutdown() } }
    LaunchedEffect(p.index, ready) {
        if (ready) { tts?.language = Locale.ENGLISH; tts?.speak(if (s.rest) "${s.name}. ${s.hint}" else s.name, TextToSpeech.QUEUE_FLUSH, null, "step") }
    }
    LaunchedEffect(p.index) { if (p.index > 0 && !p.done) tone?.startTone(if (s.rest) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_BEEP, 350) }
    LaunchedEffect(p.left) { if (p.left in 1..3 && !paused && s.seconds > 5) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 80) }
    LaunchedEffect(p.done) { if (p.done) { val seconds = done; tts?.speak("Finished. Well done.", TextToSpeech.QUEUE_FLUSH, null, "end"); tone?.startTone(ToneGenerator.TONE_PROP_ACK, 500); delay(1800); onEnd(seconds, true) } }

    SectionCard {
        Text("Step ${p.index + 1} of ${steps.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if (p.done) "Finished" else s.name, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(s.hint.ifEmpty { " " }, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Dial(p.left / s.seconds.toFloat(), if (s.rest) OxygenBlue else ActivityOrange, clock(p.left), if (paused) "Paused" else if (s.rest) "Easy" else "Go", steps.getOrNull(p.index + 1)?.let { "Next: ${it.name}" } ?: "Last one", size = 210.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { jump(p.index - 1) }, Modifier.weight(1f)) { Text("Back") }
            Button(onClick = { if (paused) { since = SystemClock.elapsedRealtime(); now = since } else { val ran = SystemClock.elapsedRealtime() - since; before += ran; active += ran; since = 0L } }, Modifier.weight(1f)) { Text(if (paused) "Go on" else "Pause") }
            OutlinedButton(onClick = { jump(p.index + 1) }, Modifier.weight(1f)) { Text("Next") }
        }
    }
    val total = steps.sumOf { it.seconds }
    BarRow("Whole workout", "${clock(elapsed.coerceAtMost(total))} of ${clock(total)}", elapsed / total.toFloat(), ActivityOrange)
    TextButton(onClick = { onEnd(done, false) }, Modifier.fillMaxWidth()) { Text("End workout") }
}

@Composable
internal fun TimerPage(vm: AppViewModel) {
    var work by rememberSaveable { mutableIntStateOf(40) }
    var rest by rememberSaveable { mutableIntStateOf(20) }
    var rounds by rememberSaveable { mutableIntStateOf(8) }
    var set by rememberSaveable { mutableStateOf(false) }
    if (set) {
        RoutinePage(vm, remember(work, rest, rounds) { Routine("own", "Intervals $work/$rest", "Own", "", 104, Timer.intervals(work, rest, rounds)) }, null, 0)
        TextButton(onClick = { set = false }) { Text("Change the intervals") }
        return
    }
    GoalCard("Work", "$work", "seconds", { work = (work - 5).coerceAtLeast(5) }, { work = (work + 5).coerceAtMost(600) }, null)
    GoalCard("Rest", "$rest", "seconds", { rest = (rest - 5).coerceAtLeast(5) }, { rest = (rest + 5).coerceAtMost(600) }, null)
    GoalCard("Rounds", "$rounds", "", { rounds = (rounds - 1).coerceAtLeast(1) }, { rounds = (rounds + 1).coerceAtMost(50) }, null)
    Choices(listOf(Triple(20, 10, 8), Triple(30, 30, 10), Triple(45, 15, 10), Triple(60, 60, 6)), Triple(work, rest, rounds), { (a, b, c) -> if (a == 20) "Tabata 20/10" else "$a/$b × $c" }) { (a, b, c) -> work = a; rest = b; rounds = c }
    Button(onClick = { set = true }, Modifier.fillMaxWidth()) { Text("Use these: ${clock(Timer.intervals(work, rest, rounds).sumOf { it.seconds })}") }
}

// ---------------------------------------------------------------- plans

private fun doneOf(logs: com.corewatch.companion.data.Logs, p: Plan): Set<Int> = logs.of(LogKind.PLAN).filter { it.extra == p.id }.map { it.value.toInt() }.toSet()

@Composable
internal fun PlansPage(vm: AppViewModel, open: (String) -> Unit) {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    if (vm.hub.resting) SectionCard { Text("Rest mode is on. Your plan waits for you: no session gets lost, and you go on where you stopped.") }
    Plans.all.forEach { p ->
        val done = doneOf(logs, p).size
        SectionCard {
            Title(p.name)
            Text(p.text)
            BarRow("Sessions done", "$done of ${p.sessions.size}", done / p.sessions.size.toFloat(), ActivityOrange)
            Button(onClick = { open("planned:${p.id}") }) { Text(if (done == 0) "Look at it" else if (done == p.sessions.size) "Finished" else "Go on") }
        }
    }
}

@Composable
internal fun PlanDetailPage(vm: AppViewModel, p: Plan, open: (String) -> Unit) {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val done = doneOf(logs, p)
    val next = (1..p.sessions.size).firstOrNull { it !in done }
    SectionCard {
        Text(p.text)
        if (next != null) Button(onClick = { open("session:${p.id}:$next") }, Modifier.fillMaxWidth()) { Text("Session $next: ${p.sessions[next - 1].name}") }
        else Text("You finished the whole plan. Congratulations!", fontWeight = FontWeight.SemiBold)
        if (done.isNotEmpty()) TextButton(onClick = { vm.logs.remove(*logs.of(LogKind.PLAN).filter { it.extra == p.id }.map { it.id }.toTypedArray()) }) { Text("Start the plan again") }
    }
    p.sessions.chunked(p.perWeek).forEachIndexed { w, list ->
        SectionCard {
            Title("Week ${w + 1}")
            list.forEachIndexed { i, r ->
                val n = w * p.perWeek + i + 1
                LinkRow((if (n in done) "✓ " else "") + r.name, "Session $n · ${r.minutes} min") { open("session:${p.id}:$n") }
            }
        }
    }
}

// ---------------------------------------------------------------- strength log

@Composable
internal fun StrengthPage(vm: AppViewModel) {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val all = logs.of(LogKind.STRENGTH)
    val names = remember(all) { (all.asReversed().map { it.text } + StrengthMath.EXERCISES).distinct() }
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    val ex = name ?: names.first()
    val last = all.lastOrNull { it.text == ex }
    var kg by remember(ex) { mutableStateOf(last?.value?.let { "%.1f".format(Locale.US, it).removeSuffix(".0") } ?: "") }
    var reps by remember(ex) { mutableIntStateOf(last?.value2?.toInt() ?: 10) }
    var restUntil by rememberSaveable { mutableLongStateOf(0L) }
    val times = rememberTimes()
    Choices(names, ex, { it }) { name = it }
    SectionCard {
        Title(ex)
        NumberField(kg, { kg = it }, "Weight in kg (0 for body weight)")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { reps = (reps - 1).coerceAtLeast(1) }) { Text("−") }
            Text("$reps repetitions", Modifier.weight(1f), textAlign = TextAlign.Center)
            OutlinedButton(onClick = { reps = (reps + 1).coerceAtMost(100) }) { Text("+") }
        }
        val v = if (kg.isBlank()) 0.0 else kg.number()
        Button(enabled = v != null && v in 0.0..500.0, onClick = { vm.logs.add(LogEntry(LogKind.STRENGTH, System.currentTimeMillis(), v!!, reps.toDouble(), ex)); restUntil = SystemClock.elapsedRealtime() + 90_000 }, modifier = Modifier.fillMaxWidth()) { Text("Set done") }
        RestClock(restUntil) { restUntil = 0 }
    }
    val today = all.filter { times.isToday(it.time, System.currentTimeMillis()) }
    if (today.isNotEmpty()) SectionCard {
        Title("Today")
        SummaryRow("Lifted together", "%,.0f kg".format(today.sumOf { it.value * (it.value2 ?: 0.0) }))
        today.asReversed().forEach { e -> EntryRow(e.text, times.clock(e.time), set(e)) { vm.logs.remove(e.id) } }
    }
    val mine = all.filter { it.text == ex }
    if (mine.isNotEmpty()) SectionCard {
        Title("$ex so far")
        val best = mine.maxBy { StrengthMath.oneRep(it.value, it.value2?.toInt() ?: 1) }
        if (best.value > 0) SummaryRow("Most you could lift once, estimated", "%.0f kg".format(StrengthMath.oneRep(best.value, best.value2?.toInt() ?: 1)))
        SummaryRow("Best set", "${set(best)}, ${times.day(best.time)}")
        val days = mine.groupBy { times.day(it.time) }.values.map { l -> l.first().time to l.maxOf { StrengthMath.oneRep(it.value, it.value2?.toInt() ?: 1) } }
        if (days.size >= 2 && best.value > 0) TimeChart(days, ActivityOrange, days.first().first, days.last().first, "Estimated best lift by day", { "${times.day(it.first)}: %.0f kg".format(it.second) }, listOf(days.first().first to times.day(days.first().first), days.last().first to times.day(days.last().first)), gap = Long.MAX_VALUE, dots = true)
    }
}

private fun set(e: LogEntry) = (if (e.value > 0) "%.1f kg".format(e.value).replace(".0 kg", " kg") + " × " else "") + "${e.value2?.toInt()}" + if (e.value > 0) "" else " reps"

@Composable
private fun RestClock(until: Long, onDone: () -> Unit) {
    if (until == 0L) return
    var left by remember(until) { mutableIntStateOf(((until - SystemClock.elapsedRealtime()) / 1000).toInt()) }
    LaunchedEffect(until) {
        while (left > 0) { delay(250); left = ((until - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0) }
        val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80) }.getOrNull()
        tone?.startTone(ToneGenerator.TONE_PROP_ACK, 400); delay(600); tone?.release()
        onDone()
    }
    KeepAwake()
    Row(verticalAlignment = Alignment.CenterVertically) { Text("Rest ${clock(left.coerceAtLeast(0))}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold); TextButton(onClick = onDone) { Text("Skip") } }
}

// ---------------------------------------------------------------- recorded workouts

@Composable
internal fun WorkoutListPage(vm: AppViewModel, x: Insights, open: (String) -> Unit) {
    val data by vm.repo.data.collectAsStateWithLifecycle()
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val times = rememberTimes()
    val list = remember(data) { data.of(ReadingType.EXERCISE).filter { it.workout != null }.asReversed() }
    val month = list.filter { it.time > x.now - 30 * 86_400_000L }
    SectionCard {
        Title("Last 30 days")
        SummaryRow("Workouts", "${month.size}")
        SummaryRow("Time", Scores.hm(month.sumOf { it.value }.roundToInt()))
        SummaryRow("Distance", "%.1f km".format(month.sumOf { it.workout!!.meters } / 1000.0))
    }
    SectionCard {
        Title("Recorded by the watch")
        if (list.isEmpty()) Text("None yet. Start one on the watch or under My Watch > Workout.")
        list.take(60).forEachIndexed { i, w ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LinkRow(w.workout!!.name, "${times.full(w.time)} · ${Scores.hm(w.value.roundToInt())}" + if (w.workout.meters > 0) " · %.2f km".format(w.workout.meters / 1000.0) else "") { open("workout:${w.id}") }
        }
    }
    val guided = logs.of(LogKind.GUIDED).asReversed().take(20)
    if (guided.isNotEmpty()) SectionCard {
        Title("Guided by the app")
        guided.forEach { e -> EntryRow(e.text, times.full(e.time), "${e.value.roundToInt()} min") { vm.logs.remove(e.id) } }
    }
}

@Composable
internal fun WorkoutPageOf(vm: AppViewModel, x: Insights, id: String, open: (String) -> Unit) {
    val data by vm.repo.data.collectAsStateWithLifecycle()
    val w = remember(data, id) { data.of(ReadingType.EXERCISE).firstOrNull { it.id == id } } ?: run { Text("This workout is no longer stored."); return }
    val s = w.workout ?: return
    val times = rememberTimes()
    val d = remember(w, data) { WorkoutDetail.of(w, data, x.rest, x.goals.body) }
    val walk = x.walking.walks.firstOrNull { it.id == id }
    val end = w.endTime ?: (w.time + (w.value * 60_000).toLong())
    SectionCard {
        Text(times.full(w.time), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(s.name, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        SummaryRow("Time", Scores.hm(w.value.roundToInt()))
        if (s.meters > 0) SummaryRow("Distance", "%.2f km".format(s.meters / 1000.0))
        if (s.meters >= 200) SummaryRow("Average pace", Progress.pace(w))
        if (s.steps > 0) SummaryRow("Steps", "%,d".format(s.steps) + if (w.value >= 1 && walk == null) " (${(s.steps / w.value).roundToInt()} a minute)" else "")
        if (walk != null) {
            SummaryRow("Walking, without the stops", Scores.hm(walk.minutes))
            walk.cadence?.let { SummaryRow("Steps a minute", "$it") }
            SummaryRow("Brisk, ${Walks.BRISK} steps or more", "${walk.brisk} min")
        }
        if (s.avgHr > 0) SummaryRow("Heart rate, average", "${s.avgHr} bpm")
        // The app leaves out the false first value that the watch counts as the highest.
        (if (d.samples.size >= 10) d.samples.maxOf { it.second }.toInt() else s.maxHr).takeIf { it > 0 }?.let { SummaryRow("Heart rate, highest", "$it bpm") }
    }
    if (walk != null || s.kcal > 0) SectionCard {
        Title("Calories")
        walk?.kcal?.let { SummaryRow("Burned while walking, all in all", "$it kcal") }
        if (s.kcal > 0) SummaryRow("Active calories, the watch's count", "${s.kcal} kcal")
        if (walk?.kcal != null) Dim("The first number comes from your weight and your pace. The watch counts recorded walks very high.")
    }
    if (walk?.pulse != null) SectionCard {
        Title("Your heart at walking pace")
        BigValue("${walk.pulse}", "bpm at ${x.walking.cadence} steps a minute", MaterialTheme.colorScheme.onSurface)
        walk.drift?.let { Text(if (kotlin.math.abs(it) < 3) "It stayed the same from the first to the second half." else if (it > 0) "In the second half it was $it higher at the same pace. That happens on long or warm walks; it gets less with better endurance." else "In the second half it was ${-it} lower at the same pace.") }
        TextButton(onClick = { open("walking") }) { Text("Compare with your other walks") }
    }
    SectionCard {
        Title("What it did")
        SummaryRow("Effort", "%.1f of 21".format(HeartMath.effort(d.load)))
        SummaryRow("Training effect", "%.1f of 5".format(d.effect))
        Text(HeartMath.trainingEffectWord(d.effect))
    }
    if (d.samples.size >= 3) SectionCard {
        Title("Heart rate")
        val mid = (w.time + end) / 2
        TimeChart(d.samples, HeartRed, w.time, end, "Touch the chart to read a value.", { "${times.clock(it.first)}: ${it.second.toInt()} bpm" }, listOf(w.time to times.clock(w.time), mid to times.clock(mid), end to times.clock(end)))
        val most = d.zones.max().coerceAtLeast(1)
        d.zones.indices.reversed().forEach { i -> BarRow(HeartMath.ZONE_NAMES[i], "${d.zones[i]} min", d.zones[i] / most.toFloat(), ZoneTints[i]) }
    } else Dim("The watch sent no heart rate by the minute for this workout.")
    val pace = remember(w, data) { data.of(ReadingType.CADENCE).filter { it.time in w.time..end }.map { it.time to it.value } }
    if (pace.size >= 3) SectionCard {
        Title("Steps a minute")
        val mid = (w.time + end) / 2
        TimeChart(pace, ActivityOrange, w.time, end, if (walk != null) "The dashed line is ${Walks.BRISK}, brisk walking." else "Touch the chart to read a value.", { "${times.clock(it.first)}: ${it.second.toInt()} steps a minute" }, listOf(w.time to times.clock(w.time), mid to times.clock(mid), end to times.clock(end)), lo = 0.0, line = if (walk != null) Walks.BRISK.toDouble() else null)
    }
}
