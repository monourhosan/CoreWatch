package com.corewatch.companion

import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.Logs
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Readings
import com.corewatch.companion.data.SleepSegment
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.insights.Baseline
import com.corewatch.companion.insights.Body
import com.corewatch.companion.insights.DayFacts
import com.corewatch.companion.insights.DayWord
import com.corewatch.companion.insights.Goals
import com.corewatch.companion.insights.Headline
import com.corewatch.companion.insights.Headlines
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.InsightsBuilder
import com.corewatch.companion.insights.Progress
import com.corewatch.companion.insights.RestMode
import com.corewatch.companion.insights.Sex
import com.corewatch.companion.insights.SignLevel
import com.corewatch.companion.insights.Signs
import com.corewatch.companion.insights.Stats
import com.corewatch.companion.insights.Wear
import com.corewatch.companion.reminders.NudgeRules
import com.corewatch.companion.reminders.ReminderRules
import com.corewatch.companion.sleep.NightShape
import com.corewatch.companion.sleep.SleepRegularity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/** Body signs, rest mode, headlines, regular sleep and what they build on. All values are made up. */
class BodySignsTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private val today = LocalDate.of(2026, 12, 23) // a Wednesday
    private val hour = 3_600_000L
    private fun ms(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun day(ago: Int, f: DayFacts = DayFacts("")) = f.copy(day = today.minusDays(ago.toLong()).toString())
    private val none = Logs(emptyList())

    /** Nights that go 54, 55, 56, 54 …, with [extra] beats on top of the nights so many days ago. */
    private fun nights(count: Int = 30, extra: Map<Int, Double> = emptyMap(), change: (Int, DayFacts) -> DayFacts = { _, d -> d }) =
        (count - 1 downTo 0).map { ago -> day(ago, change(ago, DayFacts("", night = 54.0 + ago % 3 + (extra[ago] ?: 0.0), sleepMin = 450, sleepScore = 80, steps = 8000, load = 30.0))) }

    private fun level(days: List<DayFacts>, ago: Int = 0) = Signs.of(days, days.lastIndex - ago).level

    // ---- statistics ----

    @Test fun `the t-test gives the values of the tables`() {
        val a = (1..10).map { it.toDouble() }
        assertEquals(0.040, Stats.chance(a, a.map { it + 3 })!!, 0.003)
        assertEquals(1.0, Stats.chance(a, a)!!, 0.001)
        assertNull("too few values", Stats.chance(a.take(2), a))
        assertEquals("no spread at all, but a difference", 0.0, Stats.chance(List(5) { 60.0 }, List(5) { 80.0 })!!, 0.0)
    }

    @Test fun `among many comparisons chance finds are not believed`() {
        val noise = (1..40).map { it / 40.0 }
        assertTrue("two of them are 0.05 or less", noise.count { it <= 0.05 } == 2)
        assertTrue(Stats.believable(noise).none { it })
        assertEquals(listOf(0), Stats.believable(listOf(0.0005) + noise).withIndex().filter { it.value }.map { it.index })
        assertEquals(listOf(false, false), Stats.believable(listOf(null, null)))
    }

    @Test fun `worn time ends where the samples end`() {
        val t = (0 until 6).map { it * 600_000L } + (0 until 3).map { 10 * hour + it * 600_000L }
        assertEquals(listOf(0L to hour, 10 * hour to 10 * hour + 1_800_000L), Wear.spans(t))
        assertEquals(50, Wear.share(t, 0, 2 * hour))
        assertEquals(0, Wear.share(emptyList(), 0, hour))
        assertEquals(0, Wear.share(t, hour, hour))
        assertEquals(10, Wear.pace(t))
        assertNull(Wear.pace(t.take(3)))
    }

    @Test fun `usual is hardly moved by a week of flu and never uses ill days`() {
        val days = nights(29, (1..7).associateWith { 12.0 })
        assertEquals(55.0, Baseline.before(days, 28) { it.nightRate }!!.usual, 1.0)
        val marked = nights(29, (1..7).associateWith { 12.0 }) { ago, d -> if (ago in 1..7) d.copy(ill = true) else d }
        val b = Baseline.before(marked, 28) { it.nightRate }!!
        assertEquals(21, b.days)
        assertEquals(55.0, b.usual, 0.01)
        assertNull("six nights are too few", Baseline.before(nights(7), 6) { it.nightRate })
        assertTrue(b.trusted && !Baseline.of(List(8) { 55.0 })!!.trusted)
        assertEquals("never narrower than the watch is exact", 52.0..58.0, Baseline.of(List(8) { 55.0 })!!.range(3.0))
    }

    @Test fun `nights with the watch mostly off are left out`() {
        val days = nights { ago, d -> if (ago in 1..20) d.copy(night = 90.0, nightWorn = 30) else d }
        assertEquals(9, Baseline.before(days, 29) { it.nightRate }!!.days)
        assertNull(day(0, DayFacts("", night = 60.0, nightWorn = 59)).nightRate)
    }

    // ---- body signs ----

    @Test fun `a flu shows on the second night and is major on the third`() {
        val flu = nights(30, mapOf(2 to 6.0, 1 to 6.0, 0 to 6.0))
        assertEquals(SignLevel.NONE, level(flu, 3))
        assertEquals("one night says little", SignLevel.NONE, level(flu, 2))
        assertEquals(SignLevel.MINOR, level(flu, 1))
        assertEquals(SignLevel.MAJOR, level(flu, 0))
    }

    @Test fun `a hard workout alone gives no signs`() {
        val days = nights(30, mapOf(3 to 7.0)) { ago, d -> if (ago == 4) d.copy(load = 250.0) else d }
        (0..4).forEach { assertEquals("$it days ago", SignLevel.NONE, level(days, it)) }
    }

    @Test fun `a second value that is clearly different makes them major`() {
        val sick = mapOf(1 to 6.0, 0 to 6.0)
        assertEquals(SignLevel.MINOR, level(nights(30, sick)))
        assertEquals("much longer sleep", SignLevel.MAJOR, level(nights(30, sick) { ago, d -> if (ago == 0) d.copy(sleepMin = 600) else d }))
        assertEquals("hardly any steps", SignLevel.MAJOR, level(nights(30, sick) { ago, d -> if (ago == 1) d.copy(steps = 1500) else d }))
        assertEquals("low oxygen", SignLevel.MAJOR, level(nights(30, sick) { ago, d -> d.copy(spo2 = if (ago == 0) 93 else 97) }))
        assertEquals("without a fast heart it is no sign", SignLevel.NONE, level(nights(30) { ago, d -> if (ago == 0) d.copy(sleepMin = 600) else d }))
    }

    @Test fun `one missing night is bridged, two are not`() {
        val gap = nights(30, mapOf(2 to 6.0, 0 to 6.0)).filter { it.date != today.minusDays(1) }
        assertEquals(SignLevel.MAJOR, level(gap))
        val two = nights(30, mapOf(3 to 6.0, 0 to 6.0)).filter { it.date != today.minusDays(1) && it.date != today.minusDays(2) }
        assertNull(level(two))
        assertNull("no night this morning", level(nights().dropLast(1) + day(0)))
    }

    @Test fun `in the first week it only learns`() {
        val s = nights(5).let { Signs.of(it, it.lastIndex) }
        assertNull(s.level)
        assertNull(s.usual)
        assertEquals(2, s.nights)
        assertNotNull(level(nights(10)))
    }

    @Test fun `restless nights rarely give major signs`() {
        val found = (1..20).map { seed ->
            val r = java.util.Random(seed.toLong())
            val days = nights(90) { _, d -> d.copy(night = 56 + r.nextGaussian() * 3) }
            val with = days.mapIndexed { i, d -> d.copy(signs = Signs.of(days, i).level?.ordinal) }
            Signs.episodes(with, none, zone, 60)
        }
        val major = found.map { l -> l.count { it.level == SignLevel.MAJOR } }.average()
        val all = found.map { it.size }.average()
        assertTrue("$major major in 60 days", major <= 0.7)
        assertTrue("$all in 60 days", all <= 2.0)
    }

    @Test fun `known reasons are named and the signs stay`() {
        val days = nights(30, mapOf(1 to 6.0, 0 to 6.0)) { ago, d -> if (ago == 1) d.copy(load = 200.0) else d }
        val logs = Logs(listOf(LogEntry(LogKind.HABIT, ms(today.minusDays(1), 21), 1.0, text = "Alcohol"), LogEntry(LogKind.HABIT, ms(today.minusDays(1), 22), 0.0, text = "Late meal")))
        assertEquals(SignLevel.MINOR, level(days))
        assertEquals(listOf("Hard training in the last two days", "\"Alcohol\" in your journal"), Signs.causes(days, days.lastIndex, logs, zone, emptyList()))
    }

    // ---- rest mode ----

    private fun rest(vararg e: Pair<Int, Boolean>) = Logs(e.map { (ago, on) -> LogEntry(LogKind.REST, ms(today.minusDays(ago.toLong()), 9), if (on) 1.0 else 0.0) }.sortedBy { it.time })

    @Test fun `rest mode marks its days`() {
        assertEquals((2..5).map { today.minusDays(it.toLong()) }.toSet(), RestMode.days(rest(5 to true, 1 to false), today, zone))
        assertTrue(RestMode.on(rest(5 to true), today, zone))
        assertFalse("over since this morning", RestMode.on(rest(5 to true, 0 to false), today, zone))
        assertFalse(RestMode.on(none, today, zone))
        assertTrue("ended without a beginning", RestMode.days(rest(3 to false), today, zone).isEmpty())
    }

    @Test fun `it asks to end after two normal nights`() {
        fun ask(extra: Map<Int, Double>) = RestMode.of(nights(30, extra) { ago, d -> if (ago <= 4) d.copy(ill = true) else d }, rest(4 to true), today, zone).ask
        assertTrue(ask(mapOf(4 to 9.0, 3 to 9.0, 2 to 8.0)))
        assertFalse(ask(mapOf(4 to 9.0, 3 to 9.0, 2 to 8.0, 1 to 7.0)))
        assertFalse(RestMode.of(nights(), none, today, zone).ask)
    }

    @Test fun `it counts how often signs came first`() {
        val days = nights(60) { ago, d -> d.copy(signs = if (ago == 32) 1 else 0) }
        val r = RestMode.of(days, rest(30 to true, 25 to false, 10 to true, 6 to false), today, zone)
        assertEquals(2, r.times)
        assertEquals(1, r.signsFirst)
        assertFalse(r.on)
    }

    @Test fun `being ill doesn't break a streak`() {
        val days = nights(20) { ago, d -> if (ago in 3..6) d.copy(steps = 500, ill = true) else d }
        assertEquals(16, Progress.streak("s", days, today) { it.steps >= 8000 }.now)
        val lazy = nights(20) { ago, d -> if (ago in 3..6) d.copy(steps = 500) else d }
        assertEquals(3, Progress.streak("s", lazy, today) { it.steps >= 8000 }.now)
    }

    @Test fun `nobody is told to move while resting`() {
        val at = today.atTime(14, 52).atZone(zone)
        assertTrue(NudgeRules.moveDue(at, 20, true, false, null))
        assertFalse(NudgeRules.moveDue(at, 20, true, false, null, resting = true))
    }

    // ---- regular sleep ----

    private fun sleep(end: LocalDate, from: Int, minutes: Int) = ms(end.minusDays(1), 18).let { it + from * 60_000L }.let { a ->
        Reading("n-$end", ReadingType.SLEEP, a, minutes / 60.0, endTime = a + minutes * 60_000L, segments = listOf(SleepSegment(a, a + minutes * 60_000L, SleepStage.LIGHT)))
    }

    private fun pulse(days: Int) = (0 until days * 144).map { ms(today.minusDays(days.toLong()), 12) + it * 600_000L }

    @Test fun `the same times every day are 100, no pattern is about 0`() {
        val end = ms(today, 7)
        val same = (0..15).map { sleep(today.minusDays(it.toLong()), 300, 480) }
        assertEquals(100, SleepRegularity.of(same, pulse(16), end)!!.index)
        assertEquals("Very regular", SleepRegularity.of(same, pulse(16), end)!!.word)

        // Asleep a third of the time, in pieces of an hour at any time of the day.
        val random = (1..12).map { seed ->
            val r = Random(seed)
            val pieces = (0 until 16 * 24).filter { r.nextInt(3) == 0 }.map { h -> val a = ms(today.minusDays(16), 7) + h * hour; Reading("p$h", ReadingType.SLEEP, a, 1.0, endTime = a + hour) }
            SleepRegularity.of(pieces, pulse(16), end)!!.index
        }.average()
        // Two independent days still agree by chance: asleep both times 1/9, awake both times 4/9.
        assertEquals(200 * 5 / 9.0 - 100, random, 6.0)

        val shifts = (0..15).map { sleep(today.minusDays(it.toLong()), if (it % 2 == 0) 300 else 480, 480) }
        assertTrue(SleepRegularity.of(shifts, pulse(16), end)!!.index < SleepRegularity.LOW)
    }

    @Test fun `it needs a week, by day too`() {
        val end = ms(today, 7)
        val same = (0..15).map { sleep(today.minusDays(it.toLong()), 300, 480) }
        assertNull(SleepRegularity.of(same.take(4), pulse(4), end))
        assertEquals(4, SleepRegularity.compare(same.take(4), pulse(4), end).days)
        assertNull("only worn in bed it would look perfect", SleepRegularity.of(same, pulse(16).filter { t -> same.any { t in it.time..it.endTime!! } }, end))
        assertNull(SleepRegularity.of(emptyList(), emptyList(), end))
    }

    @Test fun `the picture has a row for each day`() {
        val rows = SleepRegularity.picture((0..15).map { sleep(today.minusDays(it.toLong()), 300, 480) }, pulse(16), today, zone)
        assertEquals(14, rows.size)
        assertEquals(today, rows.last().day)
        assertEquals(listOf(300..780), rows[5].asleep)
        assertEquals(listOf(0..1440), rows[5].worn)
    }

    @Test fun `free days are compared with workdays`() {
        fun d(free: Int, weekend: Int) = nights(28) { ago, d -> (if (free and (1 shl (today.minusDays(ago.toLong()).dayOfWeek.value - 1)) != 0) weekend else 0).let { d.copy(bedMin = 300 + it, wakeMin = 780 + it) } }
        assertEquals(90, SleepRegularity.shift(d(0b1100000, 90), 0b1100000))
        assertEquals("Friday and Saturday", 60, SleepRegularity.shift(d(0b0110000, 60), 0b0110000))
        assertEquals(0, SleepRegularity.shift(d(0b1100000, 0), 0b1100000))
        assertNull(SleepRegularity.shift(nights(28), 0b1100000))
        assertNull("no free days at all", SleepRegularity.shift(d(0, 0), 0))
    }

    @Test fun `the shape of a night`() {
        val a = ms(today, 0)
        fun samples(f: (Int) -> Double) = (0 until 48).map { a + it * 600_000L to f(it) }
        val late = NightShape.of(samples { if (it < 18) 64.0 else if (it in 36..38) 52.0 else 56.0 }, a, a + 8 * hour)!!
        assertEquals(64.0, late.first, 0.01)
        assertEquals("In the second half of the night", late.lowWord)
        assertTrue(late.meaning(emptyList()).contains("After 5 nights"))
        val calm = NightShape.of(samples { if (it in 12..14) 52.0 else 56.0 }, a, a + 8 * hour)!!
        assertTrue(late.meaning(List(6) { calm }).contains("longer to settle"))
        assertTrue(calm.meaning(List(6) { calm }).contains("usual for you"))
        assertNull("too short", NightShape.of(samples { 56.0 }, a, a + 4 * hour))
        assertNull("too few samples", NightShape.of(samples { 56.0 }.filterIndexed { i, _ -> i % 4 == 0 }, a, a + 8 * hour))
    }

    // ---- headlines ----

    private fun of(days: List<DayFacts>) = Headlines.of(days, emptyList(), emptyList(), emptyList(), null).associateBy { it.id }

    @Test fun `a seen headline stays for the day and then keeps quiet for three`() {
        val h = listOf(Headline("a", "sleep", "", "plan", 0.9, true), Headline("b", "sleep", "", "plan", 0.8, true), Headline("c", "steps", "", "move", 0.2, true))
        fun ids(seen: Map<String, String>, ahead: Long = 0) = Headlines.pick(h, seen, today.plusDays(ahead)).map { it.id }
        assertEquals("one for each topic", listOf("a", "c"), ids(emptyMap()))
        val seen = mapOf("a" to today.toString(), "c" to today.toString())
        assertEquals(listOf("a", "c"), ids(seen))
        (1L..3L).forEach { assertEquals(listOf("b"), ids(seen, it)) }
        assertEquals(listOf("a", "c"), ids(seen, 4))
        assertEquals("never more than three", 3, Headlines.pick((1..9).map { Headline("$it", "$it", "", "", 0.5, null) }, emptyMap(), today).size)
    }

    @Test fun `ordinary days give no records`() {
        val h = of(nights(60) { ago, d -> d.copy(restingHr = 60 + ago % 4, steps = 8000 + ago % 5 * 100, sleepMin = 440 + ago % 6 * 5) })
        assertTrue(h.keys.toString(), h.isEmpty())
    }

    @Test fun `a record counts the days since it was last like that`() {
        val h = of(nights(60) { ago, d -> d.copy(restingHr = if (ago == 0 || ago == 40) 55 else 60 + ago % 4, steps = if (ago == 1) 15_000 else 8000 + ago % 5 * 100) })
        assertEquals("Your resting heart rate is the lowest in 40 days: 55 bpm.", h.getValue("rest-low").text)
        assertEquals("15,000 steps yesterday, the most in 58 days.", h.getValue("steps-most").text)
        assertTrue(h.values.all { it.weight in 0.0..1.0 })
        assertNull("two weeks are needed", of(nights(9) { ago, d -> d.copy(restingHr = if (ago == 0) 50 else 60) })["rest-low"])
    }

    @Test fun `weekdays and weeks need to be clearly different`() {
        val busy = nights(84) { ago, d -> d.copy(steps = (if (ago % 7 == 0) 11_000 else 8000) + ago % 5 * 200) }
        assertTrue(of(busy).getValue("weekday-3").text.endsWith("more on Wednesdays than on other days."))
        val better = nights(40) { ago, d -> d.copy(sleepMin = (if (ago < 7) 480 else 420) + ago % 4 * 10) }
        assertTrue(of(better).getValue("sleep-week").good == true)
        val r = Random(3)
        assertNull("only noise", of(nights(84) { _, d -> d.copy(steps = r.nextInt(5000, 11_000)) })["weekday-3"])
    }

    // ---- all together ----

    private fun build(days: Int, extra: Map<Int, Double> = emptyMap(), logs: Logs = none): Insights {
        val out = mutableListOf<Reading>()
        repeat(days) { n ->
            val d = today.minusDays(n.toLong())
            out += sleep(d, 300, 480)
            repeat(144) { i ->
                val t = ms(d, 0) + i * 600_000L
                val h = i / 6
                val night = if (h < 7) extra[n] else if (h == 23) extra[n - 1] else null
                out += Reading("h$n-$i", ReadingType.HEART_RATE, t, (if (h < 7 || h == 23) 54.0 + n % 3 else 74.0) + (night ?: 0.0))
                if (h in 9..20) out += Reading("s$n-$i", ReadingType.STEPS, t, 110.0, endTime = t + 600_000L)
            }
        }
        val now = ms(today, 9)
        return InsightsBuilder().build(Readings(out.filter { it.time <= now }.sortedBy { it.time }), logs, emptyMap(), Goals(Body(30, Sex.MALE, 175f, 70f)), null, now, zone)
    }

    @Test fun `from readings to an ordinary morning`() {
        val x = build(35)
        assertEquals(SignLevel.NONE, x.signs.level)
        assertEquals(100, x.regular!!.index)
        assertEquals(100, x.days[x.days.size - 2].worn)
        assertEquals(100, x.today.nightWorn)
        assertEquals(300, x.today.bedMin)
        assertNotNull(x.today.nightLowPart)
        assertFalse(x.readiness!!.held)
        assertTrue(x.readiness!!.day >= DayWord.STEADY)
        assertTrue(x.headlines.any { it.id == "beds" })
        assertTrue(x.focus.tips.size <= 3)
    }

    @Test fun `from readings to major signs, and rest mode on top`() {
        val flu = mapOf(2 to 8.0, 1 to 8.0, 0 to 8.0)
        val x = build(35, flu)
        assertEquals(SignLevel.MAJOR, x.signs.level)
        assertEquals("Rest today", x.focus.title)
        assertTrue(x.focus.text, x.focus.text.startsWith("Your heart beat 7 faster than usual, 3 nights in a row."))
        assertEquals(DayWord.REST, x.readiness!!.day)
        assertEquals(SignLevel.MAJOR.ordinal, x.today.signs)
        assertEquals(1, Signs.episodes(x.days, none, zone, 60).size)

        val ill = build(35, flu, rest(0 to true))
        assertTrue(ill.restMode.on && ill.today.ill)
        assertEquals("Rest", ill.focus.title)
        assertTrue("no step goal while ill", ill.focus.tips.none { it.page == "move" || it.page == "load" })
        assertEquals("the signs were there first", 1, ill.restMode.signsFirst)
    }

    // ---- the watch's battery and the morning notice ----

    @Test fun `it says in the evening when the battery won't last`() {
        fun now(h: Int, m: Int = 0) = today.atTime(h, m).atZone(zone)
        assertTrue(ReminderRules.chargeNow(12, 1.0, now(21), 7 * 60, 480))
        assertFalse(ReminderRules.chargeNow(40, 1.0, now(21), 7 * 60, 480))
        assertTrue("a watch that uses more", ReminderRules.chargeNow(40, 4.0, now(21), 7 * 60, 480))
        assertFalse("not in the afternoon", ReminderRules.chargeNow(12, 1.0, now(15), 7 * 60, 480))
        assertFalse("not in the middle of the night", ReminderRules.chargeNow(5, 1.0, now(2), 7 * 60, 480))
        assertTrue("the bedtime reminder may come a little late", ReminderRules.chargeNow(5, 1.0, now(23, 20), 7 * 60, 480))
    }

    @Test fun `how fast the battery drains is learned from the last charge`() {
        val full = ReminderRules.mark(null, 100, false, 0)
        assertEquals(full, ReminderRules.mark(full, 80, false, 20 * hour))
        assertEquals("charged again", ReminderRules.BatteryMark(90, 30 * hour), ReminderRules.mark(full, 90, true, 30 * hour))
        assertEquals(1.25, ReminderRules.drain(full, 70, 24 * hour), 1e-9)
        assertEquals("too early to tell", 1.0, ReminderRules.drain(full, 80, 5 * hour), 0.0)
        assertEquals(1.0, ReminderRules.drain(null, 80, 5 * hour), 0.0)
    }

    @Test fun `major signs are told, minor ones only on request`() {
        assertTrue(ReminderRules.tellSigns(SignLevel.MAJOR, resting = false, major = true, minor = false))
        assertFalse(ReminderRules.tellSigns(SignLevel.MINOR, resting = false, major = true, minor = false))
        assertTrue(ReminderRules.tellSigns(SignLevel.MINOR, resting = false, major = true, minor = true))
        assertFalse(ReminderRules.tellSigns(SignLevel.MAJOR, resting = false, major = false, minor = true))
        assertFalse("somebody who rests knows it", ReminderRules.tellSigns(SignLevel.MAJOR, resting = true, major = true, minor = true))
        listOf(SignLevel.NONE, null).forEach { assertFalse(ReminderRules.tellSigns(it, resting = false, major = true, minor = true)) }
    }
}
