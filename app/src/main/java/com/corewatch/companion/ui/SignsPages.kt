package com.corewatch.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.insights.Baseline
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.RestMode
import com.corewatch.companion.insights.Scores
import com.corewatch.companion.insights.SignLevel
import com.corewatch.companion.insights.Signs
import com.corewatch.companion.insights.Stats
import com.corewatch.companion.sleep.SleepRegularity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// Body signs with rest mode, and how regular the sleep is.

/** Green, amber and red come with the word itself. Red is kept for what is worth acting on. */
internal fun SignLevel.tint(): Color = when (this) { SignLevel.NONE -> GoodGreen; SignLevel.MINOR -> FairAmber; SignLevel.MAJOR -> PoorRed }

private fun LocalDate.noon(x: Insights) = atTime(12, 0).atZone(x.zone).toInstant().toEpochMilli()

@Composable
internal fun SignsPage(vm: AppViewModel, x: Insights) {
    val s = x.signs
    SectionCard {
        Text("This morning", color = MaterialTheme.colorScheme.onSurfaceVariant)
        val level = s.level
        if (level != null) Text(level.word, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = ink(level.tint()))
        else Text(if (s.usual == null) "Still learning" else "Can't say today", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(s.why)
        s.reasons.forEach { Text("• $it", fontSize = 15.sp) }
        if (x.causes.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("This can do the same", fontWeight = FontWeight.SemiBold)
            x.causes.forEach { Text("• $it", fontSize = 15.sp) }
        }
        val b = s.usual
        if (b == null) Learning(s.nights, Baseline.MIN, "nights", "Wear the watch at night. After ${Baseline.MIN} nights the app knows what is usual for you.")
        else Dim("Compared with ${b.days} nights before the last three, so that an illness doesn't count as usual." + if (b.trusted) "" else " From ${Baseline.TRUSTED} nights on it is surer.")
    }
    RestCard(vm, x)

    val nights = remember(x) { x.days.filter { it.date > x.date.minusDays(14) && it.nightRate != null }.map { it.date.noon(x) to it.nightRate!! } }
    if (nights.size >= 2) SectionCard {
        Title("Night heart rate, last 14 nights")
        val from = x.date.minusDays(13).noon(x)
        val to = x.date.noon(x)
        TimeChart(
            nights, HeartRed, from - 6 * 3_600_000L, to + 6 * 3_600_000L, "The band is your usual range. Touch the chart to read a night.",
            { (t, v) -> "Night to ${java.time.Instant.ofEpochMilli(t).atZone(x.zone).toLocalDate().format(shortDay)}: ${"%.0f".format(v)} bpm" },
            listOf(13, 9, 5, 0).map { ago -> x.date.minusDays(ago.toLong()).let { it.noon(x) to it.format(shortDay).substringAfter(' ') } },
            gap = 36 * 3_600_000L, dots = true, line = s.usual?.usual, band = s.usual?.range(Signs.STEP),
        )
    }

    val logs by vm.logs.data.collectAsStateWithLifecycle()
    val episodes = remember(x, logs) { Signs.episodes(x.days, logs, x.zone, 60) }
    SectionCard {
        Title("The last 60 days")
        if (episodes.isEmpty()) Text(if (x.days.any { it.signs != null }) "No signs on any morning." else "Nothing to look back on yet.")
        episodes.forEach { e ->
            val days = if (e.from == e.to) e.from.format(shortDay) else "${e.from.format(shortDay)} to ${e.to.format(shortDay)}"
            EntryRow(e.level.word, (listOf(days) + (if (e.ill) listOf("you were ill") else e.causes.ifEmpty { listOf("no known reason") }).map { it.replaceFirstChar(Char::lowercase) }).joinToString(" · "), "", null)
        }
        x.restMode.takeIf { it.times > 0 }?.let { r ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("You were ill ${times(r.times)}. Signs were there on the first morning or up to three days before it ${times(r.signsFirst)}.")
        }
    }
    SectionCard {
        Title("Tell me in the morning")
        SignsSwitches(vm)
    }
    SectionCard {
        Title("What it can and can't do")
        Text("The heart often beats faster at night when the body fights an infection, in many people days before they feel ill. Minor signs mean two nights in a row at least ${Signs.STEP.toInt()} beats above your usual. Major signs also need a third such night, or something else that is clearly different.")
        Text("Most signs are not an illness: a hard workout, alcohol, a late meal, travel and stress do the same. No signs doesn't mean that you are healthy. If you feel unwell, trust that more than the watch.")
    }
    NotMedical()
}

private fun times(n: Int) = when (n) { 0 -> "never"; 1 -> "once"; 2 -> "twice"; else -> "$n times" }

/** Switches rest mode on and off, and asks to end it when the nights are back to normal. */
@Composable
internal fun RestCard(vm: AppViewModel, x: Insights) {
    val logs by vm.logs.data.collectAsStateWithLifecycle()
    // Straight from the log, so the switch answers at once and not only when all numbers are worked out again.
    val on = remember(logs, x.date) { RestMode.on(logs, x.date, x.zone) }
    SectionCard {
        SwitchRow("Rest mode", "For days when you are ill. Your step goal, move reminders, challenges and plans wait, your streaks are kept, and these days don't count for what is usual for you.", on) { vm.setResting(it) }
        if (on && x.restMode.ask) {
            Text("Your last two nights were back to normal. Do you feel well again?")
            Button(onClick = { vm.setResting(false) }) { Text("End rest mode") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RegularPage(vm: AppViewModel, x: Insights) {
    val r = x.regular
    SectionCard {
        Text("Your last two weeks", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (r != null) {
            BigValue("${r.index}", "of 100 · ${r.word.lowercase()}", MaterialTheme.colorScheme.onSurface)
            Text(
                when {
                    r.index >= SleepRegularity.HIGH -> "In a large study, only a quarter of the people slept as regularly as this. Keep it like that."
                    r.index >= SleepRegularity.LOW -> "Half of all people lie between ${SleepRegularity.LOW} and ${SleepRegularity.HIGH}, and so do you. The easiest way up is to get up at the same time every day."
                    else -> "Three of four people sleep more regularly. Start with one thing: get up at the same time every day, also on free days."
                },
            )
            Dim("Based on ${r.days} days." + if (r.days < 10) " With so few it can still change a good deal." else "")
        } else Learning(x.regularity.days, SleepRegularity.MIN_DAYS, "days", "It needs ${SleepRegularity.MIN_DAYS} days in a row or nearly so, with the watch on day and night. Taking it off for a charge is fine.")
    }

    val data by vm.repo.data.collectAsStateWithLifecycle()
    val rows = remember(data, x.date) { SleepRegularity.picture(data.of(ReadingType.SLEEP), data.since(ReadingType.HEART_RATE, x.midnight() - 16 * 86_400_000L).map { it.time }, x.date, x.zone) }
    if (rows.any { it.asleep.isNotEmpty() }) SectionCard {
        Title("When you slept")
        val usual = remember(x) {
            val near = x.days.filter { it.date > x.date.minusDays(14) && it.bedMin != null && it.wakeMin != null }
            if (near.size < 3) null else Stats.median(near.map { it.bedMin!!.toDouble() })!!.roundToInt() to Stats.median(near.map { it.wakeMin!!.toDouble() })!!.roundToInt()
        }
        NightsPicture(rows, usual)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Legend(SleepPurple, "Asleep"); Legend(MaterialTheme.colorScheme.outline, "Awake") }
        Dim("Where a row is empty the watch was off. " + if (usual != null) "The dashed lines are your usual start and end of the night." else "")
    }

    SectionCard {
        Title("Free days and workdays")
        val free = x.goals.freeDays
        val shift = x.shift
        when {
            shift == null -> Text("After a few weeks you see here how much your sleep moves on free days.")
            abs(shift) < 30 -> Text("On free days you sleep at about the same time as on workdays. That spares your body clock.")
            else -> {
                Text(Scores.hm(abs(shift)), fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text(if (shift > 0) "later on free days" else "earlier on free days", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("That is like travelling ${if (abs(shift) >= 90) "through ${(abs(shift) / 60.0).roundToInt()} time zones" else "to the next time zone"} and back every week.")
            }
        }
        Dim("Measured at the middle of your sleep, over the last four weeks. Which days are you free?")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DayOfWeek.entries.forEach { d ->
                val bit = 1 shl (d.value - 1)
                FilterChip(free and bit != 0, { vm.setFreeDays(free xor bit) }, { Text(d.getDisplayName(TextStyle.SHORT, Locale.getDefault())) })
            }
        }
    }

    val past = remember(x) { x.days.filter { it.sri != null && it.date > x.date.minusDays(90) }.map { it.date.noon(x) to it.sri!!.toDouble() } }
    if (past.size >= 5) SectionCard {
        Title("How it changed")
        val from = past.first().first
        val to = past.last().first
        fun name(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(x.zone).toLocalDate().format(shortDay).substringAfter(' ')
        TimeChart(
            past, SleepPurple, from, to, "The band is where half of all people are. Touch the chart to read a day.", { (t, v) -> "${name(t)}: ${v.roundToInt()} of 100" },
            listOf(from, (from + to) / 2, to).map { it to name(it) }, gap = 3 * 86_400_000L, band = SleepRegularity.LOW.toDouble()..SleepRegularity.HIGH.toDouble(),
        )
    }
    SectionCard {
        Title("How it is worked out")
        Text("For every minute the app checks whether you were asleep or awake, and whether that was the same 24 hours later. 100 means every day is the same, 0 means there is no pattern. Naps count too, and time without the watch is left out.")
        Text("In a study of 61,000 people, regular sleep went together with a longer life even more than long sleep did.")
    }
    NotMedical()
}
