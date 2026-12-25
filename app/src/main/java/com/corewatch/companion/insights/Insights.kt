package com.corewatch.companion.insights

import com.corewatch.companion.ble.TodaySummary
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.Logs
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingRepository
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Readings
import com.corewatch.companion.data.toDay
import com.corewatch.companion.sleep.SleepAnalysis
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** The user's details and goals, as the calculations need them. */
data class Goals(
    val body: Body = Body(),
    val steps: Int = 8000,
    val sleepMin: Int = 480,
    val wakeMinute: Int = 420,
    val waterMl: Int = 2000,
)

class Tip(val text: String, val page: String? = null)

/** What today is good for. */
class Focus(val title: String, val text: String, val effort: ClosedFloatingPointRange<Double>, val tips: List<Tip>)

/** All results at one moment. Worked out in the background and never changed afterwards. */
class Insights(
    val now: Long,
    val zone: ZoneId,
    val goals: Goals,
    /** Oldest first; the last one is today. */
    val days: List<DayFacts>,
    val readiness: Readiness?,
    /** From midnight until now. */
    val energy: List<Energy.Point>,
    val energyCharged: Int,
    val energyDrained: Int,
    val stressToday: List<Pair<Long, Double>>,
    val hourlySteps: IntArray,
    val training: Training,
    val vitals: List<Vital>,
    val sleepPlan: SleepPlan,
    val fitness: Fitness?,
    val habits: List<Part>,
    val records: List<Record>,
    val streaks: List<Streak>,
    val badges: List<Badge>,
    val challenges: List<Challenge>,
    val effects: List<HabitEffect>,
    val focus: Focus,
    /** The usual resting heart rate, which zones, load and stress count from. */
    val rest: Int,
) {
    val today: DayFacts get() = days.last()
    val date: LocalDate get() = today.date
    val maxHr: Int get() = goals.body.maxHr
    /** Set when it is past the bedtime and this night hasn't been recorded: how much sleep is still possible. */
    val sleepLeft: Int? get() = Coach.sleepLeft(sleepPlan, today, now, zone)
}

class InsightsBuilder {
    private val dayBuilder = DayFactsBuilder()

    fun build(data: Readings, logs: Logs, stored: Map<String, DayFacts>, goals: Goals, live: TodaySummary?, now: Long, zone: ZoneId): Insights {
        val today = now.toDay(zone)
        // Heart rate and steps are only in memory for a while. Before that, the stored results are the better ones.
        val complete = today.minusDays(ReadingRepository.WINDOW_DAYS - 2L).toString()
        val byDay = java.util.TreeMap<String, DayFacts>(stored.filterKeys { it < today.toString() })
        dayBuilder.build(data, goals.body, goals.sleepMin, zone, now).forEach { if (it.day >= complete || it.day !in byDay) byDay[it.day] = it }
        val t = byDay[today.toString()] ?: DayFacts(today.toString())
        byDay[today.toString()] = if (live != null && live.day == today) t.copy(
            steps = maxOf(t.steps, live.steps ?: 0), kcal = maxOf(t.kcal, live.calories ?: 0), meters = maxOf(t.meters, live.distanceM ?: 0),
        ) else t

        val plain = byDay.values.filter { it.day <= today.toString() }
        val days = plain.mapIndexed { i, d ->
            if (d.sleepScore == null) d else d.copy(readiness = Scores.readiness(plain, i, goals.sleepMin)?.score)
        }
        val readiness = Scores.readiness(days, days.lastIndex, goals.sleepMin)
        val rest = HeartMath.usualRest(days.mapNotNull { it.restingHr }) ?: DayFactsBuilder.DEFAULT_REST

        val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val from = midnight - 3 * DayFactsBuilder.DAY_MS
        val spans = HeartMath.spans(data.since(ReadingType.HEART_RATE, from).filter { it.time <= now }.map { it.time to it.value })
        val sleep = data.of(ReadingType.SLEEP).filter { (it.endTime ?: it.time) >= from }
        val awake = spans.filterNot { DayFactsBuilder.asleep(sleep, it.time) }
        val curve = Energy.curve(spans, sleep, rest, goals.body, from, now, goals.sleepMin)
        val todays = curve.filter { it.time >= midnight }
        val steps = todays.zipWithNext { a, b -> b.level - a.level }

        val hrToday = data.since(ReadingType.HEART_RATE, midnight).filter { it.time <= now }.map { it.time to it.value }
        val stepsToday = data.since(ReadingType.STEPS, midnight)
        val workouts = data.of(ReadingType.EXERCISE).filter { (it.endTime ?: it.time) >= midnight }

        val training = Scores.training(days, today, awake.map { it.time to HeartMath.load(it, rest, goals.body) }, now)
        val vitals = Scores.vitals(days, today)
        val plan = Scores.sleepPlan(days, today, goals.sleepMin, goals.wakeMinute)
        val effects = Journal.effects(logs, days, zone)
        return Insights(
            now, zone, goals, days, readiness, todays,
            steps.filter { it > 0 }.sum().roundToInt(), (-steps.filter { it < 0 }.sum()).roundToInt(),
            DayFactsBuilder.stressSeries(hrToday, stepsToday, workouts, sleep, rest, goals.body.maxHr),
            DayFactsBuilder.hourly(stepsToday, zone), training, vitals, plan,
            Scores.fitness(days, goals.body), Scores.habits(days, goals.body),
            Progress.records(days, data, zone),
            listOf(
                Progress.streak("Step goal", days, today) { it.steps >= goals.steps },
                Progress.streak("Sleep goal", days, today) { (it.sleepMin ?: 0) >= goals.sleepMin },
                Progress.streak("Watch worn", days, today) { it.hrAvg != null },
            ),
            Progress.badges(days, logs, goals.steps, goals.sleepMin, goals.waterMl, today, zone),
            Progress.challenges(days, logs, goals.steps, goals.sleepMin, goals.waterMl, today, zone),
            effects, Coach.focus(readiness, training, days, vitals, plan, effects, logs, goals, now, zone), rest,
        )
    }
}

/** Turns the numbers into advice. Fixed rules on the phone: nothing is sent anywhere. */
object Coach {
    fun sleepLeft(plan: SleepPlan, today: DayFacts, now: Long, zone: ZoneId): Int? =
        if (today.sleepMin != null) null else Instant.ofEpochMilli(now).atZone(zone).let { plan.leftIfLate(it.hour * 60 + it.minute) }

    fun focus(
        readiness: Readiness?, training: Training, days: List<DayFacts>, vitals: List<Vital>, plan: SleepPlan, effects: List<HabitEffect>,
        logs: Logs, goals: Goals, now: Long, zone: ZoneId,
    ): Focus {
        val today = days.last()
        val clock = Instant.ofEpochMilli(now).atZone(zone)
        val tooFast = training.status == Scores.TOO_MUCH
        val (title, text, range) = when {
            readiness == null -> Triple("A normal day", "Wear the watch tonight, then you see here every morning how ready you are.", 6.0..10.0)
            readiness.score < 50 -> Triple("Take it easy", "Your body is still recovering. A walk, stretching and an early night do more for you today than hard training.", 0.0..7.0)
            tooFast -> Triple("Hold back a little", "You feel fit, but this week is already far above your usual load.", 0.0..8.0)
            readiness.score < 75 -> Triple("Steady day", "Good for everyday movement or a moderate workout.", 7.0..11.0)
            else -> Triple("Ready to push", "You are well recovered. A good day for a hard or long workout.", 10.0..15.0)
        }
        val tips = mutableListOf<Tip>()
        val outside = vitals.filter { it.inRange == false }
        if (outside.size >= 2) tips += Tip("${outside.size} of your vitals are outside your usual range. Take it easy, and watch for signs of an illness.", "vitals")
        val left = goals.steps - today.steps
        if (left > 0 && clock.hour in 9..21) tips += Tip("%,d steps to your goal: a walk of about %d minutes.".format(left, (left / 100.0).roundToInt().coerceAtLeast(1)), "move")
        else if (left <= 0) tips += Tip("Step goal reached with %,d steps.".format(today.steps), "move")
        val missing = 150 - training.activeMinWeek
        if (missing > 0) tips += Tip("${training.activeMinWeek} active minutes in the last 7 days. Another $missing get you to the 150 a week that doctors advise.", "load")
        val late = sleepLeft(plan, today, now, zone)
        if (late != null) tips += Tip("It's past your bedtime. If you fall asleep now, you still get ${Scores.hm(late)} before ${SleepAnalysis.clockOfMinutes(plan.wakeMinute)}.", "plan")
        else if (clock.hour >= 17) tips += Tip("Be asleep by ${SleepAnalysis.clockOfMinutes(plan.bedMinute)} to get the ${Scores.hm(plan.needMin)} you need tonight.", "plan")
        val water = logs.on(LogKind.WATER, today.date, zone).sumOf { it.value }.toInt()
        if (logs.of(LogKind.WATER).isNotEmpty() && clock.hour >= 12 && water < goals.waterMl * (clock.hour - 7) / 15) tips += Tip("You are at %.1f of %.1f litres of water.".format(water / 1000.0, goals.waterMl / 1000.0), "water")
        effects.firstOrNull { it.known && it.sleepDiff!! <= -5 }?.let { tips += Tip("After \"${it.habit}\" your sleep score is ${-it.sleepDiff!!} points lower on average.", "journal") }
        val unknown = listOfNotNull(
            "age".takeIf { goals.body.age == 0 }, "sex".takeIf { goals.body.sex == Sex.UNSET }, "height".takeIf { goals.body.heightCm <= 0 }, "weight".takeIf { goals.body.weightKg <= 0 },
        )
        if (unknown.isNotEmpty()) tips += Tip("Heart-rate zones and fitness age still need your ${if (unknown.size == 1) unknown[0] else unknown.dropLast(1).joinToString() + " and " + unknown.last()}.", "profile")
        return Focus(title, text, range, tips.take(5))
    }

    val QUESTIONS = listOf(
        "Should I train today?", "Why is my readiness like this?", "How did I sleep?", "When should I go to bed?", "How was my week?", "What should I improve?", "Am I stressed?", "Am I getting fitter?",
    )

    fun answer(question: Int, x: Insights): String {
        val r = x.readiness
        val t = x.training
        return when (question) {
            0 -> buildString {
                append(x.focus.title).append(". ").append(x.focus.text)
                append(" Aim for an effort between ${x.focus.effort.start.toInt()} and ${x.focus.effort.endInclusive.toInt()}; so far today it is %.1f.".format(x.today.effort))
                if (t.recoveryHours > 0) append(" Your last hard effort needs about ${t.recoveryHours} more hours to wear off.")
            }
            1 -> if (r == null) "There is no readiness for today, because the watch has no full night that ended this morning." else buildString {
                append("Your readiness is ${r.score} of 100 (${r.word.lowercase()}). ")
                val low = r.parts.minBy { it.points }
                val high = r.parts.maxBy { it.points }
                append("What helps most: ${high.name.lowercase()}, ${high.value}. ")
                if (low !== high) append("What holds you back most: ${low.name.lowercase()}, ${low.value}. ${low.explain}")
            }
            2 -> x.days.lastOrNull { it.sleepMin != null }?.let { d ->
                val before = x.days.filter { it.date < d.date }.takeLast(7).mapNotNull { it.sleepMin }
                buildString {
                    append(if (d.date == x.date) "Last night" else "In your last recorded night (to ${d.day})").append(" you slept ${Scores.hm(d.sleepMin!!)}")
                    d.sleepScore?.let { append(", with a score of $it") }
                    append(". ")
                    if (before.size >= 3) { val diff = d.sleepMin!! - before.average().roundToInt(); append(if (abs(diff) < 15) "That is about your average of the week before. " else "That is ${Scores.hm(abs(diff))} ${if (diff > 0) "more" else "less"} than your average of the week before. ") }
                    append("The sleep report has the details.")
                }
            } ?: "No night has been recorded yet."
            3 -> with(x.sleepPlan) {
                x.sleepLeft?.let { "It's past your bedtime (${SleepAnalysis.clockOfMinutes(bedMinute)}). If you fall asleep now, you still get ${Scores.hm(it)} before ${SleepAnalysis.clockOfMinutes(wakeMinute)}." } ?: buildString {
                    append("Be asleep by ${SleepAnalysis.clockOfMinutes(bedMinute)} to get ${Scores.hm(needMin)} before ${SleepAnalysis.clockOfMinutes(wakeMinute)}. ")
                    if (debtMin > 0) append("That includes $debtMin minutes to catch up on this week. ")
                    if (effortMin > 0) append("$effortMin minutes are extra because today was hard. ")
                }
            }
            4 -> {
                val week = x.days.filter { it.date > x.date.minusDays(7) }
                val before = x.days.filter { it.date > x.date.minusDays(14) && it.date <= x.date.minusDays(7) }
                fun line(name: String, a: Double?, b: Double?, f: (Double) -> String) = a?.let { "$name: ${f(it)}" + (b?.let { o -> " (before: ${f(o)})" } ?: "") }
                fun mean(l: List<DayFacts>, p: (DayFacts) -> Int?) = l.mapNotNull(p).filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()
                listOfNotNull(
                    "The last 7 days, compared with the 7 before:",
                    line("Steps a day", mean(week) { it.steps }, mean(before) { it.steps }) { "%,d".format(it.toInt()) },
                    line("Sleep a night", mean(week) { it.sleepMin }, mean(before) { it.sleepMin }) { Scores.hm(it.toInt()) },
                    line("Resting heart rate", mean(week) { it.restingHr }, mean(before) { it.restingHr }) { "${it.roundToInt()} bpm" },
                    "Active minutes: ${t.activeMinWeek}",
                    "Training: ${t.status.lowercase()}",
                ).joinToString("\n")
            }
            5 -> x.habits.filter { it.points < 80 }.sortedBy { it.points }.take(3).let { l ->
                when {
                    x.habits.isEmpty() -> "Wear the watch for a few more days first."
                    l.isEmpty() -> "Nothing stands out. Keep going like this."
                    else -> "In this order:\n" + l.joinToString("\n") { "${it.name}: ${it.value}. ${it.explain}" }
                }
            }
            6 -> x.today.stress?.let { s ->
                "Your heart rate while sitting still says ${HeartMath.stressWord(s).lowercase()} today (%.1f of 3). ".format(s) +
                    (if (s >= 1.5) "Try two minutes of slow breathing, and see whether coffee, a heavy meal or little sleep explains it." else "Nothing unusual.") +
                    " The watch can't measure heart-rate variability, so take this as a hint."
            } ?: "There are not enough heart-rate samples at rest today."
            else -> {
                val a = x.days.takeLast(14).mapNotNull { it.restingHr }
                val b = x.days.dropLast(14).takeLast(28).mapNotNull { it.restingHr }
                buildString {
                    if (a.size >= 5 && b.size >= 5) {
                        val d = (a.average() - b.average()).roundToInt()
                        append(if (d <= -2) "Yes, it looks like it: your resting heart rate is ${-d} bpm lower than in the weeks before. " else if (d >= 2) "Your resting heart rate is $d bpm higher than in the weeks before, so not at the moment. " else "Your resting heart rate is the same as in the weeks before. ")
                    } else append("That takes about three weeks of wearing the watch to tell. ")
                    x.fitness?.let { append("Your VO₂max is estimated at ${it.vo2max.roundToInt()}, which is typical for the age of ${it.fitnessAge}.") }
                }
            }
        }
    }
}

/** What the trends page can show. */
enum class Metric(val label: String, val unit: String, /** 1 more is better, -1 less is better, 0 neither */ val better: Int, private val pick: (DayFacts) -> Number?) {
    STEPS("Steps", "", 1, { it.steps.takeIf { v -> v > 0 } }),
    DISTANCE("Distance", "km", 1, { it.meters.takeIf { v -> v > 0 }?.div(1000.0) }),
    CALORIES("Active calories", "kcal", 1, { it.kcal.takeIf { v -> v > 0 } }),
    ACTIVE("Active minutes", "min", 1, { it.activeMin.takeIf { _ -> it.hrAvg != null } }),
    EFFORT("Effort", "", 0, { it.effort.takeIf { _ -> it.hrAvg != null } }),
    READINESS("Readiness", "", 1, { it.readiness }),
    SLEEP("Sleep", "h", 1, { it.sleepMin?.div(60.0) }),
    SLEEP_SCORE("Sleep score", "", 1, { it.sleepScore }),
    RESTING("Resting heart rate", "bpm", -1, { it.restingHr }),
    HEART("Average heart rate", "bpm", 0, { it.hrAvg }),
    STRESS("Stress", "", -1, { it.stress }),
    OXYGEN("Blood oxygen", "%", 1, { it.spo2 }),
    PRESSURE("Blood pressure (upper)", "mmHg", -1, { it.sys }),
    WEIGHT("Weight", "kg", 0, { null }),
    WATER("Water", "l", 1, { null }),
    EATEN("Calories eaten", "kcal", 0, { null }),
    MOOD("Mood", "of 5", 1, { null });

    fun series(x: Insights, logs: Logs): List<Pair<LocalDate, Double>> {
        fun daily(kind: LogKind, f: (List<com.corewatch.companion.data.LogEntry>) -> Double) =
            logs.of(kind).groupBy { it.time.toDay(x.zone) }.toSortedMap().map { (d, l) -> d to f(l) }
        return when (this) {
            WEIGHT -> daily(LogKind.WEIGHT) { it.last().value }
            WATER -> daily(LogKind.WATER) { l -> l.sumOf { it.value } / 1000 }
            EATEN -> daily(LogKind.FOOD) { l -> l.sumOf { it.value } }
            MOOD -> daily(LogKind.MOOD) { it.last().value }
            else -> x.days.mapNotNull { d -> pick(d)?.let { d.date to it.toDouble() } }
        }
    }

    fun format(v: Double): String = when (this) {
        SLEEP -> Scores.hm((v * 60).roundToInt())
        DISTANCE, WATER -> "%.1f".format(v)
        EFFORT, STRESS, WEIGHT, MOOD -> "%.1f".format(v)
        else -> "%,d".format(v.roundToInt())
    }

    fun withUnit(v: Double) = format(v) + if (unit.isEmpty() || this == SLEEP) "" else " $unit"
}

/** One metric over a period, next to the period before it. */
class Trend(val points: List<Pair<LocalDate, Double>>, val average: Double?, val before: Double?, val high: Pair<LocalDate, Double>?, val low: Pair<LocalDate, Double>?) {
    val change: Double? get() = if (average != null && before != null && before != 0.0) (average - before) / before * 100 else null

    companion object {
        /** The last [length] days up to [today]. The period before needs a few days of its own to be compared with. */
        fun of(series: List<Pair<LocalDate, Double>>, today: LocalDate, length: Int): Trend {
            val from = today.minusDays(length - 1L)
            val p = series.filter { it.first in from..today }
            val b = series.filter { it.first < from && it.first >= from.minusDays(length.toLong()) }
            return Trend(
                p, p.takeIf { it.isNotEmpty() }?.map { it.second }?.average(), b.takeIf { it.size >= minOf(3, length) }?.map { it.second }?.average(),
                p.maxByOrNull { it.second }, p.minByOrNull { it.second },
            )
        }
    }
}

/** Heart rate during one workout. */
class WorkoutDetail(val samples: List<Pair<Long, Double>>, val zones: List<Int>, val load: Double, val effect: Double, /** Drop in the two minutes after the end. */ val recovery: Int?) {
    companion object {
        fun of(w: Reading, data: Readings, rest: Int, body: Body): WorkoutDetail {
            val end = w.endTime ?: (w.time + (w.value * 60_000).toLong())
            val near = data.of(ReadingType.HEART_RATE).filter { it.time in w.time..(end + 5 * 60_000L) }.map { it.time to it.value }
            val inside = near.filter { it.first <= end }
            val spans = HeartMath.spans(inside).map { s -> HrSpan(s.time, s.bpm, s.minutes.coerceAtMost((end - s.time) / 60_000.0)) }
            // Without samples of its own the workout's average still gives a fair load.
            val load = if (inside.size >= 3) spans.sumOf { HeartMath.load(it, rest, body) }
            else w.workout?.avgHr?.takeIf { it > 0 }?.let { HeartMath.load(HrSpan(w.time, it.toDouble(), w.value), rest, body) } ?: 0.0
            val last = inside.lastOrNull()?.second
            val after = near.firstOrNull { it.first in (end + 60_000L)..(end + 3 * 60_000L) }?.second
            return WorkoutDetail(
                inside, HeartMath.zoneMinutes(spans, rest, body.maxHr), load, HeartMath.trainingEffect(load),
                if (last != null && after != null && last > after) (last - after).roundToInt() else null,
            )
        }
    }
}
