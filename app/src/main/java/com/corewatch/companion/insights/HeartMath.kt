package com.corewatch.companion.insights

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

enum class Sex { UNSET, MALE, FEMALE }

/** The user, as far as the formulas need them. 0 = not set. */
data class Body(
    val age: Int = 0,
    val sex: Sex = Sex.UNSET,
    val heightCm: Float = 0f,
    val weightKg: Float = 0f,
    /** Highest heart rate, when the user knows it. */
    val ownMaxHr: Int = 0,
) {
    /** Tanaka's formula (208 − 0.7 × age), or the user's own number. Without an age it assumes a 30-year-old. */
    val maxHr: Int get() = if (ownMaxHr in 120..230) ownMaxHr else (208 - 0.7 * (if (age > 0) age else 30)).roundToInt()
    val bmi: Double? get() = if (heightCm > 0 && weightKg > 0) weightKg / ((heightCm / 100.0) * (heightCm / 100.0)) else null

    /** Calories the body burns a day at rest (Mifflin-St Jeor), null until all details are known. */
    val restKcal: Int? get() = if (age <= 0 || sex == Sex.UNSET || heightCm <= 0 || weightKg <= 0) null
    else (10 * weightKg + 6.25 * heightCm - 5 * age + if (sex == Sex.MALE) 5 else -161).roundToInt()
}

/** One heart-rate sample and the minutes it stands for. */
class HrSpan(val time: Long, val bpm: Double, val minutes: Double)

/** Piecewise-linear lookup: [pts] are (x, y) pairs sorted by x. */
fun interp(x: Double, vararg pts: Pair<Double, Double>): Double {
    if (x <= pts.first().first) return pts.first().second
    for (i in 0 until pts.size - 1) {
        val (x0, y0) = pts[i]
        val (x1, y1) = pts[i + 1]
        if (x <= x1) return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
    }
    return pts.last().second
}

/**
 * Everything that is worked out from heart rate alone. The watch takes one sample every 10 minutes, and one a minute
 * during a workout it records, so these numbers are close for workouts and rough for the rest of the day.
 */
object HeartMath {
    private const val MINUTE = 60_000.0

    /** A sample counts until the next one, for 10 minutes at most. */
    fun spans(samples: List<Pair<Long, Double>>): List<HrSpan> = samples.mapIndexed { i, (t, v) ->
        val next = samples.getOrNull(i + 1)?.first ?: (t + 10 * MINUTE.toLong())
        HrSpan(t, v, ((next - t) / MINUTE).coerceIn(0.0, 10.0))
    }

    /** Share of the heart-rate reserve in use: 0 at rest, 1 at the maximum. */
    fun reserve(bpm: Double, rest: Int, max: Int): Double = ((bpm - rest) / (max - rest).coerceAtLeast(20)).coerceIn(0.0, 1.0)

    /**
     * Resting heart rate: the lowest average of three samples in a row (half an hour at the usual pace). A single low
     * sample can be a misreading. Three samples within a few minutes only come from a workout, where nobody is at rest.
     */
    fun resting(samples: List<Pair<Long, Double>>): Int? =
        if (samples.size < 12) null
        else samples.windowed(3).filter { it.last().first - it.first().first in 15 * MINUTE.toLong()..45 * MINUTE.toLong() }
            .minOfOrNull { w -> w.sumOf { it.second } / 3 }?.roundToInt()

    /** The middle value of the last 14 resting rates (oldest first), or null without any. */
    fun usualRest(rests: List<Int>): Int? = rests.takeLast(14).sorted().let { it.getOrNull(it.size / 2) }

    /**
     * Training load of one sample (Banister's TRIMP): minutes × intensity, where hard minutes weigh much more than easy
     * ones. Below 30% of the reserve nothing counts, or a day at a desk would look like training.
     */
    fun load(s: HrSpan, rest: Int, body: Body): Double {
        val r = reserve(s.bpm, rest, body.maxHr)
        if (r < LIGHT) return 0.0
        val male = 0.64 * exp(1.92 * r)
        val female = 0.86 * exp(1.67 * r)
        return s.minutes * r * when (body.sex) { Sex.MALE -> male; Sex.FEMALE -> female; Sex.UNSET -> (male + female) / 2 }
    }

    /** Load on a scale from 0 to 21 on which every further point is harder to get. */
    fun effort(load: Double): Double = (21 * ln(1 + load.coerceAtLeast(0.0) / 20) / ln(16.0)).coerceAtMost(21.0)

    /** The load that gives [effort]; the reverse of [effort]. */
    fun loadFor(effort: Double): Double = 20 * (exp(effort.coerceIn(0.0, 21.0) / 21 * ln(16.0)) - 1)

    fun effortWord(e: Double) = when { e < 4 -> "Very light"; e < 8 -> "Light"; e < 12 -> "Moderate"; e < 16 -> "Hard"; else -> "Very hard" }

    // ---- zones, by share of the heart-rate reserve ----

    const val LIGHT = 0.30
    private val STARTS = doubleArrayOf(LIGHT, 0.40, 0.60, 0.85)
    val ZONE_NAMES = listOf("Light", "Moderate", "Vigorous", "Peak")

    /** Zone 0 … 3, or -1 below the first. */
    fun zone(bpm: Double, rest: Int, max: Int): Int { val r = reserve(bpm, rest, max); return STARTS.indexOfLast { r >= it } }

    /** The heart rate at which each zone starts. */
    fun zoneStarts(rest: Int, max: Int): List<Int> = STARTS.map { (rest + it * (max - rest)).roundToInt() }

    fun zoneMinutes(spans: List<HrSpan>, rest: Int, max: Int): List<Int> {
        val m = DoubleArray(4)
        spans.forEach { s -> zone(s.bpm, rest, max).takeIf { it >= 0 }?.let { m[it] += s.minutes } }
        return m.map { it.roundToInt() }
    }

    /** Active minutes as the WHO counts them: a vigorous minute is worth two moderate ones. The goal is 150 a week. */
    fun activeMinutes(zones: List<Int>): Int = zones[1] + 2 * (zones[2] + zones[3])

    // ---- workouts ----

    /** How much a workout does for endurance, 0 … 5. */
    fun trainingEffect(load: Double): Double = 5 * (1 - exp(-load / 60))

    fun trainingEffectWord(te: Double) = when {
        te < 1 -> "No training effect"
        te < 2 -> "Easy, helps recovery"
        te < 3 -> "Maintains your fitness"
        te < 4 -> "Improves your fitness"
        else -> "Improves your fitness a lot"
    }

    /** Hours until the load of the last days has faded. Load halves about every 17 hours. */
    fun recoveryHours(loads: List<Pair<Long, Double>>, now: Long): Int {
        val fatigue = loads.filter { it.first <= now }.sumOf { (t, l) -> l * exp(-(now - t) / 3_600_000.0 / 24) }
        return if (fatigue <= 25) 0 else (24 * ln(fatigue / 25)).roundToInt().coerceAtMost(96)
    }

    // ---- stress ----

    /**
     * 0 … 3, from how far the heart rate is above rest while the body is still. The big apps also use heart-rate
     * variability, which this watch can't measure.
     */
    fun stress(bpm: Double, rest: Int, max: Int): Double = interp(reserve(bpm, rest, max), 0.05 to 0.0, 0.20 to 1.5, 0.35 to 3.0)

    fun stressWord(s: Double) = when { s < 0.75 -> "Calm"; s < 1.5 -> "Low"; s < 2.25 -> "Medium"; else -> "High" }

    // ---- fitness ----

    /**
     * VO₂max without an exercise test (Jurca et al. 2005): age, sex, BMI, resting heart rate and how active a normal
     * week is. Null until age, sex, height and weight are known.
     */
    fun vo2max(body: Body, rest: Int, activeMinutesPerWeek: Int): Double? {
        val bmi = body.bmi ?: return null
        if (body.age <= 0 || body.sex == Sex.UNSET) return null
        val activity = when { activeMinutesPerWeek < 30 -> 0.0; activeMinutesPerWeek < 75 -> 0.32; activeMinutesPerWeek < 150 -> 1.06; activeMinutesPerWeek < 300 -> 1.76; else -> 3.03 }
        val mets = (if (body.sex == Sex.MALE) 2.77 else 0.0) - 0.10 * body.age - 0.17 * bmi - 0.03 * rest + activity + 18.07
        return (mets * 3.5).coerceIn(15.0, 70.0)
    }

    /** Middle values by age (treadmill tests, FRIEND registry), at the middle of each decade. */
    private val MEN = listOf(25 to 48.0, 35 to 42.4, 45 to 37.8, 55 to 32.6, 65 to 28.2, 75 to 24.4)
    private val WOMEN = listOf(25 to 37.6, 35 to 30.2, 45 to 26.7, 55 to 23.4, 65 to 20.0, 75 to 18.3)

    /** The age at which [vo2] is the middle value for this sex, between 20 and 80. */
    fun fitnessAge(vo2: Double, sex: Sex): Int {
        val t = (if (sex == Sex.FEMALE) WOMEN else MEN).map { it.second to it.first.toDouble() }.reversed()
        val (hiV, hiA) = t.last()
        val (loV, loA) = t.first()
        return when {
            vo2 >= hiV -> (hiA - (vo2 - hiV) * 0.8).coerceAtLeast(20.0)
            vo2 <= loV -> (loA + (loV - vo2) * 2).coerceAtMost(80.0)
            else -> interp(vo2, *t.toTypedArray())
        }.roundToInt()
    }
}
