package com.corewatch.companion.insights

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.reminders.ReminderRules
import com.corewatch.companion.sleep.SleepRegularity
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** One part of a score, 0 … 100. [weight] is how much it counts in the whole, where that matters. */
class Part(val name: String, val points: Int, val value: String, val explain: String, val weight: Int = 0)

/** What the day is good for, in one word, with the effort that fits. */
enum class DayWord(val word: String, val effort: ClosedFloatingPointRange<Double>) {
    REST("Rest", 0.0..4.0), EASY("Easy", 0.0..7.0), STEADY("Steady", 7.0..11.0), PUSH("Push", 10.0..15.0);

    companion object { fun of(score: Int) = when { score >= 75 -> PUSH; score >= 50 -> STEADY; score >= 30 -> EASY; else -> REST } }
}

/** How ready the body is for a hard day (Google and Garmin call it readiness, WHOOP recovery, Samsung energy score). */
class Readiness(val score: Int, val parts: List<Part>, /** Earlier nights that say what is usual. */ val nights: Int = 0, /** Body signs or a very hard week allow no more than this. */ private val most: DayWord = DayWord.PUSH) {
    val day: DayWord get() = minOf(DayWord.of(score), most)
    val word get() = day.word
    /** The day would be a better one if it were only for the score. */
    val held get() = day < DayWord.of(score)
    fun atMost(w: DayWord) = Readiness(score, parts, nights, minOf(most, w))

    /** What moves the score furthest from an ordinary 75, up or down. */
    val pull: Part? get() = parts.maxByOrNull { abs(it.points - 75) * it.weight }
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

/** A measurement against the user's own usual range, which is based on [days] earlier days. */
class Vital(val name: String, val unit: String, val value: Double, val usual: ClosedFloatingPointRange<Double>?, val days: Int = 0, /** False for blood pressure: the watch has no cuff to compare with. */ val calibrated: Boolean = true) {
    /** Outside the usual range, and exact enough to mean something. */
    val stands get() = inRange == false && calibrated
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
    const val TOO_MUCH = "Much more than usual"

    private fun avg(v: List<Int>) = v.takeIf { it.isNotEmpty() }?.average()

    /** [day] must be the last entry of [days]. Null without a night that ended on that day. */
    fun readiness(days: List<DayFacts>, index: Int, sleepGoalMin: Int): Readiness? {
        val d = days[index]
        val sleep = d.sleepScore ?: return null
        val before = days.subList(0, index).filter { it.date >= d.date.minusDays(28) }
        val parts = mutableListOf<Part>()
        parts += Part("Sleep", sleep, "score $sleep", "Last night's sleep score. It counts for the most.", 40)

        val rest = d.nightRate ?: d.restingHr?.toDouble()
        val base = Baseline.before(days, index, min = 3) { if (d.nightRate != null) it.nightRate else it.sureRest }
        val usual = base?.usual
        if (rest != null && usual != null) {
            val diff = rest - usual
            val p = interp(diff, -3.0 to 100.0, 0.0 to 88.0, 3.0 to 62.0, 6.0 to 35.0, 10.0 to 5.0).roundToInt()
            parts += Part(
                "Night heart rate", p, "${rest.roundToInt()} bpm",
                when {
                    abs(diff) < 2 -> "As usual for you (${usual.roundToInt()} bpm)."
                    diff > 0 -> "${diff.roundToInt()} bpm above your usual ${usual.roundToInt()}. Hard training, a late meal, alcohol, stress or an infection can do that."
                    else -> "${(-diff).roundToInt()} bpm below your usual ${usual.roundToInt()}, a sign of good recovery."
                }, 30,
            )
        }
        val yesterday = before.lastOrNull()?.takeIf { it.date == d.date.minusDays(1) }
        if (yesterday != null) {
            val normal = before.filter { !it.ill }.map { it.load }.average().takeIf { !it.isNaN() }.let { maxOf(it ?: 0.0, 15.0) }
            val p = if (yesterday.load < 20) 100 else interp(yesterday.load / normal, 1.0 to 95.0, 2.0 to 65.0, 4.0 to 25.0).roundToInt()
            parts += Part(
                "Yesterday's effort", p, "%.1f of 21".format(yesterday.effort),
                if (p >= 80) "Not more than your body is used to." else "More than you are used to, so your body is still recovering.", 20,
            )
        }
        val recent = (before + d).filter { it.date > d.date.minusDays(3) }.mapNotNull { it.sleepMin }
        if (recent.size >= 2) {
            val debt = recent.sumOf { (sleepGoalMin - it).coerceAtLeast(0) }
            val p = interp(debt.toDouble(), 0.0 to 100.0, 60.0 to 85.0, 180.0 to 45.0, 360.0 to 0.0).roundToInt()
            parts += Part("Sleep debt", p, if (debt < 15) "none" else hm(debt), "What you are short of your sleep goal over the last ${recent.size} nights.", 10)
        }
        return Readiness((parts.sumOf { it.points * it.weight } / parts.sumOf { it.weight }.toDouble()).roundToInt().coerceIn(1, 100), parts, base?.days ?: 0)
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
            ratio <= 1.3 -> "On track" to "Your training is steady compared with the last four weeks. That keeps your fitness."
            // A big jump from very little is still little: no warning after a few long walks.
            ratio <= 1.5 || load < HIGH_WEEK -> "Building fast" to "You are doing clearly more than usual. Plan an easy day soon."
            else -> TOO_MUCH to "This week is more than one and a half times what you are used to. Your body needs time to catch up, so plan a few easy days."
        }
        return Training(
            load, usual, ratio, status, explain, usual?.takeIf { it >= 20 }?.let { it * 0.8..it * 1.3 },
            week.sumOf { it.activeMin }, HeartMath.recoveryHours(hourlyLoads, now),
        )
    }

    /** Compares the newest values with what is usual for the user, see [Baseline]. */
    fun vitals(days: List<DayFacts>, today: LocalDate): List<Vital> {
        val out = mutableListOf<Vital>()
        fun add(name: String, unit: String, slack: Double, calibrated: Boolean = true, pick: (DayFacts) -> Double?) {
            val i = days.indexOfLast { pick(it) != null }
            if (i < 0 || days[i].date < today.minusDays(1)) return
            val base = Baseline.before(days, i, pick = pick)
            out += Vital(name, unit, pick(days[i])!!, base?.range(slack), base?.days ?: 0, calibrated)
        }
        add("Heart rate at night", "bpm", 3.0) { it.nightRate }
        add("Resting heart rate", "bpm", 3.0) { it.sureRest }
        add("Blood oxygen", "%", 1.5) { it.spo2?.toDouble() }
        add("Sleep", "h", 0.75) { it.sleepMin?.let { m -> m / 60.0 } }
        add("Blood pressure, upper", "mmHg", 6.0, calibrated = false) { it.sys?.toDouble() }
        add("Blood pressure, lower", "mmHg", 5.0, calibrated = false) { it.dia?.toDouble() }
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
        }
        m.lastOrNull { it.sri != null }?.sri?.let {
            out += Part("Regular sleep", SleepRegularity.points(it).roundToInt(), "$it of 100", "Asleep and awake at the same times every day. In a large study this said more about a long life than the number of hours.")
        }
        val steps = m.map { it.steps }.filter { it > 0 }
        if (steps.isNotEmpty()) out += Part("Steps", interp(steps.average(), 2000.0 to 10.0, 5000.0 to 75.0, 7000.0 to 95.0, 9000.0 to 100.0).roundToInt(), "%,d a day".format(steps.average().toInt()), "The benefit grows quickly up to about 5,000 to 7,000 steps a day, then slowly. 7,000 is a good goal.")
        val active = m.sumOf { it.activeMin } * 7 / m.size
        out += Part("Active minutes", interp(active.toDouble(), 0.0 to 0.0, 75.0 to 50.0, 150.0 to 90.0, 300.0 to 100.0).roundToInt(), "$active a week", "The WHO advises 150 to 300 moderate minutes a week. A vigorous minute counts double.")
        avg(m.mapNotNull { it.restingHr })?.let { out += Part("Resting heart rate", interp(it, 50.0 to 100.0, 60.0 to 90.0, 70.0 to 65.0, 80.0 to 35.0, 95.0 to 0.0).roundToInt(), "${it.roundToInt()} bpm", "It goes down as your heart gets fitter.") }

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
