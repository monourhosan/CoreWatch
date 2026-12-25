package com.corewatch.companion.insights

import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Something that changed or stands out, found by comparing with this person's own past. [weight] 0 … 1 says how much it matters. */
class Headline(
    /** The same finding has the same id every day, so it isn't told again and again. */
    val id: String,
    /** Only one headline per topic is shown. */
    val topic: String,
    val text: String,
    val page: String,
    val weight: Double,
    /** null = neither good nor bad. */
    val good: Boolean?,
)

/**
 * Small rules that each offer one sentence. Its weight is how unusual it is × how sure × how new. Good news counts as much as
 * bad news. What to do about it is the coach's part.
 */
object Headlines {
    const val SHOW = 3

    /** A headline that was seen comes back after so many days at the earliest. */
    const val QUIET_DAYS = 3L

    /** The headlines for the front page. [seen] has the day (ISO) on which each id was last on the screen. */
    fun pick(all: List<Headline>, seen: Map<String, String>, today: LocalDate): List<Headline> = all.filter { h ->
        val ago = seen[h.id]?.let { runCatching { ChronoUnit.DAYS.between(LocalDate.parse(it), today) }.getOrNull() }
        ago == null || ago <= 0 || ago > QUIET_DAYS
    }.sortedByDescending { it.weight }.distinctBy { it.topic }.take(SHOW)

    /** All that can be said today. The last of [days] is today; [shift] is how much later the user sleeps on free days. */
    fun of(days: List<DayFacts>, vitals: List<Vital>, effects: List<HabitEffect>, streaks: List<Streak>, shift: Int?, walking: Walking? = null): List<Headline> {
        val today = days.lastOrNull() ?: return emptyList()
        val date = today.date
        val out = ArrayList<Headline>()
        fun add(id: String, topic: String, page: String, unusual: Double, sure: Double, new: Double, good: Boolean?, text: String) {
            out += Headline(id, topic, text, page, unusual.coerceIn(0.0, 1.0) * sure * new, good)
        }
        val healthy = days.filter { !it.ill }
        /** The values of [pick] from [far] to [near] days ago, both included. */
        fun span(far: Int, near: Int, pick: (DayFacts) -> Double?) = healthy.filter { it.date >= date.minusDays(far.toLong()) && it.date <= date.minusDays(near.toLong()) }.mapNotNull(pick)

        // ---- heart ----
        val rests = days.mapNotNull { d -> d.sureRest?.let { d.date to it } }
        if (today.nightRate != null) today.sureRest?.let { r ->
            record(rests, date, r, lowest = true)?.takeIf { it >= 14 }?.let { add("rest-low", "heart", "trends:RESTING", it / 60.0, 0.9, 1.0, true, "Your resting heart rate is the lowest in $it days: ${r.roundToInt()} bpm.") }
            if ((today.signs ?: 0) == 0) record(rests, date, r, lowest = false)?.takeIf { it >= 30 }?.let { add("rest-high", "heart", "vitals", it / 90.0, 0.7, 1.0, false, "Your resting heart rate is the highest in $it days: ${r.roundToInt()} bpm. One day alone says little.") }
        }
        val now = span(13, 0) { it.nightRate }
        val then = span(70, 43) { it.nightRate }
        if (now.size >= 8 && then.size >= 8) {
            val d = (Stats.median(now)!! - Stats.median(then)!!).roundToInt()
            if (abs(d) >= 2) add("night-trend", "heart", "trends:NIGHT", abs(d) / 5.0, 0.9, 0.6, d < 0, "Your heart beats ${abs(d)} ${if (d < 0) "slower" else "faster"} at night than two months ago.")
        }

        // ---- sleep ----
        val slept = days.mapNotNull { d -> d.sleepMin?.let { d.date to it.toDouble() } }
        today.sleepMin?.let { m ->
            record(slept, date, m.toDouble(), lowest = false)?.takeIf { it >= 14 }?.let { add("sleep-long", "sleep", "trends:SLEEP", it / 60.0, 0.9, 1.0, true, "${Scores.hm(m)} of sleep, your longest night in $it days.") }
            record(slept, date, m.toDouble(), lowest = true)?.takeIf { it >= 14 }?.let { add("sleep-short", "sleep", "plan", it / 60.0, 0.9, 1.0, false, "${Scores.hm(m)} of sleep, your shortest night in $it days.") }
        }
        val week = span(6, 0) { it.sleepMin?.toDouble() }
        val month = span(34, 7) { it.sleepMin?.toDouble() }
        if (week.size >= 5 && month.size >= 14) {
            val d = (week.average() - month.average()).roundToInt()
            if (abs(d) >= 20 && (Stats.chance(week, month) ?: 1.0) < 0.05) add("sleep-week", "sleep", "trends:SLEEP", abs(d) / 60.0, 0.9, 0.7, d > 0, "You slept ${Scores.hm(abs(d))} ${if (d > 0) "longer" else "less"} a night this week than in the four weeks before.")
        }
        val beds = ArrayList<Int>()
        var at = days.lastIndex
        while (at >= 0 && beds.size < 14 && days[at].bedMin != null && days[at].date == date.minusDays(beds.size.toLong())) {
            val all = beds + days[at].bedMin!!
            if (all.max() - all.min() > 30) break
            beds += days[at--].bedMin!!
        }
        if (beds.size >= 4) add("beds", "sleep", "regular", 0.4 + 0.05 * beds.size, 0.9, 0.8, true, (beds.max() - beds.min()).let { "Your last ${beds.size} nights began ${if (it <= 10) "at almost the same time" else "within $it minutes of each other"}." })
        val sri = today.sri
        val old = days.filter { it.sri != null && it.date <= date.minusDays(12) && it.date >= date.minusDays(17) }.lastOrNull()?.sri
        if (sri != null && old != null && abs(sri - old) >= 6) add("regular", "sleep", "regular", abs(sri - old) / 15.0, 0.9, 0.7, sri > old, "Your sleep has become ${if (sri > old) "more" else "less"} regular: $sri of 100, two weeks ago $old.")
        if (shift != null && abs(shift) >= 60) add("shift", "sleep", "regular", abs(shift) / 150.0, 0.7, 0.4, null, "On free days you sleep ${Scores.hm(abs(shift))} ${if (shift > 0) "later" else "earlier"} than on workdays.")

        // ---- walking ----
        walking?.let { k ->
            if (k.fresh) k.odd?.let { d ->
                add("walk-heart", "walk", "walking", abs(d) / 9.0, 0.9, 1.0, d < 0, "On your latest walk your heart beat ${abs(d)} ${if (d > 0) "faster" else "slower"} than usual at the same pace." + if (d > 0) " Heat, coffee, little sleep or a cold coming on can do that." else "")
            }
            k.trend?.takeIf { abs(it) >= 4 }?.let { d -> add("walk-trend", "walk", "walking", abs(d) / 7.0, 0.9, 0.7, d < 0, "At your usual walking pace your heart beats ${abs(d)} ${if (d < 0) "slower than one to three months ago: you got fitter." else "faster than one to three months ago."}") }
            val long = days.filter { it.walkMin > 0 }.map { it.date to it.walkMin.toDouble() }
            (days.lastOrNull { it.date == date.minusDays(1) })?.takeIf { it.walkMin >= 30 }?.let { y ->
                record(long, y.date, y.walkMin.toDouble(), lowest = false)?.takeIf { it >= 14 }?.let { add("walk-most", "walk", "walking", it / 60.0, 1.0, 1.0, true, "${Scores.hm(y.walkMin)} of walking yesterday, the most in $it days.") }
            }
            val a = k.week.minutes
            val b = k.before.minutes
            if (a >= 60 && b >= 60 && days.size >= 14 && abs(a - b) >= 60) add("walk-week", "walk", "walking", abs(a - b) / 240.0, 0.8, 0.6, if (a > b) true else null, "You walked ${Scores.hm(abs(a - b))} ${if (a > b) "more" else "less"} in the last 7 days than in the 7 before.")
        }

        // ---- movement ----
        val yesterday = days.lastOrNull { it.date == date.minusDays(1) }
        val walked = days.mapNotNull { d -> d.sureSteps?.takeIf { d.date < date }?.let { d.date to it } }
        yesterday?.sureSteps?.let { s -> record(walked, yesterday.date, s, lowest = false)?.takeIf { it >= 14 }?.let { add("steps-most", "steps", "move", it / 60.0, 1.0, 1.0, true, "%,d steps yesterday, the most in $it days.".format(s.toInt())) } }
        val w = span(7, 1) { it.sureSteps }
        val m = span(35, 8) { it.sureSteps }
        if (w.size >= 5 && m.size >= 14) {
            val p = ((w.average() / m.average() - 1) * 100).roundToInt()
            if (abs(p) >= 15 && (Stats.chance(w, m) ?: 1.0) < 0.05) add("steps-week", "steps", "move", abs(p) / 50.0, 0.9, 0.7, p > 0, "You walked ${abs(p)} % ${if (p > 0) "more" else "less"} this week than in the four weeks before.")
        }
        val (same, other) = healthy.filter { it.date < date && it.date >= date.minusDays(84) && it.sureSteps != null }.partition { it.date.dayOfWeek == date.dayOfWeek }
        if (same.size >= 6 && other.size >= 30) {
            val a = same.map { it.sureSteps!! }
            val b = other.map { it.sureSteps!! }
            val p = ((a.average() / b.average() - 1) * 100).roundToInt()
            // Seven weekdays are looked at in turn, so each needs to be surer than usual.
            if (abs(p) >= 12 && (Stats.chance(a, b) ?: 1.0) < 0.05 / 7) add("weekday-${date.dayOfWeek.value}", "steps", "move", abs(p) / 40.0, 0.8, 0.6, null, "You walk ${abs(p)} % ${if (p > 0) "more" else "less"} on ${date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}s than on other days.")
        }
        streaks.firstOrNull { it.name == "Step goal" }?.takeIf { it.now >= 5 && it.now == it.best }?.let { add("streak-steps", "steps", "badges", 0.4 + it.now / 40.0, 1.0, 0.7, true, "${it.now} days in a row with your step goal, your best run so far.") }

        // ---- the rest ----
        val outside = vitals.filter { it.stands }
        if (outside.size >= 2) add("vitals", "vitals", "vitals", outside.size / 4.0 + 0.3, 0.9, 0.9, null, "${outside.size} of your values are outside your usual range: ${outside.joinToString(" and ") { it.name.replaceFirstChar(Char::lowercase) }}.")
        effects.filter { it.clear && abs(it.sleepDiff ?: 0) >= 4 }.maxByOrNull { abs(it.sleepDiff!!) }?.let { e ->
            add("habit-${e.habit}", "habit", "journal", abs(e.sleepDiff!!) / 12.0, 0.9, 0.5, e.sleepDiff > 0, "After \"${e.habit}\" your sleep score is ${abs(e.sleepDiff)} points ${if (e.sleepDiff > 0) "higher" else "lower"} (${e.yes} nights with, ${e.no} without).")
        }
        if (yesterday?.worn != null && yesterday.worn < Wear.ENOUGH && (span(30, 2) { it.worn?.toDouble() }.takeIf { it.size >= 7 }?.let { Stats.median(it)!! } ?: 0.0) >= 80) {
            add("wear", "wear", "day:${yesterday.day}", (100 - yesterday.worn) / 100.0, 1.0, 0.8, null, "The watch was off for ${((100 - yesterday.worn) * 0.24).roundToInt()} hours yesterday, so yesterday's numbers are incomplete.")
        }
        return out.sortedByDescending { it.weight }
    }

    /**
     * For how many days [value] has been the lowest (or highest). A day with the same value ends the count. Null with fewer
     * than ten values in that time: then it is no record worth telling.
     */
    private fun record(values: List<Pair<LocalDate, Double>>, date: LocalDate, value: Double, lowest: Boolean): Int? {
        val before = values.filter { it.first < date }
        val last = before.lastOrNull { if (lowest) it.second <= value else it.second >= value }?.first
        if (before.count { last == null || it.first > last } < 10) return null
        return ChronoUnit.DAYS.between(last ?: before.first().first, date).toInt()
    }
}
