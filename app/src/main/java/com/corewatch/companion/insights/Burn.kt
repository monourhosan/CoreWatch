package com.corewatch.companion.insights

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.data.Sports
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * What the body burned on one day, minute by minute from midnight. [living] is what it burns anyway (asleep, sitting,
 * standing), [moving] is what walking and sport add to that.
 */
class DayBurn(val living: DoubleArray, val moving: DoubleArray) {
    val minutes: Int get() = living.size
    val total: Double = living.sum() + moving.sum()
    val moved: Double = moving.sum()

    /** kcal in the clock hour [h], from [of] or from both parts together. A 25th hour (clocks going back) counts to the last. */
    fun hour(h: Int, of: DoubleArray): Double { var s = 0.0; for (i in h * 60 until minOf(of.size, if (h == 23) of.size else (h + 1) * 60)) s += of[i]; return s }
    fun hour(h: Int): Double = hour(h, living) + hour(h, moving)

    /** kcal in the last [n] minutes. */
    fun last(n: Int): Double { var s = 0.0; for (i in (minutes - n).coerceAtLeast(0) until minutes) s += living[i] + moving[i]; return s }
}

/**
 * Calories from body size and movement. The watch's own number is not used: it counts a recorded walk about twice as high as
 * the same steps without a recording, and leaves out everything the body burns without moving.
 */
object BurnMath {
    /** Awake without walking, as a multiple of rest. The FAO counts 1.0 for sleep, 1.4 for watching TV and 1.5 for office work. */
    const val AWAKE = 1.4

    /** Steps a minute while walking. With fewer in a minute, part of that minute was spent standing. */
    const val WALKING = 100.0

    /** kcal a minute for walking on level ground at [speed] m/s, everything included (Looney et al. 2019, for up to 2 m/s). */
    fun walking(speed: Double, kg: Double): Double = speed.coerceIn(0.0, 2.0).let { s -> (1.44 + 1.94 * s.pow(0.43) + 0.24 * s.pow(4)) * kg * 60 / 4184 }

    /** kcal of one minute with [steps] steps of [stepMeters] metres, for a body that burns [quiet] in a minute without them. */
    fun minute(steps: Double, stepMeters: Double, kg: Double, quiet: Double): Double {
        if (steps < 1) return quiet
        val share = (steps / WALKING).coerceAtMost(1.0)
        return maxOf(quiet, share * walking(maxOf(steps, WALKING) * stepMeters / 60, kg) + (1 - share) * quiet)
    }

    /**
     * The day from [start] to [until]. [cadence] has the steps of single minutes in recorded walks, [steps] those of 10 minutes.
     * [loose] steps are in today's total, but not in the 10-minute counts yet. Null until age, sex, height and weight are known.
     */
    fun day(
        start: Long, until: Long, body: Body, stepMeters: Double, nights: List<Reading>, steps: List<Reading>, cadence: List<Reading>, workouts: List<Reading>,
        heart: List<Pair<Long, Double>>, rest: Int, loose: Int = 0,
    ): DayBurn? {
        val basal = (body.restKcal ?: return null) / 1440.0
        val n = ((until - start) / MIN).toInt().coerceIn(0, 1500)
        fun at(t: Long) = Math.floorDiv(t - start, MIN).coerceIn(0L, n.toLong()).toInt()

        val asleep = BooleanArray(n)
        nights.forEach { s ->
            asleep.fill(true, at(s.time), maxOf(at(s.time), at(s.endTime ?: s.time)))
            s.segments.orEmpty().filter { it.stage == SleepStage.AWAKE }.forEach { asleep.fill(false, at(it.start), maxOf(at(it.start), at(it.end))) }
        }

        val walk = DoubleArray(n)
        val known = BooleanArray(n)
        cadence.forEach { c -> if (c.time in start until start + n * MIN) at(c.time).let { walk[it] = c.value; known[it] = true } }
        var end = start
        fun spread(count: Double, from: Int, to: Int) {
            val free = (from until to).filterNot { known[it] }
            val left = count - (from until to).sumOf { if (known[it]) walk[it] else 0.0 }
            if (left > 0) free.forEach { walk[it] += left / free.size }
        }
        steps.forEach { s -> val e = s.endTime ?: (s.time + 10 * MIN); spread(s.value, at(s.time), at(e)); end = maxOf(end, e) }
        if (loose > 0) spread(loose.toDouble(), minOf(at(end), (n - 10).coerceAtLeast(0)), n)

        // Sport without steps to go by: the heart rate says how hard it was.
        val sport = DoubleArray(n)
        val most = (HeartMath.vo2max(body, rest, 150) ?: 35.0) / 3.5
        workouts.filter { it.workout != null && !Sports.isWalk(it.workout.sportType) }.forEach { w ->
            val pulse = heart.filter { it.first in w.time..(w.endTime ?: w.time) }
            for (i in at(w.time) until at(w.endTime ?: w.time)) {
                val t = start + i * MIN
                val bpm = pulse.lastOrNull { it.first <= t + MIN && it.first > t - 10 * MIN }?.second ?: w.workout!!.avgHr.toDouble()
                val r = HeartMath.reserve(bpm, rest, body.maxHr)
                if (r >= 0.2) sport[i] = basal * (1 + r * (most - 1))
            }
        }

        val living = DoubleArray(n) { i -> if (asleep[i] && walk[i] < 20) basal else basal * AWAKE }
        val moving = DoubleArray(n) { i -> maxOf(minute(walk[i], stepMeters, body.weightKg.toDouble(), living[i]), sport[i]) - living[i] }
        return DayBurn(living, moving.also { m -> for (i in m.indices) if (m[i] < 0) m[i] = 0.0 })
    }

    private const val MIN = 60_000L
}

/** How fast the body burns calories today. All numbers in kcal. */
class Burn(
    /** Today by clock hour; the hours that are still to come are 0. */
    val living: List<Double>, val moving: List<Double>,
    /** What an hour usually burns, from the last two weeks. Null with fewer than [ENOUGH] days. */
    val usual: List<Double>?,
    val soFar: Int, val moved: Int,
    /** Burned in the last 60 minutes, null in the first hour of the day. */
    val lastHour: Int?,
    /** Per hour since midnight. */
    val average: Int,
    /** Until midnight, when the rest of the day is like usual. */
    val expected: Int,
    /** A whole usual day. */
    val usualDay: Int?,
    /** Per hour asleep, awake without walking, and walking at the usual pace. */
    val sleeping: Int, val quiet: Int, val walking: Int,
    /** For one kilometre at the usual pace, everything included. */
    val perKm: Int,
) {
    companion object {
        const val ENOUGH = 3

        /** [past] are whole days with the watch on. [cadence] is the usual one while walking. */
        fun of(today: DayBurn?, past: List<DayBurn>, body: Body, cadence: Int, stepMeters: Double): Burn? {
            val basal = (body.restKcal ?: return null) / 24.0
            if (today == null) return null
            val usual = if (past.size >= ENOUGH) List(24) { h -> past.sumOf { it.hour(h) } / past.size } else null
            val n = today.minutes
            val toCome = (0..23).sumOf { h -> (usual?.get(h) ?: (basal * BurnMath.AWAKE)) * (1 - (n - h * 60).coerceIn(0, 60) / 60.0) }
            val speed = cadence * stepMeters / 60
            val walking = BurnMath.walking(speed, body.weightKg.toDouble())
            return Burn(
                List(24) { today.hour(it, today.living) }, List(24) { today.hour(it, today.moving) }, usual,
                today.total.roundToInt(), today.moved.roundToInt(), if (n >= 60) today.last(60).roundToInt() else null,
                if (n > 0) (today.total / n * 60).roundToInt() else 0, (today.total + toCome).roundToInt(), usual?.sum()?.roundToInt(),
                basal.roundToInt(), (basal * BurnMath.AWAKE).roundToInt(), (walking * 60).roundToInt(), (walking / (speed * 60) * 1000).roundToInt(),
            )
        }
    }
}