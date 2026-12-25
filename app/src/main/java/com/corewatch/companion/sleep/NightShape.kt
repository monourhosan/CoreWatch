package com.corewatch.companion.sleep

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * How the heart rate went through a night. The watch takes a sample every 10 minutes, so the lowest point is only known to
 * about half an hour; it is never given as a time.
 */
class NightShape(
    /** Average of the first three hours and of the rest. */
    val first: Double,
    val later: Double,
    /** Where the lowest half hour was: 0 = at the start of the night, 1 = at its end. */
    val lowAt: Double,
) {
    val lowWord get() = when { lowAt < 0.42 -> "In the first half of the night"; lowAt > 0.58 -> "In the second half of the night"; else -> "Around the middle of the night" }

    /** What it means, next to this person's [usual] nights (at least five of them, or it says so). */
    fun meaning(usual: List<NightShape>): String {
        val diff = (first - later).roundToInt()
        val start = when {
            diff >= 2 -> "In the first three hours your heart beat $diff faster than in the rest of the night"
            diff <= -2 -> "In the first three hours your heart beat ${-diff} slower than in the rest of the night"
            else -> "Your heart beat about as fast in the first three hours as in the rest of the night"
        }
        if (usual.size < MIN_USUAL) return "$start. After $MIN_USUAL nights the app can say whether that is usual for you."
        val normal = usual.map { it.first - it.later }.sorted()[usual.size / 2]
        val normalLow = usual.map { it.lowAt }.sorted()[usual.size / 2]
        return when {
            diff - normal >= 3 -> "$start. That is more than usual for you: your body took longer to settle. A late meal, late exercise, alcohol or a warm room often does that."
            lowAt - normalLow > 0.25 -> "$start. It was lowest later in the night than usual for you, which often follows a late meal, late exercise or alcohol."
            abs(diff - normal) < 3 -> "$start. That is usual for you."
            else -> "$start. You settled faster than usual."
        }
    }

    companion object {
        const val MIN_USUAL = 5
        private const val HOUR = 3_600_000L

        /** Null for nights under five hours or with many samples missing. [samples] are all from the night, oldest first. */
        fun of(samples: List<Pair<Long, Double>>, start: Long, end: Long): NightShape? {
            val inside = samples.filter { it.first in start..end }
            if (end - start < 5 * HOUR || inside.size < (end - start) / (20 * 60_000L)) return null
            val (a, b) = inside.partition { it.first < start + 3 * HOUR }
            if (a.size < 6 || b.size < 6) return null
            // Three samples in a row, so that one odd low value isn't the lowest point.
            val low = inside.windowed(3).minByOrNull { w -> w.sumOf { it.second } } ?: return null
            return NightShape(a.map { it.second }.average(), b.map { it.second }.average(), (low[1].first - start).toDouble() / (end - start))
        }
    }
}
