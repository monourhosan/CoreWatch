package com.corewatch.companion.scale

import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.insights.Body
import com.corewatch.companion.insights.Fasting
import com.corewatch.companion.insights.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class BodyReportTest {
    private val man = Body(age = 40, sex = Sex.MALE, heightCm = 180f, weightKg = 80f)
    private val woman = Body(age = 40, sex = Sex.FEMALE, heightCm = 165f, weightKg = 65f)
    private val day = 86_400_000L

    @Test fun bodyFatFromWeightAndHeight() {
        // Deurenberg: 1.20 x 24.69 + 0.23 x 40 - 10.8 - 5.4 = 22.6
        val r = BodyReport.of(80.0, null, null, man)
        assertEquals(FatSource.SIZE, r.fat!!.source)
        assertEquals(22.63, r.fat!!.percent, 0.05)
        assertEquals(80.0, r.fatKg!! + r.leanKg!!, 1e-9)
        assertEquals("water, protein and minerals make up the rest", r.leanKg!!, r.waterKg!! + r.proteinKg!! + r.mineralKg!!, 1e-9)
        // Sizes alone can't tell muscle from fat.
        assertNull(r.type)
    }

    @Test fun bodyFatFromResistance() {
        // Sun, men: -10.68 + 0.65 x 64.8 + 0.26 x 80 + 0.02 x 500 = 62.24 kg without fat
        val r = BodyReport.of(80.0, null, 500.0, man)
        assertEquals(FatSource.RESISTANCE, r.fat!!.source)
        assertEquals(62.24, r.leanKg!!, 0.01)
        // Janssen: 64.8 x 0.401 + 3.825 - 40 x 0.071 + 5.102 = 32.07
        assertEquals(32.07, r.muscleKg!!, 0.01)
        // Sun, women: -9.53 + 0.69 x 45.375 + 0.17 x 65 + 0.02 x 600 = 44.83
        assertEquals(44.83, BodyReport.of(65.0, null, 600.0, woman).leanKg!!, 0.01)
    }

    @Test fun bodyFatFromTheTape() {
        // Navy, men: 495 / (1.0324 - 0.19077 x log10(90 - 38) + 0.15456 x log10(180)) - 450 = 19.8
        assertEquals(19.8, BodyReport.tapeFat(Tape(neck = 38.0, belly = 90.0), man)!!, 0.1)
        // Women: 495 / (1.29579 - 0.35004 x log10(75 + 100 - 33) + 0.221 x log10(165)) - 450 = 29.4
        assertEquals(29.4, BodyReport.tapeFat(Tape(neck = 33.0, waist = 75.0, hips = 100.0), woman)!!, 0.1)
        assertNull("women need the hips too", BodyReport.tapeFat(Tape(neck = 33.0, waist = 75.0), woman))
        assertNull(BodyReport.tapeFat(Tape(neck = 38.0, belly = 40.0), man))
    }

    @Test fun whatWasTypedInCountsMost() {
        val r = BodyReport.of(80.0, 15.0, 500.0, man, Tape(neck = 38.0, belly = 90.0))
        assertEquals(listOf(FatSource.TYPED, FatSource.RESISTANCE, FatSource.TAPE, FatSource.SIZE), r.estimates.map { it.source })
        assertEquals(12.0, r.fatKg!!, 1e-9)
        assertEquals(BodyType.BALANCED, r.type)
    }

    @Test fun withoutDetailsThereIsOnlyTheWeight() {
        val r = BodyReport.of(80.0, null, 500.0, Body())
        assertNull(r.fat); assertNull(r.bmi); assertNull(r.muscleKg); assertNull(r.toHealthy)
        // Children have other limits, so none are shown.
        val child = BodyReport.of(40.0, null, 700.0, Body(age = 12, sex = Sex.MALE, heightCm = 150f))
        assertNull(child.fat); assertNull(child.bmiLevel); assertNull(child.healthyKg); assertNotNull(child.bmi)
    }

    @Test fun healthyWeight() {
        val r = BodyReport.of(80.0, null, null, man)
        assertEquals(59.94, r.healthyKg!!.start, 0.01)
        assertEquals(81.0, r.healthyKg!!.endInclusive, 0.01)
        assertEquals(0.0, r.toHealthy!!, 1e-9)
        assertEquals(-9.0, BodyReport.of(90.0, null, null, man).toHealthy!!, 0.01)
        assertEquals(4.94, BodyReport.of(55.0, null, null, man).toHealthy!!, 0.01)
        assertNull("the muscle equation isn't made for a BMI over 30", BodyReport.of(110.0, null, null, man).muscleKg)
    }

    @Test fun levels() {
        assertEquals(listOf(Level.LOW, Level.HEALTHY, Level.HIGH, Level.VERY_HIGH), listOf(18.4, 18.5, 25.0, 30.0).map(BodyReport.BMI::level))
        assertEquals(BodyType.ATHLETIC, BodyType.of(Level.HIGH, Level.LOW))
        assertEquals(BodyType.SLIM_SOFT, BodyType.of(Level.LOW, Level.VERY_HIGH))
        assertEquals(BodyType.BALANCED, BodyType.of(Level.HEALTHY, Level.HEALTHY))
    }

    private fun weighing(t: Long, ohm: Double?) = Weighing(LogEntry(LogKind.WEIGHT, t, 80.0, extra = Weighing.extra(ohm)))

    @Test fun noticesAScaleThatDoesNotMeasure() {
        fun made(vararg w: Weighing) = Resistance.madeUp(w.toList(), ZoneOffset.UTC)
        assertEquals("a round number", 500.0, made(weighing(0, 500.0))!!, 1e-9)
        assertNull("one odd number says nothing yet", made(weighing(0, 523.4)))
        assertNull("twice on one day neither", made(weighing(0, 523.4), weighing(60_000, 523.4)))
        assertEquals(523.4, made(weighing(0, 523.4), weighing(day, 523.4))!!, 1e-9)
        assertNull("a real one changes", made(weighing(0, 500.0), weighing(day, 512.0), weighing(2 * day, 500.0)))
        assertNull(made(weighing(0, null)))
    }

    @Test fun storesTheResistance() {
        assertEquals(523.4, weighing(0, 523.4).ohm!!, 1e-9)
        assertNull(weighing(0, null).ohm)
        assertTrue(weighing(0, null).fromScale)
        assertEquals(false, Weighing(LogEntry(LogKind.WEIGHT, 0, 80.0)).fromScale)
    }

    @Test fun knowsWhoseWeightItIs() {
        val now = 100 * day
        val me = Whose.Known(Whose.ME, 80.0, now - day)
        val other = Whose.Known("a", 62.0, now - 10 * day)
        assertEquals(Whose.ME, Whose.of(71.0, now, emptyList()))
        assertEquals(Whose.ME, Whose.of(80.6, now, listOf(me, other)))
        assertEquals("a", Whose.of(61.2, now, listOf(me, other)))
        assertNull("nobody weighs that", Whose.of(71.0, now, listOf(me, other)))
        assertNull("could be either", Whose.of(80.0, now, listOf(me, Whose.Known("b", 81.0, now))))
        // After half a year a bigger change is nothing special.
        assertEquals(Whose.ME, Whose.of(88.0, now, listOf(me.copy(time = now - 180 * day))))
    }

    @Test fun tapeMeasurementsBelongToAWeight() {
        fun cm(p: Part, t: Long, v: Double) = LogEntry(LogKind.MEASURE, t, v, text = p.key)
        val list = listOf(cm(Part.NECK, 0, 37.0), cm(Part.BELLY, 0, 95.0), cm(Part.BELLY, 50 * day, 90.0))
        assertEquals(Tape(neck = 37.0, belly = 95.0), Part.tape(list, 10 * day))
        assertEquals(Tape(neck = 37.0, belly = 90.0), Part.tape(list, 55 * day))
        assertEquals("too old by then", Tape(belly = 90.0), Part.tape(list, 90 * day))
    }

    @Test fun fasting() {
        fun fast(minutes: Double, goal: Double) = LogEntry(LogKind.FAST, 0, minutes, goal)
        assertEquals("Using your last meal", Fasting.stage(0.0).title)
        assertEquals("More fat burning", Fasting.stage(12.0).title)
        assertTrue(Fasting.reached(fast(960.0, 16.0)))
        assertEquals(2, Fasting.streak(listOf(fast(960.0, 16.0), fast(300.0, 16.0), fast(970.0, 16.0), fast(840.0, 14.0))))
        assertEquals("16:8", Fasting.plans.first { it.hours == 16 }.label)
    }
}
