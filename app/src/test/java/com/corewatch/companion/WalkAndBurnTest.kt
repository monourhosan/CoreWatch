package com.corewatch.companion

import com.corewatch.companion.ble.ExerciseDetail
import com.corewatch.companion.data.Logs
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Readings
import com.corewatch.companion.data.SleepSegment
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.data.WalkRepair
import com.corewatch.companion.data.Workout
import com.corewatch.companion.insights.Body
import com.corewatch.companion.insights.Burn
import com.corewatch.companion.insights.BurnMath
import com.corewatch.companion.insights.Coach
import com.corewatch.companion.insights.DayWord
import com.corewatch.companion.insights.Goals
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.InsightsBuilder
import com.corewatch.companion.insights.Sex
import com.corewatch.companion.insights.WalkWeek
import com.corewatch.companion.insights.Walking
import com.corewatch.companion.insights.Walks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Recorded walks, walks found in the steps, and calories through the day. All values are made up. */
class WalkAndBurnTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 3, 20)
    private val body = Body(40, Sex.FEMALE, 165f, 65f)
    private val min = 60_000L
    private fun ms(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun data(vararg l: List<Reading>) = Readings(l.toList().flatten().sortedBy { it.time })

    // ---- what the watch sends ----

    private fun block(t0: Long, rows: List<List<Int>>): ByteArray {
        val c = ByteArray(736) { -1 }
        fun put(at: Int, v: Long, n: Int) { for (i in 0 until n) c[at + i] = (v shr (8 * i)).toByte() }
        put(0, t0, 4); put(4, t0 - 60, 4); put(8, 60, 2); put(10, rows.size.toLong(), 2); put(12, 12, 2)
        rows.forEachIndexed { i, (pace, kcal, steps, meters, pulse) ->
            val p = 16 + i * 12
            put(p, pace.toLong(), 4); put(p + 4, kcal.toLong(), 2); put(p + 6, steps.toLong(), 2); put(p + 8, meters.toLong(), 1); put(p + 9, pulse.toLong(), 1); put(p + 10, 0, 2)
        }
        return c
    }

    @Test fun `steps and heart rate of a workout are not mixed up`() {
        val t0 = 1_770_000_000L
        val got = ExerciseDetail.parse(block(t0, listOf(listOf(720, 5, 110, 83, 124), listOf(0, 2, 0, 0, 108), listOf(0, 0, 0, 0, 0))) + ByteArray(736) { -1 })
        assertEquals(3, got.size)
        assertEquals(110, got[0].cadence)
        assertEquals(83, got[0].meters)
        assertEquals(124, got[0].heartRate)
        assertEquals(5, got[0].kcal)
        val r = ExerciseDetail.readings(got)
        assertEquals(listOf(124.0, 108.0), r.filter { it.type == ReadingType.HEART_RATE }.map { it.value })
        assertEquals("standing still is known too, a watch in a pocket isn't", listOf(110.0, 0.0), r.filter { it.type == ReadingType.CADENCE }.map { it.value })
        assertEquals("hr-$t0", r[0].id)
        assertEquals("a record is written at the end of its minute", (t0 - 60) * 1000, r.first { it.type == ReadingType.CADENCE }.time)
        assertTrue("cadence never waits for Health Connect", r.filter { it.type == ReadingType.CADENCE }.all { it.synced })
        assertTrue(ExerciseDetail.parse(ByteArray(40)).isEmpty())
    }

    @Test fun `the false first heart rate of a workout is left out`() {
        val t0 = 1_770_000_000L
        fun pulses(vararg v: Int) = ExerciseDetail.readings(ExerciseDetail.parse(block(t0, v.map { listOf(720, 5, 110, 83, it) }))).filter { it.type == ReadingType.HEART_RATE }.map { it.value.toInt() }
        assertEquals(listOf(105, 108), pulses(140, 105, 108))
        assertEquals("a small step down is real", listOf(122, 112), pulses(122, 112))
        assertEquals("later peaks stay", listOf(110, 150, 115), pulses(110, 150, 115))
    }

    @Test fun `only heart rates that were steps are removed`() {
        val start = ms(today, 18, 4) + 20_000
        fun hr(id: String, t: Long) = Reading(id, ReadingType.HEART_RATE, t, 110.0)
        val wrong = (0 until 30).map { hr("hr-${(start + it * min) / 1000}", start + it * min) }
        val right = listOf(hr("hr-a", ms(today, 18, 10)), hr("hr-b", ms(today, 17, 50)), hr("live", start + 5 * min), hr("hr-c", start + 90 * min))
        val d = data(wrong, right, listOf(work(start, 45)))
        assertEquals(wrong.map { it.id }.toSet(), WalkRepair.wrong(d).map { it.id }.toSet())
    }

    // ---- walks ----

    private fun work(start: Long, minutes: Int, steps: Int = minutes * 110, sport: Int = 11, pulse: Int = 115) =
        Reading("ex-$start", ReadingType.EXERCISE, start, minutes.toDouble(), endTime = start + minutes * min, workout = Workout(sport, steps, minutes * 6, (steps * 0.75).toInt(), pulse, pulse + 20, 80))

    /** A recorded walk with one value a minute. */
    private fun walk(start: Long, minutes: Int, pulse: (Int) -> Int = { 115 }, cadence: (Int) -> Int = { 110 }): List<Reading> {
        val minute = (0 until minutes).flatMap { i ->
            val t = start + i * min
            listOf(Reading("hr-${t + min}", ReadingType.HEART_RATE, t + min, pulse(i).toDouble()), Reading("cad-$t", ReadingType.CADENCE, t, cadence(i).toDouble(), value2 = cadence(i) * 0.75, endTime = t + min))
        }
        return minute + work(start, minutes, (0 until minutes).sumOf(cadence))
    }

    private fun steps(start: Long, vararg counts: Int) = counts.mapIndexed { i, n -> Reading("s-$start-$i", ReadingType.STEPS, start + i * 10 * min, n.toDouble(), endTime = start + (i + 1) * 10 * min) }

    @Test fun `a recorded walk is read minute by minute`() {
        val w = Walks.find(data(walk(ms(today, 18), 90, { if (it < 10) 150 else if (it < 45) 114 else 118 }, { if (it in 30..34) 0 else 110 })), body, ms(today, 21)).single()
        assertEquals("five minutes of standing don't count", 85, w.minutes)
        assertEquals(85, w.brisk)
        assertEquals(0, w.fast)
        assertEquals(110, w.cadence)
        assertEquals(85 * 110, w.steps)
        assertEquals("the first ten minutes are left out", 118, w.pulse)
        assertEquals(4, w.drift)
        assertEquals("ex-${ms(today, 18)}", w.id)
    }

    @Test fun `a recording that was forgotten is no five-hour walk`() {
        val w = Walks.find(data(walk(ms(today, 9), 300, { 90 }, { if (it < 25) 105 else 0 })), body, ms(today, 21)).single()
        assertEquals(25, w.minutes)
        assertEquals(25 * min, w.end - w.start)
        assertTrue("not five hours of calories: ${w.kcal}", w.kcal!! in 80..130)
        assertTrue(Walks.find(data(walk(ms(today, 9), 300, { 90 }, { if (it < 6) 105 else 0 })), body, ms(today, 21)).isEmpty())
    }

    @Test fun `walks are also found in the steps, but never twice`() {
        val found = Walks.find(data(steps(ms(today, 8), 200, 1050, 1080, 700, 90, 0, 650)), body, ms(today, 21))
        assertEquals("one walk of three slices; the last slice alone is too short", 1, found.size)
        assertEquals(27, found[0].minutes)
        assertEquals(20, found[0].brisk)
        assertNull(found[0].id)
        assertNull(found[0].pulse)
        // The same steps, recorded as a walk.
        val both = Walks.find(data(walk(ms(today, 18), 60), steps(ms(today, 18), 1100, 1100, 1100, 1100, 1100, 1100)), body, ms(today, 21))
        assertEquals(1, both.size)
        assertNotNull(both[0].id)
    }

    @Test fun `heart rate at the same pace is compared with the walks before`() {
        fun many(last: Int) = data(*(6 downTo 1).map { walk(ms(today.minusDays(it.toLong()), 18), 60, { _ -> 114 + it % 3 }) }.toTypedArray(), walk(ms(today, 18), 60, { last }))
        fun of(d: Readings) = Walking.of(Walks.find(d, body, ms(today, 21)), Walks.usualCadence(d), today, zone, ms(today, 21), false, null)
        val calm = of(many(117))
        assertEquals(115, calm.usual)
        assertNull("two beats are nothing", calm.odd)
        assertTrue(calm.fresh)
        assertEquals(420, calm.week.minutes)
        assertEquals(7, calm.week.days)
        assertEquals(9, of(many(124)).odd)
        assertNull("a week says nothing about fitness", calm.trend)
        val months = data(*(listOf(60, 57, 54, 51, 48, 9, 7, 5, 3, 1).map { a -> walk(ms(today.minusDays(a.toLong()), 18), 60, { if (a > 28) 122 else 115 }) }.toTypedArray()))
        assertEquals(-7, of(months).trend)
    }

    @Test fun `a fast walk doesn't pass for a weak heart`() {
        // Half of the walk is much faster and brings the heart rate up; only the usual pace is compared.
        val slow = (1..5).map { walk(ms(today.minusDays(it.toLong()), 18), 60) }.toTypedArray()
        val d = data(*slow, walk(ms(today, 18), 60, { if (it < 30) 115 else 140 }, { if (it < 30) 110 else 132 }))
        val w = Walks.find(d, body, ms(today, 21)).last()
        assertEquals(115, w.pulse)
        assertEquals(30, w.fast)
    }

    @Test fun `the advice goes from more to faster`() {
        fun week(vararg minutes: Int, cadence: Int = 110) = WalkWeek(minutes.flatMapIndexed { i, n -> if (n == 0) emptyList() else Walks.find(data(walk(ms(today.minusDays(i.toLong()), 18), n, cadence = { cadence })), body, ms(today, 21)) }, zone)
        fun say(w: WalkWeek, ill: Boolean = false, day: DayWord? = DayWord.STEADY) = Walking.advice(w, ill, day)
        assertTrue(say(week(40, 40)).first.startsWith("70 more brisk minutes"))
        assertTrue(say(week(90, 0, 90)).first.contains("only on 2 days"))
        assertEquals("routine:walk-fast", say(week(60, 60, 60, 60)).second)
        assertTrue(say(week(60, 60, 60, 60, cadence = 132)).first.startsWith("Long enough"))
        assertEquals("readiness", say(week(60), day = DayWord.EASY).second)
        assertEquals("signs", say(week(60), ill = true).second)
    }

    // ---- calories ----

    @Test fun `walking energy agrees with the published equation`() {
        // The study found the cheapest speed per metre at 1.39 m/s.
        val best = (80..180).map { it / 100.0 }.minBy { BurnMath.walking(it, 70.0) / it }
        assertEquals(1.39, best, 0.02)
        assertEquals("standing: 1.44 W for each kg", 1.44 * 70 * 60 / 4184, BurnMath.walking(0.0, 70.0), 1e-9)
        assertEquals("half a minute of walking is half as much extra", (BurnMath.minute(100.0, 0.75, 70.0, 1.5) - 1.5) / 2, BurnMath.minute(50.0, 0.75, 70.0, 1.5) - 1.5, 1e-9)
    }

    private fun night(end: LocalDate) = Reading("n-$end", ReadingType.SLEEP, ms(end.minusDays(1), 23), 8.0, endTime = ms(end, 7), segments = listOf(SleepSegment(ms(end.minusDays(1), 23), ms(end, 7), SleepStage.LIGHT)))

    private fun day(until: Long, nights: List<Reading> = listOf(night(today)), steps: List<Reading> = emptyList(), cadence: List<Reading> = emptyList(), works: List<Reading> = emptyList(), heart: List<Pair<Long, Double>> = emptyList(), loose: Int = 0) =
        BurnMath.day(ms(today, 0), until, body, 0.75, nights, steps, cadence, works, heart, 60, loose)!!

    @Test fun `a day without steps is sleep plus being awake`() {
        val rest = body.restKcal!! / 24.0
        val d = day(ms(today.plusDays(1), 0))
        assertEquals(7 * rest + 17 * rest * 1.4, d.total, 0.5)
        assertEquals(rest, d.hour(3), 0.01)
        assertEquals(rest * 1.4, d.hour(12), 0.01)
        assertEquals(0.0, d.moved, 1e-9)
        assertNull("without a weight there is no answer", BurnMath.day(ms(today, 0), ms(today, 12), Body(40, Sex.FEMALE, 165f), 0.75, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), 60))
    }

    @Test fun `the same walk burns the same, recorded or not`() {
        val w = walk(ms(today, 18), 60)
        val slices = steps(ms(today, 18), 1100, 1100, 1100, 1100, 1100, 1100)
        val end = ms(today, 21)
        val plain = day(end, steps = slices)
        val recorded = day(end, steps = slices, cadence = w.filter { it.type == ReadingType.CADENCE }, works = w.filter { it.type == ReadingType.EXERCISE })
        assertEquals(plain.total, recorded.total, 0.5)
        assertEquals(plain.hour(18), recorded.hour(18), 0.5)
        // 65 kg at 1.375 m/s: about 4.2 kcal a minute in all.
        assertEquals(253.0, plain.hour(18), 8.0)
        assertEquals("hours without the walk are untouched", body.restKcal!! / 24.0 * 1.4, plain.hour(16), 0.01)
    }

    @Test fun `steps that are only in the total still count`() {
        val end = ms(today, 12)
        val with = day(end, steps = steps(ms(today, 9), 500), loose = 1000)
        val without = day(end, steps = steps(ms(today, 9), 500))
        assertTrue(with.total - without.total in 20.0..45.0)
    }

    @Test fun `sport without steps goes by the heart rate`() {
        val start = ms(today, 17)
        val gym = work(start, 60, 0, sport = 23, pulse = 130)
        val d = day(ms(today, 21), works = listOf(gym), heart = (0 until 60).map { start + it * min to 130.0 })
        assertTrue("${d.hour(17)}", d.hour(17) in 250.0..450.0)
        // A walk that was only standing around is not measured by a nervous heart.
        val stood = day(ms(today, 21), works = listOf(work(start, 60, 0, sport = 11, pulse = 130)), heart = (0 until 60).map { start + it * min to 130.0 })
        assertEquals(0.0, stood.moved, 1e-9)
    }

    @Test fun `the rest of the day is expected to be like usual`() {
        val past = (1..4).map { day(ms(today.plusDays(1), 0), steps = steps(ms(today, 18), 1000, 1000, 1000, 1000, 1000, 1000)) }
        val noon = Burn.of(day(ms(today, 12)), past, body, 105, 0.75)!!
        assertEquals("the evening walk is still to come", past[0].total, noon.expected.toDouble(), 2.0)
        assertEquals(past[0].total, noon.usualDay!!.toDouble(), 1.0)
        assertEquals(noon.soFar / 12.0, noon.average.toDouble(), 1.0)
        assertEquals(noon.quiet, noon.lastHour)
        val fresh = Burn.of(day(ms(today, 12)), past.take(1), body, 105, 0.75)!!
        assertNull(fresh.usual)
        assertEquals(noon.soFar + 12 * body.restKcal!! / 24.0 * 1.4, fresh.expected.toDouble(), 2.0)
        assertNull(Burn.of(day(ms(today, 0, 20)), past, body, 105, 0.75)!!.lastHour)
    }

    @Test fun `all of it arrives in the insights`() {
        fun build(d: Readings, b: Body, now: Long): Insights = InsightsBuilder().build(d, Logs(emptyList()), emptyMap(), Goals(b), null, now, zone)
        val all = (0..8).flatMap { n ->
            val d = today.minusDays(n.toLong())
            walk(ms(d, 18), 60, { if (n == 0) 126 else 115 }) + steps(ms(d, 18), 1100, 1100, 1100, 1100, 1100, 1100) + night(d) +
                (0 until 144).map { Reading("h$n-$it", ReadingType.HEART_RATE, ms(d, 0) + it * 10 * min + 1000, if (it < 42) 56.0 else 74.0) }
        }
        val x = build(data(all), body, ms(today, 22))
        assertEquals(60, x.today.walkMin)
        assertEquals(126, x.today.walkHr)
        assertEquals(x.burn!!.soFar, x.today.burn)
        assertNotNull("a usual day is known", x.burn!!.usual)
        val h = x.headlines.first { it.id == "walk-heart" }
        assertTrue(h.text, h.text.contains("11 faster"))
        Coach.QUESTIONS.indices.forEach { assertTrue(Coach.answer(it, x).isNotBlank()) }
        assertEquals(Coach.QUESTIONS.indices.toSet(), Coach.ORDER.toSet())

        val nobody = build(Readings(emptyList()), Body(), ms(today, 0, 1))
        assertNull(nobody.burn)
        assertTrue(nobody.walking.walks.isEmpty())
        Coach.QUESTIONS.indices.forEach { assertTrue(Coach.answer(it, nobody).isNotBlank()) }
    }
}