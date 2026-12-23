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
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingRepository
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.health.HealthConnectManager
import com.corewatch.companion.reminders.Reminders
import com.corewatch.companion.sleep.Profile
import com.corewatch.companion.sleep.SleepAnalysis
import com.corewatch.companion.sleep.SleepReport
import com.corewatch.companion.sleep.Verdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant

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
    val ble = WatchBleClient(
        app,
        FissionProtocol(
            loadBindKey = { prefs.bindKey }, saveBindKey = { prefs.bindKey = it },
            lastCompleteSync = { prefs.lastCompleteSync }, lastFullSync = { prefs.lastFullSync },
        ),
        loadAddressType = { prefs.addressType }, saveAddressType = { if (it != prefs.addressType) prefs.addressType = it },
    )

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
                    s == ConnState.IDLE -> if (!prefs.linkWanted) WatchLinkService.stop()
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
        refreshHealth()
        reminders.scheduleBedtime()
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
                val nights = repo.data.value.of(ReadingType.SLEEP)
                withContext(Dispatchers.Default) { reminders.onSynced(nights, ::analyse) }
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

    private suspend fun store(readings: List<Reading>) {
        val changed = repo.addAll(readings)
        if (changed == 0) return
        Log.i("CoreWatch", "$changed new or changed readings (${readings.first().type})")
        scheduleAutoSync()
    }

    // ---------- Watch ----------

    private fun mayUseBluetooth(): Boolean {
        val needed = if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        return needed.all { ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED }
    }

    fun connect() {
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
            !prefs.linkWanted || !mayUseBluetooth() -> if (ble.state.value == ConnState.IDLE) WatchLinkService.stop()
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
                val now = System.currentTimeMillis()
                prefs.lastSync = now
                healthState.update { it.copy(lastSync = now) }
                Log.i("CoreWatch", "Health Connect: ${pending.size} waiting, ${written.size} written")
                if (!silent) say(
                    when {
                        pending.isEmpty() -> "Nothing new to sync"
                        written.isEmpty() -> "Nothing synced. Check Health Connect permissions."
                        else -> "Synced ${written.size} readings to Health Connect"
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
        if (!prefs.stepsCleanupDone) {
            // Step records of early test builds had wrong values: remove them before writing the corrected ones.
            runCatching {
                withContext(Dispatchers.IO) { health.deleteOwnSteps(Instant.now().minus(Duration.ofDays(8)), Instant.now()) }
            }.onSuccess { prefs.stepsCleanupDone = true }
        }
    }
}
