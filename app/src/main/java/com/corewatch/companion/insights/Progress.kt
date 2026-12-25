package com.corewatch.companion.insights

import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.Logs
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Readings
import com.corewatch.companion.data.toDay
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** A best-ever. */
class Record(val name: String, val value: String, val day: LocalDate)

class Streak(val name: String, val now: Int, val best: Int)

/** [progress] 0 … 1. [earned] is the day it was reached, null while it is still open. */
class Badge(val id: String, val name: String, val text: String, val progress: Double, val state: String, val earned: LocalDate?)

class Challenge(val name: String, val text: String, val have: Double, val goal: Double, val unit: String, val left: String) {
    val progress get() = if (goal <= 0) 0.0 else (have / goal).coerceIn(0.0, 1.0)
    val done get() = goal > 0 && have >= goal
}

object Progress {

    fun records(days: List<DayFacts>, data: Readings, zone: ZoneId): List<Record> {
        val out = mutableListOf<Record>()
        fun best(name: String, pick: (DayFacts) -> Int?, format: (Int) -> String, lowest: Boolean = false) {
            val with = days.mapNotNull { d -> pick(d)?.takeIf { it > 0 }?.let { d.date to it } }
            val b = (if (lowest) with.minByOrNull { it.second } else with.maxByOrNull { it.second }) ?: return
            out += Record(name, format(b.second), b.first)
        }
        best("Most steps in a day", { it.steps }, { "%,d".format(it) })
        best("Longest distance in a day", { it.meters }, { "%.2f km".format(it / 1000.0) })
        best("Most active calories in a day", { it.kcal }, { "$it kcal" })
        best("Most active minutes in a day", { it.activeMin }, { "$it min" })
        best("Longest night", { it.sleepMin }, { Scores.hm(it) })
        best("Best sleep score", { it.sleepScore }, { "$it" })
        best("Lowest resting heart rate", { it.restingHr }, { "$it bpm" }, lowest = true)
        val w = data.of(ReadingType.EXERCISE).filter { it.workout != null }
        w.maxByOrNull { it.value }?.let { out += Record("Longest workout", Scores.hm(it.value.roundToInt()), it.time.toDay(zone)) }
        w.filter { it.workout!!.meters > 0 }.maxByOrNull { it.workout!!.meters }?.let { out += Record("Longest distance in a workout", "%.2f km".format(it.workout!!.meters / 1000.0), it.time.toDay(zone)) }
        w.filter { it.workout!!.meters >= 1000 }.minByOrNull { it.value / it.workout!!.meters }?.let { out += Record("Fastest average pace", pace(it), it.time.toDay(zone)) }
        return out
    }

    /** Average pace of a workout, "7:35 /km". */
    fun pace(r: Reading): String {
        val s = (r.value * 60 / (r.workout!!.meters / 1000.0)).roundToInt()
        return "%d:%02d /km".format(s / 60, s % 60)
    }

    /**
     * Days in a row for which [ok] holds. Today only counts once it is reached, and doesn't break a streak before that. Days
     * marked as ill neither count nor break it.
     */
    fun streak(name: String, days: List<DayFacts>, today: LocalDate, ok: (DayFacts) -> Boolean): Streak {
        val good = days.filter(ok).map { it.date }.toSet()
        val ill = days.filter { it.ill }.map { it.date }.toSet() - good
        var now = 0
        var d = if (today in good) today else today.minusDays(1)
        while (d in good || d in ill) { if (d in good) now++; d = d.minusDays(1) }
        var best = 0
        var run = 0
        var last: LocalDate? = null
        good.sorted().forEach { g ->
            run = if (last?.let { follows(it, g, ill) } == true) run + 1 else 1
            last = g
            best = maxOf(best, run)
        }
        return Streak(name, now, best)
    }

    /** Whether [next] is the day after [last], not counting days marked as ill in between. */
    private fun follows(last: LocalDate, next: LocalDate, ill: Set<LocalDate>): Boolean {
        var d = last.plusDays(1)
        while (d < next && d in ill) d = d.plusDays(1)
        return d == next
    }

    fun badges(days: List<DayFacts>, logs: Logs, stepGoal: Int, sleepGoalMin: Int, waterGoal: Int, today: LocalDate, zone: ZoneId): List<Badge> {
        // Once earned a badge stays, also when the goal is raised or the readings get old.
        val kept = logs.of(LogKind.BADGE).associate { it.extra.orEmpty() to it.time.toDay(zone) }
        val out = mutableListOf<Badge>()
        fun add(id: String, name: String, text: String, have: Double, goal: Double, state: String, on: LocalDate?) {
            out += Badge(id, name, text, (have / goal).coerceIn(0.0, 1.0), state, kept[id] ?: on?.takeIf { have >= goal })
        }

        val top = days.maxOfOrNull { it.steps } ?: 0
        for ((n, name) in listOf(5_000 to "First steps", 10_000 to "Ten thousand", 15_000 to "City walker", 20_000 to "Long hauler", 30_000 to "Unstoppable")) {
            add("steps-$n", name, "%,d steps in one day".format(n), top.toDouble(), n.toDouble(), "best %,d".format(top), days.firstOrNull { it.steps >= n }?.date)
        }

        val total = days.sumOf { it.meters } / 1000.0
        for ((km, name) in listOf(42 to "Marathon", 100 to "Hundred", 250 to "Explorer", 500 to "Country crosser", 1000 to "Thousand")) {
            var sum = 0.0
            val on = days.firstOrNull { sum += it.meters / 1000.0; sum >= km }?.date
            add("km-$km", name, "$km km in total", total, km.toDouble(), "%.1f km".format(total), on)
        }

        val ill = days.filter { it.ill }.map { it.date }.toSet()
        fun runs(id: String, name: String, text: String, n: Int, ok: (DayFacts) -> Boolean) {
            var run = 0
            var last: LocalDate? = null
            var best = 0
            var on: LocalDate? = null
            days.filter(ok).forEach { d ->
                run = if (last?.let { follows(it, d.date, ill) } == true) run + 1 else 1
                last = d.date
                best = maxOf(best, run)
                if (run >= n && on == null) on = d.date
            }
            add(id, name, text, best.toDouble(), n.toDouble(), "best run $best", on)
        }
        runs("goal-3", "Warming up", "Step goal 3 days in a row", 3) { it.steps >= stepGoal }
        runs("goal-7", "Perfect week", "Step goal 7 days in a row", 7) { it.steps >= stepGoal }
        runs("goal-30", "Perfect month", "Step goal 30 days in a row", 30) { it.steps >= stepGoal }
        runs("sleep-3", "Well rested", "Sleep goal 3 nights in a row", 3) { (it.sleepMin ?: 0) >= sleepGoalMin }
        runs("sleep-7", "Sleep master", "Sleep goal 7 nights in a row", 7) { (it.sleepMin ?: 0) >= sleepGoalMin }

        days.filter { it.sleepScore != null }.maxByOrNull { it.sleepScore!! }.let { b ->
            add("score-85", "Deep sleeper", "Sleep score of 85 or more", (b?.sleepScore ?: 0).toDouble(), 85.0, "best ${b?.sleepScore ?: "--"}", days.firstOrNull { (it.sleepScore ?: 0) >= 85 }?.date)
        }
        val mostActive = days.maxByOrNull { it.activeHours }
        add("hours-9", "On the move", "250 steps in 9 different hours of a day", (mostActive?.activeHours ?: 0).toDouble(), 9.0, "best ${mostActive?.activeHours ?: 0} hours", days.firstOrNull { it.activeHours >= 9 }?.date)

        val sessions = (days.flatMap { d -> List(d.workouts) { d.date } } + logs.of(LogKind.GUIDED).filter { it.value2 != 1.0 }.map { it.time.toDay(zone) }).sorted()
        for ((n, name) in listOf(1 to "Off the couch", 10 to "Regular", 50 to "Athlete", 100 to "Centurion")) {
            add("workouts-$n", name, if (n == 1) "First workout" else "$n workouts", sessions.size.toDouble(), n.toDouble(), "${sessions.size} so far", sessions.getOrNull(n - 1))
        }

        val breaths = logs.of(LogKind.BREATHE).map { it.time.toDay(zone) }
        add("breathe-1", "Deep breath", "First breathing exercise", breaths.size.toDouble(), 1.0, "${breaths.size} so far", breaths.firstOrNull())
        add("breathe-10", "Calm mind", "10 breathing exercises", breaths.size.toDouble(), 10.0, "${breaths.size} so far", breaths.getOrNull(9))
        val water = logs.of(LogKind.WATER).groupBy { it.time.toDay(zone) }.filterValues { l -> l.sumOf { it.value } >= waterGoal }.keys.sorted()
        add("water-1", "Hydrated", "Water goal reached", water.size.toDouble(), 1.0, "${water.size} days", water.firstOrNull())
        add("water-7", "Waterfall", "Water goal on 7 days", water.size.toDouble(), 7.0, "${water.size} days", water.getOrNull(6))
        val journal = logs.of(LogKind.HABIT).map { it.time.toDay(zone) }.distinct()
        add("journal-7", "Dear diary", "Journal filled in on 7 days", journal.size.toDouble(), 7.0, "${journal.size} days", journal.getOrNull(6))
        return out
    }

    /** Goals against yourself: this week and this month. A week starts on Monday. */
    fun challenges(days: List<DayFacts>, logs: Logs, stepGoal: Int, sleepGoalMin: Int, waterGoal: Int, today: LocalDate, zone: ZoneId): List<Challenge> {
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val week = days.filter { it.date >= monday }
        val lastWeek = days.filter { it.date >= monday.minusDays(7) && it.date < monday }
        val first = today.withDayOfMonth(1)
        val month = days.filter { it.date >= first }
        val weekLeft = left(ChronoUnit.DAYS.between(today, monday.plusDays(6)).toInt())
        val monthLeft = left(today.lengthOfMonth() - today.dayOfMonth)
        val water = logs.of(LogKind.WATER).filter { it.time.toDay(zone) >= monday }.groupBy { it.time.toDay(zone) }.count { (_, l) -> l.sumOf { it.value } >= waterGoal }
        return listOfNotNull(
            Challenge("150 active minutes", "This week, as the WHO advises. Vigorous minutes count double.", week.sumOf { it.activeMin }.toDouble(), 150.0, "min", weekLeft),
            lastWeek.sumOf { it.steps }.takeIf { it > 0 }?.let { Challenge("Beat last week", "Walk more than the %,d steps of last week.".format(it), week.sumOf { d -> d.steps }.toDouble(), it + 1.0, "steps", weekLeft) },
            Challenge("Five good nights", "Reach your sleep goal on 5 nights this week.", week.count { (it.sleepMin ?: 0) >= sleepGoalMin }.toDouble(), 5.0, "nights", weekLeft),
            Challenge("Water week", "Reach your water goal on 5 days this week.", water.toDouble(), 5.0, "days", weekLeft),
            Challenge(
                "%,d steps in ${today.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())}".format(stepGoal * today.lengthOfMonth()),
                "Your daily goal, every day of the month.", month.sumOf { it.steps }.toDouble(), (stepGoal * today.lengthOfMonth()).toDouble(), "steps", monthLeft,
            ),
        )
    }

    private fun left(days: Int) = when (days) { 0 -> "last day"; 1 -> "1 day left"; else -> "$days days left" }
}

/** What a habit seems to do to the night after it. [clear] is false as long as the difference may well be chance. */
class HabitEffect(val habit: String, val sleepDiff: Int?, val readinessDiff: Int?, val yes: Int, val no: Int, val clear: Boolean = false) {
    val known get() = sleepDiff != null
}

object Journal {
    /**
     * Nights after a yes and after a no needed before a comparison is shown. With four of each, 4 to 5 of 40 comparisons
     * looked real by pure chance (`tools/research/alerts_sim.py`).
     */
    const val MIN_DAYS = 10

    val DEFAULT_HABITS = listOf(
        "Caffeine after 2 pm", "Alcohol", "Late meal", "Screen in bed", "Read before bed", "Meditated", "Stressful day", "Felt ill", "Slept somewhere else",
    )

    /** Compares the night after days with the habit with the night after days without it. Days that weren't filled in don't count. */
    fun effects(logs: Logs, days: List<DayFacts>, zone: ZoneId): List<HabitEffect> {
        val byDate = days.associateBy { it.date }
        /** The values after a yes and after a no. */
        class Sides(val yes: List<Double>, val no: List<Double>) {
            val enough = yes.size >= MIN_DAYS && no.size >= MIN_DAYS
            val diff = if (enough) (yes.average() - no.average()).roundToInt() else null
            val chance = if (enough) Stats.chance(yes, no) else null
        }
        val all = logs.of(LogKind.HABIT).groupBy { it.text }.map { (habit, entries) ->
            val nights = entries.mapNotNull { e -> byDate[e.time.toDay(zone).plusDays(1)]?.takeIf { !it.ill }?.let { (e.value > 0) to it } }
            fun sides(pick: (DayFacts) -> Int?) = Sides(nights.mapNotNull { (y, d) -> if (y) pick(d)?.toDouble() else null }, nights.mapNotNull { (y, d) -> if (!y) pick(d)?.toDouble() else null })
            Triple(habit, sides { it.sleepScore }, sides { it.readiness })
        }
        // All comparisons on the page count, or with enough habits one would always look like a cause.
        val real = Stats.believable(all.map { it.second.chance } + all.map { it.third.chance })
        return all.mapIndexed { i, (habit, sleep, ready) ->
            HabitEffect(habit, sleep.diff, ready.diff, sleep.yes.size, sleep.no.size, clear = real[i])
        }.sortedWith(compareByDescending<HabitEffect> { it.clear }.thenByDescending { it.known }.thenBy { it.sleepDiff ?: 0 })
    }
}

/** Period dates, worked out from the days that were marked. */
class Cycle(val starts: List<LocalDate>, val length: Int, val measured: Boolean, val dayOfCycle: Int?, val next: LocalDate?, val fertile: ClosedRange<LocalDate>?) {
    companion object {
        fun of(periodDays: Collection<LocalDate>, today: LocalDate): Cycle {
            val sorted = periodDays.toSortedSet().toList()
            // A gap of a day or two inside a period is not a new cycle.
            val starts = sorted.filterIndexed { i, d -> i == 0 || ChronoUnit.DAYS.between(sorted[i - 1], d) > 10 }
            val lengths = starts.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }.filter { it in 15..60 }.takeLast(6)
            val length = if (lengths.isEmpty()) 28 else lengths.average().roundToInt()
            val last = starts.lastOrNull() ?: return Cycle(starts, length, false, null, null, null)
            val next = last.plusDays(length.toLong())
            return Cycle(
                starts, length, lengths.isNotEmpty(), (ChronoUnit.DAYS.between(last, today).toInt() + 1).takeIf { it in 1..90 }, next,
                next.minusDays(19)..next.minusDays(13),
            )
        }
    }
}
