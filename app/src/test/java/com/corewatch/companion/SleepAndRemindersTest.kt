package com.corewatch.companion

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.SleepSegment
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.face.MarketFaces
import com.corewatch.companion.reminders.ReminderRules
import com.corewatch.companion.sleep.Profile
import com.corewatch.companion.sleep.SleepAnalysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** All nights here are made up. */
class SleepAndRemindersTest {
    private val zone = ZoneId.systemDefault()
    private fun ms(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val min = 60_000L

    /** A night from (stage, minutes) pairs. */
    private fun night(start: String, vararg parts: Pair<SleepStage, Int>): Reading {
        var t = ms(start)
        val segs = parts.map { (s, m) -> SleepSegment(t, t + m * min, s).also { t += m * min } }
        val asleep = parts.filter { it.first != SleepStage.AWAKE }.sumOf { it.second }
        return Reading("sl-${ms(start) / 1000}", ReadingType.SLEEP, ms(start), asleep / 60.0, endTime = t, segments = segs)
    }

    // ---- sleep report ----

    private val calm = night("2026-03-10T23:00:00", SleepStage.LIGHT to 240, SleepStage.DEEP to 90, SleepStage.REM to 100, SleepStage.LIGHT to 30)
    private val broken = night(
        "2026-03-10T23:00:00", SleepStage.LIGHT to 100, SleepStage.AWAKE to 5, SleepStage.LIGHT to 70, SleepStage.AWAKE to 5, SleepStage.DEEP to 90,
        SleepStage.AWAKE to 5, SleepStage.REM to 100, SleepStage.AWAKE to 5, SleepStage.LIGHT to 60, SleepStage.AWAKE to 5, SleepStage.LIGHT to 40,
    )

    private fun report(n: Reading) = SleepAnalysis.analyse(listOf(n), Profile(30, 175f, 70f), 420, n)!!

    @Test fun `the report never claims how fast somebody fell asleep`() {
        for (n in listOf(calm, broken)) {
            val r = report(n)
            val text = (r.factors.flatMap { listOf(it.value, it.target, it.explain) } + r.wentWell + r.improve + r.summary).joinToString(" ").lowercase()
            assertFalse(text, text.contains("fell asleep") || text.contains("fall asleep in") || text.contains("to fall asleep"))
        }
    }

    @Test fun `continuity follows the number of wakings`() {
        val good = report(calm).factors.first { it.name == "Continuity" }
        val bad = report(broken).factors.first { it.name == "Continuity" }
        assertEquals(10.0, good.points, 0.001)
        assertEquals("0 wakings", good.value)
        assertEquals("5 wakings", bad.value)
        assertTrue(bad.points < 5.0)
        assertTrue(report(broken).score < report(calm).score)
    }

    // ---- bedtime ----

    @Test fun `bedtime is counted back from getting up`() {
        assertEquals(23 * 60 + 30, ReminderRules.sleepBy(6 * 60 + 30, 420))
        assertEquals(23 * 60, ReminderRules.remindAt(6 * 60 + 30, 420))
        assertEquals(60, ReminderRules.sleepBy(8 * 60, 420))
        assertEquals(30, ReminderRules.remindAt(8 * 60, 420))
        assertEquals(23 * 60 + 45, ReminderRules.remindAt(7 * 60 + 15, 420))
    }

    @Test fun `the next alarm is later today or tomorrow, never now`() {
        val now = ZonedDateTime.of(LocalDateTime.parse("2026-03-10T21:00:00"), zone)
        assertEquals("2026-03-10T23:00", ReminderRules.next(now, 23 * 60).toLocalDateTime().toString())
        assertEquals("2026-03-11T00:30", ReminderRules.next(now, 30).toLocalDateTime().toString())
        assertEquals("2026-03-11T21:00", ReminderRules.next(now, 21 * 60).toLocalDateTime().toString())
    }

    // ---- watch battery ----

    @Test fun `low battery warns once until the watch was charged`() {
        assertEquals(false to false, ReminderRules.battery(50, charging = false, warned = false))
        assertEquals(true to true, ReminderRules.battery(20, charging = false, warned = false))
        assertEquals(false to true, ReminderRules.battery(18, charging = false, warned = true))
        assertEquals(false to true, ReminderRules.battery(25, charging = false, warned = true))
        assertEquals(false to false, ReminderRules.battery(15, charging = true, warned = true))
        assertEquals(false to false, ReminderRules.battery(80, charging = false, warned = true))
    }

    // ---- morning summary ----

    @Test fun `last night is shown once, after getting up, and not in the evening`() {
        val end = calm.endTime!!
        val nap = calm.copy(id = "nap", time = end + 60 * min, endTime = end + 90 * min, value = 0.5, value2 = 1.0)
        val nights = listOf(calm, nap)
        assertNull("may still be asleep", ReminderRules.nightToShow(nights, null, end + 10 * min))
        assertEquals(calm.id, ReminderRules.nightToShow(nights, null, end + 40 * min)?.id)
        assertNull("already shown", ReminderRules.nightToShow(nights, calm.id, end + 40 * min))
        assertNull("too late", ReminderRules.nightToShow(nights, null, end + 7 * 60 * min))
        assertNull(ReminderRules.nightToShow(emptyList(), null, end))
        assertNull("only a short fragment", ReminderRules.nightToShow(listOf(calm.copy(value = 1.0)), null, end + 40 * min))
    }

    @Test fun `the usual time to get up is the middle one`() {
        fun until(day: Int, time: String) = Reading("sl-$day", ReadingType.SLEEP, ms("2026-03-%02dT00:00:00".format(day)), 7.0, endTime = ms("2026-03-%02dT$time".format(day)))
        assertNull(ReminderRules.usualWake(listOf(until(1, "07:00:00"), until(2, "07:00:00")), zone))
        assertEquals(7 * 60 + 10, ReminderRules.usualWake(listOf(until(1, "06:00:00"), until(2, "07:11:00"), until(3, "11:00:00")), zone))
    }

    // ---- face previews ----

    /** Reading only the start of a face file gives the same picture as reading the whole file, for every bundled face. */
    @Test fun `previews decode from the start of the file`() {
        val faces = File("src/main/assets/faces").listFiles { f -> f.name.endsWith(".bin") }.orEmpty()
        assertTrue("no faces found in ${File(".").absolutePath}", faces.size > 50)
        for (f in faces) {
            val all = f.readBytes()
            val o = 2560 + 68
            val next = 2560 + (0..3).sumOf { (all[o + it].toInt() and 0xFF) shl (8 * it) }
            assertTrue("${f.name}: preview ends inside the file", next in 2633..all.size)
            val (whole, w, h) = MarketFaces.previewPixels(all)
            val (part, w2, h2) = MarketFaces.previewPixels(all.copyOf(next))
            assertEquals(f.name, w to h, w2 to h2)
            assertNotNull(part)
            assertTrue("${f.name}: same picture", whole.contentEquals(part))
        }
    }
}
