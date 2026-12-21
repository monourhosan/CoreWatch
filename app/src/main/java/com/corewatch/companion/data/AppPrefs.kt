package com.corewatch.companion.data

import android.content.Context

class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("corewatch", Context.MODE_PRIVATE)

    var watchAddress: String
        get() = prefs.getString("watch_address", DEFAULT_WATCH_ADDRESS) ?: DEFAULT_WATCH_ADDRESS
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

    /** Set once sleep sessions have been rewritten to Health Connect with the sleep-report title and notes. */
    var hcSleepReportDone: Boolean
        get() = prefs.getBoolean("hc_sleep_report", false)
        set(value) = prefs.edit().putBoolean("hc_sleep_report", value).apply()

    companion object {
        /** XINJI-C1 / CORE C1, firmware V0.05 4150, UI 4150-01 */
        const val DEFAULT_WATCH_ADDRESS = "AA:BB:CC:DD:EE:FF"
    }
}
