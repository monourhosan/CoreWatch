package com.corewatch.companion.reminders

import com.corewatch.companion.data.Medicine
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime

/** Switches and times of the reminders that go by the clock or by what the watch measures. */
data class NudgeSettings(
    val move: Boolean = false,
    val water: Boolean = false,
    val waterEveryMin: Int = 120,
    val heart: Boolean = false,
    val heartHigh: Int = 120,
    val week: Boolean = false,
    /** Goal reached and badges earned. */
    val cheer: Boolean = true,
    /** Move, water and medicine also make the watch buzz. */
    val buzz: Boolean = false,
    val alarm: Boolean = false,
    val alarmMinute: Int = 7 * 60,
    /** Bit 0 = Monday … bit 6 = Sunday. */
    val alarmDays: Int = 0b1111111,
    /** Step on the scale. Once a week is enough to see where the weight is going. */
    val weigh: Boolean = false,
    val weighMinute: Int = 7 * 60 + 30,
    val weighDays: Int = 0b0000001,
    /** Start the daily fast. */
    val fast: Boolean = false,
    val fastMinute: Int = 20 * 60,
)

enum class NudgeKind { ALARM, MEDICINE, WATER, WEEK, WEIGH, FAST }

/** Something that happens at [minute] of the day, on the days in [days] (bit 0 = Monday). */
data class ClockEvent(val kind: NudgeKind, val minute: Int, val id: String? = null, val days: Int = 0b1111111)

/** When to remind. No Android code, so it can be tested on its own. */
object NudgeRules {
    const val DAY_FROM = 9
    const val DAY_UNTIL = 21
    private const val MOVE_STEPS = 250

    fun events(s: NudgeSettings, medicines: List<Medicine>): List<ClockEvent> = buildList {
        if (s.alarm && s.alarmDays != 0) add(ClockEvent(NudgeKind.ALARM, s.alarmMinute, days = s.alarmDays))
        medicines.filter { it.on }.forEach { m -> m.times.forEach { add(ClockEvent(NudgeKind.MEDICINE, it, m.id)) } }
        if (s.water) (DAY_FROM * 60..DAY_UNTIL * 60 step s.waterEveryMin.coerceIn(30, 360)).forEach { add(ClockEvent(NudgeKind.WATER, it)) }
        if (s.week) add(ClockEvent(NudgeKind.WEEK, DAY_FROM * 60, days = 1 shl (DayOfWeek.MONDAY.value - 1)))
        if (s.weigh && s.weighDays != 0) add(ClockEvent(NudgeKind.WEIGH, s.weighMinute, days = s.weighDays))
        if (s.fast) add(ClockEvent(NudgeKind.FAST, s.fastMinute))
    }

    private fun ClockEvent.on(d: LocalDate) = days and (1 shl (d.dayOfWeek.value - 1)) != 0

    /** The first moment after [after] at which one of [events] is due, with everything due then. */
    fun next(events: List<ClockEvent>, after: ZonedDateTime): Pair<ZonedDateTime, List<ClockEvent>>? {
        for (n in 0L..7L) {
            val day = after.toLocalDate().plusDays(n)
            val due = events.filter { it.on(day) }
                .map { day.atTime(it.minute / 60, it.minute % 60).atZone(after.zone) to it }
                .filter { it.first.isAfter(after) }
            val first = due.minOfOrNull { it.first } ?: continue
            return first to due.filter { it.first == first }.map { it.second }
        }
        return null
    }

    /** What was due at [at] (a time that [next] gave out). */
    fun dueAt(events: List<ClockEvent>, at: ZonedDateTime): List<ClockEvent> =
        events.filter { it.on(at.toLocalDate()) && it.minute == at.hour * 60 + at.minute }

    /** Fitbit's rule: 250 steps in every hour of the day. Asked near the end of the hour, once per hour, and not in rest mode. */
    fun moveDue(now: ZonedDateTime, stepsThisHour: Int, worn: Boolean?, workout: Boolean, lastShown: String?, resting: Boolean = false): Boolean =
        !resting && now.hour in DAY_FROM until DAY_UNTIL && now.minute >= 45 && stepsThisHour < MOVE_STEPS && worn == true && !workout && lastShown != hourKey(now)

    fun hourKey(t: ZonedDateTime) = "${t.toLocalDate()}T${t.hour}"

    /** A high heart rate counts when it is recent and hardly any steps or a workout explain it; at most once an hour. */
    fun heartDue(now: Long, sampleTime: Long, bpm: Int, high: Int, stepsBefore: Int, workout: Boolean, lastShown: Long): Boolean =
        bpm >= high && now - sampleTime in 0..30 * 60_000L && stepsBefore < 100 && !workout && now - lastShown > 60 * 60_000L
}
