package com.corewatch.companion

import com.corewatch.companion.data.Medicine
import com.corewatch.companion.reminders.NudgeKind
import com.corewatch.companion.reminders.NudgeRules
import com.corewatch.companion.reminders.NudgeSettings
import com.corewatch.companion.train.Breathing
import com.corewatch.companion.train.Foods
import com.corewatch.companion.train.Plans
import com.corewatch.companion.train.Routines
import com.corewatch.companion.train.StrengthMath
import com.corewatch.companion.train.Timer
import com.corewatch.companion.ui.number
import com.corewatch.companion.ui.ticks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class TrainingAndNudgesTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private fun at(day: Int, h: Int, m: Int = 0): ZonedDateTime = LocalDate.of(2026, 12, day).atTime(h, m).atZone(zone) // the 23rd is a Wednesday

    // ---- timers ----

    @Test fun `the timer finds its step and stops at the end`() {
        val s = Timer.intervals(40, 20, 3)
        assertEquals(listOf(10, 40, 20, 40, 20, 40), s.map { it.seconds })
        assertEquals(0, Timer.at(s, 9).index)
        assertEquals(1, Timer.at(s, 10).index)
        assertEquals(40, Timer.at(s, 10).left)
        assertFalse(Timer.at(s, 169).done)
        assertTrue(Timer.at(s, 170).done)
        assertEquals(50, Timer.startOf(s, 2))
    }

    @Test fun `every routine and plan is usable`() {
        val sessions = Plans.all.flatMap { it.sessions }
        (Routines.all + sessions).forEach { r -> assertTrue(r.id, r.minutes in 3..60 && r.steps.all { it.seconds > 0 && it.name.isNotBlank() }) }
        assertEquals("no id twice", (Routines.all + sessions).size, (Routines.all + sessions).distinctBy { it.id }.size)
        assertEquals(24, Plans.run5k.sessions.size)
        assertEquals(8, Plans.run5k.weeks)
        assertNotNull(Routines.byId("run5k-5"))
        assertNotNull(Routines.byId("hiit"))
        assertNull(Routines.byId("nothing"))
    }

    @Test fun `breathing goes through its phases`() {
        val b = Breathing.all.first { it.name == "4-7-8" }
        assertEquals(19, b.cycle)
        assertEquals(0, b.at(1.0).first)
        assertEquals(1, b.at(5.0).first)
        assertEquals(1f, b.at(5.0).third)
        assertEquals(2, b.at(12.0).first)
        assertEquals("a new round", 0, b.at(19.5).first)
        assertEquals("no pause of zero seconds", setOf(0, 1, 2), (0 until 190).map { b.at(it / 10.0).first }.toSet())
    }

    @Test fun `foods are complete and can be found`() {
        assertTrue(Foods.all.size >= 50)
        assertEquals(Foods.all.size, Foods.all.distinctBy { it.name }.size)
        // Calories have to fit protein, carbohydrates and fat (4, 4 and 9 kcal per gram), or a number is mistyped.
        Foods.all.filter { it.kcal > 60 }.forEach { f -> val k = 4 * f.protein + 4 * f.carbs + 9 * f.fat; assertTrue("${f.name}: ${f.kcal} but $k", k in (f.kcal * 0.75).toInt()..(f.kcal * 1.25).toInt()) }
        assertTrue(Foods.search("chicken curry").single().name.startsWith("Chicken curry"))
        assertEquals(Foods.all.size, Foods.search("").size)
    }

    @Test fun `best lift is estimated from the repetitions`() {
        assertEquals(100.0, StrengthMath.oneRep(100.0, 1), 0.0)
        assertEquals(80 * (1 + 10 / 30.0), StrengthMath.oneRep(80.0, 10), 1e-9)
    }

    // ---- reminders ----

    private val pill = Medicine("p", "Vitamin D", "1", listOf(8 * 60, 20 * 60))

    @Test fun `the next reminder is found, also tomorrow`() {
        val e = NudgeRules.events(NudgeSettings(), listOf(pill))
        assertEquals(at(23, 20), NudgeRules.next(e, at(23, 12))!!.first)
        assertEquals("not the one that is due right now", at(24, 8), NudgeRules.next(e, at(23, 20))!!.first)
        assertNull(NudgeRules.next(emptyList(), at(23, 12)))
        assertNull("switched off", NudgeRules.next(NudgeRules.events(NudgeSettings(), listOf(pill.copy(on = false))), at(23, 12)))
    }

    @Test fun `the alarm respects its days`() {
        val weekdays = NudgeSettings(alarm = true, alarmMinute = 6 * 60 + 30, alarmDays = 0b0011111)
        val e = NudgeRules.events(weekdays, emptyList())
        assertEquals("Friday evening leads to Monday", at(28, 6, 30), NudgeRules.next(e, at(25, 18))!!.first)
        assertTrue(NudgeRules.events(weekdays.copy(alarmDays = 0), emptyList()).isEmpty())
        val once = NudgeRules.events(weekdays.copy(alarmDays = 0b0000100), emptyList())
        assertEquals("only Wednesdays, a week later", at(30, 6, 30), NudgeRules.next(once, at(23, 6, 30))!!.first)
    }

    @Test fun `things due at the same minute come together`() {
        val e = NudgeRules.events(NudgeSettings(water = true, waterEveryMin = 60), listOf(pill))
        val (t, due) = NudgeRules.next(e, at(23, 19, 30))!!
        assertEquals(at(23, 20), t)
        assertEquals(setOf(NudgeKind.WATER, NudgeKind.MEDICINE), due.map { it.kind }.toSet())
        assertEquals(due.toSet(), NudgeRules.dueAt(e, t).toSet())
        assertTrue("no water at night", e.filter { it.kind == NudgeKind.WATER }.all { it.minute in 9 * 60..21 * 60 })
    }

    @Test fun `the weekly report comes on Monday`() {
        val e = NudgeRules.events(NudgeSettings(week = true), emptyList())
        assertEquals(at(28, 9), NudgeRules.next(e, at(23, 12))!!.first)
    }

    @Test fun `time to move only when it helps`() {
        fun due(t: ZonedDateTime = at(23, 14, 50), steps: Int = 40, worn: Boolean? = true, workout: Boolean = false, last: String? = null) = NudgeRules.moveDue(t, steps, worn, workout, last)
        assertTrue(due())
        assertFalse("too early in the hour", due(t = at(23, 14, 20)))
        assertFalse("at night", due(t = at(23, 23, 50)))
        assertFalse("enough steps", due(steps = 300))
        assertFalse("not worn", due(worn = false))
        assertFalse("during a workout", due(workout = true))
        assertFalse("once an hour", due(last = NudgeRules.hourKey(at(23, 14, 46))))
        assertTrue("again in the next hour", due(last = NudgeRules.hourKey(at(23, 13, 50))))
    }

    @Test fun `a high heart rate is reported only at rest and once an hour`() {
        val now = at(23, 14).toInstant().toEpochMilli()
        val min = 60_000L
        fun due(sample: Long = now - 5 * min, bpm: Int = 128, steps: Int = 10, workout: Boolean = false, last: Long = 0) = NudgeRules.heartDue(now, sample, bpm, 120, steps, workout, last)
        assertTrue(due())
        assertFalse(due(bpm = 119))
        assertFalse("walking explains it", due(steps = 400))
        assertFalse(due(workout = true))
        assertFalse("an old sample", due(sample = now - 60 * min))
        assertFalse("told already", due(last = now - 30 * min))
    }

    // ---- small helpers of the charts ----

    @Test fun `axis values are round and cover the data`() {
        listOf(0.0 to 9_400.0, 52.0 to 131.0, 69.8 to 70.6, 0.0 to 3.0, 5.0 to 5.0).forEach { (lo, hi) ->
            val t = ticks(lo, hi)
            assertTrue("$lo … $hi gives $t", t.size in 2..6 && t.first() <= lo + 1e-9 && t.last() >= hi - 1e-9)
        }
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0), ticks(0.0, 3.0))
    }

    @Test fun `numbers may be typed with a comma`() {
        assertEquals(70.5, "70,5".number()!!, 0.0)
        assertEquals(70.5, " 70.5 ".number()!!, 0.0)
        assertNull("".number())
        assertNull("7.5.1".number())
    }
}
