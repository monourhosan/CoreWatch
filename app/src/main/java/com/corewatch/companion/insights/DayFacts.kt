package com.corewatch.companion.insights

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Readings
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.data.toDay
import com.corewatch.companion.sleep.Profile
import com.corewatch.companion.sleep.SleepAnalysis
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** What one day comes down to. Stored for every finished day, so long-term trends don't need the raw readings. */
@Serializable
data class DayFacts(
    /** ISO date. A night belongs to the day it ended on. */
    val day: String,
    val steps: Int = 0,
    val meters: Int = 0,
    val kcal: Int = 0,
    val hrAvg: Int? = null,
    val hrMin: Int? = null,
    val hrMax: Int? = null,
    val restingHr: Int? = null,
    val nightHr: Int? = null,
    val load: Double = 0.0,
    /** Minutes in the zones light, moderate, vigorous, peak. */
    val zones: List<Int> = listOf(0, 0, 0, 0),
    val sleepMin: Int? = null,
    val sleepScore: Int? = null,
    val napMin: Int = 0,
    val spo2: Int? = null,
    val spo2Min: Int? = null,
    val sys: Int? = null,
    val dia: Int? = null,
    val stress: Double? = null,
    val readiness: Int? = null,
    val workouts: Int = 0,
    val workoutMin: Int = 0,
    /** Hours between 9:00 and 21:00 with at least [HOUR_STEPS] steps. */
    val activeHours: Int = 0,
) {
    val date: LocalDate get() = LocalDate.parse(day)
    val effort: Double get() = HeartMath.effort(load)
    val activeMin: Int get() = HeartMath.activeMinutes(zones)
    val hasData: Boolean get() = steps > 0 || hrAvg != null || sleepMin != null

    companion object {
        const val HOUR_STEPS = 250
        val ACTIVE_HOURS = 9..20
    }
}

/** Splits the readings by day and works out a [DayFacts] for each. Sleep scores are kept, because they take the longest. */
class DayFactsBuilder {
    private val scores = HashMap<String, Int?>()

    fun build(data: Readings, body: Body, sleepGoalMin: Int, zone: ZoneId, now: Long): List<DayFacts> {
        val by = { t: ReadingType -> data.of(t).filter { it.time <= now }.groupBy { it.time.toDay(zone) } }
        val hr = by(ReadingType.HEART_RATE)
        val steps = by(ReadingType.STEPS)
        val kcal = by(ReadingType.CALORIES)
        val dist = by(ReadingType.DISTANCE)
        val o2 = by(ReadingType.SPO2)
        val bp = by(ReadingType.BLOOD_PRESSURE)
        val ex = by(ReadingType.EXERCISE)
        val rest = by(ReadingType.RESTING_HEART_RATE)
        val sleep = data.of(ReadingType.SLEEP).groupBy { (it.endTime ?: it.time).toDay(zone) }

        val dates = (hr.keys + steps.keys + kcal.keys + dist.keys + o2.keys + bp.keys + ex.keys + sleep.keys).sorted()
        val rests = ArrayList<Int>()
        return dates.map { d ->
            val samples = hr[d].orEmpty().map { it.time to it.value }
            val resting = rest[d]?.lastOrNull()?.value?.roundToInt() ?: HeartMath.resting(samples)
            // Zones, load and stress count from the usual resting rate: that of a single day jumps around too much.
            if (resting != null) rests += resting
            val base = HeartMath.usualRest(rests) ?: DEFAULT_REST
            val nights = sleep[d].orEmpty()
            // A short piece is no night: the watch also reports the first half hour while the user is still asleep.
            val night = nights.filter(SleepAnalysis::isNight).maxByOrNull { it.value }
            val spans = HeartMath.spans(samples).filterNot { s -> asleep(nights, s.time) }
            val workouts = ex[d].orEmpty().filter { it.workout != null }
            val stepList = steps[d].orEmpty()
            val inNight = night?.let { n -> samples.filter { it.first in n.time..(n.endTime ?: n.time) }.map { it.second } }.orEmpty()
            DayFacts(
                day = d.toString(),
                steps = stepList.sumOf { it.value }.toInt(),
                meters = dist[d].orEmpty().sumOf { it.value }.toInt(),
                kcal = kcal[d].orEmpty().sumOf { it.value }.toInt(),
                hrAvg = samples.takeIf { it.size >= 3 }?.map { it.second }?.average()?.roundToInt(),
                hrMin = samples.minOfOrNull { it.second }?.toInt(),
                hrMax = samples.maxOfOrNull { it.second }?.toInt(),
                restingHr = resting,
                nightHr = inNight.takeIf { it.size >= 5 }?.average()?.roundToInt(),
                load = (spans.sumOf { HeartMath.load(it, base, body) } * 10).roundToInt() / 10.0,
                zones = HeartMath.zoneMinutes(spans, base, body.maxHr),
                sleepMin = night?.let { (it.value * 60).roundToInt() },
                sleepScore = night?.let { score(it, data, body, sleepGoalMin) },
                napMin = nights.filter { it.isNap }.sumOf { it.value * 60 }.roundToInt(),
                spo2 = o2[d]?.map { it.value }?.average()?.roundToInt(),
                spo2Min = o2[d]?.minOf { it.value }?.toInt(),
                sys = bp[d]?.map { it.value }?.average()?.roundToInt(),
                dia = bp[d]?.mapNotNull { it.value2 }?.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                stress = stressSeries(samples, stepList, workouts, nights, base, body.maxHr).takeIf { it.size >= 6 }
                    ?.map { it.second }?.average()?.let { (it * 100).roundToInt() / 100.0 },
                workouts = workouts.size,
                workoutMin = workouts.sumOf { it.value }.roundToInt(),
                activeHours = hourly(stepList, zone).let { h -> DayFacts.ACTIVE_HOURS.count { h[it] >= DayFacts.HOUR_STEPS } },
            )
        }
    }

    private fun score(night: Reading, data: Readings, body: Body, goal: Int): Int? =
        scores.getOrPut("${night.id}|${night.value}|${night.endTime}|$goal|${body.age}") {
            // Only the days the report looks at, so 120 nights don't each go through 120 days.
            val near = data.all.filter { it.time in (night.time - 9 * DAY_MS)..(night.time + DAY_MS) }
            runCatching { SleepAnalysis.analyse(near, Profile(body.age, body.heightCm, body.weightKg), goal, night)?.score }.getOrNull()
        }

    companion object {
        const val DAY_MS = 86_400_000L
        const val DEFAULT_REST = 60

        fun asleep(nights: List<Reading>, t: Long) = nights.any { n ->
            t in n.time until (n.endTime ?: n.time) && n.segments?.any { it.stage == SleepStage.AWAKE && t in it.start until it.end } != true
        }

        /** Steps per clock hour. */
        fun hourly(steps: List<Reading>, zone: ZoneId): IntArray {
            val h = IntArray(24)
            steps.forEach { h[Instant.ofEpochMilli(it.time).atZone(zone).hour] += it.value.toInt() }
            return h
        }

        /** Stress samples (time, 0 … 3): awake, not in a workout and hardly any steps in the 20 minutes around it. */
        fun stressSeries(
            samples: List<Pair<Long, Double>>, steps: List<Reading>, workouts: List<Reading>, nights: List<Reading>, rest: Int, max: Int,
        ): List<Pair<Long, Double>> = samples.filter { (t, _) ->
            !asleep(nights, t) &&
                workouts.none { t in it.time..((it.endTime ?: it.time) + 10 * 60_000L) } &&
                steps.filter { it.time in (t - 20 * 60_000L)..(t + 5 * 60_000L) }.sumOf { it.value } < 120
        }.map { (t, v) -> t to HeartMath.stress(v, rest, max) }
    }
}
