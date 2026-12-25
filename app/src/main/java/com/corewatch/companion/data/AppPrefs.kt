package com.corewatch.companion.data

import android.content.Context
import com.corewatch.companion.insights.Goals
import com.corewatch.companion.insights.Body
import com.corewatch.companion.insights.Journal
import com.corewatch.companion.insights.Sex
import com.corewatch.companion.island.IslandSettings
import com.corewatch.companion.reminders.NudgeSettings
import com.corewatch.companion.scale.Person
import com.corewatch.companion.reminders.ReminderRules
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("corewatch", Context.MODE_PRIVATE)

    /** Bluetooth address of the user's watch, empty until they have chosen one on the General page. */
    var watchAddress: String
        get() = prefs.getString("watch_address", null).orEmpty()
        set(value) = prefs.edit().putString("watch_address", value.trim().uppercase()).apply()

    var autoSync: Boolean
        get() = prefs.getBoolean("auto_sync", true)
        set(value) = prefs.edit().putBoolean("auto_sync", value).apply()

    /** Sport code last started from the app (default 11, outdoor walking). */
    var lastSport: Int
        get() = prefs.getInt("last_sport", 11)
        set(value) = prefs.edit().putInt("last_sport", value).apply()

    var lastSync: Long
        get() = prefs.getLong("last_sync", 0L)
        set(value) = prefs.edit().putLong("last_sync", value).apply()

    /** Key this app bound to the watch with (AT+BDQ), reused on every connect. */
    var bindKey: String?
        get() = prefs.getString("bind_key", null)
        set(value) = prefs.edit().putString("bind_key", value).apply()

    /** 0 follow the phone, 1 light, 2 dark (default: dark, like the watch companion apps it is styled after). */
    var themeMode: Int
        get() = prefs.getInt("theme_mode", 2)
        set(value) = prefs.edit().putInt("theme_mode", value).apply()

    /** The watch clock format last set from the app (the watch itself is on 12-hour). */
    var twelveHour: Boolean
        get() = prefs.getBoolean("twelve_hour", true)
        set(value) = prefs.edit().putBoolean("twelve_hour", value).apply()

    /** Names of faces installed from the app, newest first (the "My Faces" row). */
    var myFaces: List<String>
        get() = prefs.getString("my_faces", "").orEmpty().split('\n').filter { it.isNotBlank() }
        set(value) = prefs.edit().putString("my_faces", value.joinToString("\n")).apply()

    var stepGoal: Int
        get() = prefs.getInt("step_goal", 8000)
        set(value) = prefs.edit().putInt("step_goal", value).apply()

    /** Sleep goal in minutes (default 8 h). */
    var sleepGoalMin: Int
        get() = prefs.getInt("sleep_goal_min", 480)
        set(value) = prefs.edit().putInt("sleep_goal_min", value).apply()

    /** Names of faces the user starred in the Face Gallery. */
    var favoriteFaces: Set<String>
        get() = prefs.getString("fav_faces", "").orEmpty().split('\n').filter { it.isNotBlank() }.toSet()
        set(value) = prefs.edit().putString("fav_faces", value.joinToString("\n")).apply()

    /** Personal details used by the sleep report. 0 / 0f means "not set". */
    var ageYears: Int
        get() = prefs.getInt("age_years", 0)
        set(value) = prefs.edit().putInt("age_years", value).apply()

    var heightCm: Float
        get() = prefs.getFloat("height_cm", 0f)
        set(value) = prefs.edit().putFloat("height_cm", value).apply()

    var weightKg: Float
        get() = prefs.getFloat("weight_kg", 0f)
        set(value) = prefs.edit().putFloat("weight_kg", value).apply()

    var stepsCleanupDone: Boolean
        get() = prefs.getBoolean("steps_cleanup_v1", false)
        set(value) = prefs.edit().putBoolean("steps_cleanup_v1", value).apply()

    /** Set once heart rate has moved to one Health Connect record per hour and sleep has been rewritten with stages. */
    var hcLayoutV2Done: Boolean
        get() = prefs.getBoolean("hc_layout_v2", false)
        set(value) = prefs.edit().putBoolean("hc_layout_v2", value).apply()

    /**
     * Set once sleep sessions have been rewritten to Health Connect with the sleep report as title and notes. (Version 2:
     * without the "fell asleep in N min" of the first one, which the watch never measured.)
     */
    var hcSleepReportV2Done: Boolean
        get() = prefs.getBoolean("hc_sleep_report_v2", false)
        set(value) = prefs.edit().putBoolean("hc_sleep_report_v2", value).apply()

    /**
     * Set once the heart rates in workouts that were really steps a minute are gone from the phone (see WalkRepair).
     */
    var walkHeartFixed: Boolean
        get() = prefs.getBoolean("walk_heart_v3", false)
        set(value) = prefs.edit().putBoolean("walk_heart_v3", value).apply()

    /** The same for Health Connect. */
    var hcWalkHeartDone: Boolean
        get() = prefs.getBoolean("hc_walk_heart_v3", false)
        set(value) = prefs.edit().putBoolean("hc_walk_heart_v3", value).apply()

    // ---- link and sync ----

    /** False after the user pressed Disconnect: then nothing connects until they press Connect or open the app again. */
    var linkWanted: Boolean
        get() = prefs.getBoolean("link_wanted", true)
        set(value) = prefs.edit().putBoolean("link_wanted", value).apply()

    /** The watch's Bluetooth address type from the last scan (BluetoothDevice.ADDRESS_TYPE_*), -1 = not known yet. */
    var addressType: Int
        get() = prefs.getInt("address_type", -1)
        set(value) = prefs.edit().putInt("address_type", value).apply()

    /** Start time of the last sync in which the watch answered everything and all of it was stored (epoch ms). */
    var lastCompleteSync: Long
        get() = prefs.getLong("last_complete_sync", 0L)
        set(value) = prefs.edit().putLong("last_complete_sync", value).apply()

    /** The same for the last sync that asked for everything, not only for what was new. */
    var lastFullSync: Long
        get() = prefs.getLong("last_full_sync", 0L)
        set(value) = prefs.edit().putLong("last_full_sync", value).apply()

    // ---- reminders ----

    var remindMorning: Boolean
        get() = prefs.getBoolean("remind_morning", true)
        set(value) = prefs.edit().putBoolean("remind_morning", value).apply()

    var remindBattery: Boolean
        get() = prefs.getBoolean("remind_battery", true)
        set(value) = prefs.edit().putBoolean("remind_battery", value).apply()

    var remindBedtime: Boolean
        get() = prefs.getBoolean("remind_bedtime", false)
        set(value) = prefs.edit().putBoolean("remind_bedtime", value).apply()

    /** When the user wants to get up, in minutes after midnight. */
    var wakeMinute: Int
        get() = prefs.getInt("wake_minute", 7 * 60)
        set(value) = prefs.edit().putInt("wake_minute", value).apply()

    /** Id of the last night the morning summary was shown for. */
    var lastNightShown: String?
        get() = prefs.getString("last_night_shown", null)
        set(value) = prefs.edit().putString("last_night_shown", value).apply()

    /** The low-battery reminder was shown and the watch has not been charged since. */
    var batteryWarned: Boolean
        get() = prefs.getBoolean("battery_warned", false)
        set(value) = prefs.edit().putBoolean("battery_warned", value).apply()

    /** The watch's last known battery level, for the bedtime reminder (-1 = unknown). */
    var lastBattery: Int
        get() = prefs.getInt("last_battery", -1)
        set(value) = prefs.edit().putInt("last_battery", value).apply()

    /** The highest battery level since the last charge, to tell how fast the watch uses it up. */
    var batteryMark: ReminderRules.BatteryMark?
        get() = prefs.getLong("battery_mark_at", 0L).takeIf { it > 0 }?.let { ReminderRules.BatteryMark(prefs.getInt("battery_mark", 0), it) }
        set(value) = prefs.edit().putInt("battery_mark", value?.percent ?: 0).putLong("battery_mark_at", value?.at ?: 0L).apply()

    /** Body signs in the morning notice: major ones, and minor ones too. */
    var remindSigns: Boolean
        get() = prefs.getBoolean("remind_signs", true)
        set(value) = prefs.edit().putBoolean("remind_signs", value).apply()
    var remindMinor: Boolean
        get() = prefs.getBoolean("remind_signs_minor", false)
        set(value) = prefs.edit().putBoolean("remind_signs_minor", value).apply()

    // ---- goals and details for the Today tab ----

    /** The days without work, bit 0 = Monday … bit 6 = Sunday. Until the user picks them, the weekend of the place the clock is set to. */
    var freeDays: Int
        get() = prefs.getInt("free_days", -1).takeIf { it >= 0 } ?: localWeekend()
        set(value) = prefs.edit().putInt("free_days", value).apply()

    private fun localWeekend(): Int = runCatching {
        // The time zone knows the country better than the language does: English is often set outside of the USA.
        val region = runCatching { android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id) }.getOrNull()?.takeIf { it.length == 2 } ?: java.util.Locale.getDefault().country
        // Android's table is wrong for this country: the weekend is Friday and Saturday.
        if (region == "BD") return@runCatching 0b0110000
        val w = android.icu.util.Calendar.getWeekDataForRegion(region)
        var bits = 0
        var d = w.weekendOnset
        // Android counts from Sunday = 1.
        repeat(7) { bits = bits or (1 shl ((d + 5) % 7)); if (d == w.weekendCease) return@runCatching bits; d = d % 7 + 1 }
        bits
    }.getOrNull()?.takeIf { it in 1..126 } ?: 0b1100000

    /** Pairs of a key and a day (ISO): when each headline was last on the screen, and when each page was last opened. */
    var headlinesSeen: Map<String, String>
        get() = days("headlines_seen")
        set(value) = prefs.edit().putString("headlines_seen", lines(value)).apply()
    var toolsUsed: Map<String, String>
        get() = days("tools_used")
        set(value) = prefs.edit().putString("tools_used", lines(value)).apply()

    private fun days(key: String) = prefs.getString(key, "").orEmpty().split('\n').filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') }
    private fun lines(m: Map<String, String>) = m.entries.joinToString("\n") { "${it.key.replace('\n', ' ').replace('\t', ' ')}\t${it.value}" }

    var sex: Sex
        get() = Sex.entries.getOrElse(prefs.getInt("sex", 0)) { Sex.UNSET }
        set(value) = prefs.edit().putInt("sex", value.ordinal).apply()

    /** The user's own highest heart rate, 0 = work it out from the age. */
    var ownMaxHr: Int
        get() = prefs.getInt("own_max_hr", 0)
        set(value) = prefs.edit().putInt("own_max_hr", value).apply()

    var waterGoal: Int
        get() = prefs.getInt("water_goal", 2000)
        set(value) = prefs.edit().putInt("water_goal", value).apply()

    var kcalGoal: Int
        get() = prefs.getInt("kcal_goal", 2000)
        set(value) = prefs.edit().putInt("kcal_goal", value).apply()

    /** 0 = no goal. */
    var weightGoal: Float
        get() = prefs.getFloat("weight_goal", 0f)
        set(value) = prefs.edit().putFloat("weight_goal", value).apply()

    /** Bluetooth address of the user's bathroom scale, empty while none was chosen. */
    var scaleAddress: String
        get() = prefs.getString("scale_address", "").orEmpty()
        set(value) = prefs.edit().putString("scale_address", value).apply()

    /** Take in a weighing while the app is closed too. */
    var scaleAlways: Boolean
        get() = prefs.getBoolean("scale_always", true)
        set(value) = prefs.edit().putBoolean("scale_always", value).apply()

    /** The others who use the scale. */
    var people: List<Person>
        get() = prefs.getString("people", null)?.let { runCatching { Json.decodeFromString<List<Person>>(it) }.getOrNull() }.orEmpty()
        set(value) = prefs.edit().putString("people", Json.encodeToString(value)).apply()

    /** The weights that are in Health Connect, each as "id|time|kg|fat". */
    var hcWeights: Set<String>
        get() = prefs.getStringSet("hc_weights", null).orEmpty().toSet()
        set(value) = prefs.edit().putStringSet("hc_weights", value).apply()

    /** The fast that is going on: when it began (epoch ms, 0 = none) and its goal in hours. */
    var fastStart: Long
        get() = prefs.getLong("fast_start", 0L)
        set(value) = prefs.edit().putLong("fast_start", value).apply()

    var fastHours: Int
        get() = prefs.getInt("fast_hours", 16)
        set(value) = prefs.edit().putInt("fast_hours", value).apply()

    /** Blood sugar in mg/dL instead of mmol/L. It is always stored in mmol/L. */
    var glucoseMg: Boolean
        get() = prefs.getBoolean("glucose_mg", false)
        set(value) = prefs.edit().putBoolean("glucose_mg", value).apply()

    var medicines: List<Medicine>
        get() = prefs.getString("medicines", null)?.let { runCatching { Json.decodeFromString<List<Medicine>>(it) }.getOrNull() }.orEmpty()
        set(value) = prefs.edit().putString("medicines", Json.encodeToString(value)).apply()

    /** What the journal asks about. */
    var habits: List<String>
        get() = prefs.getString("habits", null)?.split('\n')?.filter { it.isNotBlank() } ?: Journal.DEFAULT_HABITS
        set(value) = prefs.edit().putString("habits", value.joinToString("\n")).apply()

    /** Pages the user took off the Today tab. */
    var hiddenTools: Set<String>
        get() = prefs.getString("hidden_tools", "").orEmpty().split('\n').filter { it.isNotBlank() }.toSet()
        set(value) = prefs.edit().putString("hidden_tools", value.joinToString("\n")).apply()

    val goals: Goals get() = Goals(Body(ageYears, sex, heightCm, weightKg, ownMaxHr), stepGoal, sleepGoalMin, wakeMinute, waterGoal, freeDays)

    // ---- reminders by the clock and by what the watch measures ----

    var nudges: NudgeSettings
        get() = NudgeSettings().let { d ->
            NudgeSettings(
                prefs.getBoolean("nudge_move", d.move), prefs.getBoolean("nudge_water", d.water), prefs.getInt("nudge_water_every", d.waterEveryMin),
                prefs.getBoolean("nudge_heart", d.heart), prefs.getInt("nudge_heart_high", d.heartHigh), prefs.getBoolean("nudge_week", d.week),
                prefs.getBoolean("nudge_cheer", d.cheer), prefs.getBoolean("nudge_buzz", d.buzz),
                prefs.getBoolean("alarm_on", d.alarm), prefs.getInt("alarm_minute", d.alarmMinute), prefs.getInt("alarm_days", d.alarmDays),
                prefs.getBoolean("nudge_weigh", d.weigh), prefs.getInt("nudge_weigh_minute", d.weighMinute), prefs.getInt("nudge_weigh_days", d.weighDays),
                prefs.getBoolean("nudge_fast", d.fast), prefs.getInt("nudge_fast_minute", d.fastMinute),
            )
        }
        set(v) = prefs.edit().putBoolean("nudge_move", v.move).putBoolean("nudge_water", v.water).putInt("nudge_water_every", v.waterEveryMin)
            .putBoolean("nudge_heart", v.heart).putInt("nudge_heart_high", v.heartHigh).putBoolean("nudge_week", v.week)
            .putBoolean("nudge_cheer", v.cheer).putBoolean("nudge_buzz", v.buzz)
            .putBoolean("alarm_on", v.alarm).putInt("alarm_minute", v.alarmMinute).putInt("alarm_days", v.alarmDays)
            .putBoolean("nudge_weigh", v.weigh).putInt("nudge_weigh_minute", v.weighMinute).putInt("nudge_weigh_days", v.weighDays)
            .putBoolean("nudge_fast", v.fast).putInt("nudge_fast_minute", v.fastMinute).apply()

    /** The island around the camera. */
    var island: IslandSettings
        get() = IslandSettings().let { d -> IslandSettings(prefs.getBoolean("island_on", d.on), prefs.getBoolean("island_lock", d.lock), prefs.getBoolean("island_tap", d.tap)) }
        set(v) = prefs.edit().putBoolean("island_on", v.on).putBoolean("island_lock", v.lock).putBoolean("island_tap", v.tap).apply()

    /** When a snoozed alarm goes off again (epoch ms), 0 = nothing snoozed. */
    var snoozeUntil: Long
        get() = prefs.getLong("snooze_until", 0L)
        set(value) = prefs.edit().putLong("snooze_until", value).apply()

    var lastMoveShown: String?
        get() = prefs.getString("last_move_shown", null)
        set(value) = prefs.edit().putString("last_move_shown", value).apply()

    var lastHeartShown: Long
        get() = prefs.getLong("last_heart_shown", 0L)
        set(value) = prefs.edit().putLong("last_heart_shown", value).apply()

    var lastGoalShown: String?
        get() = prefs.getString("last_goal_shown", null)
        set(value) = prefs.edit().putString("last_goal_shown", value).apply()

    /** False until badges were worked out once: the ones from before that are not announced. */
    var badgesStarted: Boolean
        get() = prefs.getBoolean("badges_started", false)
        set(value) = prefs.edit().putBoolean("badges_started", value).apply()
}
