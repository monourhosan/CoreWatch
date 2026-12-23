package com.corewatch.companion.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How the screens say when something was measured: with the phone's own 12 or 24-hour clock. */
class Times(h24: Boolean, private val zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()) {
    private val clockFmt = DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", Locale.US)
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", locale)

    private fun on(t: Long) = Instant.ofEpochMilli(t).atZone(zone)
    private fun daysAgo(t: Long, now: Long) = on(now).toLocalDate().toEpochDay() - on(t).toLocalDate().toEpochDay()

    fun clock(t: Long): String = on(t).format(clockFmt)
    fun day(t: Long): String = on(t).format(dayFmt)
    fun full(t: Long) = "${day(t)}, ${clock(t)}"
    fun isToday(t: Long, now: Long) = daysAgo(t, now) == 0L

    /** "9:40 PM", "Yesterday 9:40 PM" or "Tue 22 Dec 9:40 PM". */
    fun at(t: Long, now: Long) = when (daysAgo(t, now)) {
        0L -> clock(t)
        1L -> "Yesterday ${clock(t)}"
        else -> "${day(t)} ${clock(t)}"
    }

    /** "Last night" for a night that ended this morning, otherwise the day it ended on. */
    fun night(end: Long, now: Long) = if (isToday(end, now)) "Last night" else "Night to ${day(end)}"

    /** Goes with a total that is still counting: up to when it counts, if the last sync is a while ago. */
    fun today(syncedAt: Long, now: Long) = when {
        !isToday(syncedAt, now) -> "Not synced yet today"
        now - syncedAt > STALE_MS -> "Today until ${clock(syncedAt)}"
        else -> "Today"
    }

    companion object {
        /** The watch syncs every 5 minutes; after this long what it said last is no longer about now. */
        const val STALE_MS = 30 * 60_000L

        /** True when the watch said that it is not on the wrist, and said so recently. */
        fun notWorn(worn: Boolean?, syncedAt: Long, now: Long) = worn == false && now - syncedAt <= STALE_MS
    }
}

@Composable
internal fun rememberTimes(): Times {
    val h24 = DateFormat.is24HourFormat(LocalContext.current)
    val zone = ZoneId.systemDefault()
    return remember(h24, zone) { Times(h24, zone) }
}

/** The current time, moving on once a minute while the screen is visible, so "today" and "5 min ago" stay true. */
@Composable
internal fun rememberNow(): Long {
    val owner = LocalLifecycleOwner.current
    val now by produceState(System.currentTimeMillis(), owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(60_000 - value % 60_000)
            }
        }
    }
    return now
}

/** Runs [action] once when [asked]: tapping the tab that is already open leads back to its front page. */
@Composable
internal fun GoHome(asked: Boolean, onDone: () -> Unit, action: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(asked) {
        if (asked) {
            onDone()
            scope.launch { action() }
        }
    }
}