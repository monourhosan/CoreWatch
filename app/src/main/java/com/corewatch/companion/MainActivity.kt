package com.corewatch.companion

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Watch
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.ui.FloatingTabBar
import com.corewatch.companion.ui.MyWatchScreen
import com.corewatch.companion.ui.TabItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.health.connect.client.PermissionController
import com.corewatch.companion.ble.hexToBytesOrNull
import com.corewatch.companion.ui.CoreWatchTheme
import com.corewatch.companion.ui.HealthScreen
import com.corewatch.companion.ui.WatchFaceScreen

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()
    private val transparent = android.graphics.Color.TRANSPARENT

    private var afterBluetoothReady: (() -> Unit)? = null

    /** The Health page a tapped reminder wants to open. */
    private var requestedPage by mutableStateOf<String?>(null)

    private val blePermissions: Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) ensureBluetoothOn() else afterBluetoothReady = null
    }

    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val enableBtLauncher =registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (vm.ble.isBluetoothOn) runPending()
    }

    // The contract is created directly: the ViewModel isn't available yet while fields are initialised.
    private val healthPermissionLauncher = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        vm.refreshHealth()
    }

    /** Runs [action] once Bluetooth permissions are granted and Bluetooth is switched on. */
    private fun withBluetooth(action: () -> Unit) {
        afterBluetoothReady = action
        val missing = blePermissions.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray()) else ensureBluetoothOn()
    }

    private fun ensureBluetoothOn() {
        if (vm.ble.isBluetoothOn) runPending()
        else enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    }

    private fun runPending() {
        afterBluetoothReady?.invoke()
        afterBluetoothReady = null
    }

    private fun requestHealthAccess() {
        when (vm.health.availability()) {
            com.corewatch.companion.health.HealthConnectManager.Availability.AVAILABLE ->
                healthPermissionLauncher.launch(vm.health.permissions)
            com.corewatch.companion.health.HealthConnectManager.Availability.NEEDS_INSTALL_OR_UPDATE ->
                runCatching { startActivity(vm.health.installIntent()) }
            else -> Unit
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app always uses a white/light theme, so the system bars need dark icons regardless of the
        // phone's own light/dark setting (the default here would follow the phone, not this app's theme).
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(transparent), navigationBarStyle = SystemBarStyle.dark(transparent))

        // Debug builds only: lets a developer send raw bytes from a PC with
        // adb shell am broadcast -a com.corewatch.DEBUG_WRITE --es char <uuid> (--es text <ascii> | --es hex <hex>)
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: Intent) {
                    if (i.getBooleanExtra("health_sync", false)) { vm.syncHealth(); return }
                    // adb ... --es reminder morning|battery|bedtime: shows that reminder now, to see how it looks.
                    i.getStringExtra("reminder")?.let { kind ->
                        val r = vm.hub.reminders
                        when (kind) {
                            "battery" -> r.showBattery(20)
                            "bedtime" -> r.showBedtime()
                            "morning" -> com.corewatch.companion.sleep.SleepAnalysis.lastNight(vm.repo.data.value.all)?.let(vm.hub::analyse)?.let(r::showMorning)
                        }
                        return
                    }
                    if (i.getBooleanExtra("probe", false)) { vm.ble.protocol.probe(); return }
                    // adb ... --es big 0118 [--ei days 30]: one read-only big-data request, reply in the log.
                    i.getStringExtra("big")?.toIntOrNull(16)?.let {
                        vm.ble.protocol.probeBig(it, if (i.hasExtra("days")) i.getIntExtra("days", 7) else null); return
                    }
                    if (i.getBooleanExtra("face_upload", false)) { vm.sendFaceToWatch(); return }
                    if (i.getBooleanExtra("export_designs", false)) {
                        // Renders the 10 Studio designs at 240x280 (x3) into files/designs/ for adb pull.
                        val dir = java.io.File(getExternalFilesDir(null), "designs").apply { mkdirs() }
                        val data = vm.currentFaceData()
                        com.corewatch.companion.face.PrebuiltFaces.all.forEachIndexed { n, f ->
                            val big = f.copy(widthPx = 720, heightPx = 840, elements = f.elements.map { e -> e.copy(sizePx = e.sizePx * 3) })
                            val bmp = com.corewatch.companion.face.WatchFaceRenderer.renderBitmap(big, data, null)
                            java.io.File(dir, "%02d_%s.png".format(n + 1, f.name.replace(' ', '_'))).outputStream().use {
                                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                            }
                        }
                        return
                    }
                    if (i.getBooleanExtra("face_build", false)) { vm.sendFaceToWatch(dryRun = true); return }
                    i.getStringExtra("face_file")?.let { vm.sendFaceFileToWatch(it); return }
                    // Research only: flips one byte of a stored market face and tries to install the result,
                    // to find out which byte ranges the watch's integrity check actually covers.
                    // adb ... --es face_mutate "<market face name>" --ei offset <n> [--ei xor 1]
                    i.getStringExtra("face_mutate")?.let { name ->
                        vm.mutateAndSendMarketFace(name, i.getIntExtra("offset", -1), i.getIntExtra("xor", 0x01))
                        return
                    }
                    // Research only: adb ... --es face_recolor "<market face name>". Makes a new, separate copy
                    // with the background colour inverted and tries to install it; the original is untouched.
                    i.getStringExtra("face_recolor")?.let { vm.recolorAndSendMarketFace(it); return }
                    val ch =runCatching { java.util.UUID.fromString(i.getStringExtra("char")) }.getOrNull() ?: return
                    if (i.getBooleanExtra("read", false)) { vm.ble.read(ch); return }
                    val bytes = i.getStringExtra("hex")?.hexToBytesOrNull()
                        ?: i.getStringExtra("text")?.let { (it + "\u0000").toByteArray() }
                        ?: return
                    vm.ble.write(ch, bytes)
                }
            }
            ContextCompat.registerReceiver(this, receiver, android.content.IntentFilter("com.corewatch.DEBUG_WRITE"), ContextCompat.RECEIVER_EXPORTED)
        }

        // Android 13+: the "connected to watch" notification needs permission (the app works without it).
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Link to the watch on launch if we already have permission.
        val hasPerms = blePermissions.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
        if (hasPerms && savedInstanceState == null) vm.connectWatch()
        if (savedInstanceState == null) requestedPage = intent.getStringExtra(EXTRA_PAGE)

        setContent {
            val mode by vm.themeMode.collectAsStateWithLifecycle()
            val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
            // System bar icons follow the app's own theme (dark/light/system), not only the phone's setting.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            CoreWatchTheme(dark) {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                // The tab that should show its front page: its button was tapped while it was already open.
                var home by remember { mutableIntStateOf(-1) }
                // Each tab keeps its open page, scroll position and search while another one is shown.
                val kept = rememberSaveableStateHolder()
                LaunchedEffect(requestedPage) { if (requestedPage != null) tab = 2 }
                val snackbar = remember { SnackbarHostState() }
                LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
                val tabs = remember {
                    listOf(
                        TabItem("My Watch", Icons.Filled.Watch),
                        TabItem("Face Gallery", Icons.Filled.Palette),
                        TabItem("Health", Icons.Filled.Favorite),
                    )
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbar) },
                    bottomBar = { FloatingTabBar(tabs, tab) { if (it == tab) home = it else tab = it } },
                ) { padding ->
                    val m = Modifier.padding(padding)
                    val goHome = home == tab
                    val onHome = { home = -1 }
                    kept.SaveableStateProvider(tab) {
                        when (tab) {
                            0 -> MyWatchScreen(
                                vm = vm,
                                modifier = m,
                                withBluetooth = ::withBluetooth,
                                onOpenHealth = { tab = 2; home = 2 },
                                onOpenGallery = { tab = 1 },
                                goHome = goHome,
                                onHome = onHome,
                            )
                            1 -> WatchFaceScreen(
                                vm = vm,
                                modifier = m,
                                onConnect = { withBluetooth { vm.connectWatch() } },
                                goHome = goHome,
                                onHome = onHome,
                            )
                            else -> HealthScreen(
                                vm = vm,
                                modifier = m,
                                onConnect = { withBluetooth { vm.connectWatch() } },
                                onRequestHealthAccess = ::requestHealthAccess,
                                openPage = requestedPage,
                                onPageOpened = { requestedPage = null },
                                goHome = goHome,
                                onHome = onHome,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_PAGE)?.let { requestedPage = it }
    }

    override fun onStart() {
        super.onStart()
        // The app is on screen: look for the watch once more if it is still missing.
        vm.hub.resumeLink()
    }

    override fun onResume() {
        super.onResume()
        vm.refreshHealth()
    }

    companion object {
        /** Intent extra: the Health page to open (used by reminders). */
        const val EXTRA_PAGE = "page"
    }
}
