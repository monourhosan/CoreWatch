package com.corewatch.companion

import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.Logs
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Readings
import com.corewatch.companion.data.SleepSegment
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.data.Workout
import com.corewatch.companion.insights.Body
import com.corewatch.companion.insights.Coach
import com.corewatch.companion.insights.Cycle
import com.corewatch.companion.insights.DayFacts
import com.corewatch.companion.insights.DayFactsBuilder
import com.corewatch.companion.insights.Energy
import com.corewatch.companion.insights.Goals
import com.corewatch.companion.insights.HeartMath
import com.corewatch.companion.insights.InsightsBuilder
import com.corewatch.companion.insights.Journal
import com.corewatch.companion.insights.Metric
import com.corewatch.companion.insights.Progress
import com.corewatch.companion.insights.Scores
import com.corewatch.companion.insights.Sex
import com.corewatch.companion.insights.Trend
import com.corewatch.companion.insights.WorkoutDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class InsightsTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private val today = LocalDate.of(2026, 12, 23) // a Wednesday
    private val man = Body(30, Sex.MALE, 175f, 70f)
    private fun ms(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun day(ago: Int, f: DayFacts = DayFacts("")) = f.copy(day = today.minusDays(ago.toLong()).toString())

    // ---- heart maths ----

    @Test fun `highest heart rate comes from the age or from the user`() {
        assertEquals(187, Body(age = 30).maxHr)
        assertEquals(195, Body(age = 30, ownMaxHr = 195).maxHr)
        assertEquals("nonsense is ignored", 187, Body(age = 30, ownMaxHr = 12).maxHr)
    }

    @Test fun `resting rate ignores a single low sample`() {
        val s = List(20) { it * 600_000L to 62.0 }.toMutableList()
        s[7] = 7 * 600_000L to 38.0
        // The lowest three in a row are (62 + 62 + 38) / 3 = 54, not 38.
        assertEquals(54, HeartMath.resting(s))
        assertNull("too few samples", HeartMath.resting(s.take(5)))
        val slipped = (0..5).map { 10_000_000L + it * 60_000L to 41.0 }
        assertEquals("minutes of a workout are no rest", 54, HeartMath.resting((s + slipped).sortedBy { it.first }))
    }

    @Test fun `load counts only above rest and grows with intensity`() {
        val easy = HeartMath.spans(listOf(0L to 80.0)).sumOf { HeartMath.load(it, 60, man) }
        val mid = HeartMath.spans(listOf(0L to 130.0)).sumOf { HeartMath.load(it, 60, man) }
        val hard = HeartMath.spans(listOf(0L to 170.0)).sumOf { HeartMath.load(it, 60, man) }
        assertEquals(0.0, easy, 0.0)
        assertTrue(mid > 0 && hard > 2 * mid)
    }

    @Test fun `effort stays between 0 and 21 and can be turned back into load`() {
        assertEquals(0.0, HeartMath.effort(0.0), 0.0)
        assertEquals(21.0, HeartMath.effort(1e6), 0.0)
        listOf(3.0, 10.0, 18.0).forEach { assertEquals(it, HeartMath.effort(HeartMath.loadFor(it)), 1e-6) }
    }

    @Test fun `a gap in the samples counts for ten minutes at most`() {
        val s = HeartMath.spans(listOf(0L to 100.0, 60_000L to 100.0, 60_000L + 5 * 3_600_000L to 100.0))
        assertEquals(listOf(1.0, 10.0, 10.0), s.map { it.minutes })
    }

    @Test fun `zones and active minutes`() {
        assertEquals(-1, HeartMath.zone(70.0, 60, 190))
        assertEquals(listOf(0, 1, 2, 3), HeartMath.zoneStarts(60, 190).map { HeartMath.zone(it + 1.0, 60, 190) })
        assertEquals("vigorous counts double", 50, HeartMath.activeMinutes(listOf(99, 10, 15, 5)))
    }

    @Test fun `fitness age needs all details and goes down with better fitness`() {
        assertNull(HeartMath.vo2max(Body(age = 30), 60, 100))
        val low = HeartMath.vo2max(man, 80, 0)!!
        val high = HeartMath.vo2max(man, 50, 400)!!
        assertTrue(high > low)
        assertTrue(HeartMath.fitnessAge(high, Sex.MALE) < HeartMath.fitnessAge(low, Sex.MALE))
        assertEquals("the middle value of the table is that age", 45, HeartMath.fitnessAge(37.8, Sex.MALE))
        listOf(5.0, 90.0).forEach { assertTrue(HeartMath.fitnessAge(it, Sex.FEMALE) in 20..80) }
    }

    @Test fun `calories at rest follow Mifflin-St Jeor`() {
        assertEquals(1649, man.restKcal)
        assertNull(man.copy(sex = Sex.UNSET).restKcal)
    }

    // ---- scores ----

    @Test fun `readiness is high after good nights and low after a bad one`() {
        val good = DayFacts("", sleepMin = 480, sleepScore = 90, nightHr = 55, load = 40.0)
        val days = (10 downTo 1).map { day(it, good) }
        val fine = Scores.readiness(days + day(0, good), 10, 480)!!
        val bad = Scores.readiness(days + day(0, good.copy(sleepMin = 240, sleepScore = 40, nightHr = 66)), 10, 480)!!
        assertTrue("was ${fine.score}", fine.score >= 85)
        assertTrue("was ${bad.score}", bad.score < 50)
        assertEquals("Push", fine.word)
        assertEquals("Easy", bad.word)
        assertEquals("the heart rate pulls it down most", "Night heart rate", bad.pull!!.name)
        assertEquals(10, bad.nights)
        assertEquals("body signs allow no hard day", "Rest", fine.atMost(com.corewatch.companion.insights.DayWord.REST).word)
        assertNull("no night, no readiness", Scores.readiness(days + day(0), 10, 480))
    }

    @Test fun `training status compares the week with the last four`() {
        fun status(loads: List<Double>) = Scores.training(loads.mapIndexed { i, l -> day(loads.lastIndex - i, DayFacts("", load = l)) }, today, emptyList(), ms(today, 12)).status
        assertEquals("Learning", status(List(7) { 30.0 }))
        assertEquals("On track", status(List(28) { 30.0 }))
        assertEquals("Easing off", status(List(21) { 30.0 } + List(7) { 5.0 }))
        assertEquals("Much more than usual", status(List(21) { 10.0 } + List(7) { 60.0 }))
        assertEquals("a jump from almost nothing is no alarm", "Building fast", status(List(21) { 5.0 } + List(7) { 40.0 }))
        assertEquals("Very light", status(List(28) { 0.0 }))
    }

    @Test fun `vitals say when a value leaves the usual range`() {
        val days = (12 downTo 1).map { day(it, DayFacts("", restingHr = 58 + it % 3, spo2 = 97)) } + day(0, DayFacts("", restingHr = 74, spo2 = 97))
        val v = Scores.vitals(days, today).associateBy { it.name }
        assertEquals("Higher than usual", v.getValue("Resting heart rate").status)
        assertEquals(true, v.getValue("Blood oxygen").inRange)
        assertNull("still learning", Scores.vitals(days.takeLast(3), today).first().inRange)
        assertTrue("old values are not shown as current", Scores.vitals(days.dropLast(4), today).isEmpty())
    }

    @Test fun `the plan for tonight adds what was missed, within limits`() {
        val week = (6 downTo 0).map { day(it, DayFacts("", sleepMin = 420)) }
        val p = Scores.sleepPlan(week, today, 480, 7 * 60)
        assertEquals(420, p.weekDebtMin)
        assertEquals("no more than an hour a night", 60, p.debtMin)
        assertEquals(540, p.needMin)
        assertEquals(22 * 60, p.bedMinute)
        val nap = Scores.sleepPlan(listOf(day(0, DayFacts("", sleepMin = 480, napMin = 30))), today, 480, 7 * 60)
        assertEquals(450, nap.needMin)
    }

    @Test fun `late at night the plan says how much sleep is left`() {
        val p = Scores.sleepPlan(listOf(day(0, DayFacts("", sleepMin = 480))), today, 480, 7 * 60) // asleep by 23:00
        assertNull("in the evening", p.leftIfLate(22 * 60))
        assertNull("a few minutes don't matter", p.leftIfLate(23 * 60 + 5))
        assertEquals(4 * 60 + 50, p.leftIfLate(2 * 60 + 10))
        assertNull("in the morning", p.leftIfLate(7 * 60 + 30))
        assertNull("in the afternoon", p.leftIfLate(15 * 60))
    }

    @Test fun `one odd resting rate doesn't move the zones`() {
        assertNull(HeartMath.usualRest(emptyList()))
        assertEquals(68, HeartMath.usualRest(listOf(67, 68, 70, 69, 66, 68, 48)))
        assertEquals("only the last two weeks", 60, HeartMath.usualRest(List(30) { 90 } + List(14) { 60 }))
    }

    @Test fun `energy fills in sleep and empties by day`() {
        val from = ms(today.minusDays(1), 22)
        val sleep = night(today, 23, 7)
        val c = Energy.curve(emptyList(), listOf(sleep), 60, man, from, ms(today, 22), 480)
        val bed = c.first { it.time >= sleep.time }.level
        val up = c.last { it.time <= sleep.endTime!! }.level
        assertTrue(up > bed + 50)
        assertTrue(c.last().level < up - 40)
        assertTrue(c.all { it.level in 5.0..100.0 })
        assertTrue(c.first { it.time >= sleep.time }.asleep && !c.last().asleep)
    }

    // ---- days ----

    private fun night(end: LocalDate, startHour: Int, endHour: Int): Reading {
        val a = ms(end.minusDays(1), startHour)
        val b = ms(end, endHour)
        return Reading("n-$end", ReadingType.SLEEP, a, (b - a) / 3_600_000.0, endTime = b, segments = listOf(SleepSegment(a, a + 5_400_000, SleepStage.DEEP), SleepSegment(a + 5_400_000, b, SleepStage.LIGHT)))
    }

    private fun wearing(days: Int): Readings {
        val out = mutableListOf<Reading>()
        repeat(days) { n ->
            val d = today.minusDays(n.toLong())
            out += night(d, 23, 7)
            repeat(144) { i ->
                val t = d.atStartOfDay(zone).toInstant().toEpochMilli() + i * 600_000L
                val h = i / 6
                val walking = h == 18
                out += Reading("h$n-$i", ReadingType.HEART_RATE, t, if (h < 7) 54.0 else if (walking) 135.0 else 74.0)
                if (h in 9..20) out += Reading("s$n-$i", ReadingType.STEPS, t, if (walking) 900.0 else 45.0, endTime = t + 600_000L)
            }
        }
        return Readings(out.sortedBy { it.time })
    }

    @Test fun `a day is summed up correctly`() {
        val f = DayFactsBuilder().build(wearing(3), man, 480, zone, ms(today, 23, 59)).last()
        assertEquals(today, f.date)
        assertEquals(11 * 6 * 45 + 6 * 900, f.steps)
        assertEquals(54, f.restingHr)
        assertEquals(480, f.sleepMin)
        assertNotNull(f.sleepScore)
        assertEquals("one hour of walking at 135", 60, f.zones[1] + f.zones[2])
        assertTrue(f.effort > 0)
        // 270 steps in each quiet hour and 5400 in the walk.
        assertEquals(12, f.activeHours)
        assertTrue("sitting at 74 is calm or low stress", f.stress!! < 1.6)
    }

    @Test fun `the first minutes of a night are not rated as a night`() {
        val a = ms(today, 2)
        val piece = Reading("p", ReadingType.SLEEP, a, 25 / 60.0, endTime = a + 25 * 60_000L, segments = listOf(SleepSegment(a, a + 25 * 60_000L, SleepStage.LIGHT)))
        val data = Readings((wearing(8).all.filter { it.time < ms(today.minusDays(1), 22) } + piece).sortedBy { it.time })
        val x = InsightsBuilder().build(data, Logs(emptyList()), emptyMap(), Goals(man), null, ms(today, 2, 30), zone)
        assertNull(x.today.sleepMin)
        assertNull(x.readiness)
        assertEquals("the night before still counts", 480, x.days[x.days.size - 2].sleepMin)
    }

    @Test fun `everything together works, with and without data`() {
        val empty = InsightsBuilder().build(Readings(emptyList()), Logs(emptyList()), emptyMap(), Goals(), null, ms(today, 12), zone)
        assertEquals(today, empty.date)
        assertNull(empty.readiness)
        Coach.QUESTIONS.indices.forEach { assertTrue(Coach.answer(it, empty).isNotBlank()) }

        val x = InsightsBuilder().build(wearing(35), Logs(emptyList()), emptyMap(), Goals(man), null, ms(today, 21), zone)
        assertEquals(36, x.days.size + 1)
        assertTrue(x.readiness!!.score in 1..100)
        assertNotNull(x.fitness)
        assertEquals("On track", x.training.status)
        assertTrue(x.energy.isNotEmpty() && x.energy.first().time >= ms(today, 0))
        assertTrue(x.focus.tips.none { it.page == "profile" })
        assertEquals(35, x.streaks.first { it.name == "Sleep goal" }.best)
        Coach.QUESTIONS.indices.forEach { assertTrue(Coach.answer(it, x).isNotBlank()) }
    }

    @Test fun `days that are too old for memory come from storage`() {
        val old = DayFacts(today.minusDays(200).toString(), steps = 12_345)
        val halfDay = DayFacts(today.minusDays(1).toString(), steps = 1)
        val x = InsightsBuilder().build(wearing(2), Logs(emptyList()), mapOf(old.day to old, halfDay.day to halfDay), Goals(man), null, ms(today, 21), zone)
        assertEquals(12_345, x.days.first().steps)
        assertTrue("fresh readings win over an old result", x.days[x.days.size - 2].steps > 1000)
    }

    // ---- streaks, badges, challenges ----

    @Test fun `a streak isn't broken by a day that isn't over`() {
        fun streak(vararg ago: Int) = Progress.streak("s", ago.map { day(it, DayFacts("", steps = 9000)) }, today) { it.steps >= 8000 }
        assertEquals(3, streak(3, 2, 1).now)
        assertEquals(4, streak(3, 2, 1, 0).now)
        assertEquals(0, streak(5, 4, 3).now)
        assertEquals(3, streak(9, 8, 7, 1).best)
        assertEquals(0, Progress.streak("s", emptyList(), today) { true }.best)
    }

    @Test fun `badges remember the day they were earned and stay earned`() {
        val days = listOf(day(5, DayFacts("", steps = 10_500, meters = 7000)), day(1, DayFacts("", steps = 12_000)))
        fun badge(l: Logs, d: List<DayFacts> = days) = Progress.badges(d, l, 8000, 480, 2000, today, zone).first { it.id == "steps-10000" }
        assertEquals(today.minusDays(5), badge(Logs(emptyList())).earned)
        val kept = Logs(listOf(LogEntry(LogKind.BADGE, ms(today.minusDays(40), 12), extra = "steps-10000")))
        assertEquals("the stored day wins, also without readings", today.minusDays(40), badge(kept, emptyList()).earned)
        assertNull(badge(Logs(emptyList()), emptyList()).earned)
    }

    @Test fun `a week for challenges starts on Monday`() {
        val c = Progress.challenges(listOf(day(3, DayFacts("", steps = 5000)), day(2, DayFacts("", steps = 3000)), day(0, DayFacts("", steps = 1000))), Logs(emptyList()), 8000, 480, 2000, today, zone)
        val beat = c.first { it.name == "Beat last week" }
        assertEquals("Monday and Wednesday", 4000.0, beat.have, 0.0)
        assertEquals(5001.0, beat.goal, 0.0)
        assertEquals("4 days left", beat.left)
    }

    // ---- journal, cycle, trends ----

    @Test fun `a habit is compared with the nights after it`() {
        val logs = mutableListOf<LogEntry>()
        val days = (24 downTo 0).map { ago -> day(ago, DayFacts("", sleepScore = if ((ago + 1) % 2 == 0) 60 else 80)) }
        // On even days ago the habit was there; the night after it (one day later) scored 60 or 80.
        (24 downTo 1).forEach { ago -> logs += LogEntry(LogKind.HABIT, ms(today.minusDays(ago.toLong()), 20), if (ago % 2 == 0) 1.0 else 0.0, text = "Coffee") }
        val e = Journal.effects(Logs(logs), days, zone).single()
        assertTrue(e.known && e.clear)
        val yes = days.filter { d -> val ago = today.toEpochDay() - d.date.toEpochDay(); (ago + 1) % 2 == 0L && ago < 24 }.map { it.sleepScore!! }.average()
        assertEquals(if (yes == 60.0) -20 else 20, e.sleepDiff)
        assertFalse("nine days are not enough", Journal.effects(Logs(logs.take(18)), days, zone).single().known)
        val same = days.mapIndexed { i, d -> d.copy(sleepScore = 70 + i * 7 % 11) }
        assertFalse("a small difference can be chance", Journal.effects(Logs(logs), same, zone).single().clear)
    }

    @Test fun `the cycle length is learned from the starts`() {
        val first = LocalDate.of(2026, 10, 1)
        val marked = listOf(0L, 1, 2, 4, 30, 31, 32, 60, 61).map { first.plusDays(it) }
        val c = Cycle.of(marked, first.plusDays(70))
        assertEquals("a gap inside a period is no new cycle", 3, c.starts.size)
        assertEquals(30, c.length)
        assertEquals(first.plusDays(90), c.next)
        assertEquals(11, c.dayOfCycle)
        assertNull(Cycle.of(emptyList(), today).next)
        assertFalse(Cycle.of(listOf(today), today).measured)
    }

    @Test fun `a trend compares with the period before`() {
        val s = (13 downTo 0).map { today.minusDays(it.toLong()) to if (it >= 7) 100.0 else 110.0 }
        val t = Trend.of(s, today, 7)
        assertEquals(7, t.points.size)
        assertEquals(10.0, t.change!!, 1e-9)
        assertNull("nothing before to compare with", Trend.of(s, today, 30).change)
        assertNull(Trend.of(emptyList(), today, 7).average)
    }

    @Test fun `every metric can be shown`() {
        val x = InsightsBuilder().build(wearing(3), Logs(emptyList()), emptyMap(), Goals(man), null, ms(today, 21), zone)
        val logs = Logs(listOf(LogEntry(LogKind.WATER, ms(today, 9), 500.0), LogEntry(LogKind.WATER, ms(today, 11), 250.0)))
        assertEquals(0.75, Metric.WATER.series(x, logs).single().second, 1e-9)
        Metric.entries.forEach { m -> m.series(x, logs).forEach { assertTrue(m.withUnit(it.second).isNotBlank()) } }
        assertEquals("7 h 30 min", Metric.SLEEP.withUnit(7.5))
    }

    @Test fun `a workout shows zones and load`() {
        val start = ms(today, 18)
        val end = start + 30 * 60_000L
        val w = Reading("w", ReadingType.EXERCISE, start, 30.0, endTime = end, workout = Workout(8, 4000, 300, 5000, 150, 170, 100))
        val hr = (0..30).map { Reading("m$it", ReadingType.HEART_RATE, start + it * 60_000L, 150.0) }
        val d = WorkoutDetail.of(w, Readings(hr + w), 60, man)
        assertEquals(30, d.zones.sum())
        assertTrue(d.load > 30)
        assertEquals("6:00 /km", Progress.pace(w))
        val without = WorkoutDetail.of(w, Readings(listOf(w)), 60, man)
        assertEquals("the average gives about the same load", d.load, without.load, 3.0)
    }
}
