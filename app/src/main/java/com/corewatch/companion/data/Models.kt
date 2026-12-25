package com.corewatch.companion.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ReadingType(val label: String, val unit: String) {
    HEART_RATE("Heart rate", "bpm"),
    STEPS("Steps", "steps"),
    SPO2("Blood oxygen", "%"),
    BLOOD_PRESSURE("Blood pressure", "mmHg"),
    SLEEP("Sleep", "h"),
    CALORIES("Active calories", "kcal"),
    DISTANCE("Distance", "m"),
    RESTING_HEART_RATE("Resting heart rate", "bpm"),
    /** A workout the watch recorded. [Reading.value] is the duration in minutes, [Reading.workout] the details. */
    EXERCISE("Workout", "min"),
    /** Steps in one minute of a workout the watch recorded; [Reading.value2] has the metres. Only used in this app. */
    CADENCE("Steps by the minute", "steps/min"),
}

/** The totals the watch keeps for one workout (exercise report 0x0115). */
@Serializable
data class Workout(
    /** The watch's sport code, see [Sports]. */
    val sportType: Int,
    val steps: Int,
    val kcal: Int,
    val meters: Int,
    val avgHr: Int,
    val maxHr: Int,
    val minHr: Int,
) {
    val name: String get() = Sports.name(sportType)
}

/** Sleep stages as the watch reports them (watch values 0 awake, 1 light, 2 deep, 3 REM, 4 nap). */
@Serializable
enum class SleepStage(val label: String) {
    AWAKE("Awake"),
    LIGHT("Light"),
    DEEP("Deep"),
    REM("REM"),
    NAP("Nap"),
}

/** One stretch of a single sleep stage, epoch millis. */
@Serializable
data class SleepSegment(val start: Long, val end: Long, val stage: SleepStage) {
    val minutes: Long get() = (end - start) / 60_000
}

/**
 * One measurement from the watch.
 *
 * - [time] is epoch millis (start time for interval data such as steps or sleep).
 * - [endTime] is set for interval data (steps, sleep, calories, distance).
 * - [value2] holds the diastolic value for blood pressure; for sleep 1.0 marks a nap;
 *   for resting heart rate 1.0 marks a value the app worked out from night-time heart rate.
 * - [segments] holds the sleep stages of a sleep session.
 */
@Serializable
data class Reading(
    val id: String = UUID.randomUUID().toString(),
    val type: ReadingType,
    val time: Long,
    val value: Double,
    val value2: Double? = null,
    val endTime: Long? = null,
    val synced: Boolean = false,
    val segments: List<SleepSegment>? = null,
    val workout: Workout? = null,
) {
    val isNap: Boolean get() = type == ReadingType.SLEEP && value2 == 1.0

    /** Minutes per stage for a sleep session. */
    fun stageMinutes(): Map<SleepStage, Long> =
        segments.orEmpty().groupBy { it.stage }.mapValues { (_, s) -> s.sumOf { it.minutes } }
}
