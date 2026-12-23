package com.corewatch.companion.ble

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** The watch's own final totals for one finished day. */
data class DayTotal(
    val day: LocalDate,
    val steps: Int,
    val kcal: Int,
    val metres: Int,
    val avgHr: Int,
    val maxHr: Int,
    val minHr: Int,
    val deepMin: Int,
    val lightMin: Int,
    val sportMin: Int,
)

/**
 * Days report 0x0110, 60 bytes per day (OnWear parseDaysReport). Little-endian:
 *   [0:4] time  [8:12] steps  [12:16] kcal  [16:20] metres  [20] avg HR  [21] max HR  [22] min HR  [23] avg SpO2
 *   [24:26] sport min  [26:28] intense min  [28:30] deep sleep min  [30:32] light sleep min
 *   [32] systolic  [33] diastolic  [34:36] eye time  [36] max stress  [37] stress level.
 * The record is stamped just after midnight and holds the day that just ended (its steps equal the 0x0181 totals of
 * the previous day), so the day is the date 12 h before the stamp.
 */
object DaysReport {
    const val SIZE = 60
    private const val MIN_EPOCH = 1_500_000_000L

    fun parse(c: ByteArray, zone: ZoneId): List<DayTotal> {
        val out = mutableListOf<DayTotal>()
        var o = 0
        while (o + SIZE <= c.size) {
            val stamp = le(c, o, 4)
            if (stamp > MIN_EPOCH) out += DayTotal(
                day = Instant.ofEpochSecond(stamp - 12 * 3600).atZone(zone).toLocalDate(),
                steps = le(c, o + 8, 4).toInt(),
                kcal = le(c, o + 12, 4).toInt(),
                metres = le(c, o + 16, 4).toInt(),
                avgHr = le(c, o + 20, 1).toInt(),
                maxHr = le(c, o + 21, 1).toInt(),
                minHr = le(c, o + 22, 1).toInt(),
                sportMin = le(c, o + 24, 2).toInt(),
                deepMin = le(c, o + 28, 2).toInt(),
                lightMin = le(c, o + 30, 2).toInt(),
            )
            o += SIZE
        }
        return out
    }

    /**
     * Calories and distance for every day before [today], covering the whole day. During a day the app only knows the
     * total at the last sync; these final totals replace that (same ids as `FissionProtocol.decodeMeasureInfo`).
     */
    fun readings(days: List<DayTotal>, today: LocalDate, zone: ZoneId): List<Reading> = days
        .filter { it.day < today }
        .groupBy { it.day }
        .flatMap { (day, rows) ->
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val kcal = rows.maxOf { it.kcal }
            val metres = rows.maxOf { it.metres }
            buildList {
                if (kcal in 1..20_000) add(Reading(id = "kc-$day", type = ReadingType.CALORIES, time = start, endTime = end, value = kcal.toDouble()))
                if (metres in 1..200_000) add(Reading(id = "di-$day", type = ReadingType.DISTANCE, time = start, endTime = end, value = metres.toDouble()))
            }
        }

    private fun le(c: ByteArray, off: Int, len: Int): Long {
        var v = 0L
        for (i in 0 until len) v = v or ((c[off + i].toLong() and 0xFF) shl (8 * i))
        return v
    }
}

/** How far back a sync has to ask, so that no gap is left after the watch was away from the phone. */
object SyncRange {
    /** The watch forgets measurements older than about this. */
    const val MAX_DAYS = 7L

    /**
     * Whole days to go back from today. [lastComplete] is when the last sync that got every answer started. One day more
     * than strictly needed, because the watch finishes a day's record only after midnight.
     */
    fun daysBack(lastComplete: Long, now: Long, zone: ZoneId): Long {
        if (lastComplete <= 0 || lastComplete > now) return MAX_DAYS
        val from = Instant.ofEpochMilli(lastComplete).atZone(zone).toLocalDate()
        val to = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (ChronoUnit.DAYS.between(from, to) + 1).coerceIn(1, MAX_DAYS)
    }
}
