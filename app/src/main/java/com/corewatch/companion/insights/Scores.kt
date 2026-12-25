package com.corewatch.companion.insights

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.reminders.ReminderRules
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One part of a score, 0 … 100. */
class Part(val name: String, val points: Int, val value: String, val explain: String)

/** How ready the body is for a hard day (Google and Garmin call it readiness, WHOOP recovery, Samsung energy score). */
class Readiness(val score: Int, val parts: List<Part>) {
    val word get() = when { score >= 75 -> "High"; score >= 50 -> "Fair"; else -> "Low" }
}

/** Load over weeks: whether training builds up, holds or falls off. */
class Training(
    val week: Double,
    /** Usual load per week over the last 28 days, or null in the first two weeks. */
    val usual: Double?,
    val ratio: Double?,
    val status: String,
    val explain: String,
    /** The range for this week in load, null while learning. */
    val target: ClosedFloatingPointRange<Double>?,
    val activeMinWeek: Int,
    val recoveryHours: Int,
)

/** A measurement against the user's own usual range. */
class Vital(val name: String, val unit: String, val value: Double, val usual: ClosedFloatingPointRange<Double>?) {
    val inRange: Boolean? get() = usual?.let { value in it }
    val status get() = when (inRange) { null -> "Learning your usual range"; true -> "In your usual range"; false -> if (value > usual!!.endInclusive) "Higher than usual" else "Lower than usual" }
}

class SleepPlan(val needMin: Int, val goalMin: Int, val debtMin: Int, val effortMin: Int, val napMin: Int, val wakeMinute: Int, val bedMinute: Int, val weekDebtMin: Int) {
    /** The sleep that is still possible when the bedtime has passed at [minuteOfDay], or null when it hasn't. */
    fun leftIfLate(minuteOfDay: Int): Int? = Math.floorMod(minuteOfDay - bedMinute, 1440).let { since -> (needMin - since).takeIf { since >= 15 && it > 0 } }
}

class Fitness(val vo2max: Double, val fitnessAge: Int, val rest: Int)

object Scores {
    /** A week with this load has about an hour of moderate exercise on most days. */
    private const val HIGH_WEEK = 350.0
    const val TOO_MUCH = "Too much too soon"

    private fun avg(v: List<Int>) = v.takeIf { it.isNotEmpty() }?.average()

    /** [day] must be the last entry of [days]. Null without a night that ended on that day. */
    fun readiness(days: List<DayFacts>, index: Int, sleepGoalMin: Int): Readiness? {
        val d = days[index]
        val sleep = d.sleepScore ?: return null
        val before = days.subList(0, index).filter { it.date >= d.date.minusDays(28) }
        val parts = mutableListOf<Pair<Part, Int>>()
        parts += Part("Sleep", sleep, "score $sleep", "Last night's sleep score. It counts for the most.") to 40

        val rest = d.nightHr ?: d.restingHr
        val usual = avg(before.takeLast(14).mapNotNull { it.nightHr ?: it.restingHr }.takeIf { it.size >= 3 }.orEmpty())
        if (rest != null && usual != null) {
            val diff = rest - usual
            val p = interp(diff, -3.0 to 100.0, 0.0 to 88.0, 3.0 to 62.0, 6.0 to 35.0, 10.0 to 5.0).roundToInt()
            parts += Part(
                "Night heart rate", p, "$rest bpm",
                when {
                    abs(diff) < 2 -> "As usual for you (${usual.roundToInt()} bpm)."
                    diff > 0 -> "${diff.roundToInt()} bpm above your usual ${usual.roundToInt()}. Hard training, a late meal, alcohol, stress or an infection can do that."
                    else -> "${(-diff).roundToInt()} bpm below your usual ${usual.roundToInt()}, a sign of good recovery."
                },
            ) to 30
        }
        val yesterday = before.lastOrNull()?.takeIf { it.date == d.date.minusDays(1) }
        if (yesterday != null) {
            val normal = before.map { it.load }.average().coerceAtLeast(15.0)
            val p = if (yesterday.load < 20) 100 else interp(yesterday.load / normal, 1.0 to 95.0, 2.0 to 65.0, 4.0 to 25.0).roundToInt()
            parts += Part(
                "Yesterday's effort", p, "%.1f of 21".format(yesterday.effort),
                if (p >= 80) "Not more than your body is used to." else "More than you are used to, so your body is still recovering.",
            ) to 20
        }
        val recent = (before + d).filter { it.date > d.date.minusDays(3) }.mapNotNull { it.sleepMin }
        if (recent.size >= 2) {
            val debt = recent.sumOf { (sleepGoalMin - it).coerceAtLeast(0) }
            val p = interp(debt.toDouble(), 0.0 to 100.0, 60.0 to 85.0, 180.0 to 45.0, 360.0 to 0.0).roundToInt()
            parts += Part("Sleep debt", p, if (debt < 15) "none" else hm(debt), "What you are short of your sleep goal over the last ${recent.size} nights.") to 10
        }
        val w = parts.sumOf { it.second }
        return Readiness((parts.sumOf { (p, weight) -> p.points * weight } / w.toDouble()).roundToInt().coerceIn(1, 100), parts.map { it.first })
    }

    fun training(days: List<DayFacts>, today: LocalDate, hourlyLoads: List<Pair<Long, Double>>, now: Long): Training {
        val week = days.filter { it.date > today.minusDays(7) }
        val month = days.filter { it.date > today.minusDays(28) }
        val span = month.firstOrNull()?.let { (today.toEpochDay() - it.date.toEpochDay() + 1).toInt() } ?: 0
        val load = week.sumOf { it.load }
        val usual = if (span >= 14) month.sumOf { it.load } / span * 7 else null
        val ratio = usual?.takeIf { it >= 20 }?.let { load / it }
        val (status, explain) = when {
            usual == null -> "Learning" to "After two weeks of wearing the watch the app knows your usual week and can tell whether you train more or less than that."
            ratio == null -> "Very light" to "There has been hardly any training load in the last four weeks. A brisk walk of 20 minutes a day is a good start."
            ratio < 0.8 -> "Easing off" to "This week is lighter than your usual week. Good for recovering; for longer than two weeks your fitness goes down."
            ratio <= 1.3 -> "On track" to "Your training is steady compared with the last four weeks. That keeps fitness without much risk."
            // A big jump from very little is still little: no warning about injuries after a few long walks.
            ratio <= 1.5 || load < HIGH_WEEK -> "Building fast" to "You are doing clearly more than usual. Plan an easy day soon."
            else -> TOO_MUCH to "This week is more than one and a half times your usual load. Jumps like that go together with more injuries, so take it easy for a few days."
        }
        return Training(
            load, usual, ratio, status, explain, usual?.takeIf { it >= 20 }?.let { it * 0.8..it * 1.3 },
            week.sumOf { it.activeMin }, HeartMath.recoveryHours(hourlyLoads, now),
        )
    }

    /** Compares the newest values with the user's own last 30 days. */
    fun vitals(days: List<DayFacts>, today: LocalDate): List<Vital> {
        val out = mutableListOf<Vital>()
        fun add(name: String, unit: String, slack: Double, pick: (DayFacts) -> Double?) {
            val with = days.filter { it.date > today.minusDays(31) }.mapNotNull { d -> pick(d)?.let { d.date to it } }
            val (date, value) = with.lastOrNull() ?: return
            if (date < today.minusDays(1)) return
            val older = with.dropLast(1).map { it.second }
            val usual = older.takeIf { it.size >= 5 }?.let {
                val m = it.average()
                val r = maxOf(slack, 2 * sqrt(it.sumOf { v -> (v - m) * (v - m) } / it.size))
                (m - r)..(m + r)
            }
            out += Vital(name, unit, value, usual)
        }
        add("Heart rate at night", "bpm", 3.0) { it.nightHr?.toDouble() }
        add("Resting heart rate", "bpm", 3.0) { it.restingHr?.toDouble() }
        add("Blood oxygen", "%", 1.5) { it.spo2?.toDouble() }
        add("Blood pressure, upper", "mmHg", 6.0) { it.sys?.toDouble() }
        add("Blood pressure, lower", "mmHg", 5.0) { it.dia?.toDouble() }
        add("Sleep", "h", 0.75) { it.sleepMin?.let { m -> m / 60.0 } }
        return out
    }

    /** Sleep needed tonight: the goal, a part of what was missed this week, and extra after a hard day. */
    fun sleepPlan(days: List<DayFacts>, today: LocalDate, goalMin: Int, wakeMinute: Int): SleepPlan {
        val week = days.filter { it.date > today.minusDays(7) }
        val debt = week.mapNotNull { it.sleepMin }.sumOf { (goalMin - it).coerceAtLeast(0) }
        val t = days.lastOrNull()?.takeIf { it.date == today }
        val debtPart = (debt / 5).coerceAtMost(60) / 5 * 5
        val effortPart = (((t?.effort ?: 0.0) - 10).coerceAtLeast(0.0) * 4).roundToInt().coerceAtMost(40) / 5 * 5
        val nap = (t?.napMin ?: 0).coerceAtMost(60)
        val need = goalMin + debtPart + effortPart - nap
        return SleepPlan(need, goalMin, debtPart, effortPart, nap, wakeMinute, ReminderRules.sleepBy(wakeMinute, need), debt)
    }

    fun fitness(days: List<DayFacts>, body: Body): Fitness? {
        val recent = days.takeLast(28)
        val rest = recent.mapNotNull { it.restingHr }.takeLast(14).takeIf { it.size >= 3 }?.sorted()?.let { it[it.size / 2] } ?: return null
        val worn = recent.count { it.hrAvg != null }.coerceAtLeast(1)
        val active = recent.sumOf { it.activeMin } * 7 / worn
        val vo2 = HeartMath.vo2max(body, rest, active) ?: return null
        return Fitness(vo2, HeartMath.fitnessAge(vo2, body.sex), rest)
    }

    /** Long-term habits that go together with a long healthy life, each 0 … 100, from the last 30 days. */
    fun habits(days: List<DayFacts>, body: Body): List<Part> {
        val m = days.takeLast(30).filter { it.hasData }
        if (m.size < 3) return emptyList()
        val out = mutableListOf<Part>()
        val nights = m.mapNotNull { it.sleepMin }
        if (nights.size >= 3) {
            val h = nights.average() / 60
            out += Part("Time asleep", interp(h, 4.5 to 0.0, 6.0 to 45.0, 7.0 to 100.0, 9.0 to 100.0, 10.5 to 60.0).roundToInt(), "%.1f h a night".format(h), "7 to 9 hours suit most adults.")
            val sd = sqrt(nights.sumOf { (it - nights.average()) * (it - nights.average()) } / nights.size)
            out += Part("Even nights", interp(sd, 30.0 to 100.0, 60.0 to 75.0, 120.0 to 25.0, 180.0 to 0.0).roundToInt(), "±${sd.roundToInt()} min", "Nights of about the same length do more good than a long one now and then.")
        }
        val steps = m.map { it.steps }.filter { it > 0 }
        if (steps.isNotEmpty()) out += Part("Steps", interp(steps.average(), 2000.0 to 10.0, 5000.0 to 55.0, 8000.0 to 90.0, 10000.0 to 100.0).roundToInt(), "%,d a day".format(steps.average().toInt()), "The benefit grows quickly up to about 8,000 steps a day.")
        val active = m.sumOf { it.activeMin } * 7 / m.size
        out += Part("Active minutes", interp(active.toDouble(), 0.0 to 0.0, 75.0 to 50.0, 150.0 to 90.0, 300.0 to 100.0).roundToInt(), "$active a week", "The WHO advises 150 to 300 moderate minutes a week. A vigorous minute counts double.")
        avg(m.mapNotNull { it.restingHr })?.let { out += Part("Resting heart rate", interp(it, 50.0 to 100.0, 60.0 to 90.0, 70.0 to 65.0, 80.0 to 35.0, 95.0 to 0.0).roundToInt(), "${it.roundToInt()} bpm", "It goes down as your heart gets fitter.") }
        val sys = avg(m.mapNotNull { it.sys })
        val dia = avg(m.mapNotNull { it.dia })
        if (sys != null && dia != null) out += Part("Blood pressure", interp(maxOf(sys, dia + 40), 118.0 to 100.0, 130.0 to 75.0, 140.0 to 45.0, 160.0 to 0.0).roundToInt(), "${sys.roundToInt()}/${dia.roundToInt()}", "A wrist watch only estimates it. Check with a cuff now and then.")
        body.bmi?.let { out += Part("BMI", if (it < 18.5) interp(it, 15.0 to 10.0, 18.5 to 90.0).roundToInt() else interp(it, 25.0 to 100.0, 30.0 to 55.0, 40.0 to 0.0).roundToInt(), "%.1f".format(it), "18.5 to 25 is the healthy range for most adults.") }
        return out
    }

    fun hm(min: Int) = if (min < 60) "$min min" else "${min / 60} h %02d min".format(min % 60)
}

/** An "energy battery" that fills during sleep and empties over the day, faster with effort. */
object Energy {
    private const val STEP = 10 * 60_000L

    class Point(val time: Long, val level: Double, val asleep: Boolean)

    /** From [from] to [to] in steps of 10 minutes. [spans] are all heart-rate samples in that time, asleep or not. */
    fun curve(spans: List<HrSpan>, sleep: List<Reading>, rest: Int, body: Body, from: Long, to: Long, sleepGoalMin: Int): List<Point> {
        val loads = HashMap<Long, Double>()
        spans.forEach { s -> loads.merge(s.time / STEP, HeartMath.load(s, rest, body), Double::plus) }
        val stages = sleep.flatMap { it.segments.orEmpty() }.filter { it.end > from }.sortedBy { it.start }
        val whole = sleep.filter { it.segments.isNullOrEmpty() }
        val out = ArrayList<Point>()
        var level = 50.0
        var i = 0
        var t = from / STEP * STEP
        // A full night of the length of the goal fills the battery by about 85 points.
        val charge = 85.0 / (sleepGoalMin / 10.0)
        while (t <= to) {
            while (i < stages.size && stages[i].end <= t) i++
            val stage = stages.getOrNull(i)?.takeIf { t >= it.start }?.stage ?: SleepStage.LIGHT.takeIf { whole.any { n -> t in n.time until (n.endTime ?: n.time) } }
            val asleep = stage != null && stage != SleepStage.AWAKE
            level += when (stage) {
                SleepStage.DEEP, SleepStage.REM -> charge * 1.15
                SleepStage.LIGHT, SleepStage.NAP -> charge * 0.9
                // Being awake for 16 hours costs about 50 points, effort comes on top: a long walk takes about 15.
                else -> -(50.0 / 96 + (loads[t / STEP] ?: 0.0) * 0.2)
            }
            level = level.coerceIn(5.0, 100.0)
            out += Point(t, level, asleep)
            t += STEP
        }
        return out
    }

    fun word(level: Double) = when { level >= 75 -> "High"; level >= 50 -> "Medium"; level >= 25 -> "Low"; else -> "Very low" }
}
