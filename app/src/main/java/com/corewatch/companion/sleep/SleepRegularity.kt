package com.corewatch.companion.sleep

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.insights.DayFacts
import com.corewatch.companion.insights.Stats
import com.corewatch.companion.insights.Wear
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** How regular the sleep of the last two weeks was. [index] is 100 when every day is the same and about 0 when it is random. */
class Regularity(val index: Int, /** The days it is based on. */ val days: Int) {
    val word get() = SleepRegularity.word(index)
}

/** One day in the picture of two weeks: from 18:00 the evening before to 18:00, in minutes after its start. */
class SleepRow(val day: LocalDate, val asleep: List<IntRange>, /** When the watch was worn; the rest is unknown. */ val worn: List<IntRange>)

/**
 * The sleep regularity index (Phillips 2017): for every minute, was the state, asleep or awake, the same 24 hours later?
 * In 60,977 people it said more about the risk of dying early than the length of sleep did (Windred 2024). The middle half
 * of them lay between 74 and 86.
 */
object SleepRegularity {
    const val DAYS = 14
    const val MIN_DAYS = 7
    const val HIGH = 86
    const val LOW = 74

    private const val MINUTE = 60_000L
    private const val DAY = 1440
    private const val AWAKE: Byte = 1
    private const val ASLEEP: Byte = 2

    fun word(index: Int) = when { index >= HIGH -> "Very regular"; index >= LOW -> "Like most people"; else -> "Irregular" }

    /** A score for the index, 0 … 100, with the bands above at 95 and 65. */
    fun points(index: Int): Double = com.corewatch.companion.insights.interp(index.toDouble(), 50.0 to 0.0, 62.0 to 30.0, LOW.toDouble() to 65.0, HIGH.toDouble() to 95.0, 92.0 to 100.0)

    /**
     * The index over the two weeks before [end]. [sleep] are nights and naps, [pulse] the moments with a heart-rate sample,
     * oldest first. Time without the watch is unknown and left out. A day counts when most of it is known, on both sides of
     * the comparison: with the watch only worn in bed everybody would look perfectly regular. Null with too few such days.
     */
    fun of(sleep: List<Reading>, pulse: List<Long>, end: Long): Regularity? = compare(sleep, pulse, end).takeIf { it.days >= MIN_DAYS }

    /** The same, but also with too few days, to tell how far the learning is. */
    fun compare(sleep: List<Reading>, pulse: List<Long>, end: Long): Regularity {
        val from = end - DAYS * DAY * MINUTE
        val state = ByteArray(DAYS * DAY)
        fun fill(a: Long, b: Long, v: Byte) {
            val i = ((a - from) / MINUTE).coerceIn(0, state.size.toLong()).toInt()
            val j = ((b - from) / MINUTE).coerceIn(0, state.size.toLong()).toInt()
            if (j > i) state.fill(v, i, j)
        }
        Wear.spans(pulse.filter { it in (from - Wear.GAP)..end }).forEach { (a, b) -> fill(a, b, AWAKE) }
        sleep.forEach { n ->
            if (n.segments.isNullOrEmpty()) fill(n.time, n.endTime ?: n.time, ASLEEP)
            else n.segments.forEach { fill(it.start, it.end, if (it.stage == SleepStage.AWAKE) AWAKE else ASLEEP) }
        }
        var same = 0
        var known = 0
        var pairs = 0
        for (d in 0 until DAYS - 1) {
            var k = 0
            var s = 0
            for (m in d * DAY until (d + 1) * DAY) {
                val a = state[m].toInt()
                val b = state[m + DAY].toInt()
                if (a != 0 && b != 0) { k++; if (a == b) s++ }
            }
            if (k >= DAY * Wear.ENOUGH / 100) { known += k; same += s; pairs++ }
        }
        return if (pairs == 0) Regularity(0, 0) else Regularity((200.0 * same / known - 100).roundToInt(), pairs + 1)
    }

    /** The last [count] days until [today] for the picture, oldest first. */
    fun picture(sleep: List<Reading>, pulse: List<Long>, today: LocalDate, zone: ZoneId, count: Int = DAYS): List<SleepRow> {
        val first = today.minusDays(count.toLong()).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val worn = Wear.spans(pulse.filter { it >= first - Wear.GAP })
        val slept = sleep.filter { (it.endTime ?: it.time) >= first }.flatMap { n -> n.segments?.takeIf { it.isNotEmpty() }?.filter { it.stage != SleepStage.AWAKE }?.map { it.start to it.end } ?: listOf(n.time to (n.endTime ?: n.time)) }.sortedBy { it.first }
        // One bar for sleep without a break, not one for each stage.
        val whole = ArrayList<Pair<Long, Long>>()
        slept.forEach { s -> val l = whole.lastOrNull(); if (l != null && s.first - l.second < MINUTE) whole[whole.lastIndex] = l.first to maxOf(l.second, s.second) else whole += s }
        return (count - 1 downTo 0).map { ago ->
            val day = today.minusDays(ago.toLong())
            val from = day.minusDays(1).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
            fun cut(l: List<Pair<Long, Long>>) = l.mapNotNull { (a, b) ->
                val i = ((a - from) / MINUTE).coerceIn(0L, DAY.toLong()).toInt()
                val j = ((b - from) / MINUTE).coerceIn(0L, DAY.toLong()).toInt()
                if (j > i) i..j else null
            }
            SleepRow(day, cut(whole), cut(worn))
        }
    }

    /**
     * How many minutes later the middle of sleep lies on free days than on workdays ("social jet lag"), over the last four
     * weeks. [free] has bit 0 for Monday … bit 6 for Sunday; a night belongs to the day it ends on. Null with too few nights.
     */
    fun shift(days: List<DayFacts>, free: Int): Int? {
        val last = days.lastOrNull()?.date ?: return null
        val (off, work) = days.filter { it.date > last.minusDays(28) && it.bedMin != null && it.wakeMin != null }
            .partition { free and (1 shl (it.date.dayOfWeek.value - 1)) != 0 }
        fun middle(l: List<DayFacts>) = Stats.median(l.map { (it.bedMin!! + it.wakeMin!!) / 2.0 })
        return if (off.size < 3 || work.size < 5) null else (middle(off)!! - middle(work)!!).roundToInt()
    }
}
