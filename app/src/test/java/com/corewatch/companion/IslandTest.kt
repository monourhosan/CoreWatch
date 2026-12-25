package com.corewatch.companion

import com.corewatch.companion.island.IslandKind
import com.corewatch.companion.island.IslandMessage
import com.corewatch.companion.island.IslandRules
import com.corewatch.companion.island.IslandSettings
import com.corewatch.companion.island.PhoneState
import com.corewatch.companion.island.WorkoutClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandTest {
    private val on = IslandSettings(on = true)
    private val inUse = PhoneState(allowed = true, awake = true, locked = false, upright = true, quiet = false, inApp = false)

    private fun message(id: Int, kind: IslandKind = IslandKind.WATER) = IslandMessage(id, kind, "Title", "Text") {}

    @Test fun `a message shows over other apps as the big card`() {
        assertTrue(IslandRules.takesMessage(on, inUse))
        assertTrue(IslandRules.startsBig(inUse))
    }

    @Test fun `on the lock screen it starts small, or not at all when the user doesn't want it there`() {
        val locked = inUse.copy(locked = true)
        assertTrue(IslandRules.takesMessage(on, locked))
        assertFalse(IslandRules.startsBig(locked))
        val s = on.copy(lock = false)
        assertFalse(IslandRules.takesMessage(s, locked, alarm = true))
        assertFalse(IslandRules.showsLive(s, locked))
        assertFalse(IslandRules.tappable(s, locked))
        assertTrue(IslandRules.takesMessage(s, inUse))
    }

    @Test fun `nothing when switched off, not allowed, sideways or in the app itself`() {
        listOf(on.copy(on = false) to inUse, on to inUse.copy(allowed = false), on to inUse.copy(upright = false), on to inUse.copy(inApp = true)).forEach { (s, p) ->
            assertFalse("$s $p", IslandRules.takesMessage(s, p, alarm = true))
            assertFalse("$s $p", IslandRules.showsLive(s, p))
            assertFalse("$s $p", IslandRules.tappable(s, p))
        }
    }

    @Test fun `a message needs a lit screen, a workout is still there when it lights up`() {
        assertFalse(IslandRules.takesMessage(on, inUse.copy(awake = false), alarm = true))
        assertTrue(IslandRules.showsLive(on, inUse.copy(awake = false)))
    }

    @Test fun `do not disturb holds back reminders but not the alarm, a workout or a tap`() {
        val quiet = inUse.copy(quiet = true)
        assertFalse(IslandRules.takesMessage(on, quiet))
        assertTrue(IslandRules.takesMessage(on, quiet, alarm = true))
        assertTrue(IslandRules.showsLive(on, quiet))
        assertTrue(IslandRules.tappable(on, quiet))
    }

    @Test fun `tapping the camera has its own switch`() {
        assertTrue(IslandRules.tappable(on, inUse))
        assertFalse(IslandRules.tappable(on.copy(tap = false), inUse))
    }

    @Test fun `it grows from the camera hole in the middle`() {
        val s = IslandRules.spot(1080f, 498f, 0f, 582f, 110f, 110f, 2.77f)
        assertEquals(540f, s.cx, 0.1f)
        assertEquals(55f, s.cy, 0.1f)
        assertEquals(84f, s.size, 0.1f)
        assertEquals(110f, s.bar, 0.1f)
    }

    @Test fun `no hole, a wide notch and a corner hole all mean the middle of the screen`() {
        listOf(floatArrayOf(0f, 0f, 0f, 0f), floatArrayOf(300f, 0f, 780f, 90f), floatArrayOf(40f, 0f, 130f, 100f)).forEach { (l, t, r, b) ->
            assertEquals(540f, IslandRules.spot(1080f, l, t, r, b, 80f, 3f).cx, 0.1f)
        }
    }

    @Test fun `longer messages and ones with buttons stay longer, within limits`() {
        assertEquals(5_000L, IslandRules.millis(5, false))
        assertTrue(IslandRules.millis(80, true) > IslandRules.millis(80, false))
        assertEquals(12_000L, IslandRules.millis(400, true))
    }

    @Test fun `an alarm jumps the queue`() {
        assertNull(IslandRules.next(emptyList()))
        assertEquals(1, IslandRules.next(listOf(message(1), message(2)))?.id)
        assertEquals(3, IslandRules.next(listOf(message(1), message(3, IslandKind.ALARM)))?.id)
    }

    @Test fun `the workout clock leaves out the pauses`() {
        val c = WorkoutClock()
        c.update(0, 0)
        c.update(1, 10_000)
        assertEquals("0:05", c.text(15_000))
        c.update(2, 70_000)
        assertEquals("1:00", c.text(500_000))
        c.update(1, 100_000)
        assertEquals("1:05", c.text(105_000))
        assertEquals("1:01:00", c.text(100_000 + 3_600_000))
        c.update(0, 200_000)
        assertNull(c.text(200_000))
        c.update(1, 300_000)
        assertEquals("0:01", c.text(301_000))
    }

    @Test fun `no made-up time for a workout that ran before the app did`() {
        val c = WorkoutClock()
        c.update(null, 0)
        c.update(1, 5_000)
        assertNull(c.text(9_000))
        c.update(2, 10_000)
        c.update(1, 20_000)
        assertNull(c.text(30_000))
    }
}
