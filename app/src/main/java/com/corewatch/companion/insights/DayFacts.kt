package com.corewatch.companion.insights

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Readings
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.data.toDay
import com.corewatch.companion.sleep.NightShape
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
    /** Average heart rate of the night, unrounded. Older results only have [nightHr]. */
    val night: Double? = null,
    /** The average of the first three hours of the night, and where its lowest half hour was (0 = start, 1 = end). */
    val nightFirst3h: Double? = null,
    val nightLowPart: Double? = null,
    val awakeMin: Int? = null,
    /** When the night began and ended, in minutes after 18:00 of the evening before. */
    val bedMin: Int? = null,
    val wakeMin: Int? = null,
    /** Share of the day and of the night with the watch on the wrist, 0 … 100. Null in results from before this was measured. */
    val worn: Int? = null,
    val nightWorn: Int? = null,
    /** Sleep regularity index of the two weeks up to this night. */
    val sri: Int? = null,
    /** Body signs of this morning: 0 none, 1 minor, 2 major, null = can't say. */
    val signs: Int? = null,
    /** The user marked this day as ill (rest mode). Such days don't count for what is usual. */
    val ill: Boolean = false,
    /** Everything the body burned, in kcal. Null until the user's details are known, and in results from before 1.7. */
    val burn: Int? = null,
    /** Minutes in walks of ten minutes or more, and how many of them were brisk. */
    val walkMin: Int = 0,
    val briskMin: Int = 0,
    /** Heart rate at the usual walking pace, from the longest walk. */
    val walkHr: Int? = null,
) {
    /** Heart rate at night, for days whose night can be trusted. */
    val nightRate: Double? get() = (night ?: nightHr?.toDouble())?.takeIf { (nightWorn ?: 100) >= Wear.ENOUGH }

    /** Resting heart rate, for days with the watch on long enough to have caught the body at rest. */
    val sureRest: Double? get() = restingHr?.toDouble()?.takeIf { (worn ?: 100) >= Wear.ENOUGH || (nightWorn ?: 0) >= Wear.ENOUGH }

    /** Steps, for days with the watch on most of the time. */
    val sureSteps: Double? get() = steps.toDouble().takeIf { it > 0 && (worn ?: 100) >= Wear.ENOUGH }

    val date: LocalDate get() = LocalDate.parse(day)
    val effort: Double get() = HeartMath.effort(load)
    val activeMin: Int get() = HeartMath.activeMinutes(zones)
    val hasData: Boolean get() = steps > 0 || hrAvg != null || sleepMin != null

    companion object {
        const val HOUR_STEPS = 250
        val ACTIVE_HOURS = 9..20
    }
}

/** Splits the readings by day and works out a [DayFacts] for each. Ratings of nights are kept, because they take the longest. */
class DayFactsBuilder {
    private class Rated(val score: Int, val sri: Int?)
    private val rated = HashMap<String, Rated?>()

    /** The calories by the minute of today and the two weeks before, from the last [build]. */
    var burns: Map<LocalDate, DayBurn> = emptyMap()
        private set

    /** [walks] are all walks up to [now]. [liveSteps] is today's total straight from the watch, which is ahead of the 10-minute counts. */
    fun build(data: Readings, body: Body, sleepGoalMin: Int, zone: ZoneId, now: Long, walks: List<Walk> = Walks.find(data, body, now), liveSteps: Int = 0): List<DayFacts> {
        val today = now.toDay(zone)
        val stepM = Walks.stepMeters(data, body)
        val walked = walks.groupBy { it.start.toDay(zone) }
        val burned = HashMap<LocalDate, DayBurn>()
        val by = { t: ReadingType -> data.of(t).filter { it.time <= now }.groupBy { it.time.toDay(zone) } }
        val hr = by(ReadingType.HEART_RATE)
        val steps = by(ReadingType.STEPS)
        val kcal = by(ReadingType.CALORIES)
        val dist = by(ReadingType.DISTANCE)
        val o2 = by(ReadingType.SPO2)
        val bp = by(ReadingType.BLOOD_PRESSURE)
        val ex = by(ReadingType.EXERCISE)
        val cadence = by(ReadingType.CADENCE)
        val rest = by(ReadingType.RESTING_HEART_RATE)
        val sleep = data.of(ReadingType.SLEEP).groupBy { (it.endTime ?: it.time).toDay(zone) }

        val dates = (hr.keys + steps.keys + kcal.keys + dist.keys + o2.keys + bp.keys + ex.keys + sleep.keys + today).sorted()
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
            // A night that began before midnight has samples in the day before too.
            val nightEnd = night?.let { it.endTime ?: it.time } ?: 0L
            val nightPulse = night?.let { n -> (hr[d.minusDays(1)].orEmpty() + hr[d].orEmpty()).filter { it.time in n.time..nightEnd }.map { it.time to it.value } }.orEmpty()
            val inNight = nightPulse.map { it.second }
            val shape = night?.let { NightShape.of(nightPulse, it.time, nightEnd) }
            val rating = night?.let { rate(it, data, body, sleepGoalMin) }
            val evening = d.minusDays(1).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
            val dayStart = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val dayEnd = minOf(d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now)
            val stepCount = stepList.sumOf { it.value }.toInt()
            // The night that ends tomorrow begins today.
            val burn = BurnMath.day(
                dayStart, dayEnd, body, stepM, nights + sleep[d.plusDays(1)].orEmpty(), stepList, cadence[d].orEmpty(), workouts, samples, base, if (d == today) (liveSteps - stepCount).coerceAtLeast(0) else 0,
            )
            if (burn != null && d >= today.minusDays(14)) burned[d] = burn
            val dayWalks = walked[d].orEmpty()
            DayFacts(
                day = d.toString(),
                steps = stepCount,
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
                sleepScore = rating?.score,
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
                night = inNight.takeIf { it.size >= 5 }?.average()?.let { (it * 10).roundToInt() / 10.0 },
                nightFirst3h = shape?.first?.let { (it * 10).roundToInt() / 10.0 },
                nightLowPart = shape?.lowAt?.let { (it * 100).roundToInt() / 100.0 },
                awakeMin = night?.segments?.filter { it.stage == SleepStage.AWAKE }?.sumOf { it.minutes }?.toInt(),
                bedMin = night?.let { ((it.time - evening) / 60_000).toInt() },
                wakeMin = night?.let { ((nightEnd - evening) / 60_000).toInt() },
                worn = Wear.share(samples.map { it.first }, dayStart, dayEnd).takeIf { samples.isNotEmpty() },
                nightWorn = night?.let { Wear.share(nightPulse.map { it.first }, it.time, nightEnd) },
                sri = rating?.sri,
                burn = burn?.total?.roundToInt(),
                walkMin = dayWalks.sumOf { it.minutes },
                briskMin = dayWalks.sumOf { it.brisk },
                walkHr = dayWalks.filter { it.pulse != null }.maxByOrNull { it.minutes }?.pulse,
            )
        }.also { burns = burned }
    }

    private fun rate(night: Reading, data: Readings, body: Body, goal: Int): Rated? {
        // Only the days the report looks at, so 120 nights don't each go through 120 days.
        val all = data.all
        fun first(t: Long): Int { var lo = 0; var hi = all.size; while (lo < hi) { val m = (lo + hi) / 2; if (all[m].time < t) lo = m + 1 else hi = m }; return lo }
        val near = all.subList(first(night.time - SleepAnalysis.LOOK_BACK_DAYS * DAY_MS), first((night.endTime ?: night.time) + 1))
        // With the number of readings in the key a night is rated again when more of it arrives.
        return rated.getOrPut("${night.id}|${night.value}|${night.endTime}|${near.size}|$goal|${body.age}") {
            runCatching { SleepAnalysis.rate(near, Profile(body.age, body.heightCm, body.weightKg), goal, night).let { Rated(it.score, it.regularity?.index) } }.getOrNull()
        }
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
