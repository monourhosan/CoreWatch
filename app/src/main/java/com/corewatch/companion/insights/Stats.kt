package com.corewatch.companion.insights

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** The few statistics the insights need. */
object Stats {
    fun median(v: List<Double>): Double? {
        if (v.isEmpty()) return null
        val s = v.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    private fun variance(v: List<Double>): Double { val m = v.average(); return v.sumOf { (it - m) * (it - m) } / (v.size - 1) }

    /**
     * How likely a difference of averages at least this big is when there is no real difference (Welch's t-test, two-sided).
     * Null with fewer than three values on a side.
     */
    fun chance(a: List<Double>, b: List<Double>): Double? {
        if (a.size < 3 || b.size < 3) return null
        val x = variance(a) / a.size
        val y = variance(b) / b.size
        val diff = abs(a.average() - b.average())
        if (x + y < 1e-12) return if (diff < 1e-9) 1.0 else 0.0
        val t = diff / sqrt(x + y)
        val df = (x + y) * (x + y) / (x * x / (a.size - 1) + y * y / (b.size - 1))
        // From Student's t to the normal curve. Good to about 0.002 from 8 degrees of freedom on.
        val z = t * (1 - 1 / (4 * df)) / sqrt(1 + t * t / (2 * df))
        return (2 * tail(z)).coerceIn(0.0, 1.0)
    }

    /** The share of a normal curve above [z] (Abramowitz and Stegun 26.2.17). */
    private fun tail(z: Double): Double {
        val k = 1 / (1 + 0.2316419 * z)
        val poly = k * (0.319381530 + k * (-0.356563782 + k * (1.781477937 + k * (-1.821255978 + k * 1.330274429))))
        return exp(-z * z / 2) / sqrt(2 * Math.PI) * poly
    }

    /**
     * Which of many comparisons can be believed (Benjamini and Hochberg): of those that pass, about [wrong] are chance. Who
     * looks at 40 comparisons one by one finds two "real" ones in pure noise.
     */
    fun believable(chances: List<Double?>, wrong: Double = 0.05): List<Boolean> {
        val sorted = chances.filterNotNull().sorted()
        val limit = sorted.withIndex().lastOrNull { (i, p) -> p <= wrong * (i + 1) / sorted.size }?.value
        return chances.map { it != null && limit != null && it <= limit }
    }
}
