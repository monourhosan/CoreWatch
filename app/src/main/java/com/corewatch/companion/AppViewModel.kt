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
import com.corewatch.companion.data.LogEntry
import com.corewatch.companion.data.LogKind
import com.corewatch.companion.data.Medicine
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.face.DefaultFaces
import com.corewatch.companion.face.DialBuilder
import com.corewatch.companion.face.FaceData
import com.corewatch.companion.face.FaceElement
import com.corewatch.companion.face.FacePreviews
import com.corewatch.companion.face.MarketFaces
import com.corewatch.companion.face.warm
import com.corewatch.companion.face.WatchFace
import com.corewatch.companion.face.WatchFaceRenderer
import com.corewatch.companion.face.WatchFaceStore
import com.corewatch.companion.insights.Sex
import com.corewatch.companion.reminders.NudgeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** What the screens show and the buttons do. The watch link, storage and syncing live in [WatchHub], which outlives the screens. */
class AppViewModel(app: Application) : AndroidViewModel(app) {

    val hub = (app as CoreWatchApp).hub
    private val prefs get() = hub.prefs
    val repo get() = hub.repo
    val ble get() = hub.ble
    val health get() = hub.health

    val todaySummary get() = hub.todaySummary
    val battery get() = hub.battery
    val watchSyncedAt get() = hub.watchSyncedAt
    val liveHeartRate get() = hub.liveHeartRate
    val worn get() = hub.worn
    val healthState: StateFlow<HealthState> get() = hub.healthState
    val messages: SharedFlow<String> get() = hub.messages
    private fun say(text: String) = hub.say(text)

    /** Watch-face upload progress 0..100 while sending, null otherwise. */
    val faceUploadProgress get() = hub.faceUploadProgress
    private val faceStore by lazy { WatchFaceStore(app) }

    // ---------- Workouts ----------

    val sportState get() = hub.sportState
    val activeSport get() = hub.activeSport

    fun startWorkout(sport: Int) { prefs.lastSport = sport; activeSport.value = sport; ble.protocol.controlSport(sport, 1) }
    fun pauseWorkout() = ble.protocol.controlSport(activeSport.value, 2)
    fun resumeWorkout() = ble.protocol.controlSport(activeSport.value, 3)
    fun stopWorkout() = ble.protocol.controlSport(activeSport.value, 0)
    fun refreshWorkoutState() = ble.protocol.querySportState()

    /** True while a guided workout has started a recording on the watch, so that leaving its page can stop it. */
    private var guided = false
    /** Starts a recording for a guided workout. One that is already running on the watch is the user's own and stays. */
    fun startGuided(sport: Int) { if ((sportState.value ?: 0) == 0) { guided = true; startWorkout(sport) } }
    fun endGuided() { if (guided) { guided = false; stopWorkout() } }
    fun findWatch() = ble.protocol.findWatch()

    // ---------- Settings ----------

    val themeMode = MutableStateFlow(prefs.themeMode)
    fun setThemeMode(mode: Int) { prefs.themeMode = mode; themeMode.value = mode }

    val twelveHour = MutableStateFlow(prefs.twelveHour)
    fun setTimeFormat(twelveHour: Boolean) {
        prefs.twelveHour = twelveHour; this.twelveHour.value = twelveHour
        ble.protocol.setTimeFormat(twelveHour)
        say(if (twelveHour) "Watch set to 12-hour time (AM/PM)" else "Watch set to 24-hour time")
    }

    val stepGoal = MutableStateFlow(prefs.stepGoal)
    fun setStepGoal(v: Int) { val g = v.coerceIn(1000, 50_000); prefs.stepGoal = g; stepGoal.value = g; hub.goalsChanged() }

    val profile get() = hub.profile
    fun setProfile(p: com.corewatch.companion.sleep.Profile) {
        prefs.ageYears = p.age; prefs.heightCm = p.heightCm; prefs.weightKg = p.weightKg
        profile.value = p
        hub.goalsChanged()
    }
    fun setProfile(p: com.corewatch.companion.sleep.Profile, sex: Sex, maxHr: Int) {
        prefs.sex = sex; prefs.ownMaxHr = maxHr
        // A weight typed in here is a weighing too, so the weight page shows it.
        if (p.weightKg > 0 && p.weightKg != profile.value.weightKg) logs.add(LogEntry(LogKind.WEIGHT, System.currentTimeMillis(), Math.round(p.weightKg * 10) / 10.0))
        setProfile(p)
    }

    // ---------- Today: scores, log and plans ----------

    val logs get() = hub.logs
    val insights get() = hub.insights
    val goals get() = hub.goals
    fun setWaterGoal(ml: Int) { prefs.waterGoal = ml.coerceIn(500, 6000); hub.goalsChanged() }

    val kcalGoal = MutableStateFlow(prefs.kcalGoal)
    fun setKcalGoal(v: Int) { prefs.kcalGoal = v.coerceIn(800, 6000); kcalGoal.value = prefs.kcalGoal }
    val weightGoal = MutableStateFlow(prefs.weightGoal)
    fun setWeightGoal(v: Float) { prefs.weightGoal = v; weightGoal.value = v }
    val glucoseMg = MutableStateFlow(prefs.glucoseMg)
    fun setGlucoseMg(on: Boolean) { prefs.glucoseMg = on; glucoseMg.value = on }

    fun logWeight(kg: Double, fat: Double?) = hub.logWeight(kg, fat)

    val medicines = MutableStateFlow(prefs.medicines)
    fun setMedicines(list: List<Medicine>) { prefs.medicines = list; medicines.value = list; hub.nudges.schedule() }

    val habits = MutableStateFlow(prefs.habits)
    fun setHabits(list: List<String>) { val l = list.map { it.trim() }.filter { it.isNotEmpty() }.distinct(); prefs.habits = l; habits.value = l }

    fun setResting(on: Boolean) = hub.setResting(on)
    fun setFreeDays(bits: Int) { prefs.freeDays = bits; hub.goalsChanged() }

    /** Headlines that were on the screen, with the day. They stay for that day and then keep quiet for a while. */
    val headlinesSeen = MutableStateFlow(prefs.headlinesSeen)
    fun sawHeadlines(ids: List<String>, day: LocalDate) {
        val seen = headlinesSeen.value
        if (ids.all { seen[it] == day.toString() }) return
        val oldest = day.minusDays(30).toString()
        val now = seen.filterValues { it >= oldest } + ids.associateWith { day.toString() }
        prefs.headlinesSeen = now; headlinesSeen.value = now
    }

    /** When each page of the Today tab was last opened. At first a few that everybody needs count as opened. */
    val toolsUsed = MutableStateFlow(prefs.toolsUsed.ifEmpty { STARTERS.associateWith { LocalDate.now().toString() }.also { prefs.toolsUsed = it } })
    fun usedTool(key: String) {
        val day = LocalDate.now().toString()
        if (toolsUsed.value[key] == day) return
        val now = toolsUsed.value + (key to day)
        prefs.toolsUsed = now; toolsUsed.value = now
    }

    val hiddenTools = MutableStateFlow(prefs.hiddenTools)
    fun setHiddenTools(s: Set<String>) { prefs.hiddenTools = s; hiddenTools.value = s }

    val nudges = MutableStateFlow(prefs.nudges)
    fun setNudges(s: NudgeSettings) { prefs.nudges = s; nudges.value = s; hub.nudges.schedule() }

    val sleepGoalMin get() = hub.sleepGoalMin
    fun setSleepGoalMin(v: Int) {
        val g = v.coerceIn(240, 720)
        prefs.sleepGoalMin = g; sleepGoalMin.value = g
        hub.goalsChanged()
        hub.reminders.scheduleBedtime()
    }

    // ---------- Reminders ----------

    data class ReminderSettings(val morning: Boolean, val battery: Boolean, val bedtime: Boolean, val wakeMinute: Int, val signs: Boolean = true, val minorSigns: Boolean = false)

    private fun readReminders() = ReminderSettings(prefs.remindMorning, prefs.remindBattery, prefs.remindBedtime, prefs.wakeMinute, prefs.remindSigns, prefs.remindMinor)
    private val _reminders = MutableStateFlow(readReminders())
    val reminders: StateFlow<ReminderSettings> = _reminders.asStateFlow()

    fun setReminders(s: ReminderSettings) {
        prefs.remindMorning = s.morning; prefs.remindBattery = s.battery; prefs.remindBedtime = s.bedtime
        prefs.remindSigns = s.signs; prefs.remindMinor = s.minorSigns
        prefs.wakeMinute = Math.floorMod(s.wakeMinute, 1440)
        _reminders.value = readReminders()
        hub.goalsChanged()
        hub.reminders.scheduleBedtime()
    }

    // ---------- Faces on the watch ----------

    val favoriteFaces = MutableStateFlow(prefs.favoriteFaces)
    fun toggleFavoriteFace(name: String) {
        val s = if (name in favoriteFaces.value) favoriteFaces.value - name else favoriteFaces.value + name
        prefs.favoriteFaces = s; favoriteFaces.value = s
    }

    /** Faces installed from the app, newest first. */
    val myFaces get() = hub.myFaces
    fun removeMyFace(name: String) = hub.setMyFaces(myFaces.value.filter { it != name })

    // ---------- Export ----------

    /** Saves every stored reading as a CSV file in the phone's Downloads folder. */
    fun exportCsv() {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    val all = repo.everything()
                    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                    fun t(ms: Long) = fmt.format(java.util.Date(ms))
                    val sb = StringBuilder("type,time,value,value2,end_time,details\n")
                    all.forEach { r ->
                        val details = when {
                            r.workout != null -> "${r.workout.name}; ${r.workout.steps} steps; ${r.workout.kcal} kcal; ${r.workout.meters} m; HR avg ${r.workout.avgHr}"
                            r.segments != null -> r.stageMinutes().entries.joinToString("; ") { "${it.key.label} ${it.value} min" }
                            else -> ""
                        }
                        sb.append("${r.type.name},${t(r.time)},${r.value},${r.value2 ?: ""},${r.endTime?.let { t(it) } ?: ""},\"$details\"\n")
                    }
                    val name = "corewatch-health-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".csv"
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                    }
                    val resolver = getApplication<Application>().contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("can't create the file")
                    resolver.openOutputStream(uri)?.use { it.write(sb.toString().toByteArray()) }
                    "Saved ${all.size} readings to Downloads/$name"
                }.getOrElse { "Export failed: ${it.message}" }
            }
            say(msg)
        }
    }

    // ---------- Watch ----------

    val watchAddress = MutableStateFlow(prefs.watchAddress)

    fun setWatchAddress(address: String) {
        watchAddress.value = address.trim().uppercase()
        prefs.watchAddress = address
    }

    fun connectWatch() = hub.connect()

    fun disconnectWatch() = hub.disconnect()

    fun refreshFromWatch() {
        if (ble.state.value == ConnState.CONNECTED) ble.requestSync() else connectWatch()
    }

    // ---------- Health Connect ----------

    fun refreshHealth() = hub.refreshHealth()
    fun setAutoSync(on: Boolean) = hub.setAutoSync(on)
    fun syncHealth(silent: Boolean = false) = hub.syncHealth(silent)
    // ---------- Watch face editor ----------

    // Only debug broadcasts still use this, so it is read from storage at first use and not at every start.
    private val _face by lazy { MutableStateFlow(faceStore.loadCurrent()) }
    val face: StateFlow<WatchFace> get() = _face

    val selectedElementId by lazy { MutableStateFlow(_face.value.elements.firstOrNull()?.id) }

    private val _presets by lazy { MutableStateFlow(faceStore.loadPresets()) }
    val presets: StateFlow<List<WatchFace>> get() = _presets

    private val _faceBackground by lazy { MutableStateFlow(loadBackground(_face.value)) }
    val faceBackground: StateFlow<Bitmap?> get() = _faceBackground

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
        say("Saved \"${f.name}\"")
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
                say("Couldn't open that image")
            } else {
                updateFace { it.copy(backgroundImage = saved.first) }
                _faceBackground.value = saved.second
            }
        }
    }

    fun currentFaceData(): FaceData {
        val s = todaySummary.value?.takeIf { it.isToday }
        val stored = repo.data.value
        val steps = s?.steps ?: stored.since(ReadingType.STEPS, todayStart()).sumOf { it.value }.toInt().takeIf { it > 0 }
        val kcal = s?.calories ?: stored.since(ReadingType.CALORIES, todayStart()).sumOf { it.value }.toInt().takeIf { it > 0 }
        return FaceData(
            heartRate = liveHeartRate.value ?: stored.latest(ReadingType.HEART_RATE)?.value?.toInt() ?: 72,
            steps = steps ?: 8421,
            spo2 = stored.latest(ReadingType.SPO2)?.value?.toInt() ?: 98,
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
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Core Health")
                    }
                    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
                    ctx.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }.isSuccess
            }
            say(if (ok) "Saved to Pictures/Core Health" else "Export failed")
        }
    }

    /** [dryRun] (debug): build the file and save it as face_last.bin without sending it. */
    fun sendFaceToWatch(dryRun: Boolean = false) {
        val protocol = ble.protocol
        val screen = protocol.screen
        when {
            faceUploadProgress.value != null -> say("Already sending a face")
            ble.state.value != ConnState.CONNECTED -> say("Connect the watch first")
            !protocol.supportsWatchFaceUpload -> say("This watch doesn't support custom faces")
            screen == null -> {
                ble.requestSync()
                say("Still reading the watch's screen size. Try again in a few seconds.")
            }
            screen.chip == 1 -> say("This watch uses a face format the app can't make yet (HiSilicon chip)")
            else -> viewModelScope.launch {
                adoptScreenSize()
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
                    say("Couldn't build the face: ${it.message}")
                    return@launch
                }
                // Keep a copy of the last face file for debugging (adb pull …/files/face_last.bin).
                runCatching {
                    getApplication<Application>().getExternalFilesDir(null)?.let { java.io.File(it, "face_last.bin").writeBytes(result.file) }
                }
                if (dryRun) {
                    faceUploadProgress.value = null
                    say("Face built (${result.file.size} bytes), not sent")
                    return@launch
                }
                runCatching { protocol.uploadWatchFace(result.file) }.onFailure {
                    faceUploadProgress.value = null
                    say("Couldn't send the face: ${it.message}")
                    return@launch
                }
                val note = if (result.frozen.isEmpty()) "" else
                    " Time, weekday and date stay live; ${result.frozen.joinToString()} will show today's value."
                say("Sending watch face…$note")
            }
        }
    }

    // ---- Market faces (ready-made faces the watch accepts) ----

    private val marketStore = MarketFaces(app)
    val marketFaces = MutableStateFlow<List<MarketFaces.Face>>(emptyList())

    fun refreshMarketFaces() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { marketStore.list() }
            marketFaces.value = list
            FacePreviews.warm(list)
        }
    }

    fun importMarketFaces(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) { uris.map { u -> runCatching { marketStore.import(u) } } }
            val ok = results.mapNotNull { it.getOrNull() }
            val bad = results.mapNotNull { it.exceptionOrNull()?.message }
            say(
                when {
                    bad.isEmpty() -> "Added ${ok.joinToString()}"
                    ok.isEmpty() -> "Not added: ${bad.first()}"
                    else -> "Added ${ok.size}, ${bad.size} not added: ${bad.first()}"
                },
            )
            refreshMarketFaces()
        }
    }

    fun deleteMarketFace(face: MarketFaces.Face) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { marketStore.delete(face) }
            refreshMarketFaces()
        }
    }

    fun installMarketFace(face: MarketFaces.Face) {
        when {
            faceUploadProgress.value != null -> { say("Already sending a face"); return }
            ble.state.value != ConnState.CONNECTED -> { say("Connect the watch first"); return }
        }
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { face.file.readBytes() }.getOrNull() }
                ?: run { say("Couldn't read ${face.name}"); return@launch }
            faceUploadProgress.value = 0
            hub.pendingFaceName = face.name
            runCatching { ble.protocol.uploadWatchFace(bytes) }.onSuccess {
                say("Installing ${face.name}… the watch restarts when it's done")
            }.onFailure {
                faceUploadProgress.value = null
                hub.pendingFaceName = null
                say("Couldn't send the face: ${it.message}")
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
            say("Can't send now"); return
        }
        val face = marketStore.list().firstOrNull { it.name == name }
            ?: run { say("No market face named \"$name\""); return }
        val bytes = runCatching { face.file.readBytes() }.getOrElse { say("Couldn't read $name"); return }
        if (offset !in bytes.indices) { say("Offset $offset out of range (0..${bytes.size - 1})"); return }
        bytes[offset] = (bytes[offset].toInt() xor xorByte).toByte()
        say("Sending $name with byte $offset flipped (xor 0x%02X)".format(xorByte))
        faceUploadProgress.value = 0
        runCatching { ble.protocol.uploadWatchFace(bytes) }.onFailure {
            faceUploadProgress.value = null
            say("Couldn't send the mutated face: ${it.message}")
        }
    }

    /**
     * Research only: makes a NEW copy of a stored market face with its background colour inverted (the original
     * file is never touched or deleted) and tries to install that copy. Tests, with a real colour edit instead of
     * an arbitrary byte, whether any pixel-level customisation of a real market face can pass the watch's check.
     */
    fun recolorAndSendMarketFace(name: String) {
        if (faceUploadProgress.value != null || ble.state.value != ConnState.CONNECTED) {
            say("Can't send now"); return
        }
        val face = marketStore.list().firstOrNull { it.name == name }
            ?: run { say("No market face named \"$name\""); return }
        val bytes = runCatching { face.file.readBytes() }.getOrElse { say("Couldn't read $name"); return }
        val edited = runCatching { MarketFaces.recolorBackground(bytes) }
            .getOrElse { say("Couldn't recolour $name: ${it.message}"); return }
        val copyFile = java.io.File(face.file.parentFile, "${face.file.nameWithoutExtension} (recolour test).bin")
        copyFile.writeBytes(edited)
        say("Saved a recoloured copy (\"${copyFile.nameWithoutExtension}\"); sending it to the watch…")
        faceUploadProgress.value = 0
        runCatching { ble.protocol.uploadWatchFace(edited) }.onFailure {
            faceUploadProgress.value = null
            say("Couldn't send the recoloured copy: ${it.message}")
        }
    }

    /** Debug only: sends a ready-made face file (from the app's external files folder) as it is. */
    fun sendFaceFileToWatch(name: String) {
        val protocol = ble.protocol
        if (faceUploadProgress.value != null || ble.state.value != ConnState.CONNECTED) {
            say("Can't send now"); return
        }
        val file = getApplication<Application>().getExternalFilesDir(null)?.let { java.io.File(it, name) }
        val bytes = runCatching { file!!.readBytes() }.getOrElse { say("No file $name"); return }
        faceUploadProgress.value = 0
        runCatching { protocol.uploadWatchFace(bytes) }.onFailure {
            faceUploadProgress.value = null
            say("Couldn't send the face: ${it.message}")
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

    private companion object {
        /** The pages that a new user finds on the Today tab. */
        val STARTERS = listOf("walking", "burn", "signs", "vitals", "regular", "plan", "load", "workouts", "journal", "water", "trends", "calendar", "coach")
    }
}
