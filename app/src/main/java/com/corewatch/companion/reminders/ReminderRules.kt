package com.corewatch.companion.reminders

import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.insights.SignLevel
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** When to remind and when to stay quiet. No Android code, so it can be tested on its own. */
object ReminderRules {
    /** Time to wind down before going to sleep. */
    const val WIND_DOWN_MIN = 30

    /** Warn at this watch battery level … */
    const val BATTERY_LOW = 20
    /** … and only again after it has been above this one. */
    const val BATTERY_OK = 30

    /** Last night is no news any more this long after getting up. */
    private const val MORNING_HOURS = 6
    private const val MIN_NIGHT_HOURS = 3.0
    private const val MINUTE = 60_000L

    /** When to be asleep (minutes after midnight) to get [goalMin] of sleep before waking at [wakeMinute]. */
    fun sleepBy(wakeMinute: Int, goalMin: Int): Int = Math.floorMod(wakeMinute - goalMin, 1440)

    /** When the bedtime reminder shows: [WIND_DOWN_MIN] before [sleepBy]. */
    fun remindAt(wakeMinute: Int, goalMin: Int): Int = Math.floorMod(sleepBy(wakeMinute, goalMin) - WIND_DOWN_MIN, 1440)

    /** The next moment after [now] at which the clock shows [minuteOfDay]. */
    fun next(now: ZonedDateTime, minuteOfDay: Int): ZonedDateTime {
        val today = now.toLocalDate().atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(now.zone)
        return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(now.zone)
    }

    /** @return whether to warn now, and the new value of "already warned". */
    fun battery(percent: Int, charging: Boolean, warned: Boolean): Pair<Boolean, Boolean> = when {
        charging || percent > BATTERY_OK -> false to false
        percent <= BATTERY_LOW && !warned -> true to true
        else -> false to warned
    }

    // ---- will the watch last the night? ----

    /** The highest level since the last charge, and when that was. */
    data class BatteryMark(val percent: Int, val at: Long)

    fun mark(old: BatteryMark?, percent: Int, charging: Boolean, now: Long): BatteryMark = if (old == null || charging || percent > old.percent) BatteryMark(percent, now) else old

    /** What the watch uses in an hour, in percent. Until half a day has shown it, a careful guess. */
    fun drain(mark: BatteryMark?, percent: Int, now: Long): Double {
        val hours = if (mark == null) 0.0 else (now - mark.at) / 3_600_000.0
        return if (mark == null || hours < 12 || mark.percent - percent < 3) 1.0 else (mark.percent - percent) / hours
    }

    /**
     * Whether to say in the evening that the watch should be charged now, because it would run empty before an hour after
     * getting up. Only from five hours before bedtime until an hour after it.
     */
    fun chargeNow(percent: Int, drain: Double, now: ZonedDateTime, wakeMinute: Int, goalMin: Int): Boolean {
        val minute = now.hour * 60 + now.minute
        val toBed = Math.floorMod(sleepBy(wakeMinute, goalMin) - minute + 60, 1440) - 60
        val hours = Math.floorMod(wakeMinute - minute, 1440) / 60.0 + 1
        return toBed in -60..5 * 60 && percent - drain * hours < 5
    }

    // ---- body signs in the morning notice ----

    /** Major signs are told unless that is switched off, minor ones only on request, and nothing to somebody who already rests. */
    fun tellSigns(level: SignLevel?, resting: Boolean, major: Boolean, minor: Boolean): Boolean =
        !resting && (level == SignLevel.MAJOR && major || level == SignLevel.MINOR && major && minor)

    /**
     * The night to tell the user about, or null: the newest real night, not shown before, that ended at least half an
     * hour ago (the watch still extends the record when somebody dozes off again) and at most [MORNING_HOURS] ago.
     */
    fun nightToShow(nights: List<Reading>, lastShown: String?, now: Long): Reading? {
        val night = nights.filter { it.type == ReadingType.SLEEP && !it.isNap && it.value >= MIN_NIGHT_HOURS }.maxByOrNull { it.time } ?: return null
        val end = night.endTime ?: return null
        return night.takeIf { it.id != lastShown && now - end in 30 * MINUTE..MORNING_HOURS * 60 * MINUTE }
    }

    /** The usual wake-up time over the last nights (minutes after midnight, to the nearest 5), or null without enough nights. */
    fun usualWake(nights: List<Reading>, zone: ZoneId): Int? {
        val ends = nights.filter { it.type == ReadingType.SLEEP && !it.isNap && it.value >= MIN_NIGHT_HOURS }
            .sortedByDescending { it.time }.take(7).mapNotNull { it.endTime }
            .map { Instant.ofEpochMilli(it).atZone(zone).run { hour * 60 + minute } }
            .sorted()
        return if (ends.size < 3) null else (ends[ends.size / 2] + 2) / 5 * 5 % 1440
    }
}
