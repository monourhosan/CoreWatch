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

    var stepsCleanupDone: Boolean
        get() = prefs.getBoolean("steps_cleanup_v1", false)
        set(value) = prefs.edit().putBoolean("steps_cleanup_v1", value).apply()

    /** Set once heart rate has moved to one Health Connect record per hour and sleep has been rewritten with stages. */
    var hcLayoutV2Done: Boolean
        get() = prefs.getBoolean("hc_layout_v2", false)
        set(value) = prefs.edit().putBoolean("hc_layout_v2", value).apply()

    companion object {
        /** XINJI-C1 / CORE C1, firmware V0.05 4150, UI 4150-01 */
        const val DEFAULT_WATCH_ADDRESS = "AA:BB:CC:DD:EE:FF"
    }
}
