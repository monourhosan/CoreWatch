package com.corewatch.companion

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.ble.FissionProtocol
import com.corewatch.companion.ble.TodaySummary
import com.corewatch.companion.ble.WatchBleClient
import com.corewatch.companion.ble.WatchEvent
import com.corewatch.companion.ble.WatchLinkService
import com.corewatch.companion.data.AppPrefs
import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.LogRepository
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingRepository
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.WalkRepair
import com.corewatch.companion.health.HealthConnectManager
import com.corewatch.companion.insights.Goals
import com.corewatch.companion.insights.Insights
import com.corewatch.companion.insights.InsightsBuilder
import com.corewatch.companion.insights.RestMode
import com.corewatch.companion.island.Island
import com.corewatch.companion.island.IslandFeed
import com.corewatch.companion.reminders.Nudges
import com.corewatch.companion.reminders.Reminders
import com.corewatch.companion.scale.BodyReport
import com.corewatch.companion.scale.FatSource
import com.corewatch.companion.scale.Part
import com.corewatch.companion.scale.Person
import com.corewatch.companion.scale.Resistance
import com.corewatch.companion.scale.ScaleReader
import com.corewatch.companion.scale.ScaleStep
import com.corewatch.companion.scale.Weighing
import com.corewatch.companion.scale.Whose
import com.corewatch.companion.sleep.Profile
import com.corewatch.companion.sleep.SleepAnalysis
import com.corewatch.companion.sleep.SleepReport
import com.corewatch.companion.sleep.Verdict
import com.corewatch.companion.widget.TodayWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class CoreWatchApp : Application() {
    /** Everything that has to keep working while no screen is open. */
    val hub by lazy { WatchHub(this) }
}

data class HealthState(
    val availability: HealthConnectManager.Availability = HealthConnectManager.Availability.NOT_SUPPORTED,
    val grantedCount: Int = 0,
    val totalCount: Int = 0,
    val syncing: Boolean = false,
    val lastSync: Long = 0L,
    val autoSync: Boolean = true,
) {
    val allGranted get() = totalCount > 0 && grantedCount == totalCount
}

/**
 * The one place that owns the watch link, the stored readings and the Health Connect sync. There is exactly one per
 * app process, shared by the screens ([AppViewModel]) and the link service, so closing or reopening the app neither
 * loses readings nor starts a second connection that competes with the first.
 */
class WatchHub(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val prefs = AppPrefs(app)
    val repo = ReadingRepository(app, scope)
    val health = HealthConnectManager(app)
    val reminders = Reminders(app, prefs)

    /** What the user writes down: water, food, mood, medicines and so on. */
    val logs = LogRepository(app, scope)
    val nudges = Nudges(app, this)

    /** The black island around the phone's camera, while other apps or the lock screen are in front. */
    val island = Island(app, prefs)
    val ble = WatchBleClient(
        app,
        FissionProtocol(
            loadBindKey = { prefs.bindKey }, saveBindKey = { prefs.bindKey = it },
            lastCompleteSync = { prefs.lastCompleteSync }, lastFullSync = { prefs.lastFullSync },
        ),
        loadAddressType = { prefs.addressType }, saveAddressType = { if (it != prefs.addressType) prefs.addressType = it },
    )

    /** The bathroom scale: listened to while one of its pages is open and, when the user wants that, all the time. */
    val scale = ScaleReader(app, ::mayUseBluetooth, ::weighed)
    /** Address of the user's scale, empty while none was chosen. */
    val scaleAddress = MutableStateFlow(prefs.scaleAddress)
    val scaleAlways = MutableStateFlow(prefs.scaleAlways)
    val people = MutableStateFlow(prefs.people)
    private val oneWeighing = Mutex()

    /** The fast that is going on, or null. */
    val fast = MutableStateFlow(readFast())

    /** Today's totals straight from the watch. */
    val todaySummary = MutableStateFlow<TodaySummary?>(null)
    val battery = MutableStateFlow<Int?>(null)
    val liveHeartRate = MutableStateFlow<Int?>(null)

    /** Whether the watch was on the wrist at its last heart-rate checks; null until it has said. */
    val worn = MutableStateFlow<Boolean?>(null)

    /** Workout state on the watch: 0 idle, 1 running, 2 paused; null until the watch has said. */
    val sportState = MutableStateFlow<Int?>(null)
    val activeSport = MutableStateFlow(prefs.lastSport)

    /** Watch-face upload progress 0..100 while sending, null otherwise. */
    val faceUploadProgress = MutableStateFlow<Int?>(null)

    /** Name of the face being installed; it joins [myFaces] when the watch has taken it. */
    var pendingFaceName: String? = null

    /** Faces installed from the app, newest first. */
    val myFaces = MutableStateFlow(prefs.myFaces)
    fun setMyFaces(list: List<String>) { prefs.myFaces = list; myFaces.value = list }

    val profile = MutableStateFlow(Profile(prefs.ageYears, prefs.heightCm, prefs.weightKg))
    val sleepGoalMin = MutableStateFlow(prefs.sleepGoalMin)

    val goals = MutableStateFlow(prefs.goals)

    /** To be called after changing anything in [prefs] that [Goals] holds. */
    fun goalsChanged() { goals.value = prefs.goals }

    /** Scores, trends and advice, worked out again whenever something they depend on changes. Null until the first time. */
    val insights = MutableStateFlow<Insights?>(null)

    val healthState = MutableStateFlow(HealthState(lastSync = prefs.lastSync, autoSync = prefs.autoSync))

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages
    fun say(text: String) { _messages.tryEmit(text) }

    /** When the watch last delivered everything it was asked for, or 0. */
    val watchSyncedAt = MutableStateFlow(prefs.lastCompleteSync)

    private var lastStoredHr = 0L

    init {
        scope.launch { ble.events.collect { handle(it) } }

        // Hold the link service while there is a watch to stay linked to, so the phone doesn't freeze the app when the
        // screen goes off.
        scope.launch {
            combine(ble.state, faceUploadProgress) { s, p -> s to p }.collect { (s, p) ->
                when {
                    // Idle for a moment only (just started, or switching) when a link is wanted: leave the service alone.
                    s == ConnState.IDLE -> if (!linkWanted) WatchLinkService.stop()
                    p != null -> WatchLinkService.show(app, "Sending watch face… $p%", busy = true)
                    s == ConnState.CONNECTED -> WatchLinkService.show(app, "Connected to ${ble.connectedName.value ?: "your watch"}", busy = true)
                    s == ConnState.WAITING -> WatchLinkService.show(app, "Waiting for your watch. Tap the watch to wake it.", busy = false)
                    else -> WatchLinkService.show(app, s.label, busy = s != ConnState.BLUETOOTH_OFF)
                }
            }
        }
        // Health Connect: shortly after each batch of new readings (see handle), and every 15 minutes for the rest.
        scope.launch {
            delay(10_000)
            while (true) {
                if (prefs.autoSync) syncHealth(silent = true)
                delay(15 * 60_000L)
            }
        }
        if (!prefs.walkHeartFixed) scope.launch {
            val n = repo.remove(WalkRepair::wrong)
            // The next sync asks for all workouts again, now with their real heart rate.
            prefs.lastFullSync = 0L
            prefs.walkHeartFixed = true
            Log.i("CoreWatch", "Removed $n heart rates in workouts that were steps a minute")
        }
        refreshHealth()
        reminders.scheduleBedtime()
        nudges.schedule()
        useScale()
        keepInsightsFresh()
        IslandFeed(app, this).start()
    }

    private fun keepInsightsFresh() {
        val builder = InsightsBuilder()
        // The day goes on without new readings too: the energy curve falls, and at midnight a new day starts.
        val clock = flow { while (true) { emit(Unit); delay(10 * 60_000L) } }
        scope.launch {
            combine(repo.data, logs.data, goals, todaySummary, clock) { d, l, g, s, _ -> Input(d, l, g, s) }.collectLatest { i ->
                if (!i.data.loaded || !i.logs.loaded) return@collectLatest
                // A sync brings many batches one after the other; wait for a pause.
                delay(if (insights.value == null) 0 else 400)
                runCatching {
                    val stored = logs.days()
                    val t0 = System.currentTimeMillis()
                    val x = withContext(Dispatchers.Default) { builder.build(i.data, i.logs, stored, i.goals, i.live, t0, ZoneId.systemDefault()) }
                    Log.i("CoreWatch", "Insights over ${x.days.size} days in ${System.currentTimeMillis() - t0} ms")
                    insights.value = x
                    logs.saveDays(x.days.dropLast(1).filter { it.hasData })
                    nudges.onInsights(x)
                    TodayWidget.update(app, x)
                }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it else Log.e("CoreWatch", "Couldn't work out the insights", it) }
            }
        }
    }

    private class Input(val data: com.corewatch.companion.data.Readings, val logs: com.corewatch.companion.data.Logs, val goals: Goals, val live: TodaySummary?)

    /** Notes down that a medicine planned for [minute] was taken today. Pressing twice doesn't count it twice. */
    fun takeMedicine(id: String, minute: Int) {
        val m = prefs.medicines.firstOrNull { it.id == id } ?: return
        logs.add(LogEntry(LogKind.MEDICINE, System.currentTimeMillis(), value2 = minute.toDouble(), text = m.name, extra = id, id = "med-$id-${LocalDate.now()}-$minute"))
    }

    // ---------- Weight and the bathroom scale ----------

    private fun useScale() = scale.use(prefs.scaleAddress.ifEmpty { null }, prefs.scaleAlways)
    fun setScale(address: String) { prefs.scaleAddress = address; scaleAddress.value = address; useScale() }
    fun setScaleAlways(on: Boolean) { prefs.scaleAlways = on; scaleAlways.value = on; useScale() }

    private fun weighed(step: ScaleStep.Done, time: Long) {
        scope.launch {
            oneWeighing.withLock {
                val l = logs.data.first { it.loaded }
                val all = l.of(LogKind.WEIGHT) + l.of(LogKind.GUEST_WEIGHT)
                // Stepping on again right away, or the resistance that comes a moment later, is still the same weighing.
                val same = all.filter { Weighing(it).repeatedBy(step.kg, time) }.maxByOrNull { it.time }
                val e = same?.copy(value = step.kg, extra = Weighing.extra(step.ohm ?: Weighing(same).ohm)) ?: run {
                    val who = known(l, time).let { k -> if (k.isEmpty() && prefs.people.isNotEmpty()) null else Whose.of(step.kg, time, k) }
                    LogEntry(if (who == Whose.ME) LogKind.WEIGHT else LogKind.GUEST_WEIGHT, time, step.kg, text = if (who == Whose.ME) "" else who.orEmpty(), extra = Weighing.extra(step.ohm))
                }
                logs.put(listOf(e))
                weightChanged()
                if (same?.value != step.kg && !scale.pageOpen) nudges.showWeighed(e, all.filter { it.kind == e.kind && it.text == e.text && it.time < e.time }.maxByOrNull { it.time })
            }
        }
    }

    /** The last weight of everybody who uses the scale. */
    private fun known(l: com.corewatch.companion.data.Logs, now: Long): List<Whose.Known> = buildList {
        val mine = l.of(LogKind.WEIGHT).lastOrNull { it.time < now }
        if (mine != null) add(Whose.Known(Whose.ME, mine.value, mine.time)) else if (prefs.weightKg > 0) add(Whose.Known(Whose.ME, prefs.weightKg.toDouble(), 0))
        prefs.people.forEach { p -> l.of(LogKind.GUEST_WEIGHT).lastOrNull { it.text == p.id && it.time < now }?.let { add(Whose.Known(p.id, it.value, it.time)) } }

    }

    /** Says whose weight it is: [Whose.ME] or the id of a person. */
    fun giveWeight(e: LogEntry, who: String) {
        scope.launch {
            logs.put(listOf(if (who == Whose.ME) e.copy(kind = LogKind.WEIGHT, text = "") else e.copy(kind = LogKind.GUEST_WEIGHT, text = who)))
            weightChanged()
        }
    }

    fun logWeight(kg: Double, fat: Double?) { scope.launch { logs.put(listOf(LogEntry(LogKind.WEIGHT, System.currentTimeMillis(), kg, fat))); weightChanged() } }
    fun removeWeight(id: String) { scope.launch { logs.delete(listOf(id)); weightChanged() } }

    /** The latest weight is also the one all calculations use. */
    private fun weightChanged() {
        val kg = logs.data.value.latest(LogKind.WEIGHT)?.value?.toFloat() ?: return
        if (kg != prefs.weightKg) { prefs.weightKg = kg; profile.update { it.copy(weightKg = kg) }; goalsChanged() }
        scheduleAutoSync()
    }

    fun setPeople(list: List<Person>) {
        val gone = prefs.people.map { it.id } - list.map { it.id }.toSet()
        prefs.people = list; people.value = list
        if (gone.isNotEmpty()) scope.launch { logs.delete(logs.data.value.of(LogKind.GUEST_WEIGHT).filter { it.text in gone }.map { it.id }) }
    }

    // ---------- Fasting ----------

    data class Fast(val start: Long, val hours: Int) { val end get() = start + hours * 3_600_000L }
    private fun readFast() = if (prefs.fastStart > 0) Fast(prefs.fastStart, prefs.fastHours) else null

    fun startFast(hours: Int = prefs.fastHours, start: Long = System.currentTimeMillis()) {
        prefs.fastHours = hours; prefs.fastStart = start
        fast.value = readFast()
        nudges.schedule()
    }

    /** Ends the fast. One of less than an hour was a mistake and isn't kept. */
    fun endFast() {
        val f = fast.value ?: return
        val minutes = (System.currentTimeMillis() - f.start) / 60_000
        if (minutes >= 60) logs.add(LogEntry(LogKind.FAST, f.start, minutes.toDouble(), f.hours.toDouble(), id = "fast-${f.start}"))
        else say("Shorter than an hour, so it wasn't saved")
        prefs.fastStart = 0
        fast.value = null
        nudges.schedule()
    }

    private suspend fun handle(e: WatchEvent) {
        when (e) {
            is WatchEvent.HeartRate -> {
                liveHeartRate.value = e.bpm
                val now = System.currentTimeMillis()
                // Keep one sample every 30 s so storage and Health Connect aren't flooded.
                if (now - lastStoredHr >= 30_000) {
                    lastStoredHr = now
                    store(listOf(Reading(type = ReadingType.HEART_RATE, time = now, value = e.bpm.toDouble())))
                }
            }
            is WatchEvent.Battery -> {
                battery.value = e.percent
                reminders.onBattery(e.percent, e.charging)
            }
            is WatchEvent.SportState -> {
                sportState.value = e.state
                e.sport?.let { if (e.state != 0) activeSport.value = it }
            }
            is WatchEvent.Notice -> say(e.text)
            is WatchEvent.Readings -> store(e.readings)
            is WatchEvent.SyncDone -> {
                // The next sync starts from here, but only when everything arrived and is safely stored.
                if (e.complete && repo.allSaved()) {
                    prefs.lastCompleteSync = e.startedAt
                    if (e.full) prefs.lastFullSync = e.startedAt
                    watchSyncedAt.value = e.startedAt
                }
                if (morning?.isActive != true) morning = scope.launch { morningNotice() }
                nudges.onSynced()
            }
            is WatchEvent.Worn -> worn.value = e.worn
            is WatchEvent.Info -> Unit
            is WatchEvent.FaceUpload -> when {
                e.error != null -> {
                    faceUploadProgress.value = null
                    pendingFaceName = null
                    say("Watch face not installed: ${e.error}")
                }
                e.done -> {
                    faceUploadProgress.value = null
                    pendingFaceName?.let { n -> setMyFaces((listOf(n) + myFaces.value.filter { it != n }).take(12)) }
                    pendingFaceName = null
                    say("Watch face installed")
                }
                else -> faceUploadProgress.value = e.percent
            }
            is WatchEvent.Summary -> {
                todaySummary.value = e.summary
                e.summary.battery?.let { battery.value = it }
                e.summary.heartRate?.let { liveHeartRate.value = it }
            }
        }
    }

    private var morning: Job? = null
    private var lastChange = 0L

    private suspend fun morningNotice() {
        // The body signs have to know the night that just arrived. When working them out fails, the summary comes without them.
        val x = withTimeoutOrNull(15_000) { insights.filterNotNull().first { it.now >= lastChange } }
        val nights = repo.data.value.of(ReadingType.SLEEP)
        withContext(Dispatchers.Default) { reminders.onSynced(nights, x?.signs, resting, ::analyse) }
    }

    /** Rest mode is on: the user is ill, and everything that asks for movement waits. */
    val resting: Boolean get() = RestMode.on(logs.data.value, LocalDate.now(), ZoneId.systemDefault())

    fun setResting(on: Boolean) {
        val day = LocalDate.now()
        val id = "rest-$day"
        val began = logs.data.value.on(LogKind.REST, day).any { it.id == id && it.value > 0 }
        // Ending it on the day it began means that it never was on.
        if (!on && began && insights.value?.restMode?.since == day) logs.remove(id)
        else logs.add(LogEntry(LogKind.REST, System.currentTimeMillis(), if (on) 1.0 else 0.0, id = id))
    }

    private suspend fun store(readings: List<Reading>) {
        val changed = repo.addAll(readings)
        if (changed == 0) return
        lastChange = System.currentTimeMillis()
        Log.i("CoreWatch", "$changed new or changed readings (${readings.first().type})")
        scheduleAutoSync()
    }

    // ---------- Watch ----------

    private fun mayUseBluetooth(): Boolean {
        val needed = if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        return needed.all { ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED }
    }

    /** There is a watch to link to, and the user has not disconnected it. */
    private val linkWanted get() = prefs.linkWanted && prefs.watchAddress.isNotEmpty()

    fun connect() {
        if (prefs.watchAddress.isEmpty()) { say("Choose your watch first: My Watch > General > Scan nearby"); return }
        prefs.linkWanted = true
        ble.connect(prefs.watchAddress)
    }

    fun disconnect() {
        prefs.linkWanted = false
        ble.disconnect()
    }

    /** Makes sure the watch is linked or being looked for, unless the user disconnected it. */
    fun resumeLink() {
        when {
            !linkWanted || !mayUseBluetooth() -> if (ble.state.value == ConnState.IDLE) WatchLinkService.stop()
            ble.state.value == ConnState.IDLE -> connect()
            else -> ble.lookAgain()
        }
    }

    // ---------- Sleep report ----------

    fun analyse(night: Reading): SleepReport? =
        runCatching { SleepAnalysis.analyse(repo.data.value.all, profile.value, sleepGoalMin.value, night) }.getOrNull()

    /** The sleep report as a Health Connect title and notes, or null when it cannot be worked out. */
    private fun sleepNotes(night: Reading): Pair<String, String>? = analyse(night)?.let { r ->
        val notes = buildString {
            appendLine("${r.title}. Sleep score ${r.score}/100.")
            appendLine()
            appendLine(r.summary)
            appendLine()
            r.factors.forEach { appendLine("- ${it.name}: ${it.value} (${when (it.verdict) { Verdict.GOOD -> "good"; Verdict.OK -> "fair"; else -> "needs work" }})") }
            appendLine()
            appendLine("To improve:")
            r.improve.take(3).forEach { appendLine("- $it") }
            append("Wellness estimate from a wrist watch, not medical advice. Made by CoreWatch.")
        }
        "Sleep ${r.score}/100 - ${r.title}" to notes
    }

    // ---------- Health Connect ----------

    fun refreshHealth() {
        scope.launch {
            val availability = withContext(Dispatchers.IO) { health.availability() }
            val granted = runCatching { withContext(Dispatchers.IO) { health.grantedPermissions() } }.getOrDefault(emptySet())
            healthState.update {
                it.copy(availability = availability, grantedCount = granted.count { p -> p in health.permissions }, totalCount = health.permissions.size)
            }
        }
    }

    fun setAutoSync(on: Boolean) {
        prefs.autoSync = on
        healthState.update { it.copy(autoSync = on) }
    }

    private var autoSyncJob: Job? = null

    /** Syncs to Health Connect 20 s after the last batch of readings (a watch sync sends several batches). */
    private fun scheduleAutoSync() {
        if (!prefs.autoSync) return
        autoSyncJob?.cancel()
        autoSyncJob = scope.launch {
            delay(20_000)
            syncHealth(silent = true)
        }
    }

    fun syncHealth(silent: Boolean = false) {
        if (healthState.value.syncing) return
        healthState.update { it.copy(syncing = true) }
        scope.launch {
            try {
                val granted = runCatching { withContext(Dispatchers.IO) { health.grantedPermissions() } }.getOrDefault(emptySet())
                healthState.update { it.copy(grantedCount = granted.count { p -> p in health.permissions }) }
                if (granted.isEmpty()) {
                    if (!silent) say("Allow Health Connect access first")
                    return@launch
                }
                oneTimeRepairs()
                repo.allSaved()
                val data = repo.data.value
                val pending = data.all.filterNot { it.synced }
                val written = if (pending.isEmpty()) emptySet() else withContext(Dispatchers.IO) { health.sync(pending, data.all, ::sleepNotes) }
                repo.markSynced(data.all.filter { it.id in written })
                val weights = syncWeights()
                val now = System.currentTimeMillis()
                prefs.lastSync = now
                healthState.update { it.copy(lastSync = now) }
                Log.i("CoreWatch", "Health Connect: ${pending.size} waiting, ${written.size} written")
                if (!silent) say(
                    when {
                        pending.isEmpty() && weights == 0 -> "Nothing new to sync"
                        written.isEmpty() && weights == 0 -> "Nothing synced. Check Health Connect permissions."
                        else -> "Synced ${written.size + weights} readings to Health Connect"
                    },
                )
            } catch (t: Throwable) {
                Log.w("CoreWatch", "Health Connect sync failed: ${t.message}")
                if (!silent) say("Sync failed: ${t.message}")
            } finally {
                healthState.update { it.copy(syncing = false) }
            }
        }
    }

    /**
     * Brings the user's own weights to Health Connect: new and changed ones are written, deleted ones removed. Body fat
     * goes along only when it was typed in or really measured, not when it was worked out from weight and height.
     */
    private suspend fun syncWeights(): Int {
        val l = logs.data.value.takeIf { it.loaded } ?: return 0
        val all = l.of(LogKind.WEIGHT).map(::Weighing)
        val fake = Resistance.madeUp(all + l.of(LogKind.GUEST_WEIGHT).map(::Weighing))
        val now = all.associate { w ->
            val fat = BodyReport.of(w.kg, w.typedFat, w.ohm.takeIf { fake == null }, goals.value.body, Part.tape(l.of(LogKind.MEASURE), w.time)).estimates.firstOrNull { it.source == FatSource.TYPED || it.source == FatSource.RESISTANCE }?.percent
            "${w.id}|${w.time}|${w.kg}|${fat?.let { "%.1f".format(java.util.Locale.US, it) } ?: ""}" to HealthConnectManager.Weight(w.id, w.time, w.kg, fat, w.fromScale)
        }
        val before = prefs.hcWeights
        val fresh = now.filterKeys { it !in before }
        val gone = before.map { it.substringBefore('|') }.toSet() - all.map { it.id }.toSet()
        if (fresh.isEmpty() && gone.isEmpty()) return 0
        if (!withContext(Dispatchers.IO) { health.syncWeights(fresh.values.toList(), gone.toList()) }) return 0
        prefs.hcWeights = now.keys
        return fresh.size
    }

    /** Corrections of what earlier versions wrote to Health Connect. Each runs once. */
    private suspend fun oneTimeRepairs() {
        if (!prefs.hcLayoutV2Done) {
            // Heart rate used to be multi-day records and sleep had no stages: remove the old records, write all again.
            runCatching {
                withContext(Dispatchers.IO) { health.deleteOwnHeartRate(Instant.now().minus(Duration.ofDays(60)), Instant.now().plus(Duration.ofDays(1))) }
                repo.markUnsynced { it.type == ReadingType.HEART_RATE || it.type == ReadingType.SLEEP }
            }.onSuccess { prefs.hcLayoutV2Done = true }
        }
        if (!prefs.hcSleepReportV2Done) {
            // Earlier nights get the sleep report, without the "fell asleep in N min" that the watch never measured.
            repo.markUnsynced { it.type == ReadingType.SLEEP && !it.isNap }
            prefs.hcSleepReportV2Done = true
        }
        if (prefs.walkHeartFixed && !prefs.hcWalkHeartDone) {
            // The hours with a workout hold steps a minute as heart rate: remove them and write them again.
            runCatching {
                val hour = 3_600_000L
                val works = repo.data.value.of(ReadingType.EXERCISE).map { it.time / hour * hour to ((it.endTime ?: it.time) / hour + 1) * hour }
                withContext(Dispatchers.IO) { works.forEach { (a, b) -> health.deleteOwnHeartRate(Instant.ofEpochMilli(a), Instant.ofEpochMilli(b)) } }
                repo.markUnsynced { r -> r.type == ReadingType.HEART_RATE && works.any { (a, b) -> r.time in a until b } }
            }.onSuccess { prefs.hcWalkHeartDone = true }
        }
        if (!prefs.stepsCleanupDone) {
            // Step records of early test builds had wrong values: remove them before writing the corrected ones.
            runCatching {
                withContext(Dispatchers.IO) { health.deleteOwnSteps(Instant.now().minus(Duration.ofDays(8)), Instant.now()) }
            }.onSuccess { prefs.stepsCleanupDone = true }
        }
    }
}
