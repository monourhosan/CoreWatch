package com.corewatch.companion.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bloodtype
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Readings
import com.corewatch.companion.health.HealthConnectManager
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/**
 * The Health tab. The front page is a short grid of tiles (one per measurement, each showing just its latest value);
 * tapping a tile opens a page with everything about it. Nothing else sits on the front page.
 */
@Composable
fun HealthScreen(
    vm: AppViewModel,
    modifier: Modifier = Modifier,
    onConnect: () -> Unit,
    onRequestHealthAccess: () -> Unit,
    openPage: String? = null,
    onPageOpened: () -> Unit = {},
    goHome: Boolean = false,
    onHome: () -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    // Kept here, so the front page is still where it was after looking at one of the pages.
    val frontScroll = rememberScrollState()
    BackHandler(enabled = page != null) { page = null }
    GoHome(goHome, onHome) { if (page != null) page = null else frontScroll.animateScrollTo(0) }
    // A tapped reminder can ask for one of the pages below.
    LaunchedEffect(openPage) { if (openPage != null) { page = openPage; onPageOpened() } }

    val state by vm.ble.state.collectAsStateWithLifecycle()
    val name by vm.ble.connectedName.collectAsStateWithLifecycle()
    val battery by vm.battery.collectAsStateWithLifecycle()
    val stepGoal by vm.stepGoal.collectAsStateWithLifecycle()
    val sleepGoal by vm.sleepGoalMin.collectAsStateWithLifecycle()
    val liveHr by vm.liveHeartRate.collectAsStateWithLifecycle()
    val data by vm.repo.data.collectAsStateWithLifecycle()
    val health by vm.healthState.collectAsStateWithLifecycle()
    val fromWatch by vm.todaySummary.collectAsStateWithLifecycle()
    val worn by vm.worn.collectAsStateWithLifecycle()
    val syncedAt by vm.watchSyncedAt.collectAsStateWithLifecycle()
    val times = rememberTimes()
    val time = rememberNow()

    val todayStart = vm.todayStart()
    // Worked out again only when readings arrive or the day changes, not on every redraw.
    val now = remember(data, todayStart) { TodayNumbers(data, todayStart) }
    fun of(t: ReadingType) = data.of(t)

    val hrToday = now.heartRates
    val live = liveHr.takeIf { state == ConnState.CONNECTED }
    val hr = data.latest(ReadingType.HEART_RATE)
    val bpm = live ?: hr?.value?.toInt()
    val notWorn = live == null && Times.notWorn(worn, syncedAt, time)
    val summary = fromWatch?.takeIf { it.isToday }
    val steps = summary?.steps ?: now.steps?.toInt()
    val spo2 = data.latest(ReadingType.SPO2)
    val spo2Text = spo2?.let { "${it.value.toInt()}%" }
    val bp = data.latest(ReadingType.BLOOD_PRESSURE)
    val bpText = bp?.let { "${it.value.toInt()}/${it.value2?.toInt() ?: "--"}" }
    val kcal = summary?.calories?.toDouble() ?: now.kcal
    val meters = summary?.distanceM?.toDouble() ?: now.meters
    val today = times.today(syncedAt, time)
    val lastSleep = now.lastSleep
    val sleepEnd = lastSleep?.let { it.endTime ?: it.time }
    val sleptToday = sleepEnd != null && times.isToday(sleepEnd, time)
    val reportTitle = if (sleptToday || lastSleep == null) "Last night's sleep" else "Sleep report"
    val workouts = now.workouts
    when (page) {
        "hr" -> Page("Heart rate", modifier, { page = null }) {
            HeartPage(bpm, live != null, if (live != null) null else hr?.let { times.at(it.time, time) }, notWorn, hrToday, of(ReadingType.HEART_RATE), times)
        }
        "sleep" -> Page("Sleep", modifier, { page = null }) {
            SleepGoalCard(of(ReadingType.SLEEP).filter { !it.isNap }, sleepGoal, vm::setSleepGoalMin, times, time)
            SleepCard(allReadings = data.all, restingHr = data.latest(ReadingType.RESTING_HEART_RATE))
        }
        "sleepreport" -> Page(reportTitle, modifier, { page = null }) {
            val profile by vm.profile.collectAsStateWithLifecycle()
            SleepReportPage(data.all, profile, sleepGoal, vm::setProfile)
        }
        "steps" -> Page("Steps", modifier, { page = null }) {
            GoalCard("Daily step goal", "%,d".format(stepGoal), "steps", { vm.setStepGoal(stepGoal - 1000) }, { vm.setStepGoal(stepGoal + 1000) },
                steps?.let { "%d%% of your goal today".format((it * 100.0 / stepGoal).toInt()) })
            DayTotalsPage(of(ReadingType.STEPS), steps?.toDouble(), today, StepGreen, goal = stepGoal.toDouble()) { "%,d".format(it.toInt()) }
        }
        "week" -> Page("Weekly summary", modifier, { page = null }) {
            WeekPage(data, stepGoal, sleepGoal)
        }
        "spo2" -> Page("Blood oxygen", modifier, { page = null }) {
            SpotPage(of(ReadingType.SPO2), spo2Text, OxygenBlue, "Blood oxygen", times, time) { "${it.value.toInt()}%" }
        }
        "bp" -> Page("Blood pressure", modifier, { page = null }) {
            SpotPage(of(ReadingType.BLOOD_PRESSURE), bpText, HeartRed, "mmHg", times, time) { "${it.value.toInt()}/${it.value2?.toInt() ?: "--"}" }
        }
        "kcal" -> Page("Calories", modifier, { page = null }) {
            DayTotalsPage(of(ReadingType.CALORIES), kcal, today, CalorieOrange, unit = "kcal") { "${it.toInt()}" }
        }
        "dist" -> Page("Distance", modifier, { page = null }) {
            DayTotalsPage(of(ReadingType.DISTANCE), meters, today, Teal, unit = "km") { "%.2f".format(it / 1000) }
        }
        "workouts" -> Page("Workouts", modifier, { page = null }) {
            WorkoutsCard(of(ReadingType.EXERCISE))
        }
        "hc" -> Page("Health Connect", modifier, { page = null }) {
            HealthConnectPage(vm, data, health, onRequestHealthAccess)
        }
        else -> Column(
            modifier
                .fillMaxSize()
                .verticalScroll(frontScroll)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            Text("Health", fontSize = 34.sp, fontWeight = FontWeight.Bold)

            // One quiet status line instead of a whole card.
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state == ConnState.CONNECTED) { StatusDot(Teal, size = 7.dp); Spacer(Modifier.width(6.dp)) }
                Text(
                    (name ?: "CORE C1") + " · " + state.label + (battery?.let { " · $it%" } ?: ""),
                    color = if (state == ConnState.CONNECTED) Teal else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when (state) {
                    ConnState.SCANNING, ConnState.CONNECTING -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    ConnState.CONNECTED -> TextButton(onClick = vm::refreshFromWatch) { Text("Refresh") }
                    else -> TextButton(onClick = onConnect) { Text("Connect") }
                }
            }

            // Today at a glance: progress toward the goals (change them on the Steps and Sleep pages).
            val sleepH = if (sleptToday) lastSleep?.value ?: 0.0 else 0.0
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Today", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        ProgressRing((steps ?: 0) / stepGoal.toFloat(), StepGreen, steps?.let { "%,d".format(it) } ?: "--", "of ${"%,d".format(stepGoal)} steps")
                        ProgressRing((sleepH * 60 / sleepGoal).toFloat(), SleepPurple, if (sleptToday) "%d:%02d".format(sleepH.toInt(), ((sleepH - sleepH.toInt()) * 60).toInt()) else "--", "of ${sleepGoal / 60} h sleep")
                        ProgressRing((battery ?: 0) / 100f, Teal, battery?.let { "$it%" } ?: "--", "watch battery")
                    }
                }
            }

            TileRow(
                { m -> HealthTile(Icons.Filled.Favorite, HeartRed, "Heart rate", bpm?.let { "$it bpm" }, heartNote(live != null, notWorn, hr, times, time), m) { page = "hr" } },
                { m ->
                    val h = lastSleep?.value ?: 0.0
                    HealthTile(Icons.Filled.Bedtime, SleepPurple, "Sleep", lastSleep?.let { "%d h %02d min".format(h.toInt(), ((h - h.toInt()) * 60).toInt()) }, sleepEnd?.let { times.night(it, time) }, m) { page = "sleep" }
                },
            )
            TileRow(
                { m -> HealthTile(Icons.Filled.DirectionsWalk, StepGreen, "Steps", steps?.let { "%,d".format(it) }, today, m) { page = "steps" } },
                { m -> HealthTile(Icons.Filled.LocalFireDepartment, CalorieOrange, "Calories", kcal?.let { "${it.toInt()} kcal" }, today, m) { page = "kcal" } },
            )
            TileRow(
                { m -> HealthTile(Icons.Filled.WaterDrop, OxygenBlue, "Blood oxygen", spo2Text, spo2?.let { times.at(it.time, time) }, m) { page = "spo2" } },
                { m -> HealthTile(Icons.Filled.Bloodtype, HeartRed, "Blood pressure", bpText, bp?.let { "${times.at(it.time, time)} · mmHg" }, m) { page = "bp" } },
            )
            TileRow(
                { m -> HealthTile(Icons.Filled.Straighten, Teal, "Distance", meters?.let { "%.2f km".format(it / 1000) }, today, m) { page = "dist" } },
                { m -> HealthTile(Icons.Filled.FitnessCenter, Color(0xFF30D158), "Workouts", workouts.size.takeIf { it > 0 }?.toString(), workouts.firstOrNull()?.let { "Last: ${if (times.isToday(it.time, time)) times.clock(it.time) else times.day(it.time)}" } ?: "None yet", m) { page = "workouts" } },
            )

            Card(
                onClick = { page = "sleepreport" },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Filled.Bedtime, SleepPurple)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (reportTitle == "Sleep report") reportTitle else "$reportTitle report", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("Score, stages and how to sleep better", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Card(
                onClick = { page = "week" },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Filled.Insights, Color(0xFF0A84FF))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Weekly summary", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("Averages and goals over the last 7 days", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            val hcText = when (health.availability) {
                HealthConnectManager.Availability.NOT_SUPPORTED -> "Not available on this phone"
                HealthConnectManager.Availability.NEEDS_INSTALL_OR_UPDATE -> "Install or update Health Connect"
                HealthConnectManager.Availability.AVAILABLE -> when {
                    health.grantedCount == 0 -> "Tap to allow access"
                    else -> "Last sync " + if (health.lastSync == 0L) "never" else DateUtils.getRelativeTimeSpanString(health.lastSync).toString()
                }
            }
            Card(
                onClick = { page = "hc" },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Filled.MonitorHeart, Teal)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Health Connect", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(hcText, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** What the front page shows from the stored readings. */
private class TodayNumbers(data: Readings, todayStart: Long) {
    val heartRates = data.since(ReadingType.HEART_RATE, todayStart)
    val steps = sum(data.since(ReadingType.STEPS, todayStart))
    val kcal = sum(data.since(ReadingType.CALORIES, todayStart))
    val meters = sum(data.since(ReadingType.DISTANCE, todayStart))
    val lastSleep = data.of(ReadingType.SLEEP).lastOrNull { !it.isNap }
    val workouts = data.of(ReadingType.EXERCISE).filter { it.workout != null }.asReversed()

    private fun sum(l: List<Reading>) = if (l.isEmpty()) null else l.sumOf { it.value }
}

// ---------------------------------------------------------------- front page pieces

/** Under the heart rate: when it was measured, and whether the watch is on the wrist. */
private fun heartNote(live: Boolean, notWorn: Boolean, last: Reading?, times: Times, now: Long) = when {
    live -> "Now"
    last == null -> null
    notWorn -> "Not worn · ${if (times.isToday(last.time, now)) times.clock(last.time) else times.day(last.time)}"
    else -> times.at(last.time, now)
}

@Composable
private fun TileRow(left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        left(Modifier.weight(1f))
        right(Modifier.weight(1f))
    }
}

@Composable
private fun IconBadge(icon: ImageVector, tint: Color) {
    Box(Modifier.size(34.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun HealthTile(
    icon: ImageVector,
    tint: Color,
    label: String,
    value: String?,
    sub: String?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(icon, tint)
                Spacer(Modifier.width(8.dp))
                Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            Text(value ?: "--", fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub ?: " ", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------- detail pages

private val dayFmt = SimpleDateFormat("EEE d MMM", Locale.getDefault())

@Composable
internal fun BigValue(value: String, unit: String, tint: Color) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, fontSize = 52.sp, fontWeight = FontWeight.Bold, color = tint)
        Text(" $unit", Modifier.padding(bottom = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HeartPage(bpm: Int?, live: Boolean, measured: String?, notWorn: Boolean, today: List<Reading>, all: List<Reading>, times: Times) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (live) "Now" else listOfNotNull("Latest", measured).joinToString(" · "), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (live) {
                StatusDot(HeartRed, size = 7.dp); Spacer(Modifier.width(4.dp))
                Text("LIVE", color = HeartRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        val animated by animateIntAsState(bpm ?: 0, label = "bpm")
        BigValue(bpm?.let { animated.toString() } ?: "--", "bpm", HeartRed)
        if (notWorn) Text(
            "The watch is not on your wrist, or it can't find your pulse. It checks every 10 minutes, so new readings start soon after you put it on.",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (today.isNotEmpty()) {
        SectionCard {
            Text("Today", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Stat("Lowest", today.minOf { it.value }.toInt().toString())
                Stat("Average", today.map { it.value }.average().toInt().toString())
                Stat("Highest", today.maxOf { it.value }.toInt().toString())
            }
            if (today.size >= 2) LineChart(today.map { it.time to it.value }, HeartRed, Modifier.fillMaxWidth().height(110.dp))
        }
    } else {
        Text("Today's chart appears once a few readings arrive.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    RecentList("Recent readings", all.sortedByDescending { it.time }.take(15), times) { "${it.value.toInt()} bpm" }
}

@Composable
internal fun Stat(label: String, value: String) {
    Column {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RecentList(title: String, items: List<Reading>, times: Times, format: (Reading) -> String) {
    SectionCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (items.isEmpty()) Text("Nothing yet. Readings arrive when the watch syncs.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        items.forEachIndexed { i, r ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth()) {
                Text(times.full(r.time), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(format(r), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** For blood oxygen and blood pressure: the latest value, then the recent readings. */
@Composable
private fun SpotPage(all: List<Reading>, latest: String?, tint: Color, unit: String, times: Times, now: Long, format: (Reading) -> String) {
    SectionCard {
        Text("Latest", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigValue(latest ?: "--", if (latest != null) unit else "", tint)
        all.maxByOrNull { it.time }?.let {
            Text(times.at(it.time, now) + " · " + DateUtils.getRelativeTimeSpanString(it.time, now, DateUtils.MINUTE_IN_MILLIS), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    RecentList("Recent readings", all.sortedByDescending { it.time }.take(15), times, format)
}

/** For steps, calories and distance: today's total and a bar for each of the last 7 days. */
@Composable
private fun DayTotalsPage(all: List<Reading>, today: Double?, todayLabel: String, tint: Color, unit: String = "", goal: Double? = null, format: (Double) -> String) {
    val zone = ZoneId.systemDefault()
    val todayDate = LocalDate.now()
    val days = (0..6).map { todayDate.minusDays(it.toLong()) }
    val totals = remember(all, todayDate) {
        val since = days.last().atStartOfDay(zone).toInstant().toEpochMilli()
        val byDay = all.takeLastWhile { it.time >= since }.groupBy { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }
        days.associateWith { d -> byDay[d].orEmpty().sumOf { it.value } }
    }
    val max = (totals.values.maxOrNull() ?: 0.0).coerceAtLeast(today ?: 0.0).coerceAtLeast(1.0)
    SectionCard {
        Text(todayLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigValue(today?.let(format) ?: "--", unit, tint)
    }
    SectionCard {
        Text("Last 7 days", style = MaterialTheme.typography.titleMedium)
        days.forEachIndexed { i, d ->
            val v = if (i == 0) (today ?: totals[d] ?: 0.0) else totals[d] ?: 0.0
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row {
                    Text(if (i == 0) "Today" else dayFmt.format(Date.from(d.atStartOfDay(zone).toInstant())), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text((if (goal != null && v >= goal) "✓ " else "") + (if (v > 0) format(v) else "--"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    Box(Modifier.fillMaxWidth((v / max).toFloat().coerceIn(0f, 1f)).height(8.dp).clip(RoundedCornerShape(4.dp)).background(if (goal == null || v >= goal) tint else tint.copy(alpha = 0.55f)))
                }
            }
        }
    }
}

@Composable
private fun HealthConnectPage(
    vm: AppViewModel,
    readings: Readings,
    health: com.corewatch.companion.HealthState,
    onRequestHealthAccess: () -> Unit,
) {
    val pending = remember(readings) { readings.all.count { !it.synced } }
    val context = androidx.compose.ui.platform.LocalContext.current
    SectionCard {
        when (health.availability) {
            HealthConnectManager.Availability.NOT_SUPPORTED -> Text("Health Connect isn't available on this phone.")
            HealthConnectManager.Availability.NEEDS_INSTALL_OR_UPDATE -> {
                Text("Install or update Health Connect from the Play Store to send data to Google's health apps.")
                Button(onClick = onRequestHealthAccess) { Text("Get Health Connect") }
            }
            HealthConnectManager.Availability.AVAILABLE -> {
                Text(
                    when {
                        health.grantedCount == 0 -> "Allow access so your watch data can be written to Health Connect."
                        !health.allGranted -> "Access granted for ${health.grantedCount} of ${health.totalCount} data types."
                        else -> "Connected. Google's health apps read your data from here."
                    },
                )
                Text(
                    "$pending readings waiting · last sync " +
                        if (health.lastSync == 0L) "never" else DateUtils.getRelativeTimeSpanString(health.lastSync).toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!health.allGranted) {
                        Button(onClick = onRequestHealthAccess) { Text(if (health.grantedCount == 0) "Allow access" else "Review access") }
                    }
                    if (health.grantedCount > 0) {
                        Button(onClick = { vm.syncHealth() }, enabled = !health.syncing) { Text(if (health.syncing) "Syncing…" else "Sync now") }
                    }
                }
                if (health.grantedCount > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sync automatically", Modifier.weight(1f))
                        Switch(checked = health.autoSync, onCheckedChange = vm::setAutoSync)
                    }
                }
            }
        }
    }

    // Open the app that shows the data, and see what has gone across.
    SectionCard {
        Text("Open your health apps", style = MaterialTheme.typography.titleMedium)
        Text(
            "Everything the watch measures is written to Health Connect, and Google Health reads it from there.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val pm = context.packageManager
                val intent = pm.getLaunchIntentForPackage("com.fitbit.FitbitMobile")
                    ?: pm.getLaunchIntentForPackage("com.google.android.apps.healthdata")
                if (intent != null) context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Google Health") }
            androidx.compose.material3.OutlinedButton(onClick = {
                val intent = android.content.Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS")
                runCatching { context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text("Health Connect") }
        }
    }
    SectionCard {
        Text("What has been collected", style = MaterialTheme.typography.titleMedium)
        listOf(
            ReadingType.HEART_RATE, ReadingType.RESTING_HEART_RATE, ReadingType.SPO2, ReadingType.BLOOD_PRESSURE,
            ReadingType.STEPS, ReadingType.CALORIES, ReadingType.DISTANCE, ReadingType.SLEEP, ReadingType.EXERCISE,
        ).forEachIndexed { i, t ->
            val of = readings.of(t)
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth()) {
                Text(t.label, Modifier.weight(1f))
                Text(
                    "${of.size}" + (of.count { !it.synced }.takeIf { it > 0 }?.let { " · $it waiting" } ?: if (of.isNotEmpty()) " · sent" else ""),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    SectionCard {
        Text("Keep a copy", style = MaterialTheme.typography.titleMedium)
        Text(
            "Saves all readings as a spreadsheet file (CSV) in your Downloads folder, to keep or share with your doctor.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        androidx.compose.material3.OutlinedButton(onClick = vm::exportCsv) { Text("Export as CSV") }
    }
}


// ---------------------------------------------------------------- goals, rings, weekly summary

@Composable
private fun ProgressRing(progress: Float, color: Color, value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val track = MaterialTheme.colorScheme.surfaceVariant
        Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val w = 10.dp.toPx()
                val tl = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
                val sz = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawArc(track, 0f, 360f, false, tl, sz, style = stroke)
                if (progress > 0f) drawArc(color, -90f, 360f * progress.coerceIn(0.02f, 1f), false, tl, sz, style = stroke)
            }
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun GoalCard(title: String, value: String, unit: String, onMinus: () -> Unit, onPlus: () -> Unit, note: String?) {
    SectionCard {
        Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.OutlinedButton(onClick = onMinus) { Text("−") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(unit, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.OutlinedButton(onClick = onPlus) { Text("+") }
        }
        note?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary) }
    }
}

private fun hm(hours: Double) = "%d h %02d min".format(hours.toInt(), ((hours - hours.toInt()) * 60).toInt())

@Composable
private fun SleepGoalCard(nights: List<Reading>, goalMin: Int, setGoal: (Int) -> Unit, times: Times, now: Long) {
    val recent = nights.sortedByDescending { it.time }.take(7)
    val goalH = goalMin / 60.0
    GoalCard("Sleep goal per night", hm(goalH), "tap − or + to change by 30 min", { setGoal(goalMin - 30) }, { setGoal(goalMin + 30) },
        recent.firstOrNull()?.let { times.night(it.endTime ?: it.time, now) + if (it.value >= goalH) ": goal reached" else ": ${hm(goalH - it.value)} short of your goal" })
    if (recent.isNotEmpty()) {
        val max = maxOf(goalH, recent.maxOf { it.value })
        SectionCard {
            Text("Last ${recent.size} nights", style = MaterialTheme.typography.titleMedium)
            recent.forEach { r ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row {
                        // By the morning it ended, like the sleep report. Nights can start before or after midnight.
                        Text(dayFmt.format(Date(r.endTime ?: r.time)), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text((if (r.value >= goalH) "✓ " else "") + hm(r.value), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        Box(Modifier.fillMaxWidth((r.value / max).toFloat().coerceIn(0f, 1f)).height(8.dp).clip(RoundedCornerShape(4.dp))
                            .background(if (r.value >= goalH) SleepPurple else SleepPurple.copy(alpha = 0.55f)))
                    }
                }
            }
        }
    }
}

@Composable
internal fun SummaryRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.padding(start = 12.dp), fontWeight = FontWeight.SemiBold)
    }
}

/** Plain averages over the last 7 days, worked out on the phone from the watch's readings. */
@Composable
private fun WeekPage(readings: Readings, stepGoal: Int, sleepGoalMin: Int) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val days = (0..6).map { today.minusDays(it.toLong()) }
    val since = days.last().atStartOfDay(zone).toInstant().toEpochMilli()
    fun week(t: ReadingType) = readings.since(t, since)

    val stepsByDay = days.associateWith { d -> week(ReadingType.STEPS).filter { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() == d }.sumOf { it.value } }
        .filterValues { it > 0 }
    SectionCard {
        Text("Steps", style = MaterialTheme.typography.titleMedium)
        if (stepsByDay.isEmpty()) Text("No step data yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            SummaryRow("Average per day", "%,d".format(stepsByDay.values.average().toInt()))
            stepsByDay.maxByOrNull { it.value }?.let { SummaryRow("Best day", "${dayFmt.format(Date.from(it.key.atStartOfDay(zone).toInstant()))} · %,d".format(it.value.toInt())) }
            SummaryRow("Goal reached", "${stepsByDay.values.count { it >= stepGoal }} of ${stepsByDay.size} days")
        }
    }
    val nights = week(ReadingType.SLEEP).filter { !it.isNap }
    SectionCard {
        Text("Sleep", style = MaterialTheme.typography.titleMedium)
        if (nights.isEmpty()) Text("No sleep data yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            SummaryRow("Average per night", hm(nights.map { it.value }.average()))
            SummaryRow("Longest night", hm(nights.maxOf { it.value }))
            SummaryRow("Goal reached", "${nights.count { it.value * 60 >= sleepGoalMin }} of ${nights.size} nights")
        }
    }
    val hr = week(ReadingType.HEART_RATE)
    val spo2 = week(ReadingType.SPO2)
    val bp = week(ReadingType.BLOOD_PRESSURE)
    SectionCard {
        Text("Heart and body", style = MaterialTheme.typography.titleMedium)
        if (hr.isEmpty() && spo2.isEmpty() && bp.isEmpty()) Text("No readings yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (hr.isNotEmpty()) {
            SummaryRow("Heart rate, average", "${hr.map { it.value }.average().toInt()} bpm")
            SummaryRow("Heart rate, range", "${hr.minOf { it.value }.toInt()}–${hr.maxOf { it.value }.toInt()} bpm")
        }
        if (spo2.isNotEmpty()) SummaryRow("Blood oxygen, average", "${spo2.map { it.value }.average().toInt()}%")
        if (bp.isNotEmpty()) SummaryRow("Blood pressure, average", "${bp.map { it.value }.average().toInt()}/${bp.mapNotNull { it.value2 }.average().toInt()}")
    }
    Text(
        "These are plain averages of what the watch measured. They are not medical advice.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}