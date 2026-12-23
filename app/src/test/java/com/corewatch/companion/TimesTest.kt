package com.corewatch.companion

import com.corewatch.companion.ui.Times
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** How the screens say when something was measured. All times here are made up. */
class TimesTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private fun ms(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val t12 = Times(h24 = false, zone, Locale.US)
    private val t24 = Times(h24 = true, zone, Locale.US)
    private val now = ms("2026-03-11T22:00:00")

    @Test fun `a time of today needs no date`() {
        assertEquals("9:40 PM", t12.at(ms("2026-03-11T21:40:00"), now))
        assertEquals("21:40", t24.at(ms("2026-03-11T21:40:00"), now))
        assertEquals("12:05 AM", t12.at(ms("2026-03-11T00:05:00"), now))
    }

    @Test fun `older times say the day`() {
        assertEquals("Yesterday 11:59 PM", t12.at(ms("2026-03-10T23:59:00"), now))
        assertEquals("Mon 9 Mar 21:40", t24.at(ms("2026-03-09T21:40:00"), now))
    }

    @Test fun `only a night that ended today is last night`() {
        assertEquals("Last night", t12.night(ms("2026-03-11T07:30:00"), now))
        assertEquals("Night to Tue 10 Mar", t12.night(ms("2026-03-10T07:30:00"), now))
    }

    @Test fun `a running total says up to when it counts`() {
        assertEquals("Today", t12.today(ms("2026-03-11T21:45:00"), now))
        assertEquals("Today until 6:10 PM", t12.today(ms("2026-03-11T18:10:00"), now))
        assertEquals("Not synced yet today", t12.today(ms("2026-03-10T21:45:00"), now))
        assertEquals("never synced", "Not synced yet today", t12.today(0L, now))
    }

    @Test fun `not worn only counts while the watch keeps saying so`() {
        assertTrue(Times.notWorn(false, ms("2026-03-11T21:55:00"), now))
        assertFalse("too long ago", Times.notWorn(false, ms("2026-03-11T21:00:00"), now))
        assertFalse(Times.notWorn(true, ms("2026-03-11T21:55:00"), now))
        assertFalse("not said yet", Times.notWorn(null, ms("2026-03-11T21:55:00"), now))
    }
}