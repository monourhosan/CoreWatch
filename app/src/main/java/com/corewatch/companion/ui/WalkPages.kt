package com.corewatch.companion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.toDay
import com.corewatch.companion.insights.Burn
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.Scores
import com.corewatch.companion.insights.Walk
import com.corewatch.companion.insights.Walking
import com.corewatch.companion.insights.Walks
import kotlin.math.abs
import kotlin.math.roundToInt

// Walking, and the calories burned through the day.

private const val OUTDOOR_WALK = 11

/** What the body burns without moving. Grey, because it is there whatever one does. */
private val LivingGrey = Color(0xFF9A9AA0)
private fun km(meters: Int) = "%.1f km".format(meters / 1000.0)

/** Starts and stops an outdoor walk on the watch, so it measures heart rate and steps every minute. */
@Composable
private fun StartWalk(vm: AppViewModel) {
    val link by vm.ble.state.collectAsStateWithLifecycle()
    val sport by vm.sportState.collectAsStateWithLifecycle()
    when {
        link != ConnState.CONNECTED -> Dim("The watch isn't connected. You can start \"Outdoor walking\" on the watch itself.")
        (sport ?: 0) != 0 -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (sport == 2) "The recording is paused." else "The watch is recording.", Modifier.weight(1f))
            OutlinedButton(onClick = vm::stopWorkout) { Text("Stop") }
        }
        else -> Button(onClick = { vm.startWorkout(OUTDOOR_WALK) }, Modifier.fillMaxWidth()) { Text("Start a walk") }
    }
}

/** Minutes walked on each of the last seven days, the brisk ones at the bottom. */
@Composable
private fun WalkDays(x: Insights, height: androidx.compose.ui.unit.Dp = 150.dp) {
    val dates = (6 downTo 0).map { x.date.minusDays(it.toLong()) }
    val by = remember(x) { x.walking.walks.groupBy { it.start.toDay(x.zone) } }
    val brisk = dates.map { d -> by[d].orEmpty().sumOf { it.brisk }.toDouble() }
    val easy = dates.mapIndexed { i, d -> by[d].orEmpty().sumOf { it.minutes } - brisk[i] }
    StackChart(
        brisk, easy, ActivityOrange, ZoneTints[0], "Minutes of walking by day", { i -> "${dates[i].format(shortDay)}: ${Scores.hm((brisk[i] + easy[i]).toInt())}, ${brisk[i].toInt()} min brisk" }, { dates[it].letter() }, height = height,
    )
}

/** What the latest measured walk said about the heart, in one sentence. */
private fun heartLine(k: Walking): String? {
    val p = k.last?.pulse ?: return null
    val d = k.odd
    return when {
        k.usual == null -> "$p bpm at your usual pace on your latest walk."
        d == null -> "Your heart at your usual pace: $p bpm, normal for you."
        else -> "Your heart at your usual pace: $p bpm, ${abs(d)} ${if (d > 0) "more" else "less"} than usual."
    }
}

@Composable
private fun CardHead(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, big: String, small: String, onClick: () -> Unit) {
    Row(Modifier.clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            CardTitle(icon, ActivityOrange, name)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(big, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(small, Modifier.padding(bottom = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(Icons.Filled.ChevronRight, name, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Walking on the front page. */
@Composable
internal fun WalkingCard(vm: AppViewModel, x: Insights, open: (String) -> Unit) {
    val k = x.walking
    SectionCard {
        CardHead(Icons.Filled.Hiking, "Walking", Scores.hm(k.week.minutes), " in 7 days, ${km(k.week.meters)}") { open("walking") }
        if (k.walks.isNotEmpty()) WalkDays(x, 90.dp)
        val today = k.walks.filter { it.start.toDay(x.zone) == x.date }
        if (today.isNotEmpty()) Text("Today: ${Scores.hm(today.sumOf { it.minutes })}, ${km(today.sumOf { it.meters })}.")
        heartLine(k)?.let { Text(it) }
        Dim(k.advice)
        StartWalk(vm)
    }
}

/** Calories on the front page. */
@Composable
internal fun BurnCard(x: Insights, open: (String) -> Unit) {
    val b = x.burn
    SectionCard {
        if (b == null) {
            CardHead(Icons.Filled.LocalFireDepartment, "Calories burned", "--", "") { open("burn") }
            Dim("For this the app needs your age, sex, height and weight.")
        } else {
            CardHead(Icons.Filled.LocalFireDepartment, "Calories burned", "${b.average}", " kcal an hour today") { open("burn") }
            BurnHours(x, b, 100.dp)
            Text("%,d kcal so far, about %,d by midnight.".format(b.soFar, b.expected))
        }
    }
}

@Composable
private fun BurnHours(x: Insights, b: Burn, height: androidx.compose.ui.unit.Dp) {
    val times = rememberTimes()
    fun hour(h: Int) = times.clock(x.midnight() + h * 3_600_000L).replace(":00", "")
    StackChart(
        b.living, b.moving, LivingGrey, ActivityOrange, "kcal in each hour",
        { h ->
            val all = b.living[h] + b.moving[h]
            "${hour(h)} to ${hour(h + 1)}: " + (if (all > 0) "%.0f kcal".format(all) + (if (b.moving[h] >= 1) ", %.0f from moving".format(b.moving[h]) else "") else "still to come") + (b.usual?.let { " · usually %.0f".format(it[h]) } ?: "")
        },
        { h -> if (h % 6 == 0) hour(h) else null }, b.usual, height,
    )
}

@Composable
internal fun BurnPage(vm: AppViewModel, x: Insights, open: (String) -> Unit) {
    val b = x.burn
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    if (b == null) {
        SectionCard {
            Text("How much you burn depends on your age, sex, height and weight.")
            Button(onClick = { open("profile") }) { Text("Fill them in") }
        }
        return
    }
    SectionCard {
        Text("Today so far", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigValue("%,d".format(b.soFar), "kcal", MaterialTheme.colorScheme.onSurface)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Stat("an hour, on average", "${b.average}")
            Stat("in the last hour", b.lastHour?.toString() ?: "--")
            Stat("by midnight", "%,d".format(b.expected))
        }
    }
    SectionCard {
        Title("Hour by hour")
        BurnHours(x, b, 170.dp)
        Legend(LivingGrey, "Your body, asleep or awake")
        Legend(ActivityOrange, "Walking and sport")
        Dim(if (b.usual != null) "The short lines show what each hour usually burns, from your last two weeks. Touch a bar to read it." else "Touch a bar to read it. After ${Burn.ENOUGH} days with the watch on, lines show what each hour usually burns.")
    }
    SectionCard {
        Title("What you burn in an hour")
        val most = b.walking.coerceAtLeast(1).toFloat()
        BarRow("Asleep", "${b.sleeping} kcal", b.sleeping / most, SleepPurple)
        BarRow("Awake, sitting or standing", "${b.quiet} kcal", b.quiet / most, LivingGrey)
        BarRow("Walking at your usual pace", "${b.walking} kcal", 1f, ActivityOrange, "That is about ${b.perKm} kcal for each kilometre.")
    }
    SectionCard {
        Title("Today")
        SummaryRow("Your body, asleep and awake", "%,d kcal".format(b.soFar - b.moved))
        SummaryRow("Added by walking and sport", "%,d kcal".format(b.moved))
        val eaten = logs.on(LogKind.FOOD, x.date, x.zone).sumOf { it.value }.roundToInt()
        if (eaten > 0) SummaryRow("Eaten so far", "%,d kcal".format(eaten))
        b.usualDay?.let { SummaryRow("A usual day, all in all", "%,d kcal".format(it)) }
    }
    WeekBars(x, "Burned by day", ActivityOrange, format = { "%,.0f kcal".format(it) }) { it.burn?.toDouble() }
    TextButton(onClick = { open("trends:BURN") }) { Text("Longer trend") }
    SectionCard {
        Title("How it is worked out")
        Text("Asleep you burn what a body of your size and age needs at rest. Awake it is 1.4 times as much. For walking the app uses your weight, your steps each minute and your step length; for other sport your heart rate.")
        Dim("The watch's own \"active calories\" are different: they leave out everything you burn without moving, and count a recorded walk about twice as high as the same steps without a recording. That is why this page doesn't use them.")
        Dim("This is an estimate. Hills, wind, carrying something and your own body can easily make 10 to 20 % difference. Compare days with each other rather than trusting a single number.")
    }
}

@Composable
internal fun WalkingPage(vm: AppViewModel, x: Insights, open: (String) -> Unit) {
    val k = x.walking
    val times = rememberTimes()
    SectionCard {
        Text("Last 7 days", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Scores.hm(k.week.minutes), fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Stat(if (k.week.walks == 1) "walk" else "walks", "${k.week.walks}")
            Stat("distance", km(k.week.meters))
            Stat(if (k.week.days == 1) "day" else "days", "${k.week.days}")
            Stat("the week before", Scores.hm(k.before.minutes))
        }
        StartWalk(vm)
    }
    SectionCard {
        Title("Next step")
        Text(k.advice)
        k.advicePage?.let { p -> TextButton(onClick = { open(p) }) { Text(if (p.startsWith("routine")) "Open the guided walk" else "Why") } }
    }
    SectionCard {
        Title("Your heart at walking pace")
        val p = k.last?.pulse
        if (p == null) Dim("Record your walks on the watch. From walks of 20 minutes or more the app reads how fast your heart beats at your usual pace. That shows over the weeks whether you get fitter.")
        else {
            BigValue("$p", "bpm at ${k.cadence} steps a minute", MaterialTheme.colorScheme.onSurface)
            val d = k.odd
            Text(
                when {
                    k.usual == null -> "On your latest walk, ${times.full(k.last.start)}."
                    d == null -> "Normal for you: your walks before were around ${k.usual}."
                    else -> "${abs(d)} ${if (d > 0) "more" else "less"} than usual (${k.usual}). " + if (d > 0) "Heat, coffee, little sleep or a cold coming on can do that. One walk alone says little." else "A rested body or cooler air can do that."
                },
            )
            if (k.usual == null) Learning(k.measured.size - 1, Walking.ENOUGH, "walks", "Then the app knows what is usual for you.")
            val pts = k.measured.map { it.start to it.pulse!!.toDouble() }
            if (pts.size >= 2) TimeChart(
                pts, HeartRed, pts.first().first, pts.last().first, "One dot for each walk" + if (k.usual != null) ", shaded: usual for you" else "", { "${times.full(it.first)}: ${it.second.toInt()} bpm" },
                listOf(pts.first().first to times.day(pts.first().first), pts.last().first to times.day(pts.last().first)), gap = Long.MAX_VALUE, dots = true,
                lo = pts.minOf { it.second } - 6, hi = pts.maxOf { it.second } + 6, band = k.usual?.let { u -> (u - Walking.ODD + 1.0)..(u + Walking.ODD - 1.0) },
            )
            k.trend.let { t ->
                if (t == null) Dim("Fewer beats at the same pace mean that you got fitter. To see that the app needs four walks from the last two weeks and four from one to three months ago.")
                else Text(if (abs(t) < 4) "The same as one to three months ago." else "${abs(t)} ${if (t < 0) "less than one to three months ago: you got fitter." else "more than one to three months ago."}")
            }
        }
    }
    SectionCard {
        Title("Day by day")
        WalkDays(x)
        Legend(ActivityOrange, "Brisk: ${Walks.BRISK} steps a minute or more")
        Legend(ZoneTints[0], "Slower")
        BarRow("Brisk walking, last 7 days", "${k.week.brisk} of ${Walking.GOAL} min", k.week.brisk / Walking.GOAL.toFloat(), ActivityOrange, "The WHO advises 150 to 300 minutes a week that make you breathe faster.")
        if (k.week.fast > 0) SummaryRow("Very fast, ${Walks.fast(x.goals.body.age)} steps or more", "${k.week.fast} min")
    }
    SectionCard {
        Title("Your walks")
        if (k.walks.isEmpty()) Text("None yet. A walk counts from ${Walks.SHORTEST} minutes on.")
        k.walks.asReversed().take(20).forEachIndexed { i, w ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            WalkRow(w, times.full(w.start)) { open("workout:${w.id}") }
        }
        if (k.walks.any { it.id == null }) Dim("Walks without a heart rate were found in your steps. When you start them on the watch, it measures your heart every minute.")
    }
    if (k.walks.size >= 3) SectionCard {
        Title("Your best")
        val longest = k.walks.maxBy { it.minutes }
        val farthest = k.walks.maxBy { it.meters }
        EntryRow("Longest walk", times.day(longest.start), Scores.hm(longest.minutes), null)
        EntryRow("Farthest walk", times.day(farthest.start), km(farthest.meters), null)
        k.walks.filter { it.pulse != null && it.minutes >= 30 }.maxByOrNull { it.cadence ?: 0 }?.let { EntryRow("Fastest walk of 30 minutes or more", times.day(it.start), "${it.cadence} steps/min", null) }
    }
    TextButton(onClick = { open("trends:WALKING") }) { Text("Longer trend") }
    Dim("The watch has no GPS. Distance is your steps times a step length that it takes from your height, so it can be off by some percent, and more on a day with short steps.")
}

@Composable
private fun WalkRow(w: Walk, title: String, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().then(if (w.id != null) Modifier.clickable(onClick = onOpen) else Modifier).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Dim(listOfNotNull(Scores.hm(w.minutes), km(w.meters), w.cadence?.let { "$it steps/min" }, w.pulse?.let { "$it bpm" }, w.kcal?.let { "$it kcal" }).joinToString(" · "))
        }
        if (w.id != null) Icon(Icons.Filled.ChevronRight, "Open", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}