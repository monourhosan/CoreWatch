package com.corewatch.companion

import android.app.Application
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.ble.FissionProtocol
import com.corewatch.companion.ble.TodaySummary
import com.corewatch.companion.ble.WatchBleClient
import com.corewatch.companion.ble.WatchEvent
import com.corewatch.companion.data.AppPrefs
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingRepository
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.face.DefaultFaces
import com.corewatch.companion.face.DialBuilder
import com.corewatch.companion.face.FaceData
import com.corewatch.companion.face.FaceElement
import com.corewatch.companion.face.WatchFace
import com.corewatch.companion.face.WatchFaceRenderer
import com.corewatch.companion.face.WatchFaceStore
import com.corewatch.companion.health.HealthConnectManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import com.corewatch.companion.ble.WatchLinkService
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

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

class AppViewModel(app: Application) : AndroidViewModel(app) {

    val prefs = AppPrefs(app)
    val repo = ReadingRepository(app)
    val ble = WatchBleClient(app, FissionProtocol(loadBindKey = { prefs.bindKey }, saveBindKey = { prefs.bindKey = it }))

    /** Today's totals straight from the watch. */
    val todaySummary = MutableStateFlow<TodaySummary?>(null)

    /** Watch-face upload progress 0..100 while sending, null otherwise. */
    val faceUploadProgress = MutableStateFlow<Int?>(null)
    val health = HealthConnectManager(app)
    private val faceStore = WatchFaceStore(app)

    val battery = MutableStateFlow<Int?>(null)
    val liveHeartRate = MutableStateFlow<Int?>(null)

    /** Workout state on the watch: 0 idle, 1 running, 2 paused; null until the watch has said. */
    val sportState = MutableStateFlow<Int?>(null)
    val activeSport = MutableStateFlow(prefs.lastSport)

    fun startWorkout(sport: Int) { prefs.lastSport = sport; activeSport.value = sport; ble.protocol.controlSport(sport, 1) }
    fun pauseWorkout() = ble.protocol.controlSport(activeSport.value, 2)
    fun resumeWorkout() = ble.protocol.controlSport(activeSport.value, 3)
    fun stopWorkout() = ble.protocol.controlSport(activeSport.value, 0)
    fun refreshWorkoutState() = ble.protocol.querySportState()
    fun findWatch() = ble.protocol.findWatch()

    val themeMode = MutableStateFlow(prefs.themeMode)
    fun setThemeMode(mode: Int) { prefs.themeMode = mode; themeMode.value = mode }

    val twelveHour = MutableStateFlow(prefs.twelveHour)

    val stepGoal = MutableStateFlow(prefs.stepGoal)
    fun setStepGoal(v: Int) { val g = v.coerceIn(1000, 50_000); prefs.stepGoal = g; stepGoal.value = g }
    val profile = MutableStateFlow(
        com.corewatch.companion.sleep.Profile(prefs.ageYears, prefs.heightCm, prefs.weightKg),
    )
    fun setProfile(p: com.corewatch.companion.sleep.Profile) {
        prefs.ageYears = p.age; prefs.heightCm = p.heightCm; prefs.weightKg = p.weightKg
        profile.value = p
    }
    val sleepGoalMin = MutableStateFlow(prefs.sleepGoalMin)
    fun setSleepGoalMin(v: Int) { val g = v.coerceIn(240, 720); prefs.sleepGoalMin = g; sleepGoalMin.value = g }

    val favoriteFaces = MutableStateFlow(prefs.favoriteFaces)
    fun toggleFavoriteFace(name: String) {
        val s = if (name in favoriteFaces.value) favoriteFaces.value - name else favoriteFaces.value + name
        prefs.favoriteFaces = s; favoriteFaces.value = s
    }

    /** Saves every stored reading as a CSV file in the phone's Downloads folder. */
    fun exportCsv() {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    val all = repo.readings.value
                    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                    fun t(ms: Long) = fmt.format(java.util.Date(ms))
                    val sb = StringBuilder("type,time,value,value2,end_time,details\n")
                    all.sortedBy { it.time }.forEach { r ->
                        val details = when {
                            r.workout != null -> "${r.workout.name}; ${r.workout.steps} steps; ${r.workout.kcal} kcal; ${r.workout.meters} m; HR avg ${r.workout.avgHr}"
                            r.segments != null -> r.stageMinutes().entries.joinToString("; ") { "${it.key.label} ${it.value} min" }
                            else -> ""
                        }
                        sb.append("${r.type.name},${t(r.time)},${r.value},${r.value2 ?: ""},${r.endTime?.let { t(it) } ?: ""},\"$details\"\n")
                    }
                    val name = "corewatch-health-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".csv"
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                        put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/csv")
                    }
                    val resolver = getApplication<Application>().contentResolver
                    val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("can't create the file")
                    resolver.openOutputStream(uri)?.use { it.write(sb.toString().toByteArray()) }
                    "Saved ${all.size} readings to Downloads/$name"
                }.getOrElse { "Export failed: ${it.message}" }
            }
            _messages.tryEmit(msg)
        }
    }

    /** Faces installed from the app, newest first. */
    val myFaces = MutableStateFlow(prefs.myFaces)
    private var pendingFaceName: String? = null
    private fun addMyFace(name: String) {
        val list = (listOf(name) + myFaces.value.filter { it != name }).take(12)
        prefs.myFaces = list; myFaces.value = list
    }
    fun removeMyFace(name: String) {
        val list = myFaces.value.filter { it != name }
        prefs.myFaces = list; myFaces.value = list
    }

    fun setTimeFormat(twelveHour: Boolean) {
        prefs.twelveHour = twelveHour; this.twelveHour.value = twelveHour
        ble.protocol.setTimeFormat(twelveHour)
        _messages.tryEmit(if (twelveHour) "Watch set to 12-hour time (AM/PM)" else "Watch set to 24-hour time")
    }

    private val _health = MutableStateFlow(HealthState(lastSync = prefs.lastSync, autoSync = prefs.autoSync))
    val healthState: StateFlow<HealthState> = _health.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    val watchAddress = MutableStateFlow(prefs.watchAddress)

    private var lastStoredHr = 0L

    init {
        // Early test builds stored step counts that were wrong (running totals, and a doubled midnight sample).
        repo.removeIf { it.type == ReadingType.STEPS && (it.id.startsWith("st-") || it.id.startsWith("sd-")) }
        viewModelScope.launch {
            ble.events.collect { e ->
                when (e) {
                    is WatchEvent.HeartRate -> {
                        liveHeartRate.value = e.bpm
                        val now = System.currentTimeMillis()
                        // Keep one sample every 30 s so storage and Health Connect aren't flooded.
                        if (now - lastStoredHr >= 30_000) {
                            lastStoredHr = now
                            repo.add(Reading(type = ReadingType.HEART_RATE, time = now, value = e.bpm.toDouble()))
                        }
                    }
                    is WatchEvent.Battery -> battery.value = e.percent
                    is WatchEvent.SportState -> {
                        sportState.value = e.state
                        e.sport?.let { if (e.state != 0) activeSport.value = it }
                    }
                    is WatchEvent.Notice -> _messages.tryEmit(e.text)
                    is WatchEvent.Readings -> {
                        repo.addAll(e.readings)
                        scheduleAutoSync()
                    }
                    is WatchEvent.Info -> if (e.key == "Screen") adoptScreenSize()
                    is WatchEvent.FaceUpload -> when {
                        e.error != null -> {
                            faceUploadProgress.value = null
                            pendingFaceName = null
                            _messages.tryEmit("Watch face not installed: ${e.error}")
                        }
                        e.done -> {
                            faceUploadProgress.value = null
                            pendingFaceName?.let { addMyFace(it) }
                            pendingFaceName = null
                            _messages.tryEmit("Watch face installed")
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
        }
        // Hold a foreground service while linked (or trying to link) so the phone doesn't freeze the app
        // when the screen goes off.
        viewModelScope.launch {
            combine(ble.state, faceUploadProgress) { s, p -> s to p }.collect { (s, p) ->
                val ctx = getApplication<Application>()
                when {
                    s == ConnState.IDLE -> WatchLinkService.stop(ctx)
                    p != null -> WatchLinkService.start(ctx, "Sending watch face… $p%")
                    s == ConnState.CONNECTED -> WatchLinkService.start(ctx, "Connected to ${ble.connectedName.value ?: "your watch"}")
                    else -> WatchLinkService.start(ctx, s.label)
                }
            }
        }
        // Health Connect: sync shortly after each batch from the watch (above), and every 15 minutes
        // for the live heart-rate samples.
        viewModelScope.launch {
            delay(10_000)
            if (prefs.autoSync) syncHealth(silent = true)
            while (true) {
                delay(15 * 60_000L)
                if (prefs.autoSync) syncHealth(silent = true)
            }
        }
        refreshHealth()
    }

    // ---------- Watch ----------

    fun setWatchAddress(address: String) {
        watchAddress.value = address.trim().uppercase()
        prefs.watchAddress = address
    }

    fun connectWatch() = ble.connect(watchAddress.value)

    fun disconnectWatch() = ble.disconnect()

    fun refreshFromWatch() {
        if (ble.state.value == ConnState.CONNECTED) ble.requestSync() else connectWatch()
    }

    // ---------- Health Connect ----------

    fun refreshHealth() {
        viewModelScope.launch {
            val availability = health.availability()
            val granted = runCatching { health.grantedPermissions() }.getOrDefault(emptySet())
            _health.update {
                it.copy(
                    availability = availability,
                    grantedCount = granted.count { p -> p in health.permissions },
                    totalCount = health.permissions.size,
                )
            }
        }
    }

    private var autoSyncJob: kotlinx.coroutines.Job? = null

    /** Syncs to Health Connect 20 s after the last batch of readings (a watch sync sends several batches). */
    private fun scheduleAutoSync() {
        if (!prefs.autoSync) return
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch {
            delay(20_000)
            syncHealth(silent = true)
        }
    }

    fun setAutoSync(on: Boolean) {
        prefs.autoSync = on
        _health.update { it.copy(autoSync = on) }
    }

    /** The sleep report as a Health Connect title and notes, or null when it cannot be worked out. */
    private fun sleepReportFor(night: Reading): Pair<String, String>? = runCatching {
        val all = repo.readings.value
        val r = com.corewatch.companion.sleep.SleepAnalysis.analyse(all, profile.value, sleepGoalMin.value, night) ?: return@runCatching null
        val notes = buildString {
            appendLine("${r.title}. Sleep score ${r.score}/100.")
            appendLine()
            appendLine(r.summary)
            appendLine()
            r.factors.forEach { appendLine("- ${it.name}: ${it.value} (${when (it.verdict) { com.corewatch.companion.sleep.Verdict.GOOD -> "good"; com.corewatch.companion.sleep.Verdict.OK -> "fair"; else -> "needs work" }})") }
            appendLine()
            appendLine("To improve:")
            r.improve.take(3).forEach { appendLine("- $it") }
            append("Wellness estimate from a wrist watch, not medical advice. Made by CoreWatch.")
        }
        "Sleep ${r.score}/100 - ${r.title}" to notes
    }.getOrNull()

    fun syncHealth(silent: Boolean = false) {
        if (_health.value.syncing) return
        viewModelScope.launch {
            _health.update { it.copy(syncing = true) }
            try {
                val granted = runCatching { withContext(Dispatchers.IO) { health.grantedPermissions() } }.getOrDefault(emptySet())
                _health.update { it.copy(grantedCount = granted.count { p -> p in health.permissions }) }
                if (granted.isEmpty()) {
                    if (!silent) _messages.tryEmit("Allow Health Connect access first")
                    return@launch
                }
                if (!prefs.hcLayoutV2Done) {
                    // Earlier builds wrote heart rate as multi-day records and sleep without stages:
                    // remove this app's old heart-rate records and write everything again.
                    runCatching {
                        withContext(Dispatchers.IO) {
                            health.deleteOwnHeartRate(java.time.Instant.now().minus(java.time.Duration.ofDays(60)), java.time.Instant.now().plus(java.time.Duration.ofDays(1)))
                        }
                        repo.markUnsynced { it.type == ReadingType.HEART_RATE || it.type == ReadingType.SLEEP }
                    }.onSuccess { prefs.hcLayoutV2Done = true }
                }
                if (!prefs.hcSleepReportDone) {
                    // Rewrite earlier nights so they carry the sleep report (score, summary, advice).
                    repo.markUnsynced { it.type == ReadingType.SLEEP && !it.isNap }
                    prefs.hcSleepReportDone = true
                }
                val pending = repo.readings.value.filterNot { it.synced }
                if (!prefs.stepsCleanupDone) {
                    // Remove step records written by early test builds (wrong values) before writing the corrected ones.
                    runCatching {
                        withContext(Dispatchers.IO) {
                            health.deleteOwnSteps(java.time.Instant.now().minus(java.time.Duration.ofDays(8)), java.time.Instant.now())
                        }
                    }.onSuccess { prefs.stepsCleanupDone = true }
                }
                val written = withContext(Dispatchers.IO) { health.sync(pending, repo.readings.value) { night -> sleepReportFor(night) } }
                repo.markSynced(written)
                val now = System.currentTimeMillis()
                prefs.lastSync = now
                _health.update { it.copy(lastSync = now) }
                if (!silent) {
                    _messages.tryEmit(
                        when {
                            pending.isEmpty() -> "Nothing new to sync"
                            written.isEmpty() -> "Nothing synced. Check Health Connect permissions."
                            else -> "Synced ${written.size} readings to Health Connect"
                        },
                    )
                }
            } catch (t: Throwable) {
                if (!silent) _messages.tryEmit("Sync failed: ${t.message}")
            } finally {
                _health.update { it.copy(syncing = false) }
            }
        }
    }

    // ---------- Watch face editor ----------

    private val _face = MutableStateFlow(faceStore.loadCurrent())
    val face: StateFlow<WatchFace> = _face.asStateFlow()

    val selectedElementId = MutableStateFlow(_face.value.elements.firstOrNull()?.id)

    private val _presets = MutableStateFlow(faceStore.loadPresets())
    val presets: StateFlow<List<WatchFace>> = _presets.asStateFlow()

    private val _faceBackground = MutableStateFlow(loadBackground(_face.value))
    val faceBackground: StateFlow<Bitmap?> = _faceBackground.asStateFlow()

    private fun loadBackground(face: WatchFace): Bitmap? =
        face.backgroundImage?.let { path -> runCatching { BitmapFactory.decodeFile(path) }.getOrNull() }

    fun updateFace(transform: (WatchFace) -> WatchFace) {
        val next = transform(_face.value)
        _face.value = next
        faceStore.saveCurrent(next)
    }

    fun updateElement(id: String, transform: (FaceElement) -> FaceElement) =
        updateFace { f -> f.copy(elements = f.elements.map { if (it.id == id) transform(it) else it }) }

    fun selectElement(id: String?) {
        selectedElementId.value = id
    }

    fun moveSelected(dxFraction: Float, dyFraction: Float) {
        val id = selectedElementId.value ?: return
        updateElement(id) { it.copy(x = (it.x + dxFraction).coerceIn(0f, 1f), y = (it.y + dyFraction).coerceIn(0f, 1f)) }
    }

    fun addElement(name: String, text: String) {
        val el = FaceElement(name = name, text = text, sizePx = 22f)
        updateFace { it.copy(elements = it.elements + el) }
        selectedElementId.value = el.id
    }

    fun duplicateElement(id: String) {
        val src = _face.value.elements.firstOrNull { it.id == id } ?: return
        val copy = src.copy(id = java.util.UUID.randomUUID().toString(), name = src.name + " copy", y = (src.y + 0.06f).coerceAtMost(1f))
        updateFace { it.copy(elements = it.elements + copy) }
        selectedElementId.value = copy.id
    }

    fun deleteElement(id: String) {
        updateFace { f -> f.copy(elements = f.elements.filterNot { it.id == id }) }
        selectedElementId.value = _face.value.elements.lastOrNull()?.id
    }

    /** Moves an element up (+1) or down (-1) in the drawing order. */
    fun reorderElement(id: String, delta: Int) = updateFace { f ->
        val list = f.elements.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = (i + delta).coerceIn(0, list.lastIndex)
        if (i < 0 || i == j) return@updateFace f
        list.add(j, list.removeAt(i))
        f.copy(elements = list)
    }

    fun loadFace(face: WatchFace) {
        updateFace { face }
        selectedElementId.value = face.elements.firstOrNull()?.id
        _faceBackground.value = loadBackground(face)
    }

    /** Starts from a template, scaled to the current screen size (templates are drawn for 240 px wide). */
    fun resetFace(template: WatchFace = DefaultFaces.first()) {
        val f = _face.value
        val k = f.widthPx.toFloat() / template.widthPx
        loadFace(
            template.copy(
                widthPx = f.widthPx,
                heightPx = f.heightPx,
                shape = f.shape,
                elements = template.elements.map { it.copy(sizePx = it.sizePx * k) },
            ),
        )
    }

    fun savePreset(name: String) {
        val f = _face.value.copy(name = name.ifBlank { "Face ${_presets.value.size + 1}" })
        updateFace { f }
        _presets.update { list -> (list.filterNot { it.name == f.name } + f).also(faceStore::savePresets) }
        _messages.tryEmit("Saved \"${f.name}\"")
    }

    fun deletePreset(name: String) {
        _presets.update { list -> list.filterNot { it.name == name }.also(faceStore::savePresets) }
    }

    fun setBackgroundImage(uri: Uri?) {
        viewModelScope.launch {
            if (uri == null) {
                updateFace { it.copy(backgroundImage = null) }
                _faceBackground.value = null
                return@launch
            }
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val ctx = getApplication<Application>()
                    val src = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }
                    val f = _face.value
                    // Scale down to twice the watch resolution: plenty for the screen, small on disk.
                    val s = minOf(1f, (f.widthPx * 2f) / src.width, (f.heightPx * 2f) / src.height).coerceAtLeast(0.01f)
                    val scaled = Bitmap.createScaledBitmap(src, (src.width * s).toInt().coerceAtLeast(1), (src.height * s).toInt().coerceAtLeast(1), true)
                    val out = File(ctx.filesDir, "faces/backgrounds/bg_${System.currentTimeMillis()}.png")
                    out.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    out.absolutePath to scaled
                }.getOrNull()
            }
            if (saved == null) {
                _messages.tryEmit("Couldn't open that image")
            } else {
                updateFace { it.copy(backgroundImage = saved.first) }
                _faceBackground.value = saved.second
            }
        }
    }

    fun currentFaceData(): FaceData {
        val s = todaySummary.value
        val steps = s?.steps ?: repo.today(ReadingType.STEPS).sumOf { it.value }.toInt().takeIf { it > 0 }
        val kcal = s?.calories ?: repo.today(ReadingType.CALORIES).sumOf { it.value }.toInt().takeIf { it > 0 }
        return FaceData(
            heartRate = liveHeartRate.value ?: repo.latest(ReadingType.HEART_RATE)?.value?.toInt() ?: 72,
            steps = steps ?: 8421,
            spo2 = repo.latest(ReadingType.SPO2)?.value?.toInt() ?: 98,
            kcal = kcal ?: 312,
            battery = battery.value ?: 85,
        )
    }

    fun exportFacePng() {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val ctx = getApplication<Application>()
                    val bmp = WatchFaceRenderer.renderBitmap(_face.value, currentFaceData(), _faceBackground.value)
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, "watchface_${_face.value.name.replace(Regex("[^A-Za-z0-9_-]"), "_")}_${System.currentTimeMillis()}.png")
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CoreWatch")
                    }
                    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
                    ctx.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }.isSuccess
            }
            _messages.tryEmit(if (ok) "Saved to Pictures/CoreWatch" else "Export failed")
        }
    }

    /** [dryRun] (debug): build the file and save it as face_last.bin without sending it. */
    fun sendFaceToWatch(dryRun: Boolean = false) {
        val protocol = ble.protocol
        val screen = protocol.screen
        when {
            faceUploadProgress.value != null -> _messages.tryEmit("Already sending a face")
            ble.state.value != ConnState.CONNECTED -> _messages.tryEmit("Connect the watch first")
            !protocol.supportsWatchFaceUpload -> _messages.tryEmit("This watch doesn't support custom faces")
            screen == null -> {
                ble.requestSync()
                _messages.tryEmit("Still reading the watch's screen size. Try again in a few seconds.")
            }
            screen.chip == 1 -> _messages.tryEmit("This watch uses a face format the app can't make yet (HiSilicon chip)")
            else -> viewModelScope.launch {
                faceUploadProgress.value = 0
                val result = runCatching {
                    withContext(Dispatchers.Default) {
                        DialBuilder.build(
                            _face.value, currentFaceData(), _faceBackground.value,
                            screen.width, screen.height, screen.previewWidth, screen.previewHeight, screen.chip,
                        )
                    }
                }.getOrElse {
                    faceUploadProgress.value = null
                    _messages.tryEmit("Couldn't build the face: ${it.message}")
                    return@launch
                }
                // Keep a copy of the last face file for debugging (adb pull …/files/face_last.bin).
                runCatching {
                    getApplication<Application>().getExternalFilesDir(null)?.let { java.io.File(it, "face_last.bin").writeBytes(result.file) }
                }
                if (dryRun) {
                    faceUploadProgress.value = null
                    _messages.tryEmit("Face built (${result.file.size} bytes), not sent")
                    return@launch
                }
                runCatching { protocol.uploadWatchFace(result.file) }.onFailure {
                    faceUploadProgress.value = null
                    _messages.tryEmit("Couldn't send the face: ${it.message}")
                    return@launch
                }
                val note = if (result.frozen.isEmpty()) "" else
                    " Time, weekday and date stay live; ${result.frozen.joinToString()} will show today's value."
                _messages.tryEmit("Sending watch face…$note")
            }
        }
    }

    // ---- Market faces (ready-made faces the watch accepts) ----

    private val marketStore = com.corewatch.companion.face.MarketFaces(app)
    val marketFaces = MutableStateFlow<List<com.corewatch.companion.face.MarketFaces.Face>>(emptyList())

    fun refreshMarketFaces() {
        viewModelScope.launch {
            marketFaces.value = withContext(Dispatchers.IO) { marketStore.list() }
        }
    }

    fun importMarketFaces(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) { uris.map { u -> runCatching { marketStore.import(u) } } }
            val ok = results.mapNotNull { it.getOrNull() }
            val bad = results.mapNotNull { it.exceptionOrNull()?.message }
            _messages.tryEmit(
                when {
                    bad.isEmpty() -> "Added ${ok.joinToString()}"
                    ok.isEmpty() -> "Not added: ${bad.first()}"
                    else -> "Added ${ok.size}, ${bad.size} not added: ${bad.first()}"
                },
            )
            refreshMarketFaces()
        }
    }

    fun deleteMarketFace(face: com.corewatch.companion.face.MarketFaces.Face) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { marketStore.delete(face) }
            refreshMarketFaces()
        }
    }

    fun installMarketFace(face: com.corewatch.companion.face.MarketFaces.Face) {
        when {
            faceUploadProgress.value != null -> { _messages.tryEmit("Already sending a face"); return }
            ble.state.value != ConnState.CONNECTED -> { _messages.tryEmit("Connect the watch first"); return }
        }
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { face.file.readBytes() }.getOrNull() }
                ?: run { _messages.tryEmit("Couldn't read ${face.name}"); return@launch }
            faceUploadProgress.value = 0
            pendingFaceName = face.name
            runCatching { ble.protocol.uploadWatchFace(bytes) }.onSuccess {
                _messages.tryEmit("Installing ${face.name}… the watch restarts when it's done")
            }.onFailure {
                faceUploadProgress.value = null
                pendingFaceName = null
                _messages.tryEmit("Couldn't send the face: ${it.message}")
            }
        }
    }

    /**
     * Research only: takes a stored market face, flips one byte at [offset] (XOR [xorByte]) and tries to
     * install the result. Used to find which byte ranges the watch's integrity check at [884:916] covers:
     * if the watch still validates the file (`10 03 01`), that range is not checked.
     */
    fun mutateAndSendMarketFace(name: String, offset: Int, xorByte: Int) {
        if (faceUploadProgress.value != null || ble.state.value != ConnState.CONNECTED) {
            _messages.tryEmit("Can't send now"); return
        }
        val face = com.corewatch.companion.face.MarketFaces(getApplication()).list().firstOrNull { it.name == name }
            ?: run { _messages.tryEmit("No market face named \"$name\""); return }
        val bytes = runCatching { face.file.readBytes() }.getOrElse { _messages.tryEmit("Couldn't read $name"); return }
        if (offset !in bytes.indices) { _messages.tryEmit("Offset $offset out of range (0..${bytes.size - 1})"); return }
        bytes[offset] = (bytes[offset].toInt() xor xorByte).toByte()
        _messages.tryEmit("Sending $name with byte $offset flipped (xor 0x%02X)".format(xorByte))
        faceUploadProgress.value = 0
        runCatching { ble.protocol.uploadWatchFace(bytes) }.onFailure {
            faceUploadProgress.value = null
            _messages.tryEmit("Couldn't send the mutated face: ${it.message}")
        }
    }

    /**
     * Research only: makes a NEW copy of a stored market face with its background colour inverted (the original
     * file is never touched or deleted) and tries to install that copy. Tests, with a real colour edit instead of
     * an arbitrary byte, whether any pixel-level customisation of a real market face can pass the watch's check.
     */
    fun recolorAndSendMarketFace(name: String) {
        if (faceUploadProgress.value != null || ble.state.value != ConnState.CONNECTED) {
            _messages.tryEmit("Can't send now"); return
        }
        val face = com.corewatch.companion.face.MarketFaces(getApplication()).list().firstOrNull { it.name == name }
            ?: run { _messages.tryEmit("No market face named \"$name\""); return }
        val bytes = runCatching { face.file.readBytes() }.getOrElse { _messages.tryEmit("Couldn't read $name"); return }
        val edited = runCatching { com.corewatch.companion.face.MarketFaces.recolorBackground(bytes) }
            .getOrElse { _messages.tryEmit("Couldn't recolour $name: ${it.message}"); return }
        val copyFile = java.io.File(face.file.parentFile, "${face.file.nameWithoutExtension} (recolour test).bin")
        copyFile.writeBytes(edited)
        _messages.tryEmit("Saved a recoloured copy (\"${copyFile.nameWithoutExtension}\"); sending it to the watch…")
        faceUploadProgress.value = 0
        runCatching { ble.protocol.uploadWatchFace(edited) }.onFailure {
            faceUploadProgress.value = null
            _messages.tryEmit("Couldn't send the recoloured copy: ${it.message}")
        }
    }

    /** Debug only: sends a ready-made face file (from the app's external files folder) as it is. */
    fun sendFaceFileToWatch(name: String) {
        val protocol = ble.protocol
        if (faceUploadProgress.value != null || ble.state.value != ConnState.CONNECTED) {
            _messages.tryEmit("Can't send now"); return
        }
        val file = getApplication<Application>().getExternalFilesDir(null)?.let { java.io.File(it, name) }
        val bytes = runCatching { file!!.readBytes() }.getOrElse { _messages.tryEmit("No file $name"); return }
        faceUploadProgress.value = 0
        runCatching { protocol.uploadWatchFace(bytes) }.onFailure {
            faceUploadProgress.value = null
            _messages.tryEmit("Couldn't send the face: ${it.message}")
        }
    }

    /** Uses the watch's real screen size for the editor so the preview matches. */
    private fun adoptScreenSize() {
        val s = ble.protocol.screen ?: return
        val f = _face.value
        if (s.width <= 0 || s.height <= 0 || (f.widthPx == s.width && f.heightPx == s.height)) return
        val k = s.width.toFloat() / f.widthPx
        updateFace { it.copy(widthPx = s.width, heightPx = s.height, elements = it.elements.map { e -> e.copy(sizePx = e.sizePx * k) }) }
    }

    fun todayStart(): Long = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
