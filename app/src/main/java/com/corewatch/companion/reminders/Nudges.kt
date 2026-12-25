package com.corewatch.companion.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import com.corewatch.companion.CoreWatchApp
import com.corewatch.companion.MainActivity
import com.corewatch.companion.R
import com.corewatch.companion.WatchHub
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.Scores
import com.corewatch.companion.island.IslandKind
import com.corewatch.companion.island.IslandMessage
import com.corewatch.companion.sleep.SleepAnalysis
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Reminders by the clock (medicine, water, weekly report), the alarm that buzzes the watch, and the ones that come from
 * the watch's data (time to move, high heart rate, goal reached, badge earned). When to remind is in [NudgeRules].
 */
class Nudges(private val app: Context, private val hub: WatchHub) {
    private val prefs get() = hub.prefs
    private val alarms get() = app.getSystemService(AlarmManager::class.java)
    private val manager get() = app.getSystemService(NotificationManager::class.java)

    // ---- by the clock ----

    /** Sets the next alarms. Safe to call at any time; has to be called after every change of the settings. */
    fun schedule() {
        val now = ZonedDateTime.now()
        val (wake, rest) = NudgeRules.events(prefs.nudges, prefs.medicines).partition { it.kind == NudgeKind.ALARM }
        val snooze = prefs.snoozeUntil.takeIf { it > System.currentTimeMillis() }
        val at = listOfNotNull(NudgeRules.next(wake, now)?.first?.toInstant()?.toEpochMilli(), snooze).minOrNull()
        set(CODE_ALARM, at) { t, i ->
            // The phone shows this one as a real alarm and never delays it.
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(t, open("alarm", CODE_ALARM)), i)
        }
        // Realme and Oppo phones deliver even "exact" alarms minutes to hours late. Only what counts as an alarm clock
        // comes on time, and for medicines that matters more than the alarm icon it puts in the status bar.
        val (pills, others) = rest.partition { it.kind == NudgeKind.MEDICINE }
        set(CODE_MEDICINE, NudgeRules.next(pills, now)?.first?.toInstant()?.toEpochMilli()) { t, i ->
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(t, open("medicine", CODE_MEDICINE)), i)
        }
        set(CODE_CLOCK, NudgeRules.next(others, now)?.first?.toInstant()?.toEpochMilli()) { t, i ->
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, i)
        }
        set(CODE_FAST, hub.fast.value?.end?.takeIf { it > System.currentTimeMillis() }) { t, i -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, i) }
    }

    private fun set(code: Int, at: Long?, exact: (Long, PendingIntent) -> Unit) {
        val i = PendingIntent.getBroadcast(
            app, code, Intent(app, Receiver::class.java).setAction(ACTION_DUE).putExtra(EXTRA_AT, at ?: 0L).putExtra(EXTRA_CODE, code),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        alarms.cancel(i)
        if (at == null) return
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) exact(at, i)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, i)
    }

    private suspend fun onDue(code: Int, at: Long) {
        if (code == CODE_FAST) { hub.fast.value?.takeIf { it.end <= System.currentTimeMillis() + 60_000 }?.let { showFastDone(it.hours) }; return }
        val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        // Far too late (the phone was off): an alarm or a glass of water from hours ago helps nobody.
        val late = System.currentTimeMillis() - at > 60 * 60_000L
        val due = NudgeRules.dueAt(NudgeRules.events(prefs.nudges, prefs.medicines), time)
        // The alarm may have just started the app: what was logged today has to be read first.
        if (code != CODE_ALARM) withTimeoutOrNull(5_000) { hub.logs.data.first { it.loaded } }
        if (code == CODE_ALARM) {
            if (!late && (due.any { it.kind == NudgeKind.ALARM } || prefs.snoozeUntil == at)) ring()
            prefs.snoozeUntil = 0
        } else due.filter { it.kind != NudgeKind.ALARM && (it.kind == NudgeKind.MEDICINE) == (code == CODE_MEDICINE) }.forEach { e ->
            when (e.kind) {
                NudgeKind.MEDICINE -> showMedicine(e.id!!, e.minute)
                NudgeKind.WATER -> if (!late) showWater()
                NudgeKind.WEIGH -> if (!late && hub.logs.data.value.on(LogKind.WEIGHT, LocalDate.now()).isEmpty()) showWeighTime()
                NudgeKind.FAST -> if (!late && hub.fast.value == null) showFastTime()
                NudgeKind.WEEK, NudgeKind.ALARM -> {
                    // The phone may have started the app only for this: give the numbers a moment.
                    withTimeoutOrNull(8_000) { hub.insights.filterNotNull().first() }
                    showWeek()
                }
            }
        }
        schedule()
    }

    fun showMedicine(id: String, minute: Int) {
        val m = prefs.medicines.firstOrNull { it.id == id } ?: return
        // Already ticked off in the app.
        if (hub.logs.data.value.on(LogKind.MEDICINE, LocalDate.now()).any { it.extra == id && it.value2?.toInt() == minute }) return
        val n = medicineNotification(id, minute)
        val taken = PendingIntent.getBroadcast(
            app, n, Intent(app, Receiver::class.java).setAction(ACTION_TAKEN).putExtra(EXTRA_ID, id).putExtra(EXTRA_MINUTE, minute),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        notify(n, IslandKind.MEDICINE, "Time for ${m.name}", listOf(m.dose, SleepAnalysis.clockOfMinutes(minute)).filter { it.isNotBlank() }.joinToString(" · "), "medicine", listOf("Taken" to taken), lockedTitle = "Time for a medicine")
        buzzIfWanted()
    }

    private fun showWater() {
        val x = hub.insights.value
        val had = hub.logs.data.value.on(LogKind.WATER, LocalDate.now()).sumOf { it.value }.toInt()
        val goal = x?.goals?.waterMl ?: prefs.waterGoal
        if (had >= goal) return
        val add = PendingIntent.getBroadcast(
            app, ID_WATER, Intent(app, Receiver::class.java).setAction(ACTION_WATER), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        notify(ID_WATER, IslandKind.WATER, "Time for a glass of water", "%.1f of %.1f litres today".format(had / 1000.0, goal / 1000.0), "water", listOf("I drank 250 ml" to add))
        buzzIfWanted()
    }

    fun showWeek() {
        val x = hub.insights.value ?: return
        val week = x.days.filter { it.date > x.date.minusDays(8) && it.date < x.date }
        fun mean(p: (com.corewatch.companion.insights.DayFacts) -> Int?) = week.mapNotNull(p).filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()?.toInt()
        val parts = listOfNotNull(
            mean { it.steps }?.let { "%,d steps a day".format(it) }, mean { it.sleepMin }?.let { "${Scores.hm(it)} of sleep a night" }, "${week.sumOf { it.activeMin }} active minutes",
        )
        notify(ID_WEEK, IslandKind.WEEK, "Your week in numbers", parts.joinToString(", ") + ".", "report")
    }

    private fun showWeighTime() = notify(
        ID_WEIGH, IslandKind.WEIGHT, "Time to weigh yourself", if (prefs.scaleAddress.isEmpty()) "Best in the morning, before breakfast." else "Just step on the scale, the app takes in the weight on its own.", "weight",
    )

    private fun showFastTime() {
        val start = PendingIntent.getBroadcast(app, ID_FAST, Intent(app, Receiver::class.java).setAction(ACTION_FAST), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notify(ID_FAST, IslandKind.FAST, "Time to start your fast", "${prefs.fastHours} hours without food from now on.", "fasting", listOf("Start now" to start))
    }

    private fun showFastDone(hours: Int) {
        notify(ID_FAST, IslandKind.FAST, "Fast complete", "You went $hours hours without food. End it in the app when you eat.", "fasting", short = "$hours h")
        buzzIfWanted()
    }

    /** A weight that came from the scale while the app was closed. */
    fun showWeighed(e: LogEntry, before: LogEntry?) {
        val kg = "%.1f kg".format(e.value)
        val who = prefs.people.firstOrNull { it.id == e.text }?.name
        if (e.kind == LogKind.GUEST_WEIGHT && who == null) {
            notify(ID_WEIGHED, IslandKind.WEIGHT, "Whose weight is this?", "$kg doesn't fit anybody's last weight. Tap to say whose it is.", "weight", short = kg, lockedTitle = "A new weight")
            return
        }
        val change = before?.let { b ->
            val d = (Math.round(e.value * 10) - Math.round(b.value * 10)) / 10.0
            if (kotlin.math.abs(d) < 0.05) "The same as last time." else "%.1f kg %s than last time.".format(kotlin.math.abs(d), if (d > 0) "more" else "less")
        } ?: "Your first weight from the scale."
        notify(ID_WEIGHED, IslandKind.WEIGHT, if (who == null) kg else "$who: $kg", change, if (who == null) "weight" else "person:${e.text}", short = kg, lockedTitle = "A new weight")
    }

    /** Debug builds: shows a reminder now, to see how it looks. */
    fun showTest(kind: String) = when (kind) {
        "weigh" -> showWeighTime()
        "fast" -> showFastTime()
        "fast_done" -> showFastDone(prefs.fastHours)
        "move" -> showMove(90)
        "water" -> showWater()
        else -> showHeart(130)
    }

    // ---- from the watch's data ----

    fun onSynced() {
        val s = prefs.nudges
        val now = ZonedDateTime.now()
        val ms = now.toInstant().toEpochMilli()
        val data = hub.repo.data.value
        val workout = (hub.sportState.value ?: 0) != 0 || data.of(ReadingType.EXERCISE).any { ms - (it.endTime ?: it.time) < 30 * 60_000L }
        if (s.move) {
            val hour = now.withMinute(0).withSecond(0).withNano(0).toInstant().toEpochMilli()
            val steps = data.since(ReadingType.STEPS, hour).sumOf { it.value }.toInt()
            if (NudgeRules.moveDue(now, steps, hub.worn.value, workout, prefs.lastMoveShown, hub.resting)) {
                prefs.lastMoveShown = NudgeRules.hourKey(now)
                showMove(steps)
            }
        }
        if (s.heart) data.latest(ReadingType.HEART_RATE)?.let { hr ->
            val before = data.since(ReadingType.STEPS, hr.time - 30 * 60_000L).sumOf { it.value }.toInt()
            if (NudgeRules.heartDue(ms, hr.time, hr.value.toInt(), s.heartHigh, before, workout, prefs.lastHeartShown)) {
                prefs.lastHeartShown = ms
                showHeart(hr.value.toInt())
            }
        }
    }

    private fun showMove(steps: Int) {
        notify(ID_MOVE, IslandKind.MOVE, "Time to move", "$steps steps this hour. ${250 - steps} more make it an active hour, that's about 3 minutes.", "move")
        buzzIfWanted()
    }

    private fun showHeart(bpm: Int) = notify(
        ID_HEART, IslandKind.HEART, "High heart rate: $bpm bpm",
        "It went over your limit of ${prefs.nudges.heartHigh} while you seemed to be sitting still. Stress, coffee, fever or a loose strap can cause it. " +
            "If it happens often, or you feel unwell, talk to a doctor.", "stress", short = "$bpm",
    )

    /** Tells about a goal reached or a badge earned today, once. New badges are kept for good. */
    suspend fun onInsights(x: Insights) {
        val s = prefs.nudges
        if (x.today.steps >= x.goals.steps && prefs.lastGoalShown != x.today.day) {
            prefs.lastGoalShown = x.today.day
            if (s.cheer && !x.restMode.on) notify(ID_GOAL, IslandKind.GOAL, "Step goal reached", "%,d steps today. Well done!".format(x.today.steps), "move")
        }
        val kept = hub.logs.data.value.takeIf { it.loaded }?.of(LogKind.BADGE)?.mapNotNull { it.extra }?.toSet() ?: return
        val fresh = x.badges.filter { it.earned != null && it.id !in kept }
        if (fresh.isEmpty()) return
        hub.logs.put(fresh.map { b ->
            LogEntry(LogKind.BADGE, b.earned!!.atTime(12, 0).atZone(x.zone).toInstant().toEpochMilli(), text = b.name, extra = b.id, id = "badge-${b.id}")
        })
        val today = fresh.filter { it.earned == x.date }
        if (s.cheer && prefs.badgesStarted && today.isNotEmpty()) {
            notify(ID_BADGE, IslandKind.BADGE, if (today.size == 1) "New badge: ${today[0].name}" else "${today.size} new badges", today.joinToString { it.text }, "badges")
        }
        prefs.badgesStarted = true
    }

    // ---- the alarm on the wrist ----

    private var ringing: Job? = null

    /** What the alarm screen says while it rings, null when it doesn't. */
    val ringingText = MutableStateFlow<String?>(null)

    /**
     * Buzzes the watch every few seconds for up to three minutes. When the watch isn't linked or isn't worn the phone
     * rings instead, so nobody oversleeps because of an empty watch battery.
     */
    fun ring(onWrist: Boolean = hub.ble.state.value == ConnState.CONNECTED && hub.worn.value != false) {
        ringing?.cancel()
        Log.i("CoreWatch", "Alarm: ${if (onWrist) "buzzing the watch" else "ringing on the phone"}")
        // While the phone is in use the island has the buttons. When the phone itself rings, the alarm screen opens instead.
        val inIsland = onWrist && hub.island.takesAlarm()
        val text = when {
            onWrist -> "Your watch is buzzing."
            hub.ble.state.value == ConnState.CONNECTED -> "You aren't wearing the watch, so the phone rings."
            else -> "The watch isn't connected, so the phone rings."
        }
        ringingText.value = text
        fun action(name: String, code: Int) = PendingIntent.getBroadcast(
            app, code, Intent(app, Receiver::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        notify(
            ID_ALARM, IslandKind.ALARM, "Good morning", text, "alarm",
            listOf("Stop" to action(ACTION_STOP, ID_ALARM), "Snooze 9 min" to action(ACTION_SNOOZE, ID_ALARM + 1000)),
            channel = if (inIsland) CHANNEL_ISLAND else if (onWrist) CHANNEL_WRIST else CHANNEL_RING, insistent = !onWrist,
        )
        // With the app open no notification is needed to get to the buttons. From the background Android only allows this
        // while the island's service is switched on.
        if (!inIsland) runCatching { app.startActivity(alarmScreen()) }
        ringing = hub.scope.launch {
            repeat((RING_MS / 6_000).toInt()) {
                if (onWrist && hub.ble.state.value == ConnState.CONNECTED) hub.ble.protocol.findWatch()
                delay(6_000)
            }
            stopRinging()
        }
    }

    fun stopRinging() {
        ringing?.cancel()
        ringing = null
        ringingText.value = null
        clear(ID_ALARM)
    }

    fun snooze() {
        stopRinging()
        prefs.snoozeUntil = (System.currentTimeMillis() / 60_000 + 9) * 60_000
        schedule()
    }

    private fun buzzIfWanted() {
        if (prefs.nudges.buzz && hub.ble.state.value == ConnState.CONNECTED && hub.faceUploadProgress.value == null) hub.ble.protocol.findWatch()
    }

    // ---- showing them ----

    private fun page(page: String?) =
        Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_PAGE, page).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    private fun open(page: String?, code: Int) = PendingIntent.getActivity(app, code, page(page), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Takes a message away, both the notification and the one in the island. */
    private fun clear(id: Int) {
        manager.cancel(id)
        hub.island.dismiss(id)
    }

    private fun notify(
        id: Int, kind: IslandKind, title: String, text: String, page: String?, actions: List<Pair<String, PendingIntent>> = emptyList(), channel: String = CHANNEL, insistent: Boolean = false,
        short: String = kind.short, lockedTitle: String = title,
    ) {
        createChannels()
        fun base() = Notification.Builder(app, channel).setSmallIcon(R.drawable.ic_notify).setContentIntent(open(page, id)).setAutoCancel(true)
        // On a locked screen that hides private content only the app's name shows, not the health data.
        val public = base().setContentTitle("Core Health").setContentText("New reminder").build()
        val n = base().setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(public)
        if (id == ID_ALARM) {
            val screen = PendingIntent.getActivity(app, ID_ALARM + 2000, alarmScreen(), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            // On a locked or dark phone Android opens the alarm screen; on one in use it shows the notification.
            n.setCategory(Notification.CATEGORY_ALARM).setOngoing(true).setTimeoutAfter(RING_MS).setContentIntent(screen)
            if (channel != CHANNEL_ISLAND) n.setFullScreenIntent(screen, true)
        }
        actions.forEach { (label, i) -> n.addAction(Notification.Action.Builder(null, label, i).build()) }
        manager.notify(id, n.build().apply { if (insistent) flags = flags or Notification.FLAG_INSISTENT })
        if (id == ID_ALARM) {
            if (channel == CHANNEL_ISLAND) hub.island.show(IslandMessage(id, kind, title, text, actions.map { (label, i) -> label to { i.send() } }, lasts = RING_MS) { app.startActivity(alarmScreen()) })
        } else hub.island.show(IslandMessage(id, kind, title, text, actions.map { (label, i) -> label to { i.send() } }, short, lockedTitle) { manager.cancel(id); app.startActivity(page(page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
    }

    private fun alarmScreen() = Intent(app, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun createChannels() {
        if (manager.getNotificationChannel(CHANNEL_ISLAND) != null) return
        val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(CHANNEL_WRIST, "Alarm on the watch", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ISLAND, "Alarm in the island", NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_RING, "Alarm on the phone", NotificationManager.IMPORTANCE_HIGH).apply { setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), sound); enableVibration(true) },
        )
    }

    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val hub = (context.applicationContext as CoreWatchApp).hub
            val n = hub.nudges
            when (intent.action) {
                ACTION_DUE -> {
                    val pending = goAsync()
                    hub.scope.launch { try { n.onDue(intent.getIntExtra(EXTRA_CODE, 0), intent.getLongExtra(EXTRA_AT, 0)) } finally { pending.finish() } }
                }
                ACTION_STOP -> n.stopRinging()
                ACTION_SNOOZE -> n.snooze()
                ACTION_FAST -> { if (hub.fast.value == null) hub.startFast(); n.clear(ID_FAST) }
                ACTION_WATER -> { hub.logs.add(LogEntry(LogKind.WATER, System.currentTimeMillis(), 250.0)); n.clear(ID_WATER) }
                ACTION_TAKEN -> {
                    val id = intent.getStringExtra(EXTRA_ID) ?: return
                    val minute = intent.getIntExtra(EXTRA_MINUTE, 0)
                    hub.takeMedicine(id, minute)
                    n.clear(medicineNotification(id, minute))
                }
            }
        }
    }

    companion object {
        private const val CHANNEL = "reminders"
        private const val CHANNEL_WRIST = "alarm_wrist"
        private const val CHANNEL_RING = "alarm_phone"
        private const val CHANNEL_ISLAND = "alarm_island"
        private const val ACTION_DUE = "com.corewatch.DUE"
        private const val ACTION_STOP = "com.corewatch.ALARM_STOP"
        private const val ACTION_SNOOZE = "com.corewatch.ALARM_SNOOZE"
        private const val ACTION_WATER = "com.corewatch.DRANK"
        private const val ACTION_TAKEN = "com.corewatch.TAKEN"
        private const val ACTION_FAST = "com.corewatch.FAST"
        private const val EXTRA_AT = "at"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_ID = "id"
        private const val EXTRA_MINUTE = "minute"
        private const val RING_MS = 180_000L
        private const val CODE_ALARM = 21
        private const val CODE_CLOCK = 22
        private const val CODE_MEDICINE = 23
        private const val CODE_FAST = 24
        private const val ID_MOVE = 31
        private const val ID_WATER = 32
        private const val ID_HEART = 33
        private const val ID_WEEK = 34
        private const val ID_GOAL = 35
        private const val ID_BADGE = 36
        private const val ID_ALARM = 37
        private const val ID_WEIGH = 38
        private const val ID_WEIGHED = 39
        private const val ID_FAST = 40
        private fun medicineNotification(id: String, minute: Int) = 10_000 + Math.floorMod("$id@$minute".hashCode(), 50_000)
    }
}
