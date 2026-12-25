package com.corewatch.companion.insights

import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.Logs
import com.corewatch.companion.data.toDay
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

enum class SignLevel(val word: String) { NONE("No signs"), MINOR("Minor signs"), MAJOR("Major signs") }

/** What the last nights say about the body. [level] is null as long as it can't be said, and [why] tells the reason. */
class BodySigns(
    val level: SignLevel?,
    val why: String,
    /** What the night heart rate is compared with; null while learning. */
    val usual: Baseline?,
    /** Earlier nights that can be used, for "Learning: 5 of 7 nights". */
    val nights: Int,
    /** How far this night was above usual, and how many nights in a row clearly were. */
    val above: Double? = null,
    val run: Int = 0,
    val reasons: List<String> = emptyList(),
)

/** Mornings with signs that follow each other. */
class Episode(val from: LocalDate, val to: LocalDate, val level: SignLevel, /** Known things that do the same. */ val causes: List<String>, val ill: Boolean)

/**
 * Whether the heart beats faster at night than is usual for this person, which often comes with an infection, in many
 * people days before they feel ill (Mishra 2020, Alavi 2022). Alcohol, a hard workout, travel and stress do the same, so
 * most signs are not an illness.
 */
object Signs {
    /** NightSignal's rule (Alavi 2022): two nights in a row at least this much above usual. */
    const val STEP = 4.0

    /** Nights that are being tested don't count for what is usual. */
    private const val TESTED = 3

    /** The signs on the morning of [days] at [index]. */
    fun of(days: List<DayFacts>, index: Int): BodySigns {
        val today = days[index]
        fun on(ago: Int): DayFacts? { val d = today.date.minusDays(ago.toLong()); var i = index - 1; while (i >= 0 && days[i].date > d) i--; return if (ago == 0) today else days.getOrNull(i)?.takeIf { it.date == d } }
        // The first day that isn't being tested any more.
        var end = index + 1
        while (end > 0 && ChronoUnit.DAYS.between(days[end - 1].date, today.date) < TESTED) end--
        val base = Baseline.before(days, end) { it.nightRate }
        val have = base?.days ?: (0 until end).count { !days[it].ill && days[it].nightRate != null }
        val tonight = today.nightRate
            ?: return BodySigns(null, if (today.sleepMin == null) "No night has been recorded for this morning." else "The watch was off for too much of last night.", base, have)
        if (base == null) return BodySigns(null, "The app is still learning what is usual for you.", null, have)

        // One missing night is filled with the mean of its neighbours, as in the study.
        fun rate(ago: Int): Double? = on(ago)?.nightRate ?: on(ago + 1)?.nightRate?.let { b -> (if (ago == 0) null else on(ago - 1)?.nightRate)?.let { a -> (a + b) / 2 } }
        val before = rate(1) ?: return BodySigns(null, "Two nights are missing. The signs need two nights in a row.", base, have, tonight - base.usual)

        val own = maxOf(STEP, 2 * base.spread)
        fun above(ago: Int) = rate(ago)?.minus(base.usual)
        var run = 0
        while (run < 30 && (above(run) ?: -99.0) >= STEP) run++
        val diff = tonight - base.usual
        val minor = run >= 2
        val strong = diff >= own && before - base.usual >= own
        val second = more(days, end, index, today, on(1))
        val major = strong && ((above(2) ?: -99.0) >= own || second.isNotEmpty())
        val level = if (major) SignLevel.MAJOR else if (minor) SignLevel.MINOR else SignLevel.NONE
        val reasons = buildList {
            val usual = "usual ${base.usual.roundToInt()}"
            when {
                minor -> add("Night heart rate ${tonight.roundToInt()}, $usual, ${count(run)} night in a row")
                diff >= STEP -> add("Night heart rate ${tonight.roundToInt()}, $usual. One night alone says little.")
                else -> add("Night heart rate ${tonight.roundToInt()}, $usual")
            }
            addAll(second)
        }
        return BodySigns(
            level,
            when (level) {
                SignLevel.MAJOR -> "Your body is busy with something. Take it easy today and see how you feel."
                SignLevel.MINOR -> "Your heart beat faster than usual two nights or more. Often there is a simple reason."
                SignLevel.NONE -> if (diff <= -STEP) "Your heart was calmer than on most nights." else "Your night was much like your other nights."
            },
            base, have, diff, run, reasons,
        )
    }

    /** Other values that are clearly different, besides the heart rate. */
    private fun more(days: List<DayFacts>, end: Int, index: Int, today: DayFacts, yesterday: DayFacts?): List<String> = buildList {
        val oxygen = Baseline.before(days, end) { it.spo2?.toDouble() }
        val o2 = today.spo2 ?: yesterday?.spo2
        if (oxygen != null && o2 != null && oxygen.usual - o2 >= maxOf(2.0, 2 * oxygen.spread)) add("Blood oxygen $o2 %, usual ${oxygen.usual.roundToInt()} %")
        val sleep = Baseline.before(days, end) { it.sleepMin?.toDouble() }
        if (sleep != null && today.sleepMin != null) {
            val d = today.sleepMin - sleep.usual
            if (abs(d) >= maxOf(90.0, 2 * sleep.spread)) add("You slept ${Scores.hm(abs(d).roundToInt())} ${if (d > 0) "longer" else "less"} than usual")
        }
        val steps = Baseline.before(days, end) { it.sureSteps }
        val walked = yesterday?.sureSteps
        if (steps != null && walked != null && walked < steps.usual / 2) add("%,d steps yesterday, less than half of your usual %,d".format(walked.toInt(), steps.usual.toInt()))
    }

    private fun count(n: Int) = when (n) { 2 -> "second"; 3 -> "third"; else -> "${n}th" }

    /** Habits of the journal that raise the heart rate at night. */
    private val HABITS = listOf("Alcohol", "Late meal", "Slept somewhere else")

    /** Known things that raise the heart rate on the nights before [index]. They are named next to the signs, never used to hide them. */
    fun causes(days: List<DayFacts>, index: Int, logs: Logs, zone: ZoneId, cycle: List<LocalDate>): List<String> = buildList {
        val date = days[index].date
        val evenings = listOf(date.minusDays(1), date.minusDays(2))
        val usual = days.subList(0, index).filter { it.date > date.minusDays(30) && it.date < date.minusDays(2) && !it.ill }.map { it.load }
        val hard = evenings.any { e -> days.subList(0, index).lastOrNull { it.date == e }?.let { it.load >= 60 && usual.isNotEmpty() && it.load >= 2 * usual.average() } == true }
        if (hard) add("Hard training in the last two days")
        HABITS.forEach { h -> if (evenings.any { e -> logs.on(LogKind.HABIT, e, zone).any { it.text == h && it.value > 0 } }) add("\"$h\" in your journal") }
        val c = Cycle.of(cycle.filter { it <= date }, date)
        if (c.dayOfCycle != null && c.dayOfCycle > c.length / 2 && c.dayOfCycle <= c.length + 3) add("The second half of your cycle, when the heart beats a little faster")
    }

    /** The episodes of the last [length] days, newest first. */
    fun episodes(days: List<DayFacts>, logs: Logs, zone: ZoneId, length: Int): List<Episode> {
        val last = days.lastOrNull()?.date ?: return emptyList()
        val cycle = logs.of(LogKind.PERIOD).map { it.time.toDay(zone) }
        val out = ArrayList<Episode>()
        var i = 0
        while (i < days.size) {
            if (days[i].date <= last.minusDays(length.toLong()) || (days[i].signs ?: 0) == 0) { i++; continue }
            var j = i
            // One morning without a result in between doesn't split an episode.
            while (j + 1 < days.size && ChronoUnit.DAYS.between(days[j].date, days[j + 1].date) <= 2 && ((days[j + 1].signs ?: 0) > 0 || (days[j + 1].signs == null && (days.getOrNull(j + 2)?.signs ?: 0) > 0))) j++
            val part = days.subList(i, j + 1)
            out += Episode(
                days[i].date, days[j].date, SignLevel.entries[part.maxOf { it.signs ?: 0 }], (i..j).flatMap { causes(days, it, logs, zone, cycle) }.distinct(),
                days.any { it.ill && it.date >= days[i].date.minusDays(1) && it.date <= days[j].date.plusDays(3) },
            )
            i = j + 1
        }
        return out.asReversed()
    }
}

/**
 * Rest mode for days when the user is ill. It is stored as entries of [LogKind.REST], one a day at most: value 1 on the day it
 * begins, 0 on the day it is over. Every day from the first to the last is marked as ill.
 */
class RestMode(
    /** The first day of the rest that is on now, or null when it is off. */
    val since: LocalDate?,
    /** Two normal nights are over: time to ask whether to end it. */
    val ask: Boolean,
    /** How many times the user was ill, and how many times body signs were there on the first morning or up to three days before. */
    val times: Int,
    val signsFirst: Int,
) {
    val on get() = since != null

    companion object {
        /** All days marked as ill until [today]. */
        fun days(logs: Logs, today: LocalDate, zone: ZoneId): Set<LocalDate> = runs(logs, today, zone).flatMapTo(HashSet()) { (a, b) -> generateSequence(a) { it.plusDays(1) }.takeWhile { it <= b } }

        /** First and last day of every rest, the oldest first. */
        private fun runs(logs: Logs, today: LocalDate, zone: ZoneId): List<Pair<LocalDate, LocalDate>> {
            val out = ArrayList<Pair<LocalDate, LocalDate>>()
            var start: LocalDate? = null
            logs.of(LogKind.REST).map { it.time.toDay(zone) to (it.value > 0) }.filter { it.first <= today }.forEach { (d, on) ->
                if (on) { if (start == null) start = d } else start?.let { s -> if (d > s) out += s to d.minusDays(1); start = null }
            }
            start?.let { out += it to today }
            return out
        }

        fun on(logs: Logs, today: LocalDate, zone: ZoneId): Boolean = runs(logs, today, zone).lastOrNull()?.second == today

        /** [days] with ill days and signs filled in, the last one today. */
        fun of(days: List<DayFacts>, logs: Logs, today: LocalDate, zone: ZoneId): RestMode {
            val runs = runs(logs, today, zone)
            val since = runs.lastOrNull()?.takeIf { it.second == today }?.first
            val ask = since != null && days.isNotEmpty() && run {
                val i = days.lastIndex
                val base = Baseline.before(days, i) { it.nightRate }
                val nights = listOf(today, today.minusDays(1)).filter { it > since }.map { d -> days.lastOrNull { it.date == d }?.nightRate }
                if (base == null) ChronoUnit.DAYS.between(since, today) >= 5
                else nights.size == 2 && nights.all { it != null && it - base.usual < Signs.STEP }
            }
            val first = runs.count { (a, _) -> days.any { (it.signs ?: 0) > 0 && it.date <= a && it.date >= a.minusDays(3) } }
            return RestMode(since, ask, runs.size, first)
        }
    }
}
