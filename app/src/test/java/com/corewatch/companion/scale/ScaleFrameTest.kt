package com.corewatch.companion.scale

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaleFrameTest {
    private val address = "AA:BB:CC:01:02:03"
    private fun bytes(s: String) = s.split(' ').map { it.toInt(16).toByte() }.toByteArray()
    private fun frame(weight: String, ohm: String, properties: String) = ScaleFrame.of(bytes("C0 07 $weight $ohm 0A 01 $properties AA BB CC 01 02 03"), address)

    @Test fun readsAFinishedWeighing() {
        // 0x1D4C = 75.00 kg with two decimals, 0x1450 = 520.0 ohm.
        val f = frame("1D 4C", "14 50", "25")!!
        assertEquals(75.0, f.kg, 1e-9)
        assertEquals(520.0, f.ohm!!, 1e-9)
        assertTrue(f.final); assertTrue(f.bodyFat); assertFalse(f.encrypted)
    }

    @Test fun readsAWeightThatStillMoves() {
        val f = frame("1D 4C", "00 00", "24")!!
        assertFalse(f.final)
        assertNull(f.ohm)
    }

    @Test fun knowsTheUnitsAndDecimals() {
        assertEquals(75.0, frame("02 EE", "00 00", "21")!!.kg, 1e-9) // one decimal
        assertEquals(75.0, frame("00 4B", "00 00", "23")!!.kg, 1e-9) // none
        assertEquals(75.0, frame("3A 98", "00 00", "2D")!!.kg, 1e-9) // jin: 150.00
        assertEquals(74.98, frame("06 75", "00 00", "31")!!.kg, 0.01) // 165.3 lb
        assertEquals(75.07, frame("0B 73", "00 00", "39")!!.kg, 0.01) // 11 st 11.5 lb
    }

    @Test fun ignoresEverythingElse() {
        assertNull(ScaleFrame.of(bytes("4C 00 10 05 3E 1C 59 62 4A"), address))
        assertNull(ScaleFrame.of(bytes("C0 07 1D"), address))
        assertNull(ScaleFrame.of(ByteArray(0), address))
        // The right start, but the address inside belongs to another device.
        assertNull(ScaleFrame.of(bytes("C0 07 1D 4C 14 50 0A 01 25 AA BB CC 01 02 04"), address))
    }

    @Test fun noticesAScrambledScale() = assertTrue(frame("1D 4C", "94 50", "25")!!.encrypted)

    private fun live(kg: Double) = ScaleFrame(kg, null, final = false, bodyFat = true, encrypted = false)
    private fun settled(kg: Double, ohm: Double?) = ScaleFrame(kg, ohm, final = true, bodyFat = true, encrypted = false)

    @Test fun oneWeighingIsCountedOnce() {
        val s = ScaleSession()
        assertEquals(ScaleStep.Live(0.0), s.on(live(0.0), 0))
        assertEquals(ScaleStep.Live(74.2), s.on(live(74.2), 500))
        assertEquals(ScaleStep.Done(75.0, 520.0, false), s.on(settled(75.0, 520.0), 2_000))
        assertNull(s.on(settled(75.0, 520.0), 2_500))
        // Some scales go on as if the weight were still moving.
        assertNull(s.on(live(75.0), 3_000))
        assertNull(s.on(settled(75.0, 520.0), 3_500))
    }

    @Test fun theResistanceMayComeLater() {
        val s = ScaleSession()
        assertEquals(ScaleStep.Done(75.0, null, false), s.on(settled(75.0, null), 0))
        assertEquals(ScaleStep.Done(75.0, 520.0, true), s.on(settled(75.0, 520.0), 4_000))
        assertNull(s.on(settled(75.0, null), 5_000))
    }

    @Test fun theNextPersonIsANewWeighing() {
        val s = ScaleSession()
        assertNotNull(s.on(settled(75.0, 520.0), 0))
        assertEquals(ScaleStep.Live(0.0), s.on(live(0.0), 3_000))
        assertEquals(ScaleStep.Done(58.0, 610.0, false), s.on(settled(58.0, 610.0), 8_000))
        // The same weight again, long after the scale went to sleep.
        assertEquals(ScaleStep.Done(58.0, 610.0, false), s.on(settled(58.0, 610.0), 60_000))
    }

    /** The order of messages a real scale sends: settle, step off, step on again. It keeps the old resistance meanwhile. */
    @Test fun steppingOffAndOnAgain() {
        val s = ScaleSession()
        fun moving(kg: Double) = ScaleFrame(kg, 600.0, final = false, bodyFat = true, encrypted = false)
        val done = listOf(
            0L to live(90.0), 300L to live(90.0), 1_000L to settled(90.0, 600.0), 9_000L to settled(90.0, 600.0), 9_500L to moving(0.0), 12_000L to moving(0.0), 13_000L to moving(5.0),
            13_500L to moving(50.0), 14_000L to moving(88.0), 14_500L to moving(90.0), 15_000L to moving(89.8), 16_000L to moving(89.6), 17_000L to settled(89.6, 600.0),
        ).mapNotNull { (at, f) -> s.on(f, at) }.filterIsInstance<ScaleStep.Done>()
        assertEquals(listOf(90.0, 89.6), done.map { it.kg })
        // Both belong to one weighing: the second corrects the first.
        val first = Weighing(com.corewatch.companion.data.LogEntry(com.corewatch.companion.data.LogKind.WEIGHT, 1_000, 90.0, extra = Weighing.extra(600.0)))
        assertTrue(first.repeatedBy(89.6, 17_000))
        assertFalse(first.repeatedBy(88.0, 17_000)) // somebody else
        assertFalse(first.repeatedBy(89.6, 400_000)) // later
    }

    @Test fun bagsAndCatsDontCount() = assertNull(ScaleSession().on(settled(3.2, null), 0))
}
