package com.corewatch.companion.island

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import com.corewatch.companion.MainActivity
import com.corewatch.companion.WatchHub
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.Sports
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/** Tells the [Island] what is going on: a workout, a watch face on its way to the watch, and what a tap on the camera shows. */
class IslandFeed(private val app: Application, private val hub: WatchHub) {
    private val clock = WorkoutClock()

    fun start() {
        hub.island.glance = ::glance
        hub.scope.launch {
            combine(hub.ble.state, hub.sportState, hub.faceUploadProgress) { link, sport, face -> Triple(link, sport, face) }.collectLatest { (link, sport, face) ->
                clock.update(sport, SystemClock.elapsedRealtime())
                when {
                    link != ConnState.CONNECTED -> hub.island.setLive(null)
                    face != null -> hub.island.setLive(face(face))
                    // The time runs on until something changes; collectLatest ends the loop then.
                    sport == 1 -> while (true) { hub.island.setLive(workout(paused = false)); delay(1_000) }
                    sport == 2 -> hub.island.setLive(workout(paused = true))
                    else -> hub.island.setLive(null)
                }
            }
        }
    }

    private fun workout(paused: Boolean): IslandMessage {
        val now = SystemClock.elapsedRealtime()
        val time = clock.text(now)
        // This watch sends no live heart rate, only a reading every ten minutes. It counts when it is from this workout.
        val rate = clock.since?.let { began -> hub.repo.data.value.latest(ReadingType.HEART_RATE)?.takeIf { it.time >= System.currentTimeMillis() - (now - began) } }
        val sport = hub.activeSport.value
        fun control(state: Int): () -> Unit = { hub.ble.protocol.controlSport(sport, state) }
        return IslandMessage(
            ID_WORKOUT, IslandKind.WORKOUT, Sports.name(sport), listOfNotNull(if (paused) "Paused" else null, time, rate?.let { "${it.value.toInt()} bpm at ${timeOf(it.time)}" }).joinToString(" · ").ifEmpty { "Recording on the watch" },
            listOf(if (paused) "Resume" to control(3) else "Pause" to control(2), "End" to control(0)),
            short = if (paused) "Paused" else time ?: "Active", lasts = 8_000L,
        ) { open("workout") }
    }

    private fun face(percent: Int) = IslandMessage(
        ID_FACE, IslandKind.FACE, "Sending a watch face", listOfNotNull(hub.pendingFaceName, "$percent%").joinToString(" · "), short = "$percent%", lasts = 6_000L,
    ) { open(null) }

    /** The latest heart rate, with today's steps and the watch battery on the card. */
    private fun glance(): IslandMessage {
        val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val hr = hub.repo.data.value.of(ReadingType.HEART_RATE).maxByOrNull { it.time }?.takeIf { it.time >= today }
        val x = hub.insights.value
        val rest = listOfNotNull(x?.let { "%,d of %,d steps".format(it.today.steps, it.goals.steps) }, hub.battery.value?.let { "watch $it%" }).joinToString(" · ")
        return IslandMessage(
            ID_GLANCE, IslandKind.HEART, if (hr != null) "${hr.value.toInt()} bpm at ${timeOf(hr.time)}" else "No heart rate yet today", rest.replaceFirstChar { it.uppercase() },
            short = hr?.value?.toInt()?.toString() ?: "--", lasts = 5_000L,
        ) { open(null) }
    }

    private fun timeOf(ms: Long) = android.text.format.DateFormat.getTimeFormat(app).format(Date(ms))

    private fun open(page: String?) = app.startActivity(
        Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_PAGE, page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )

    private companion object {
        const val ID_GLANCE = 1
        const val ID_WORKOUT = 2
        const val ID_FACE = 3
    }
}
