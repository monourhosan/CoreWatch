package com.corewatch.companion.insights

import kotlin.math.abs

/**
 * What is normal for this person: the middle value of the last four weeks and how far a normal day strays from it. A few
 * odd nights hardly move a middle value, while they pull an average along: a week of flu would become "usual".
 */
class Baseline(val usual: Double, /** Like a standard deviation, but not blown up by single odd values. */ val spread: Double, /** How many days it is based on. */ val days: Int) {
    val trusted get() = days >= TRUSTED

    /** Where 19 of 20 normal days lie, never narrower than [slack] to each side: the watch itself isn't more exact than that. */
    fun range(slack: Double): ClosedFloatingPointRange<Double> = maxOf(slack, 2 * spread).let { (usual - it)..(usual + it) }

    companion object {
        /** So many values are used … */
        const val LENGTH = 28
        /** … but none that is older than this. */
        private const val OLDEST_DAYS = 60L
        const val MIN = 7
        const val TRUSTED = 14

        fun of(values: List<Double>, min: Int = MIN): Baseline? {
            if (values.size < min.coerceAtLeast(1)) return null
            val m = Stats.median(values)!!
            return Baseline(m, 1.4826 * Stats.median(values.map { abs(it - m) })!!, values.size)
        }

        /**
         * From the days before [end] (an index in [days], oldest first; that day itself isn't used). Days marked as ill are
         * left out, and [pick] gives null for days that can't be used.
         */
        fun before(days: List<DayFacts>, end: Int, min: Int = MIN, pick: (DayFacts) -> Double?): Baseline? {
            if (end <= 0) return null
            val oldest = days[minOf(end, days.lastIndex)].date.minusDays(OLDEST_DAYS)
            val values = ArrayList<Double>(LENGTH)
            var i = minOf(end, days.size) - 1
            while (i >= 0 && values.size < LENGTH) {
                val d = days[i--]
                if (d.date < oldest) break
                if (!d.ill) pick(d)?.let { values += it }
            }
            return of(values, min)
        }
    }
}
