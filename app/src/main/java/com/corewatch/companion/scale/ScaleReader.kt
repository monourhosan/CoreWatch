package com.corewatch.companion.scale

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Listens to the bathroom scale. The scale is never connected: it sends every weighing to everyone nearby (see
 * [ScaleFrame]), so this neither disturbs the link to the watch nor the scale's own app. Used on the main thread only.
 */
@SuppressLint("MissingPermission") // Checked by [mayScan] before every scan.
class ScaleReader(private val context: Context, private val mayScan: () -> Boolean, private val onWeighed: (ScaleStep.Done, Long) -> Unit) {
    /** A scale that isn't the user's own yet, with what it shows. */
    data class Found(val address: String, val kg: Double)

    enum class Trouble { PERMISSION, BLUETOOTH_OFF, SCRAMBLED, FAILED }

    /** What the scale shows right now, null while nobody is on it. */
    val live = MutableStateFlow<Double?>(null)
    val found = MutableStateFlow<Found?>(null)
    val trouble = MutableStateFlow<Trouble?>(null)

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val handler = Handler(Looper.getMainLooper())

    /** The user's scale, null until one was chosen. */
    private var own: String? = null
    private var always = false
    /** Open pages that want to see the scale. */
    private var pages = 0
    private var session = ScaleSession()
    /** The last finished weighing of a scale that isn't chosen yet, so that choosing it keeps the weight. */
    private var waiting: Pair<ScaleStep.Done, Long>? = null
    private var heardAt = 0L

    private enum class Mode { OFF, QUIET, FAST }
    private var mode = Mode.OFF
    /** The scan that runs now was started for an open page, so it hears every scale. */
    private var forPage = false

    val pageOpen get() = pages > 0

    init {
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { restart() }
        }, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** [address] = the user's scale, [always] = listen while no page is open too. */
    fun use(address: String?, always: Boolean) {
        val before = own
        own = address
        this.always = always
        if (address != null && address != before) {
            found.value = null
            waiting?.let { (step, time) -> waiting = null; onWeighed(step, time) }
        }
        restart()
    }

    /** Android refuses a sixth scan within 30 seconds. So going from page to page keeps the scan that is running. */
    fun open() {
        pages++
        handler.removeCallbacks(closed)
        if (mode == Mode.OFF || !forPage) restart()
    }

    fun close() {
        pages = (pages - 1).coerceAtLeast(0)
        if (pages == 0) handler.postDelayed(closed, LEAVE_MS)
    }

    private val closed = Runnable { found.value = null; waiting = null; restart() }

    fun restart() {
        stop()
        val want = when {
            pages > 0 -> Mode.FAST
            !always || own == null -> return
            System.currentTimeMillis() - heardAt < ScaleSession.QUIET_MS -> Mode.FAST
            else -> Mode.QUIET
        }
        start(want)
    }

    private fun start(want: Mode) {
        trouble.value = when {
            !mayScan() -> Trouble.PERMISSION
            adapter?.isEnabled != true -> Trouble.BLUETOOTH_OFF
            else -> null
        }
        val scanner = adapter?.bluetoothLeScanner
        if (trouble.value != null || scanner == null) return
        // While the phone sleeps only a scan for one certain device goes on.
        val filter = if (pages > 0) null else listOf(ScanFilter.Builder().setDeviceAddress(own).build())
        val settings = ScanSettings.Builder().setScanMode(if (want == Mode.FAST) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_LOW_POWER).build()
        runCatching { scanner.startScan(filter, settings, callback) }
            .onSuccess { mode = want; forPage = pages > 0; handler.postDelayed(again, if (want == Mode.QUIET || pages > 0) RESTART_MS else ScaleSession.QUIET_MS) }
            .onFailure { Log.w(TAG, "Can't listen for the scale: ${it.message}"); trouble.value = Trouble.FAILED }
    }

    private fun stop() {
        handler.removeCallbacks(again)
        if (mode == Mode.OFF) return
        mode = Mode.OFF
        runCatching { adapter?.bluetoothLeScanner?.stopScan(callback) }
    }

    /** Android slows down a scan that runs for half an hour, so a new one is started before that. */
    private val again = Runnable { restart() }

    private val empty = Runnable { live.value = null }

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val all = result.scanRecord?.manufacturerSpecificData ?: return
            for (i in 0 until all.size()) {
                val id = all.keyAt(i)
                if (id and 0xFF == 0xC0) heard(byteArrayOf(id.toByte(), (id shr 8).toByte()) + all.valueAt(i), result.device.address)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(TAG, "Listening for the scale failed (error $errorCode)")
            mode = Mode.OFF
            handler.removeCallbacks(again)
            // Too many scans in a short time: Android allows the next one half a minute later.
            if (errorCode == SCAN_FAILED_SCANNING_TOO_FREQUENTLY) handler.postDelayed(again, RETRY_MS) else trouble.value = Trouble.FAILED
        }
    }

    /** One message from the air. */
    fun heard(data: ByteArray, address: String, now: Long = System.currentTimeMillis()) {
        val f = ScaleFrame.of(data, address) ?: return
        val mine = own
        if (mine != null && !address.equals(mine, ignoreCase = true)) return
        if (f.encrypted) { trouble.value = Trouble.SCRAMBLED; return }
        val first = now - heardAt > ScaleSession.QUIET_MS
        heardAt = now
        if (first) Log.i(TAG, "The scale is awake")
        val step = session.on(f, now)
        when (step) {
            is ScaleStep.Live -> live.value = step.kg
            is ScaleStep.Done -> { live.value = step.kg; Log.i(TAG, "The scale has settled${if (step.ohm != null) ", with resistance" else ""}") }
            null -> Unit
        }
        handler.removeCallbacks(empty)
        handler.postDelayed(empty, SHOWN_MS)
        if (mine == null) {
            if (step is ScaleStep.Done) waiting = step to now
            if (f.kg >= ScaleSession.MIN_KG) found.value = Found(address, f.kg)
        } else if (step is ScaleStep.Done) onWeighed(step, now)
        // Somebody stands on it: listen closely, or the end of the weighing could be missed.
        if (mode == Mode.QUIET) restart()
    }

    private companion object {
        const val TAG = "CoreScale"
        const val RESTART_MS = 20 * 60_000L
        const val SHOWN_MS = 8_000L
        const val LEAVE_MS = 5_000L
        const val RETRY_MS = 31_000L
    }
}
