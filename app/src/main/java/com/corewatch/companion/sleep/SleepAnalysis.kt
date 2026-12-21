package com.corewatch.companion.sleep

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.SleepSegment
import com.corewatch.companion.data.SleepStage
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Personal details the report uses. 0 means "not set". */
data class Profile(val age: Int, val heightCm: Float, val weightKg: Float) {
    val bmi: Double? get() = if (heightCm > 0 && weightKg > 0) weightKg / Math.pow(heightCm / 100.0, 2.0) else null
    val isSet: Boolean get() = age > 0 || heightCm > 0 || weightKg > 0

    val bmiCategory: String? get() = bmi?.let {
        when {
            it < 18.5 -> "underweight"
            it < 25 -> "a healthy weight"
            it < 30 -> "overweight"
            else -> "in the obese range"
        }
    }

    /** Hours of sleep recommended for this age (AASM / Sleep Research Society consensus, NSF ranges). */
    val sleepRange: ClosedFloatingPointRange<Double> get() = when {
        age in 1..13 -> 9.0..11.0
        age in 14..17 -> 8.0..10.0
        age >= 65 -> 7.0..8.0
        else -> 7.0..9.0
    }
}

enum class Verdict { GOOD, OK, POOR }

class Factor(
    val name: String,
    val points: Double,
    val max: Double,
    val value: String,
    val target: String,
    val verdict: Verdict,
    val explain: String,
)

/** One night in the 7-night trend. [bedMin] is minutes after 18:00. */
class NightPoint(val end: Long, val asleepMin: Int, val bedMin: Int, val score: Int, val current: Boolean)

class SleepReport(
    val night: Reading,
    val title: String,
    val headline: String,
    val summary: String,
    val score: Int,
    val start: Long,
    val end: Long,
    val inBedMin: Int,
    val asleepMin: Int,
    val awakeMin: Int,
    val efficiency: Int,
    val latencyMin: Int?,
    val awakenings: Int?,
    val deepMin: Int,
    val lightMin: Int,
    val remMin: Int,
    val hasStages: Boolean,
    val segments: List<SleepSegment>,
    val factors: List<Factor>,
    val wentWell: List<String>,
    val improve: List<String>,
    val nightHrAvg: Int?,
    val nightHrMin: Int?,
    val hrDipPct: Int?,
    val spo2Avg: Int?,
    val spo2Min: Int?,
    val recentNights: Int,
    val recentAvgAsleepMin: Int?,
    val bedtimeShiftMin: Int?,
    val range: ClosedFloatingPointRange<Double>,
    val debtMin: Int,
    val yourNotes: List<String>,
    /** Last nights (oldest first, ending with this one), for the trend chart. Empty for a single night. */
    val history: List<NightPoint>,
    val weekDebtMin: Int,
    val patterns: List<String>,
)

object SleepAnalysis {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    /** Anything shorter than this is a fragment or a nap, not a night. */
    private const val MIN_NIGHT_MIN = 180

    /** Piecewise-linear lookup: [pts] are (x, y) pairs sorted by x. */
    private fun interp(x: Double, vararg pts: Pair<Double, Double>): Double {
        if (x <= pts.first().first) return pts.first().second
        if (x >= pts.last().first) return pts.last().second
        for (i in 0 until pts.size - 1) {
            val (x0, y0) = pts[i]; val (x1, y1) = pts[i + 1]
            if (x in x0..x1) return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
        }
        return pts.last().second
    }

    fun hm(min: Int) = if (min < 60) "$min min" else "${min / 60} h %02d min".format(min % 60)

    fun clock(ms: Long): String {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        return clockOfMinutes(t.hour * 60 + t.minute)
    }

    fun clockOfMinutes(minOfDay: Int): String {
        val m = ((minOfDay % 1440) + 1440) % 1440
        val h = m / 60
        return "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m % 60, if (h < 12) "AM" else "PM")
    }

    /** Minutes after 18:00, so bedtimes either side of midnight compare sensibly. */
    fun bedMinutes(ms: Long): Int {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        return ((t.hour * 60 + t.minute) - 18 * 60 + 1440) % 1440
    }

    private fun wakeMinutes(ms: Long): Int {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        return t.hour * 60 + t.minute
    }

    private fun sd(v: List<Int>): Double {
        if (v.size < 2) return 0.0
        val m = v.average()
        return sqrt(v.sumOf { (it - m) * (it - m) } / v.size)
    }

    private fun isNight(r: Reading) = r.type == ReadingType.SLEEP && !r.isNap && r.value * 60 >= MIN_NIGHT_MIN

    /** The newest real night (not a nap, not a short fragment) in [all]; falls back to the newest non-nap session. */
    fun lastNight(all: List<Reading>): Reading? =
        all.filter { isNight(it) }.maxByOrNull { it.time }
            ?: all.filter { it.type == ReadingType.SLEEP && !it.isNap }.maxByOrNull { it.time }

    fun analyse(all: List<Reading>, profile: Profile, goalMin: Int, forNight: Reading? = null): SleepReport? {
        val night = forNight ?: lastNight(all) ?: return null
        val nights = all.filter { isNight(it) && it.time <= night.time }.sortedBy { it.time }.takeLast(7)
        val history = nights.map { n ->
            val r = build(all, profile, goalMin, n, withHistory = false)
            NightPoint(r.end, r.asleepMin, bedMinutes(r.start), r.score, n.id == night.id)
        }
        return build(all, profile, goalMin, night, withHistory = true, history = history)
    }

    private fun stagePct(n: Reading): Pair<Double, Double>? {
        val s = n.segments.orEmpty()
        val d = s.filter { it.stage == SleepStage.DEEP }.sumOf { it.minutes }
        val l = s.filter { it.stage == SleepStage.LIGHT }.sumOf { it.minutes }
        val r = s.filter { it.stage == SleepStage.REM }.sumOf { it.minutes }
        val t = d + l + r
        return if (t <= 0) null else d * 100.0 / t to r * 100.0 / t
    }

    private fun nightHr(all: List<Reading>, n: Reading): List<Double> {
        val s = n.segments.orEmpty()
        val a = s.minOfOrNull { it.start } ?: n.time
        val b = s.maxOfOrNull { it.end } ?: (n.endTime ?: n.time)
        return all.filter { it.type == ReadingType.HEART_RATE && it.time in a..b && it.value > 30 }.map { it.value }
    }

    private fun build(
        all: List<Reading>, profile: Profile, goalMin: Int, night: Reading,
        withHistory: Boolean, history: List<NightPoint> = emptyList(),
    ): SleepReport {
        val segs = night.segments.orEmpty().filter { it.stage != SleepStage.NAP }.sortedBy { it.start }
        val hasStages = segs.any { it.stage == SleepStage.DEEP || it.stage == SleepStage.LIGHT || it.stage == SleepStage.REM }

        val start = segs.minOfOrNull { it.start } ?: night.time
        val end = segs.maxOfOrNull { it.end } ?: (night.endTime ?: (night.time + (night.value * 3_600_000).toLong()))
        val inBed = ((end - start) / 60_000).toInt().coerceAtLeast(1)

        val deep = segs.filter { it.stage == SleepStage.DEEP }.sumOf { it.minutes }.toInt()
        val light = segs.filter { it.stage == SleepStage.LIGHT }.sumOf { it.minutes }.toInt()
        val rem = segs.filter { it.stage == SleepStage.REM }.sumOf { it.minutes }.toInt()
        val awakeSegs = segs.filter { it.stage == SleepStage.AWAKE }.sumOf { it.minutes }.toInt()
        val asleep = if (hasStages) deep + light + rem else (night.value * 60).roundToInt()
        val awake = if (hasStages) awakeSegs else (inBed - asleep).coerceAtLeast(0)
        val efficiency = (asleep * 100.0 / (asleep + awake).coerceAtLeast(1)).roundToInt().coerceAtMost(100)

        var latency: Int? = null
        var awakenings: Int? = null
        if (hasStages) {
            val firstSleep = segs.indexOfFirst { it.stage != SleepStage.AWAKE }
            val lastSleep = segs.indexOfLast { it.stage != SleepStage.AWAKE }
            latency = segs.take(firstSleep.coerceAtLeast(0)).sumOf { it.minutes }.toInt()
            awakenings = segs.withIndex().count { (i, s) -> s.stage == SleepStage.AWAKE && i > firstSleep && i < lastSleep && s.minutes >= 2 }
        }

        val range = profile.sleepRange
        val debt = (goalMin - asleep).coerceAtLeast(0)

        // The nights before this one (real nights only), newest first, up to a week.
        val prior = all.filter { isNight(it) && it.time < night.time }.sortedByDescending { it.time }.take(7)

        // Night-time heart rate and oxygen.
        val hrNight = nightHr(all, night)
        val hrDay = all.filter { it.type == ReadingType.HEART_RATE && it.time in (start - 14 * 3_600_000)..start && it.value > 30 }.map { it.value }
        val nightHrAvg = hrNight.takeIf { it.size >= 5 }?.average()
        val nightHrMin = hrNight.takeIf { it.size >= 5 }?.min()
        val dip = if (nightHrAvg != null && hrDay.size >= 5) (hrDay.average() - nightHrAvg) / hrDay.average() * 100 else null
        val priorHr = prior.mapNotNull { p -> nightHr(all, p).takeIf { it.size >= 5 }?.average() }
        val hrBaseline = priorHr.takeIf { it.size >= 3 }?.average()
        val spo = all.filter { it.type == ReadingType.SPO2 && it.time in (start - 30 * 60_000)..end && it.value > 50 }.map { it.value }
        val spoAvg = spo.takeIf { it.isNotEmpty() }?.average()
        val spoMin = spo.takeIf { it.isNotEmpty() }?.min()

        // Personal baseline for the watch's stage split: wrist watches report a different split to a sleep lab, so a night
        // is judged against the textbook range widened to include what this watch usually says for this person.
        val baseStages = prior.mapNotNull { stagePct(it) }.takeIf { it.size >= 3 }
        val usualDeep = baseStages?.map { it.first }?.average()
        val usualRem = baseStages?.map { it.second }?.average()

        // ---------------------------------------------------------------- scoring
        val factors = mutableListOf<Factor>()
        fun verdict(p: Double, m: Double) = when { p >= m * 0.8 -> Verdict.GOOD; p >= m * 0.5 -> Verdict.OK; else -> Verdict.POOR }

        // Duration (30)
        run {
            val h = asleep / 60.0
            val p = when {
                h in range -> 30.0
                h < range.start -> (30.0 - 30.0 * (range.start - h) / 3.0).coerceAtLeast(0.0)
                else -> (30.0 - 8.0 * (h - range.endInclusive)).coerceAtLeast(14.0)
            }
            val why = when {
                h in range -> "You slept inside the ${fmtRange(range)} h that experts recommend for your age. This is the single biggest driver of how rested you feel."
                h < range.start -> "That is ${hm(((range.start - h) * 60).roundToInt())} under the lowest recommended amount. Short sleep is linked to poorer attention, mood, appetite control and recovery."
                else -> "That is more than the usual range. An occasional long night is fine (often catching up on a debt); regularly sleeping this long can hint at poor sleep quality."
            }
            factors += Factor("Sleep duration", p, 30.0, hm(asleep), "${fmtRange(range)} h", verdict(p, 30.0), why)
        }
        // Efficiency (15)
        run {
            val p = interp(efficiency.toDouble(), 50.0 to 0.0, 75.0 to 6.0, 85.0 to 12.0, 90.0 to 15.0)
            val why = when {
                efficiency >= 90 -> "Almost all the time you spent in bed was real sleep. That is the sign of a consolidated night."
                efficiency >= 85 -> "This is the accepted threshold for good sleep efficiency (85% or more)."
                else -> "You were awake for ${hm(awake)} while in bed. Below 85% usually means trouble falling asleep, long night wakings, or spending too long in bed."
            }
            factors += Factor("Sleep efficiency", p, 15.0, "$efficiency%", "85% or more", verdict(p, 15.0), why)
        }
        // Regularity (15): how steady bed and wake times are over the last nights, this one included.
        val window = (listOf(night) + prior).take(7)
        var bedSd: Double? = null
        var usualBed: Int? = null
        if (window.size >= 3) {
            val beds = window.map { bedMinutes(it.segments?.minOfOrNull { s -> s.start } ?: it.time) }
            val wakes = window.map { wakeMinutes(it.segments?.maxOfOrNull { s -> s.end } ?: (it.endTime ?: it.time)) }
            val bSd = sd(beds); val wSd = sd(wakes)
            bedSd = bSd
            usualBed = (beds.average().roundToInt() + 18 * 60) % 1440
            val spread = (bSd + wSd) / 2
            val p = interp(spread, 30.0 to 15.0, 60.0 to 10.0, 90.0 to 5.0, 150.0 to 0.0)
            val earliest = beds.min(); val latest = beds.max()
            factors += Factor(
                "Sleep regularity", p, 15.0, "bedtime varies ±${bSd.roundToInt()} min", "within ±30 min", verdict(p, 15.0),
                if (spread <= 30) "Your bed and wake times were steady over the last ${window.size} nights. A steady schedule is linked to better sleep and health."
                else "Over the last ${window.size} nights you went to bed anywhere from ${clockOfMinutes(earliest + 18 * 60)} to ${clockOfMinutes(latest + 18 * 60)}. " +
                    "An irregular schedule is like constant jet lag: it lowers sleep quality even when the hours add up. Steadiness matters as much as length.",
            )
        }
        if (hasStages) {
            val total = asleep.coerceAtLeast(1)
            val deepPct = deep * 100.0 / total
            val remPct = rem * 100.0 / total
            val (dLo0, dHi0) = when { profile.age >= 65 -> 8.0 to 18.0; profile.age >= 40 -> 10.0 to 20.0; else -> 13.0 to 23.0 }
            val dLo = if (usualDeep != null) minOf(dLo0, usualDeep * 0.7) else dLo0
            val dHi = if (usualDeep != null) maxOf(dHi0, usualDeep * 1.3) else dHi0
            val pd = when { deepPct in dLo..dHi -> 8.0; deepPct < dLo -> 8.0 * deepPct / dLo; else -> 6.0 }
            val deepNote = if (usualDeep != null)
                " This watch usually reports ${usualDeep.roundToInt()}% deep for you (average of ${baseStages!!.size} nights), well above the textbook range, so tonight is compared with your own normal."
            else ""
            factors += Factor(
                "Deep sleep", pd, 8.0, "${deepPct.roundToInt()}% · ${hm(deep)}",
                if (usualDeep != null) "around your usual ${usualDeep.roundToInt()}%" else "${dLo0.roundToInt()}–${dHi0.roundToInt()}%", verdict(pd, 8.0),
                when {
                    deepPct < dLo -> "Deep sleep is when the body repairs muscle and the immune system resets. Yours was lighter than usual. Alcohol, late meals, noise, heat and stress all cut it."
                    deepPct > 35.0 && usualDeep == null -> "Unusually high. Wrist watches estimate stages from movement and heart rate and often over-count deep sleep, so treat this split as a rough guide."
                    deepPct > dHi -> "More deep sleep than usual. This often follows a hard day or a short previous night."
                    else -> "A healthy share of deep, restorative sleep, which is mostly made in the first half of the night."
                } + deepNote,
            )
            val rLo = if (usualRem != null) minOf(18.0, usualRem * 0.7) else 18.0
            val pr = when { remPct in rLo..28.0 -> 8.0; remPct < rLo -> 8.0 * remPct / rLo; else -> 6.5 }
            val remNote = if (usualRem != null)
                " This watch usually reports only ${usualRem.roundToInt()}% REM for you (textbook is 20–25%), so tonight is compared with your own normal."
            else ""
            factors += Factor(
                "REM sleep", pr, 8.0, "${remPct.roundToInt()}% · ${hm(rem)}",
                if (usualRem != null) "around your usual ${usualRem.roundToInt()}%" else "20–25%", verdict(pr, 8.0),
                when {
                    remPct < rLo -> "REM is the dreaming stage that supports memory and mood. It is packed into the last hours of sleep, so waking early or alcohol the evening before reduces it."
                    remPct > 28.0 -> "A lot of REM. Often a rebound after missed REM, or due to stress or some medicines."
                    else -> "REM sleep is in your normal range. It supports memory and emotional balance."
                } + remNote,
            )
            val aw = awakenings ?: 0
            val lat = latency ?: 0
            val penalty = ((aw - 1).coerceAtLeast(0) * 1.0).coerceAtMost(5.0) + interp(lat.toDouble(), 20.0 to 0.0, 45.0 to 5.0)
            val pc = (10.0 - penalty).coerceAtLeast(0.0)
            factors += Factor(
                "Continuity", pc, 10.0, "$aw waking${if (aw == 1) "" else "s"} · fell asleep in $lat min", "0–1 wakings, under 20 min to fall asleep", verdict(pc, 10.0),
                when {
                    pc >= 8 -> "You fell asleep quickly and stayed asleep. That is what good sleep looks like."
                    lat > 20 && aw > 1 -> "It took a while to fall asleep and the night was broken up. Racing thoughts, light, noise, caffeine or screen use before bed are the usual causes."
                    lat > 20 -> "It took you more than 20 minutes to fall asleep. A calmer wind-down and a cooler, darker room usually shorten this."
                    else -> "You woke more than once during the night. Noise, light, a warm room, alcohol or needing the toilet are common causes."
                },
            )
        }
        // Night heart rate (7): the drop from daytime, and how it compares with your other nights.
        if (nightHrAvg != null) {
            val dipPts = if (dip != null) interp(dip, -5.0 to 0.0, 0.0 to 2.0, 10.0 to 4.0) else 3.0
            val basePts = if (hrBaseline != null) interp(nightHrAvg - hrBaseline, 0.0 to 3.0, 5.0 to 1.5, 10.0 to 0.0) else 2.2
            val p = dipPts + basePts
            val parts = mutableListOf<String>()
            if (dip != null) parts += if (dip >= 10) "It fell well below your daytime level, a sign your body relaxed." else "It did not drop much from your daytime level, which can come from late meals, alcohol, stress, illness, heat or a late hard workout."
            if (hrBaseline != null) {
                val d = (nightHrAvg - hrBaseline).roundToInt()
                parts += when {
                    d >= 5 -> "It was $d bpm above your usual night average of ${hrBaseline.roundToInt()} bpm, a sign you were not fully recovered or were stressed."
                    d <= -3 -> "It was ${-d} bpm below your usual ${hrBaseline.roundToInt()} bpm, a sign of good recovery."
                    else -> "That is in line with your usual ${hrBaseline.roundToInt()} bpm."
                }
            }
            if (parts.isEmpty()) parts += "Not enough daytime or earlier readings to compare. Your lowest night-time rate is a good proxy for your resting heart rate."
            factors += Factor(
                "Night heart rate", p, 7.0,
                "avg ${nightHrAvg.roundToInt()} bpm · low ${nightHrMin!!.roundToInt()}" + (dip?.let { " · ${it.roundToInt()}% below day" } ?: ""),
                if (hrBaseline != null) "near your usual ${hrBaseline.roundToInt()} bpm" else "5–20% below daytime", verdict(p, 7.0), parts.joinToString(" "),
            )
        }
        if (spoMin != null) {
            val p = interp(spoMin, 88.0 to 0.0, 90.0 to 2.0, 92.0 to 4.5, 95.0 to 7.0)
            factors += Factor(
                "Blood oxygen", p, 7.0, "low ${spoMin.roundToInt()}% · avg ${spoAvg!!.roundToInt()}%", "95% or more",
                verdict(p, 7.0),
                when {
                    spoMin >= 94 -> "Oxygen stayed in the normal range overnight."
                    spoMin >= 90 -> "A small dip. Wrist sensors are less accurate in sleep, but repeated dips are worth watching."
                    else -> "Oxygen dipped under 90%. A wrist watch can read low if it is loose or you lie on it, but if this repeats, together with snoring or tiredness, mention it to a doctor (sleep apnoea is a possible cause)."
                },
            )
        }

        val maxTotal = factors.sumOf { it.max }
        val score = (factors.sumOf { it.points } / maxTotal * 100).roundToInt().coerceIn(0, 100)

        // ---------------------------------------------------------------- context
        val recentAvg = prior.takeIf { it.isNotEmpty() }?.map { it.value * 60 }?.average()?.roundToInt()
        val shift = prior.takeIf { it.size >= 2 }?.let { p ->
            bedMinutes(start) - p.map { bedMinutes(it.segments?.minOfOrNull { s -> s.start } ?: it.time) }.average().roundToInt()
        }

        val dayStart = Instant.ofEpochMilli(start - 6 * 3_600_000).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val daySteps = all.filter { it.type == ReadingType.STEPS && it.time >= dayStart && it.time < start }.sumOf { it.value }.toInt()
        val lateWorkout = all.firstOrNull {
            it.type == ReadingType.EXERCISE && (it.time + it.value * 60_000) in (start - 3 * 3_600_000).toDouble()..start.toDouble()
        }

        // ---------------------------------------------------------------- patterns across the week
        val patterns = mutableListOf<String>()
        var weekDebt = 0
        if (withHistory && history.size >= 3) {
            val hours = history.map { it.asleepMin }
            val lo = hours.min(); val hi = hours.max()
            weekDebt = hours.sumOf { (goalMin - it).coerceAtLeast(0) }
            if (hi - lo >= 150) patterns += "Your sleep swings from ${hm(lo)} to ${hm(hi)} across these ${history.size} nights (average ${hm(hours.average().roundToInt())}). Short nights followed by long recovery nights feel worse than steady sleep."
            val short = hours.count { it < 390 }
            if (short >= 2) patterns += "$short of your last ${history.size} nights were under 6 h 30 min."
            val usual = history.map { it.bedMin }
            if (usualBed != null && (usualBed % 1440) in 60..360) patterns += "Your usual bedtime is around ${clockOfMinutes(usualBed)}. Late nights are fine if they are steady, but they squeeze the hours you can get before morning."
            if (weekDebt > 120) patterns += "Over these nights you were ${hm(weekDebt)} short of your nightly goal of ${hm(goalMin)}, in total."
            // Do active days lead to better nights? Only said when there is enough to compare.
            val withSteps = history.mapNotNull { h ->
                val s = Instant.ofEpochMilli(h.end - h.asleepMin * 60_000L - 6 * 3_600_000).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
                val steps = all.filter { it.type == ReadingType.STEPS && it.time >= s && it.time < s + 86_400_000 }.sumOf { it.value }
                if (steps > 0) steps to h.score else null
            }
            val active = withSteps.filter { it.first >= 8000 }.map { it.second }
            val quiet = withSteps.filter { it.first < 8000 }.map { it.second }
            if (active.size >= 2 && quiet.size >= 2) {
                val a = active.average().roundToInt(); val q = quiet.average().roundToInt()
                if (abs(a - q) >= 5) patterns += "After days with 8,000+ steps your sleep score averaged $a (${active.size} nights); after quieter days $q (${quiet.size} nights). Only a few nights so far, so treat it as an early hint."
            }
            if (usual.isEmpty()) patterns.clear()
        }

        // ---------------------------------------------------------------- advice
        val well = mutableListOf<String>()
        val improve = mutableListOf<String>()
        for (f in factors) {
            if (f.verdict == Verdict.GOOD) well += "${f.name}: ${f.value}. ${f.explain.substringBefore(". ").trimEnd('.')}."
        }
        val dur = factors.first { it.name == "Sleep duration" }
        if (dur.verdict != Verdict.GOOD) improve += "Aim for at least ${fmtRange(range).substringBefore('–')} hours. Move your bedtime 15 minutes earlier every few nights until you reach it, and keep your wake time fixed."
        factors.firstOrNull { it.name == "Sleep regularity" && it.verdict != Verdict.GOOD }?.let {
            val target = usualBed?.let { u -> " Your recent average is ${clockOfMinutes(u)}; pick a bedtime near it, even for weekends" } ?: " Pick one bedtime"
            improve += "This is the biggest win for you.$target, and keep it within 30 minutes. Set a phone alarm 45 minutes before it as a wind-down reminder. A fixed wake-up time anchors everything else."
        }
        if (efficiency < 85) improve += "Only go to bed when sleepy, and if you are awake for more than about 20 minutes get up, do something calm in dim light and return when drowsy. This trains your bed to mean sleep."
        factors.firstOrNull { it.name == "Deep sleep" && it.verdict != Verdict.GOOD }?.let {
            improve += "To raise deep sleep: finish alcohol and heavy meals at least 3 hours before bed, exercise during the day, and keep the bedroom cool (about 16–19 °C)."
        }
        factors.firstOrNull { it.name == "REM sleep" && it.verdict != Verdict.GOOD }?.let {
            improve += "To protect REM: do not cut the end of the night short, avoid alcohol in the evening, and keep a regular wake-up time."
        }
        factors.firstOrNull { it.name == "Continuity" && it.verdict != Verdict.GOOD }?.let {
            improve += "Reduce night wakings: make the room dark and quiet, stop caffeine after about 2 pm, cut fluids in the last hour, and put your phone away 30–60 minutes before bed."
        }
        factors.firstOrNull { it.name == "Night heart rate" && it.verdict == Verdict.POOR }?.let {
            improve += "A high overnight heart rate points to stress, a late meal, alcohol or a late hard workout. Finish eating 2–3 hours before bed and wind down for 30 minutes."
        }
        factors.firstOrNull { it.name == "Blood oxygen" && it.verdict == Verdict.POOR }?.let {
            improve += "Wear the watch snugly (one finger of space) and try sleeping on your side. If low oxygen readings keep repeating, speak to a doctor."
        }
        if (shift != null && abs(shift) >= 45 && factors.none { it.name == "Sleep regularity" && it.verdict != Verdict.GOOD }) {
            improve += "Your bedtime was ${abs(shift)} minutes ${if (shift > 0) "later" else "earlier"} than your recent average. A steady schedule, even at weekends, is one of the most effective sleep habits."
        }
        if (lateWorkout != null) improve += "You finished a workout less than 3 hours before bed. Hard exercise late can keep heart rate and body temperature up. Try to train earlier, or keep evening sessions gentle."
        if (daySteps in 1..3999) improve += "You only walked about ${"%,d".format(daySteps)} steps that day. More daytime movement and morning daylight help you fall asleep faster and sleep deeper."
        if (improve.isEmpty()) improve += "Nothing stands out. Keep your routine: the same sleep and wake time, a cool dark room, daylight in the morning."

        val notes = mutableListOf<String>()
        notes += "For your age (${if (profile.age > 0) "${profile.age}" else "adult"}) the recommended sleep is ${fmtRange(range)} hours."
        profile.bmi?.let { b ->
            notes += "Your BMI is %.1f, which is ${profile.bmiCategory}.".format(b) +
                if (b >= 30) " A higher body weight raises the chance of snoring and sleep apnoea, so watch your oxygen and night wakings." else ""
        }
        if (!profile.isSet) notes += "Add your age, height and weight so the report can use your own targets."

        // ---------------------------------------------------------------- words
        val title = when {
            score >= 85 -> "A deeply restorative night"
            score >= 70 -> "A good night's sleep"
            score >= 55 -> "An average night with room to improve"
            score >= 40 -> "A restless night"
            else -> "A poor night's sleep"
        }
        fun nm(f: Factor) = if (f.name.startsWith("REM")) f.name else f.name.lowercase()
        val best = factors.maxByOrNull { it.points / it.max }
        val worst = factors.minByOrNull { it.points / it.max }
        val summary = buildString {
            append("You went to bed around ${clock(start)} and woke around ${clock(end)}, ${hm(inBed)} in bed. ")
            append("You were asleep for ${hm(asleep)}")
            append(if (asleep / 60.0 in range) ", within the recommended ${fmtRange(range)} hours. " else if (asleep / 60.0 < range.start) ", which is short of the recommended ${fmtRange(range)} hours. " else ". ")
            append("Efficiency was $efficiency%. ")
            if (hasStages) append("Deep sleep ${hm(deep)}, REM ${hm(rem)}, light ${hm(light)}. ")
            if (best != null && worst != null && best !== worst) {
                append("The best part was ${nm(best)}; the weakest was ${nm(worst)}. ")
            }
            if (debt > 30) append("Against your ${hm(goalMin)} goal you are ${hm(debt)} short.") else append("You met your sleep goal.")
        }

        return SleepReport(
            night, title, "$score / 100", summary, score, start, end, inBed, asleep, awake, efficiency, latency, awakenings,
            deep, light, rem, hasStages, segs, factors, well, improve,
            nightHrAvg?.roundToInt(), nightHrMin?.roundToInt(), dip?.roundToInt(), spoAvg?.roundToInt(), spoMin?.roundToInt(),
            prior.size, recentAvg, shift, range, debt, notes, history, weekDebt, patterns,
        )
    }

    private fun fmtRange(r: ClosedFloatingPointRange<Double>) = "${r.start.toInt()}–${r.endInclusive.toInt()}"
}
