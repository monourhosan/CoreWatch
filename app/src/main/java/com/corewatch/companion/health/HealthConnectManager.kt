package com.corewatch.companion.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Pressure
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Writes the watch's readings into Health Connect, Android's shared health data store.
 * Google's health apps (and Samsung Health, etc.) read from Health Connect, so data written here shows up there.
 */
class HealthConnectManager(private val context: Context) {

    enum class Availability { AVAILABLE, NEEDS_INSTALL_OR_UPDATE, NOT_SUPPORTED }

    fun availability(): Availability = when (HealthConnectClient.getSdkStatus(context, PROVIDER)) {
        HealthConnectClient.SDK_AVAILABLE -> Availability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Availability.NEEDS_INSTALL_OR_UPDATE
        else -> Availability.NOT_SUPPORTED
    }

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    val permissions: Set<String> = setOf(
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getWritePermission(OxygenSaturationRecord::class),
        HealthPermission.getWritePermission(BloodPressureRecord::class),
        HealthPermission.getWritePermission(SleepSessionRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(RestingHeartRateRecord::class),
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
    )

    fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    suspend fun grantedPermissions(): Set<String> =
        if (availability() == Availability.AVAILABLE) client.permissionController.getGrantedPermissions() else emptySet()

    fun installIntent(): Intent = Intent(Intent.ACTION_VIEW).apply {
        setPackage("com.android.vending")
        data = Uri.parse("market://details?id=$PROVIDER&url=healthconnect%3A%2F%2Fonboarding")
        putExtra("overlay", true)
        putExtra("callerId", context.packageName)
    }

    /**
     * Writes unsynced readings. Each record carries the reading id as its clientRecordId,
     * so writing the same reading twice updates it instead of duplicating it.
     * Returns the ids of the readings that were written.
     */
    /** Deletes step records this app wrote in the given range (Health Connect only lets an app delete its own). */
    suspend fun deleteOwnSteps(from: Instant, to: Instant) {
        client.deleteRecords(StepsRecord::class, androidx.health.connect.client.time.TimeRangeFilter.between(from, to))
    }

    /** Deletes heart-rate records this app wrote in the given range (used once, to move to one record per hour). */
    suspend fun deleteOwnHeartRate(from: Instant, to: Instant) {
        client.deleteRecords(HeartRateRecord::class, androidx.health.connect.client.time.TimeRangeFilter.between(from, to))
    }

    /**
     * Writes the [readings] still waiting. [all] is every stored reading: heart rate goes in one record per
     * clock hour holding all that hour's samples, so a later sample updates the hour's record instead of
     * adding a second one.
     */
    suspend fun sync(
        readings: List<Reading>,
        all: List<Reading> = readings,
        /** Title and notes (the sleep report) for a night, or null to write the plain "Sleep". */
        sleepInfo: (Reading) -> Pair<String, String>? = { null },
    ): Set<String> {
        val granted = grantedPermissions()
        val written = mutableSetOf<String>()
        val records = mutableListOf<Pair<Record, List<String>>>()

        val hrPending = readings.filter { it.type == ReadingType.HEART_RATE }
        if (hrPending.isNotEmpty() && HealthPermission.getWritePermission(HeartRateRecord::class) in granted) {
            val hours = hrPending.map { it.time / HOUR }.toSet()
            all.filter { it.type == ReadingType.HEART_RATE && it.time / HOUR in hours }
                .groupBy { it.time / HOUR }
                .forEach { (hour, list) ->
                    val samples = list.sortedBy { it.time }.distinctBy { it.time }
                    val start = Instant.ofEpochMilli(samples.first().time)
                    val end = Instant.ofEpochMilli(samples.last().time + 1000)
                    records += HeartRateRecord(
                        startTime = start,
                        startZoneOffset = offset(start),
                        endTime = end,
                        endZoneOffset = offset(end),
                        samples = samples.map { HeartRateRecord.Sample(Instant.ofEpochMilli(it.time), it.value.toLong().coerceIn(1, 300)) },
                        metadata = meta("hrh-$hour", samples.last().time * 100 + samples.size),
                    ) to list.map { it.id }
                }
        }

        for (r in readings) {
            val t = Instant.ofEpochMilli(r.time)
            val end = Instant.ofEpochMilli(r.endTime?.takeIf { it > r.time } ?: (r.time + 60_000))
            val record: Record? = when (r.type) {
                ReadingType.HEART_RATE -> null
                ReadingType.STEPS -> StepsRecord(
                    startTime = t, startZoneOffset = offset(t), endTime = end, endZoneOffset = offset(end),
                    count = r.value.toLong().coerceAtLeast(1), metadata = meta(r.id, r.endTime ?: r.time),
                )
                ReadingType.SPO2 -> OxygenSaturationRecord(
                    time = t, zoneOffset = offset(t), percentage = Percentage(r.value.coerceIn(0.0, 100.0)), metadata = meta(r.id, r.endTime ?: r.time),
                )
                ReadingType.BLOOD_PRESSURE -> BloodPressureRecord(
                    time = t, zoneOffset = offset(t),
                    systolic = Pressure.millimetersOfMercury(r.value.coerceIn(20.0, 200.0)),
                    diastolic = Pressure.millimetersOfMercury((r.value2 ?: 80.0).coerceIn(10.0, 180.0)),
                    metadata = meta(r.id, r.endTime ?: r.time),
                )
                ReadingType.SLEEP -> (if (r.isNap) null else sleepInfo(r)).let { info ->
                    SleepSessionRecord(
                        startTime = t, startZoneOffset = offset(t), endTime = end, endZoneOffset = offset(end),
                        title = info?.first ?: if (r.isNap) "Nap" else "Sleep",
                        notes = info?.second,
                        stages = r.segments.orEmpty()
                            .filter { it.end > it.start && it.start >= r.time && it.end <= end.toEpochMilli() }
                            .map { SleepSessionRecord.Stage(Instant.ofEpochMilli(it.start), Instant.ofEpochMilli(it.end), stageType(it.stage)) },
                        // Newer versions replace what was written before (earlier builds wrote sessions without stages).
                        metadata = meta(r.id, System.currentTimeMillis()),
                    )
                }
                ReadingType.RESTING_HEART_RATE -> RestingHeartRateRecord(
                    time = t, zoneOffset = offset(t), beatsPerMinute = r.value.toLong().coerceIn(1, 300),
                    metadata = meta(r.id, System.currentTimeMillis()),
                )
                // Steps, distance and calories are already written as day data; Health Connect links the
                // heart-rate samples that fall inside the session on its own.
                ReadingType.EXERCISE -> ExerciseSessionRecord(
                    startTime = t, startZoneOffset = offset(t), endTime = end, endZoneOffset = offset(end),
                    exerciseType = exerciseType(r.workout?.sportType),
                    title = r.workout?.name ?: "Workout",
                    metadata = meta(r.id, System.currentTimeMillis()),
                )
                ReadingType.CALORIES -> ActiveCaloriesBurnedRecord(
                    startTime = t, startZoneOffset = offset(t), endTime = end, endZoneOffset = offset(end),
                    energy = Energy.kilocalories(r.value.coerceAtLeast(0.0)), metadata = meta(r.id, r.endTime ?: r.time),
                )
                ReadingType.DISTANCE -> DistanceRecord(
                    startTime = t, startZoneOffset = offset(t), endTime = end, endZoneOffset = offset(end),
                    distance = Length.meters(r.value.coerceAtLeast(0.0)), metadata = meta(r.id, r.endTime ?: r.time),
                )
            }
            if (record != null && writePermissionFor(r.type) in granted) records += record to listOf(r.id)
        }

        for (batch in records.chunked(200)) {
            client.insertRecords(batch.map { it.first })
            batch.forEach { written += it.second }
        }
        return written
    }

    private fun writePermissionFor(type: ReadingType): String = when (type) {
        ReadingType.HEART_RATE -> HealthPermission.getWritePermission(HeartRateRecord::class)
        ReadingType.STEPS -> HealthPermission.getWritePermission(StepsRecord::class)
        ReadingType.SPO2 -> HealthPermission.getWritePermission(OxygenSaturationRecord::class)
        ReadingType.BLOOD_PRESSURE -> HealthPermission.getWritePermission(BloodPressureRecord::class)
        ReadingType.SLEEP -> HealthPermission.getWritePermission(SleepSessionRecord::class)
        ReadingType.CALORIES -> HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class)
        ReadingType.DISTANCE -> HealthPermission.getWritePermission(DistanceRecord::class)
        ReadingType.RESTING_HEART_RATE -> HealthPermission.getWritePermission(RestingHeartRateRecord::class)
        ReadingType.EXERCISE -> HealthPermission.getWritePermission(ExerciseSessionRecord::class)
    }

    /** The watch's sport code (data/Sports.kt) as a Health Connect exercise type; anything unmapped is "other workout". */
    private fun exerciseType(code: Int?): Int = when (code) {
        0, 11, 12, 30, 31, 38 -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
        1, 8, 10, 29, 39, 125 -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
        9, 106 -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL
        2, 46 -> ExerciseSessionRecord.EXERCISE_TYPE_HIKING
        3, 13 -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
        14, 35, 133 -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY
        5, 145, 146 -> ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL
        144 -> ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER
        4 -> ExerciseSessionRecord.EXERCISE_TYPE_SOCCER
        6 -> ExerciseSessionRecord.EXERCISE_TYPE_BASKETBALL
        17, 36 -> ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON
        18 -> ExerciseSessionRecord.EXERCISE_TYPE_VOLLEYBALL
        19 -> ExerciseSessionRecord.EXERCISE_TYPE_TABLE_TENNIS
        20 -> ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL
        21 -> ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE
        22 -> ExerciseSessionRecord.EXERCISE_TYPE_YOGA
        23 -> ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
        24 -> ExerciseSessionRecord.EXERCISE_TYPE_CRICKET
        27, 48, 61, 62 -> ExerciseSessionRecord.EXERCISE_TYPE_DANCING
        37 -> ExerciseSessionRecord.EXERCISE_TYPE_BOXING
        47 -> ExerciseSessionRecord.EXERCISE_TYPE_TENNIS
        54 -> ExerciseSessionRecord.EXERCISE_TYPE_PILATES
        81 -> ExerciseSessionRecord.EXERCISE_TYPE_GOLF
        104 -> ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING
        120 -> ExerciseSessionRecord.EXERCISE_TYPE_ROCK_CLIMBING
        else -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
    }

    private fun stageType(s: com.corewatch.companion.data.SleepStage): Int = when (s) {
        com.corewatch.companion.data.SleepStage.AWAKE -> SleepSessionRecord.STAGE_TYPE_AWAKE
        com.corewatch.companion.data.SleepStage.LIGHT -> SleepSessionRecord.STAGE_TYPE_LIGHT
        com.corewatch.companion.data.SleepStage.DEEP -> SleepSessionRecord.STAGE_TYPE_DEEP
        com.corewatch.companion.data.SleepStage.REM -> SleepSessionRecord.STAGE_TYPE_REM
        com.corewatch.companion.data.SleepStage.NAP -> SleepSessionRecord.STAGE_TYPE_SLEEPING
    }

    private fun offset(i: Instant): ZoneOffset = ZoneId.systemDefault().rules.getOffset(i)

    private fun meta(clientId: String, version: Long = 1L) = Metadata.autoRecorded(
        clientRecordId = clientId,
        clientRecordVersion = version,
        device = WATCH,
    )

    companion object {
        const val PROVIDER = "com.google.android.apps.healthdata"
        private const val HOUR = 3_600_000L
        val WATCH = Device(manufacturer = "XINJI", model = "CORE C1", type = Device.TYPE_WATCH)
    }
}
