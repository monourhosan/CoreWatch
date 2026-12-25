package com.corewatch.companion.ble

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType

/** One minute of a workout as the watch recorded it. [time] is its end in epoch seconds, [cadence] in steps a minute. */
data class ExerciseMinute(val time: Long, val cadence: Int, val meters: Int, val heartRate: Int, val kcal: Int, /** The first minute of the workout. */ val first: Boolean = false)

/**
 * Exercise detail 0x0184: blocks of 736 bytes (padded with FF) with at most 60 records, one per minute. Little-endian:
 *   header  [0:4] end of the first minute  [4:8] start of the workout  [8:10] seconds between records (60)
 *           [10:12] number of records  [12:14] size of a record (12)
 *   record  [0:4] pace in s/km  [4:6] kcal in this minute  [6] steps in this minute  [8] metres in this minute  [9] heart rate
 *
 * Checked with 11 walks: byte 9 has the same highest, lowest and average value as the workout's report (0x0115), byte 6 adds
 * up to its steps, byte 8 to its metres and [4:6] to its calories. Up to version 1.6 the app took byte 6 for the heart rate.
 */
object ExerciseDetail {
    private const val BLOCK = 736
    private const val MIN_EPOCH = 1_500_000_000L

    fun parse(c: ByteArray): List<ExerciseMinute> {
        val out = mutableListOf<ExerciseMinute>()
        var o = 0
        while (o + 16 <= c.size) {
            val t0 = le(c, o, 4)
            val step = le(c, o + 8, 2)
            val count = le(c, o + 10, 2).toInt()
            val size = le(c, o + 12, 2).toInt()
            if (t0 > MIN_EPOCH && t0 != 0xFFFFFFFFL && step in 1..600 && size >= 10 && count in 1..60) {
                for (i in 0 until count) {
                    val p = o + 16 + i * size
                    if (p + size > c.size) break
                    out += ExerciseMinute(t0 + i * step, le(c, p + 6, 1).toInt(), le(c, p + 8, 1).toInt(), le(c, p + 9, 1).toInt(), le(c, p + 4, 2).toInt(), first = i == 0 && t0 - le(c, o + 4, 4) <= 2 * step)
                }
            }
            o += BLOCK
        }
        return out
    }

    /**
     * In most walks the first minute has a heart rate 30 beats or more above that of the second one: the sensor hasn't found the
     * pulse yet. A first value that is so far above the next one is left out.
     */
    private const val FALSE_START = 20

    /** Heart rate and cadence by the minute. Cadence is only for this app: Health Connect never gets it, so it never waits for a sync. */
    fun readings(minutes: List<ExerciseMinute>): List<Reading> = minutes.flatMapIndexed { i, m ->
        val next = minutes.getOrNull(i + 1)?.takeIf { it.time > m.time && it.time - m.time <= 600 }
        val falseStart = m.first && next != null && next.heartRate > 0 && m.heartRate - next.heartRate >= FALSE_START
        listOfNotNull(
            Reading("hr-${m.time}", ReadingType.HEART_RATE, m.time * 1000, m.heartRate.toDouble()).takeIf { m.heartRate in 35..220 && !falseStart },
            // Both are 0 once the watch is off the wrist.
            Reading("cad-${m.time}", ReadingType.CADENCE, m.time * 1000 - 60_000, m.cadence.toDouble(), value2 = m.meters.toDouble(), endTime = m.time * 1000, synced = true)
                .takeIf { m.cadence in 0..250 && (m.cadence > 0 || m.heartRate > 0) },
        )
    }

    private fun le(c: ByteArray, off: Int, len: Int): Long {
        var v = 0L
        for (i in 0 until len) v = v or ((c[off + i].toLong() and 0xFF) shl (8 * i))
        return v
    }
}