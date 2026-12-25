package com.corewatch.companion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.face.FacePreviews
import com.corewatch.companion.face.MarketFaces
import com.corewatch.companion.face.rememberFacePreview

internal class SettingRow(
    val title: String,
    val subtitle: String?,
    val icon: ImageVector,
    val tint: Color,
    val onClick: () -> Unit,
)

/**
 * "My Watch": the home page, laid out like the iPhone watch app: All Watches pill, the watch's name, a settings
 * search, a My Faces row and grouped settings rows. Only things this watch can really do are listed.
 */
@Composable
fun MyWatchScreen(
    vm: AppViewModel,
    modifier: Modifier = Modifier,
    withBluetooth: (() -> Unit) -> Unit,
    onOpenHealth: () -> Unit,
    onOpenGallery: () -> Unit,
    openPage: String? = null,
    onPageOpened: () -> Unit = {},
    goHome: Boolean = false,
    onHome: () -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    // Kept here, so the front page is still where it was after looking at one of the pages.
    val frontScroll = rememberScrollState()
    BackHandler(enabled = page != null) { page = null }
    GoHome(goHome, onHome) { if (page != null) page = null else frontScroll.animateScrollTo(0) }
    LaunchedEffect(openPage) { if (openPage != null) { page = if (openPage == "workout") "workout" else "reminders"; onPageOpened() } }

    when (page) {
        "clock" -> Page("Clock", modifier, { page = null }) { ClockPage(vm) }
        "workout" -> Page("Workout", modifier, { page = null }) { WorkoutPage(vm) }
        "reminders" -> Page("Reminders and alarm", modifier, { page = null }) { RemindersPage(vm) }
        "appearance" -> Page("Appearance", modifier, { page = null }) { AppearancePage(vm) }
        "general" -> Page("General", modifier, { page = null }, scroll = false) {
            DeviceScreen(vm = vm, withBluetooth = withBluetooth, showTitle = false)
        }
        else -> Home(vm, modifier, frontScroll, withBluetooth, onOpenHealth, onOpenGallery, open = { page = it })
    }
}

// ---------------------------------------------------------------- home

@Composable
private fun Home(
    vm: AppViewModel,
    modifier: Modifier,
    scroll: ScrollState,
    withBluetooth: (() -> Unit) -> Unit,
    onOpenHealth: () -> Unit,
    onOpenGallery: () -> Unit,
    open: (String) -> Unit,
) {
    val state by vm.ble.state.collectAsStateWithLifecycle()
    val name by vm.ble.connectedName.collectAsStateWithLifecycle()
    val battery by vm.battery.collectAsStateWithLifecycle()
    val syncedAt by vm.watchSyncedAt.collectAsStateWithLifecycle()
    val faces by vm.marketFaces.collectAsStateWithLifecycle()
    val myNames by vm.myFaces.collectAsStateWithLifecycle()
    val uploading by vm.faceUploadProgress.collectAsStateWithLifecycle()
    val mode by vm.themeMode.collectAsStateWithLifecycle()
    val address by vm.watchAddress.collectAsStateWithLifecycle()
    val twelve by vm.twelveHour.collectAsStateWithLifecycle()
    val hc by vm.healthState.collectAsStateWithLifecycle()
    val summary by vm.todaySummary.collectAsStateWithLifecycle()
    val liveHr by vm.liveHeartRate.collectAsStateWithLifecycle()
    val worn by vm.worn.collectAsStateWithLifecycle()
    val data by vm.repo.data.collectAsStateWithLifecycle()
    val times = rememberTimes()
    val now = rememberNow()
    val todayStart = vm.todayStart()
    val steps = summary?.takeIf { it.isToday }?.steps
        ?: remember(data, todayStart) { data.since(ReadingType.STEPS, todayStart).takeIf { it.isNotEmpty() }?.sumOf { it.value }?.toInt() }
    val live = liveHr.takeIf { state == ConnState.CONNECTED }
    val lastHr = data.latest(ReadingType.HEART_RATE)?.takeIf { times.isToday(it.time, now) }
    LaunchedEffect(Unit) { vm.refreshMarketFaces() }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var query by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }
    var showWatches by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<OpenFace?>(null) }

    val myFaces = remember(myNames, faces) { myNames.mapNotNull { n -> faces.firstOrNull { it.name == n } } }
    val reminders by vm.reminders.collectAsStateWithLifecycle()

    val clock = SettingRow("Clock", if (twelve) "12-hour AM/PM" else "24-hour", Icons.Filled.AccessTime, Color(0xFF8E8E93)) { open("clock") }
    val find = SettingRow("Find My Watch", "Makes the watch buzz", Icons.Filled.NotificationsActive, FoodGreen) { vm.findWatch() }
    val workout = SettingRow("Workout", "Start, pause and stop on the watch", Icons.Filled.FitnessCenter, ActivityOrange) { open("workout") }
    val health = SettingRow("Health", "Heart rate, sleep, steps and Health Connect", Icons.Filled.MonitorHeart, HeartRed) { onOpenHealth() }
    val nudges by vm.nudges.collectAsStateWithLifecycle()
    val island by vm.hub.island.settings.collectAsStateWithLifecycle()
    val remindersOn = listOfNotNull("alarm ${com.corewatch.companion.sleep.SleepAnalysis.clockOfMinutes(nudges.alarmMinute)}".takeIf { nudges.alarm }, "morning summary".takeIf { reminders.morning }, "watch battery".takeIf { reminders.battery }, "bedtime".takeIf { reminders.bedtime }, "time to move".takeIf { nudges.move }, "water".takeIf { nudges.water }, "island around the camera".takeIf { island.on })
    val remind = SettingRow("Reminders and alarm", remindersOn.joinToString().replaceFirstChar { it.uppercase() }.ifEmpty { "Off" }, Icons.Filled.Notifications, BadgeGold) { open("reminders") }
    val look = SettingRow("Appearance", when (mode) { 1 -> "Light"; 2 -> "Dark"; else -> "Follows the phone" }, Icons.Filled.Brightness6, Color(0xFF0A84FF)) { open("appearance") }
    val general = SettingRow("General", "Connection, device info and packet log", Icons.Filled.Settings, Color(0xFF8E8E93)) { open("general") }
    val groups = listOf(listOf(clock, find, workout), listOf(health, remind, look, general))

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = { showWatches = true },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 2.dp,
            ) { Text("All Watches", Modifier.padding(horizontal = 18.dp, vertical = 11.dp), fontSize = 16.sp) }
            Spacer(Modifier.weight(1f))
            // Quick dark/light switch (the Appearance page also offers "follow the phone").
            Surface(
                onClick = { vm.setThemeMode(if (isDark) 1 else 2) },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 2.dp,
            ) {
                Icon(
                    if (isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                    if (isDark) "Switch to light theme" else "Switch to dark theme",
                    Modifier.padding(11.dp).size(22.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Column {
            Text(name ?: "CORE C1", fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state == ConnState.CONNECTED) { StatusDot(LinkGreen, size = 7.dp); Spacer(Modifier.width(6.dp)) }
                Text(
                    if (address.isEmpty()) "No watch chosen yet · open General below" else if (state == ConnState.WAITING) "Waiting for the watch · tap it to wake it" else state.label + (battery?.let { " · Battery $it%" } ?: ""),
                    color = if (state == ConnState.CONNECTED) ink(LinkGreen) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // At a glance: battery, today's steps, the latest heart rate, the last sync, and the two things you do most.
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    GlanceStat("Battery", battery?.let { "$it%" } ?: "--")
                    GlanceStat("Steps today", steps?.let { "%,d".format(it) } ?: "--")
                    when {
                        live != null -> GlanceStat("Heart now", "$live bpm")
                        Times.notWorn(worn, syncedAt, now) -> GlanceStat("Heart", "Not worn")
                        else -> GlanceStat(lastHr?.let { "Heart ${times.clock(it.time)}" } ?: "Heart", lastHr?.let { "${it.value.toInt()} bpm" } ?: "--")
                    }
                    GlanceStat("Synced", if (syncedAt == 0L) "never" else android.text.format.DateUtils.getRelativeTimeSpanString(syncedAt, maxOf(now, syncedAt), android.text.format.DateUtils.MINUTE_IN_MILLIS, android.text.format.DateUtils.FORMAT_ABBREV_RELATIVE).toString())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilledTonalButton(
                        onClick = { vm.refreshFromWatch(); vm.syncHealth() },
                        enabled = state == ConnState.CONNECTED && !hc.syncing,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (hc.syncing) "Syncing…" else "Sync now") }
                    androidx.compose.material3.OutlinedButton(
                        onClick = { vm.findWatch() },
                        enabled = state == ConnState.CONNECTED,
                        modifier = Modifier.weight(1f),
                    ) { Text("Find watch") }
                }
            }
        }

        TextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search Settings") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        if (query.isBlank()) {
            // ---- My Faces ----
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("My Faces", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (myFaces.isNotEmpty()) TextButton(onClick = { editing = !editing }) { Text(if (editing) "Done" else "Edit") }
                else TextButton(onClick = onOpenGallery) { Text("Face Gallery") }
            }
            if (myFaces.isEmpty()) {
                Text(
                    "Faces you install on the watch show up here. Open the Face Gallery to pick one.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    myFaces.forEach { f ->
                        Column(
                            Modifier.width(112.dp).clickable(enabled = uploading == null && !editing) { chosen = OpenFace(myFaces, myFaces.indexOf(f)) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box {
                                FaceThumb(f, Modifier.fillMaxWidth())
                                if (editing) {
                                    Surface(
                                        onClick = { vm.removeMyFace(f.name) },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(26.dp),
                                    ) { Icon(Icons.Filled.Remove, "Remove ${f.name}", Modifier.padding(4.dp), tint = Color.White) }
                                }
                            }
                            Text(f.name, Modifier.padding(top = 6.dp), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                uploading?.let { Text("Installing… $it%", color = MaterialTheme.colorScheme.primary) }
            }
            groups.forEach { SettingGroup(it) }
        } else {
            val q = query.trim().lowercase()
            val hits = groups.flatten().filter { it.title.lowercase().contains(q) || it.subtitle.orEmpty().lowercase().contains(q) }
            if (hits.isEmpty()) Text("No settings match \"$query\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else SettingGroup(hits)
        }

        Text(
            "Notifications, Smart Stack, Control Center, Action Button, Cellular and Gestures are Apple Watch features. " +
                "This watch's protocol has no such settings, so they aren't listed.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }

    if (showWatches) {
        AlertDialog(
            onDismissRequest = { showWatches = false },
            title = { Text("All Watches") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(name ?: "CORE C1 (XINJI-C1)", fontWeight = FontWeight.SemiBold)
                    Text(address.ifEmpty { "Not chosen yet: General > Scan nearby" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(state.label, color = if (state == ConnState.CONNECTED) ink(LinkGreen) else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                if (state == ConnState.CONNECTED || state == ConnState.CONNECTING) {
                    TextButton(onClick = { vm.disconnectWatch(); showWatches = false }) { Text("Disconnect") }
                } else if (state == ConnState.WAITING) {
                    Row {
                        TextButton(onClick = { vm.disconnectWatch(); showWatches = false }) { Text("Stop waiting") }
                        TextButton(onClick = { showWatches = false; vm.connectWatch() }) { Text("Search now") }
                    }
                } else {
                    TextButton(onClick = { showWatches = false; withBluetooth { vm.connectWatch() } }) { Text("Connect") }
                }
            },
            dismissButton = { TextButton(onClick = { showWatches = false }) { Text("Close") } },
        )
    }
    chosen?.let { f ->
        FaceSheet(
            vm, f,
            allFaces = faces,
            onConnect = { withBluetooth { vm.connectWatch() } },
            onOpen = { chosen = it },
            onDismiss = { chosen = null },
            canDelete = false,
        )
    }
}

@Composable
private fun GlanceStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** Outer shape of a face preview. */
internal val FaceFrame = RoundedCornerShape(24.dp)
private val FacePicture = RoundedCornerShape(20.dp)

/** A face preview in a rounded "watch bezel" frame. */
@Composable
fun FaceThumb(face: MarketFaces.Face, modifier: Modifier = Modifier) {
    val bmp = rememberFacePreview(face)
    // One clip only: it is drawn for every face in the gallery.
    Box(modifier.background(Color.Black, FaceFrame).border(2.dp, MaterialTheme.colorScheme.outline, FaceFrame).padding(4.dp)) {
        val picture = Modifier.fillMaxWidth().aspectRatio(FacePreviews.ASPECT)
        if (bmp != null) Image(bmp, face.name, picture.clip(FacePicture)) else Box(picture)
    }
}

@Composable
internal fun SettingGroup(rows: List<SettingRow>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        rows.forEachIndexed { i, r ->
            Row(
                Modifier.fillMaxWidth().clickable { r.onClick() }.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(r.tint), contentAlignment = Alignment.Center) {
                    Icon(r.icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.title, fontSize = 17.sp)
                    r.subtitle?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (i < rows.lastIndex) HorizontalDivider(Modifier.padding(start = 62.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

// ---------------------------------------------------------------- sub pages

@Composable
internal fun Page(title: String, modifier: Modifier, onBack: () -> Unit, scroll: Boolean = true, content: @Composable () -> Unit) {
    Column(modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.primary) }
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.weight(1f)) {
            if (scroll) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { content(); Spacer(Modifier.height(8.dp)) }
            } else content()
        }
    }
}

@Composable
private fun OptionRows(options: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        options.forEachIndexed { i, (label, on) ->
            Row(
                Modifier.fillMaxWidth().clickable { onPick(i) }.padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, Modifier.weight(1f), fontSize = 17.sp)
                RadioButton(selected = on, onClick = { onPick(i) })
            }
            if (i < options.lastIndex) HorizontalDivider(Modifier.padding(start = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun ClockPage(vm: AppViewModel) {
    val twelve by vm.twelveHour.collectAsStateWithLifecycle()
    OptionRows(listOf("12-hour (AM/PM)" to twelve, "24-hour" to !twelve)) { vm.setTimeFormat(it == 0) }
    Text(
        "Sets the clock format on the watch itself (the watch must be connected). Faces that show AM/PM only use it in 12-hour mode.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AppearancePage(vm: AppViewModel) {
    val mode by vm.themeMode.collectAsStateWithLifecycle()
    OptionRows(listOf("Dark" to (mode == 2), "Light" to (mode == 1), "Same as the phone" to (mode == 0))) {
        vm.setThemeMode(when (it) { 0 -> 2; 1 -> 1; else -> 0 })
    }
    Text(
        "The sun/moon button on the My Watch page switches between dark and light in one tap.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun WorkoutPage(vm: AppViewModel) {
    val state by vm.ble.state.collectAsStateWithLifecycle()
    val sportState by vm.sportState.collectAsStateWithLifecycle()
    val sport by vm.activeSport.collectAsStateWithLifecycle()
    val readings by vm.repo.data.collectAsStateWithLifecycle()
    WatchControlCard(
        connected = state == ConnState.CONNECTED,
        state = sportState,
        sport = sport,
        onPick = { vm.activeSport.value = it },
        onStart = { vm.startWorkout(sport) },
        onPause = vm::pauseWorkout,
        onResume = vm::resumeWorkout,
        onStop = vm::stopWorkout,
        onRefresh = vm::refreshWorkoutState,
        onFind = vm::findWatch,
    )
    WorkoutsCard(readings.of(ReadingType.EXERCISE))
}
