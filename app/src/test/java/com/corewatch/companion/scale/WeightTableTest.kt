package com.corewatch.companion.scale

import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.insights.Body
import com.corewatch.companion.insights.Fasting
import com.corewatch.companion.insights.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

class WeightTableTest {
    private val body = Body(age = 40, sex = Sex.MALE, heightCm = 180f)
    private fun row(kg: Double, note: String, fat: Double? = null): Pair<Weighing, BodyReport> {
        val w = Weighing(LogEntry(LogKind.WEIGHT, LocalDateTime.of(2026, 3, 1, 7, 5).toInstant(ZoneOffset.UTC).toEpochMilli(), kg, fat, note, extra = Weighing.extra(520.0)))
        return w to BodyReport.of(w.kg, w.typedFat, null, body, Tape())
    }
    private fun lines(vararg r: Pair<Weighing, BodyReport>) = WeightTable.csv(r.toList(), ZoneOffset.UTC).trim().split("\r\n")

    @Test fun oneLinePerWeight() {
        val l = lines(row(81.0, "", 20.0), row(80.5, "after sport"))
        assertEquals(3, l.size)
        assertTrue(l[1], l[1].startsWith("2026-03-01,07:05,81.00,25.0,20.0,typed,16.2,64.8,"))
        assertTrue(l[2], l[2].endsWith(",520.0,\"after sport\""))
        // As many fields as the head has names.
        assertEquals(l[0].split(',').size, l[2].split(',').size)
    }

    @Test fun numbersDontDependOnTheLanguage() {
        val before = Locale.getDefault()
        try { Locale.setDefault(Locale.GERMANY); assertTrue(lines(row(81.0, ""))[1].contains(",81.00,25.0,")) } finally { Locale.setDefault(before) }
    }

    @Test fun notesCantBreakTheTable() {
        assertTrue(lines(row(81.0, "he said \"no\", really"))[1].endsWith("\"he said \"\"no\"\", really\""))
        assertTrue(lines(row(81.0, "=1+1"))[1].endsWith("\"'=1+1\""))
    }

    private fun fast(day: Int, hours: Double, goal: Double) = LogEntry(LogKind.FAST, day * 86_400_000L, hours * 60, goal)

    @Test fun theStagesOfAFast() {
        assertEquals(0, Fasting.stage(-0.01).from) // the clock of the page may lag behind the start
        assertEquals(0, Fasting.stage(3.9).from)
        assertEquals(12, Fasting.stage(16.0).from)
        assertEquals(18, Fasting.stage(30.0).from)
    }

    @Test fun fastsReachedInARow() {
        assertTrue(Fasting.reached(fast(1, 16.0, 16.0)))
        assertFalse(Fasting.reached(fast(1, 15.0, 16.0)))
        assertEquals(2, Fasting.streak(listOf(fast(1, 16.5, 16.0), fast(2, 12.0, 16.0), fast(3, 16.2, 16.0), fast(4, 18.0, 16.0))))
        assertEquals(0, Fasting.streak(emptyList()))
    }
}
