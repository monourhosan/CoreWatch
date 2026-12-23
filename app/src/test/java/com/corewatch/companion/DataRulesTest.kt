package com.corewatch.companion

import com.corewatch.companion.ble.DaysReport
import com.corewatch.companion.ble.SyncRange
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingMerge
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Readings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The rules that decide what is stored. All values here are made up. */
class DataRulesTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private fun ms(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    // ---- days report ----

    private fun put(b: ByteArray, off: Int, len: Int, v: Long) { for (i in 0 until len) b[off + i] = (v shr (8 * i)).toByte() }

    private fun record(stamp: String, steps: Long, kcal: Long, metres: Long) = ByteArray(DaysReport.SIZE).also {
        put(it, 0, 4, ms(stamp) / 1000); put(it, 8, 4, steps); put(it, 12, 4, kcal); put(it, 16, 4, metres)
        it[20] = 70; it[21] = 120; it[22] = 50
    }

    @Test fun `a record stamped just after midnight belongs to the day before`() {
        val d = DaysReport.parse(record("2026-03-11T00:00:05", 9000, 250, 7000), zone).single()
        assertEquals(LocalDate.parse("2026-03-10"), d.day)
        assertEquals(9000, d.steps); assertEquals(250, d.kcal); assertEquals(7000, d.metres)
        assertEquals(70, d.avgHr); assertEquals(120, d.maxHr); assertEquals(50, d.minHr)
    }

    @Test fun `finished days become whole-day totals`() {
        val c = record("2026-03-10T00:00:05", 1, 100, 1000) + record("2026-03-11T00:00:05", 1, 250, 7000)
        val r = DaysReport.readings(DaysReport.parse(c, zone), LocalDate.parse("2026-03-11"), zone)
        assertEquals(listOf("kc-2026-03-09", "di-2026-03-09", "kc-2026-03-10", "di-2026-03-10"), r.map { it.id })
        val kcal = r[2]
        assertEquals(ReadingType.CALORIES, kcal.type)
        assertEquals(250.0, kcal.value, 0.0)
        assertEquals(ms("2026-03-10T00:00:00"), kcal.time)
        assertEquals(ms("2026-03-11T00:00:00"), kcal.endTime)
        assertFalse(kcal.synced)
    }

    @Test fun `a report for today, empty days and damaged numbers are not stored`() {
        val today = LocalDate.parse("2026-03-11")
        assertTrue(DaysReport.readings(DaysReport.parse(record("2026-03-12T00:00:05", 1, 100, 1000), zone), today, zone).isEmpty())
        assertTrue(DaysReport.readings(DaysReport.parse(record("2026-03-11T00:00:05", 0, 0, 0), zone), today, zone).isEmpty())
        assertTrue(DaysReport.readings(DaysReport.parse(record("2026-03-11T00:00:05", 1, 0xFFFFFFFF, 0xFFFFFFFF), zone), today, zone).isEmpty())
        assertTrue(DaysReport.parse(ByteArray(DaysReport.SIZE), zone).isEmpty())
        assertTrue(DaysReport.parse(ByteArray(59), zone).isEmpty())
    }

    @Test fun `the final total replaces the partial one of the last sync`() {
        val partial = Reading("kc-2026-03-10", ReadingType.CALORIES, ms("2026-03-10T00:00:00"), 60.0, endTime = ms("2026-03-10T18:30:00"), synced = true)
        val final = DaysReport.readings(DaysReport.parse(record("2026-03-11T00:00:05", 1, 250, 0), zone), LocalDate.parse("2026-03-11"), zone)
        val change = ReadingMerge.changes(mapOf(partial.id to partial), final).single()
        assertEquals(250.0, change.value, 0.0)
        assertFalse("has to reach Health Connect again", change.synced)
        // Health Connect keeps the record with the newer end time.
        assertTrue(change.endTime!! > partial.endTime!!)
        // The same report on the next sync changes nothing.
        assertTrue(ReadingMerge.changes(mapOf(change.id to change.copy(synced = true)), final).isEmpty())
    }

    @Test fun `an unchanged total of today is not written again only because time went on`() {
        val at = { end: String, v: Double -> Reading("kc-2026-03-10", ReadingType.CALORIES, ms("2026-03-10T00:00:00"), v, endTime = ms(end), synced = true) }
        val stored = at("2026-03-10T12:00:00", 100.0)
        assertTrue(ReadingMerge.changes(mapOf(stored.id to stored), listOf(at("2026-03-10T12:05:00", 100.0))).isEmpty())
        assertEquals(1, ReadingMerge.changes(mapOf(stored.id to stored), listOf(at("2026-03-10T12:05:00", 101.0))).size)
    }
    // ---- how far back to ask ----

    @Test fun `the first sync asks for a week`() = assertEquals(7L, SyncRange.daysBack(0, ms("2026-03-11T12:00:00"), zone))

    @Test fun `syncs on the same day ask from yesterday on`() =
        assertEquals(1L, SyncRange.daysBack(ms("2026-03-11T08:00:00"), ms("2026-03-11T12:00:00"), zone))

    @Test fun `days away from the watch are asked for again`() {
        assertEquals(2L, SyncRange.daysBack(ms("2026-03-10T23:59:00"), ms("2026-03-11T00:01:00"), zone))
        assertEquals(5L, SyncRange.daysBack(ms("2026-03-07T08:00:00"), ms("2026-03-11T12:00:00"), zone))
        assertEquals(7L, SyncRange.daysBack(ms("2026-01-01T08:00:00"), ms("2026-03-11T12:00:00"), zone))
    }

    @Test fun `a last sync in the future (clock changed) asks for a week`() =
        assertEquals(7L, SyncRange.daysBack(ms("2026-03-12T08:00:00"), ms("2026-03-11T12:00:00"), zone))

    // ---- merging ----

    private fun hr(t: Long, v: Double, synced: Boolean = false) = Reading("hr-$t", ReadingType.HEART_RATE, t * 1000, v, synced = synced)

    @Test fun `history that is already stored changes nothing`() {
        val stored = listOf(hr(1, 60.0, synced = true), hr(2, 61.0, synced = true)).associateBy { it.id }
        assertTrue(ReadingMerge.changes(stored, listOf(hr(1, 60.0), hr(2, 61.0))).isEmpty())
    }

    @Test fun `new and different readings are returned once, waiting to sync`() {
        val stored = listOf(hr(1, 60.0, synced = true)).associateBy { it.id }
        val c = ReadingMerge.changes(stored, listOf(hr(1, 65.0), hr(2, 61.0), hr(2, 61.0)))
        assertEquals(listOf("hr-1" to 65.0, "hr-2" to 61.0), c.map { it.id to it.value })
        assertTrue(c.none { it.synced })
    }

    @Test fun `readings are split by type and time`() {
        val r = Readings(listOf(hr(1, 60.0), Reading("o", ReadingType.SPO2, 1500, 97.0), hr(2, 61.0), hr(3, 62.0)))
        assertEquals(3, r.of(ReadingType.HEART_RATE).size)
        assertEquals(62.0, r.latest(ReadingType.HEART_RATE)!!.value, 0.0)
        assertEquals(listOf(61.0, 62.0), r.since(ReadingType.HEART_RATE, 2000).map { it.value })
        assertEquals(null, r.latest(ReadingType.SLEEP))
    }
}
