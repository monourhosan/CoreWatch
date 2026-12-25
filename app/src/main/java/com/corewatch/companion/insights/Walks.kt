package com.corewatch.companion.insights

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Readings
import com.corewatch.companion.data.Sports
import com.corewatch.companion.data.toDay
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** One walk, from its first to its last walking minute. */
class Walk(
    /** The recorded workout, or null for a walk that was only found in the step counts. */
    val id: String?,
    val start: Long, val end: Long,
    /** Minutes of walking, without the stops. */
    val minutes: Int,
    /** Minutes with at least [Walks.BRISK] steps, and with at least [Walks.fast]. */
    val brisk: Int, val fast: Int,
    val steps: Int, val meters: Int,
    /** Steps a minute while walking. */
    val cadence: Int?,
    /** Heart rate at the usual pace, see [Walks.steady]. */
    val pulse: Int?,
    /** How much higher the heart rate was in the second half than in the first, at the same pace. */
    val drift: Int?,
    /** Burned from start to end, everything included. */
    val kcal: Int?,
)

/** Finds walks: those recorded on the watch, and those that only show in the steps. */
object Walks {
    /** Steps a minute from which walking is brisk, 3 METs (CADENCE-Adults, for 21 to 85 years). */
    const val BRISK = 100

    /** The shortest walk that counts, in minutes of walking. */
    const val SHORTEST = 10

    /** The watch counts a walk as "walking" from here on, in steps a minute. Fewer is standing around. */
    private const val GOING = 60
    private const val MIN = 60_000L

    /** Steps a minute from which walking is hard work, which starts earlier at a higher age (CADENCE-Adults). */
    fun fast(age: Int): Int = when { age <= 40 -> 130; age <= 50 -> 125; else -> 120 }

    /** The length of a step in metres as the watch uses it (it has no GPS), or a guess from the height. */
    fun stepMeters(data: Readings, body: Body): Double {
        val w = data.of(ReadingType.EXERCISE).mapNotNull { it.workout }.filter { it.steps >= 500 && Sports.isWalk(it.sportType) }
        val steps = w.sumOf { it.steps }
        return if (steps > 0) (w.sumOf { it.meters } / steps.toDouble()).coerceIn(0.4, 1.1) else if (body.heightCm > 0) body.heightCm * 0.00453 else 0.72
    }

    /** The usual steps a minute in recorded walks, null with less than an hour of them. */
    fun usualCadence(data: Readings): Int? =
        data.of(ReadingType.CADENCE).map { it.value }.filter { it >= GOING }.takeIf { it.size >= 60 }?.let { Stats.median(it)?.roundToInt() }

    /** All walks up to [now], oldest first. */
    fun find(data: Readings, body: Body, now: Long): List<Walk> {
        val stepM = stepMeters(data, body)
        val centre = usualCadence(data)
        val cadence = data.of(ReadingType.CADENCE)
        val heart = data.of(ReadingType.HEART_RATE)
        val works = data.of(ReadingType.EXERCISE).filter { it.workout != null && it.time <= now }
        val recorded = works.filter { Sports.isWalk(it.workout!!.sportType) }.mapNotNull { recorded(it, cadence.within(it.time, it.until()), heart, centre, body, stepM) }
        return (recorded + found(data.of(ReadingType.STEPS).filter { it.time <= now }, works, cadence, body, stepM)).sortedBy { it.start }
    }

    private fun Reading.until() = endTime ?: (time + (value * MIN).toLong())

    /** The readings from [from] to [to]; the list is sorted by time. */
    private fun List<Reading>.within(from: Long, to: Long): List<Reading> {
        fun first(t: Long): Int { var lo = 0; var hi = size; while (lo < hi) { val m = (lo + hi) / 2; if (this[m].time < t) lo = m + 1 else hi = m }; return lo }
        return subList(first(from), first(to + 1))
    }

    /** kcal of a stretch with so many [steps] in each of [minutes] minutes. */
    private fun kcal(steps: List<Double>, body: Body, stepM: Double, minutes: Double = 1.0): Int? =
        body.restKcal?.let { r -> val quiet = r / 1440.0 * BurnMath.AWAKE; steps.sumOf { BurnMath.minute(it, stepM, body.weightKg.toDouble(), quiet) * minutes }.roundToInt() }

    private fun recorded(w: Reading, all: List<Reading>, heart: List<Reading>, centre: Int?, body: Body, stepM: Double): Walk? {
        val s = w.workout!!
        val going = all.filter { it.value >= GOING }
        if (all.size < SHORTEST) {
            // No minutes from the watch: only the totals are known.
            if (w.value < 1) return null
            val rate = s.steps / w.value
            val minutes = if (rate >= BRISK) w.value else s.steps / BurnMath.WALKING
            if (minutes < SHORTEST) return null
            return Walk(w.id, w.time, w.until(), minutes.roundToInt(), if (rate >= BRISK) minutes.roundToInt() else 0, 0, s.steps, s.meters, rate.roundToInt().takeIf { it >= GOING }, null, null, kcal(listOf(rate), body, stepM, w.value))
        }
        if (going.size < SHORTEST) return null
        // A recording that was forgotten goes on for hours after the walk.
        val m = all.within(going.first().time, going.last().time)
        val end = m.last().time + MIN
        val steady = steady(m, heart.within(m.first().time, end), centre)
        val half = (m.first().time + end) / 2
        val (a, b) = steady.partition { it.first < half }
        return Walk(
            w.id, m.first().time, end, going.size, m.count { it.value >= BRISK }, m.count { it.value >= fast(body.age) },
            m.sumOf { it.value }.toInt(), m.sumOf { it.value2 ?: (it.value * stepM) }.roundToInt(), going.map { it.value }.average().roundToInt(),
            steady.takeIf { it.size >= 10 }?.let { l -> Stats.median(l.map { it.second })?.roundToInt() },
            if (a.size >= 10 && b.size >= 10) (b.map { it.second }.average() - a.map { it.second }.average()).roundToInt() else null,
            kcal(m.map { it.value }, body, stepM),
        )
    }

    /**
     * Heart rate in the minutes in which the walker had been going at the usual pace for three minutes, after the first ten.
     * Only this can be compared from walk to walk: the heart needs a while to settle, and a faster walk needs more of it.
     */
    fun steady(minutes: List<Reading>, heart: List<Reading>, centre: Int?): List<Pair<Long, Double>> {
        if (centre == null) return emptyList()
        val pulse = heart.associate { it.time to it.value }
        return minutes.indices.drop(10).mapNotNull { i ->
            val pace = (minutes[i].value + minutes[i - 1].value + minutes[i - 2].value) / 3
            if (abs(pace - centre) > 8) null else pulse[minutes[i].endTime]?.let { minutes[i].time to it }
        }
    }

    private class Slice(val from: Long, val to: Long, val steps: Double, val minutes: Double) { val rate get() = steps / minutes }

    private fun found(steps: List<Reading>, works: List<Reading>, cadence: List<Reading>, body: Body, stepM: Double): List<Walk> {
        val slices = steps.mapNotNull { s ->
            val end = s.endTime ?: (s.time + 10 * MIN)
            var minutes = (end - s.time) / MIN.toDouble()
            var left = s.value
            works.filter { it.time < end && it.until() > s.time }.forEach { w ->
                val shared = (minOf(end, w.until()) - maxOf(s.time, w.time)) / MIN.toDouble()
                minutes -= shared
                val known = cadence.within(maxOf(s.time, w.time), minOf(end, w.until()) - 1)
                left -= if (known.isNotEmpty()) known.sumOf { it.value } else shared * w.workout!!.steps / w.value.coerceAtLeast(1.0)
            }
            Slice(s.time, end, left, minutes).takeIf { it.minutes >= 3 && it.rate >= GOING }
        }
        val chains = ArrayList<MutableList<Slice>>()
        slices.forEach { s -> if (chains.isNotEmpty() && s.from - chains.last().last().to <= 10 * MIN) chains.last() += s else chains += mutableListOf(s) }
        return chains.mapNotNull { c ->
            val minutes = c.sumOf { if (it.rate >= BRISK) it.minutes else it.steps / BurnMath.WALKING }
            if (minutes < SHORTEST) return@mapNotNull null
            val count = c.sumOf { it.steps }
            Walk(
                null, c.first().from, c.last().to, minutes.roundToInt(), c.sumOf { if (it.rate >= BRISK) it.minutes else 0.0 }.roundToInt(), 0,
                count.roundToInt(), (count * stepM).roundToInt(), null, null, null, body.restKcal?.let { c.sumOf { s -> kcal(listOf(s.rate), body, stepM, s.minutes) ?: 0 } },
            )
        }
    }
}

/** What was walked in seven days. */
class WalkWeek(walks: List<Walk>, zone: ZoneId) {
    val walks = walks.size
    val minutes = walks.sumOf { it.minutes }
    val brisk = walks.sumOf { it.brisk }
    val fast = walks.sumOf { it.fast }
    val meters = walks.sumOf { it.meters }
    val days = walks.map { it.start.toDay(zone) }.distinct().size
}

/** Walking as the measure of health that it is for somebody who walks nearly every day. */
class Walking(
    /** Oldest first. */
    val walks: List<Walk>,
    /** The last seven days with today, and the seven before. */
    val week: WalkWeek, val before: WalkWeek,
    /** The usual steps a minute, null until enough walks were recorded. */
    val cadence: Int?,
    /** The latest walk whose heart rate can be compared, and what it is compared with. */
    val last: Walk?, val usual: Int?,
    /** The latest measured walk was today or yesterday. */
    val fresh: Boolean,
    /** How much the heart rate at the same pace has changed over the weeks, in bpm. Null while there is too little to compare. */
    val trend: Int?,
    val advice: String, val advicePage: String?,
) {
    /** How far the latest walk was from the usual, null when it is too little to mean anything. */
    val odd: Int? get() = if (last?.pulse == null || usual == null) null else (last.pulse - usual).takeIf { abs(it) >= ODD }

    /** Walks whose heart rate can be compared. */
    val measured: List<Walk> get() = walks.filter { it.pulse != null }

    companion object {
        /** So many walks have to come before the latest one to know what is usual. */
        const val ENOUGH = 3

        /** Walks of a healthy person at the same pace differ by 2 or 3 beats; from here on something is different. */
        const val ODD = 6
        const val GOAL = 150
        private const val DAY = 86_400_000L

        fun of(walks: List<Walk>, cadence: Int?, today: LocalDate, zone: ZoneId, now: Long, resting: Boolean, day: DayWord?): Walking {
            fun days(from: Long, to: Long) = walks.filter { it.start.toDay(zone) in today.minusDays(from)..today.minusDays(to) }
            val week = WalkWeek(days(6, 0), zone)
            val measured = walks.filter { it.pulse != null }
            val last = measured.lastOrNull()
            val earlier = measured.dropLast(1).filter { it.start > now - 60 * DAY }.takeLast(10)
            val usual = if (earlier.size >= ENOUGH) Stats.median(earlier.map { it.pulse!!.toDouble() })?.roundToInt() else null
            val near = measured.filter { it.start > now - 14 * DAY }.map { it.pulse!!.toDouble() }
            val far = measured.filter { it.start in now - 90 * DAY..now - 28 * DAY }.map { it.pulse!!.toDouble() }
            val trend = if (near.size >= 4 && far.size >= 4) (Stats.median(near)!! - Stats.median(far)!!).roundToInt() else null
            val (text, page) = advice(week, resting, day)
            return Walking(walks, week, WalkWeek(days(13, 7), zone), cadence, last, usual, last != null && last.start.toDay(zone) >= today.minusDays(1), trend, text, page)
        }

        /** One thing to do next, the most useful first. */
        fun advice(w: WalkWeek, resting: Boolean, day: DayWord?): Pair<String, String?> = when {
            resting -> "Rest mode is on. A short stroll if you feel like it, nothing more." to "signs"
            day == DayWord.REST || day == DayWord.EASY -> "Your body asks for an easy day. A relaxed walk is enough." to "readiness"
            w.brisk < GOAL -> (GOAL - w.brisk).let { left -> "$left more brisk minutes make it $GOAL in seven days. That is ${if (left <= 45) "one walk" else "${(left + 29) / 30} walks of half an hour"}." to null }
            w.days < 4 -> "You walk enough, but only on ${w.days} days. A walk of 15 minutes on the days between would complete it." to null
            w.fast < 15 -> "You walk enough. What adds most now is speed: 3 minutes fast, 3 minutes easy, five times." to "routine:walk-fast"
            else -> "Long enough, often enough and fast enough. Keep going like this." to null
        }
    }
}