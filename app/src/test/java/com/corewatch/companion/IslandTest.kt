package com.corewatch.companion

import com.corewatch.companion.island.IslandKind
import com.corewatch.companion.island.IslandMessage
import com.corewatch.companion.island.IslandRules
import com.corewatch.companion.island.IslandSettings
import com.corewatch.companion.island.PhoneState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandTest {
    private val on = IslandSettings(on = true)
    private val inUse = PhoneState(allowed = true, awake = true, locked = false, upright = true, quiet = false, inApp = false)

    private fun message(id: Int, kind: IslandKind = IslandKind.WATER) = IslandMessage(id, kind, "Title", "Text") {}

    @Test fun `a message shows over other apps on a phone in use`() = assertTrue(IslandRules.takesMessage(on, inUse))

    @Test fun `no message when switched off, not allowed, locked, dark, sideways or in the app itself`() {
        assertFalse(IslandRules.takesMessage(IslandSettings(on = false), inUse))
        listOf(inUse.copy(allowed = false), inUse.copy(locked = true), inUse.copy(awake = false), inUse.copy(upright = false), inUse.copy(inApp = true))
            .forEach { assertFalse("$it", IslandRules.takesMessage(on, it, alarm = true)) }
    }

    @Test fun `do not disturb holds back everything but the alarm`() {
        assertFalse(IslandRules.takesMessage(on, inUse.copy(quiet = true)))
        assertTrue(IslandRules.takesMessage(on, inUse.copy(quiet = true), alarm = true))
    }

    @Test fun `the ring has its own switch and hides in the app and sideways`() {
        assertTrue(IslandRules.showsRing(on, inUse))
        assertTrue(IslandRules.showsRing(on, inUse.copy(quiet = true)))
        assertFalse(IslandRules.showsRing(on.copy(ring = false), inUse))
        assertFalse(IslandRules.showsRing(on.copy(on = false), inUse))
        assertFalse(IslandRules.showsRing(on, inUse.copy(inApp = true)))
        assertFalse(IslandRules.showsRing(on, inUse.copy(upright = false)))
    }

    @Test fun `it grows from the camera hole in the middle`() {
        val s = IslandRules.spot(1080f, 498f, 0f, 582f, 110f, 110f, 2.77f, 0)
        assertEquals(540f, s.cx, 0.1f)
        assertEquals(55f, s.cy, 0.1f)
        assertEquals(84f, s.size, 0.1f)
        assertEquals(110f, s.bar, 0.1f)
    }

    @Test fun `no hole, a wide notch and a corner hole all mean the middle of the screen`() {
        listOf(floatArrayOf(0f, 0f, 0f, 0f), floatArrayOf(300f, 0f, 780f, 90f), floatArrayOf(40f, 0f, 130f, 100f)).forEach { (l, t, r, b) ->
            assertEquals(540f, IslandRules.spot(1080f, l, t, r, b, 80f, 3f, 0).cx, 0.1f)
        }
    }

    @Test fun `moving the ring has a limit and never leaves the screen`() {
        fun cy(shift: Int, bar: Float = 110f) = IslandRules.spot(1080f, 498f, 0f, 582f, bar, bar, 2f, shift).cy
        assertEquals(59f, cy(2), 0.1f)
        assertEquals(cy(8), cy(50), 0.1f)
        // Radius 42 plus a ring of 5.
        assertEquals(47f, cy(-8), 0.1f)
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
}
