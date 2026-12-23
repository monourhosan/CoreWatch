package com.corewatch.companion.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.corewatch.companion.BuildConfig
import com.corewatch.companion.data.Reading
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ConnState(val label: String) {
    IDLE("Not connected"),
    SCANNING("Searching…"),
    CONNECTING("Connecting…"),
    CONNECTED("Connected"),
    /** Not in reach right now; the app links by itself as soon as the watch shows up. */
    WAITING("Waiting for the watch"),
    BLUETOOTH_OFF("Bluetooth is off"),
}

data class FoundDevice(val name: String?, val address: String, val rssi: Int)

data class GattCharInfo(val serviceUuid: UUID, val uuid: UUID, val properties: Int) {
    val propsLabel: String
        get() = buildList {
            if (properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("read")
            if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("write")
            if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("write-nr")
            if (properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("notify")
            if (properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("indicate")
        }.joinToString("/")

    val writable: Boolean
        get() = properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
}

sealed interface WatchEvent {
    data class HeartRate(val bpm: Int) : WatchEvent
    data class Battery(val percent: Int, val charging: Boolean = false) : WatchEvent
    data class Readings(val readings: List<Reading>) : WatchEvent
    /**
     * A sync that began at [startedAt] is over. [complete] = the watch answered every request;
     * [full] = it was asked for everything, not only for what is new.
     */
    data class SyncDone(val startedAt: Long, val complete: Boolean, val full: Boolean) : WatchEvent
    /** Whether the watch was on the wrist at its last automatic heart-rate checks. */
    data class Worn(val worn: Boolean) : WatchEvent
    data class Info(val key: String, val value: String) : WatchEvent
    data class Summary(val summary: TodaySummary) : WatchEvent
    /** Watch-face upload progress: [percent] 0..100, or [error] when it failed. */
    data class FaceUpload(val percent: Int, val done: Boolean = false, val error: String? = null) : WatchEvent
    /** Workout state on the watch: 0 idle, 1 running, 2 paused. [sport] is the sport code when the watch said it. */
    data class SportState(val state: Int, val sport: Int? = null) : WatchEvent
    /** A short message for the user (for example a command the watch refused). */
    data class Notice(val text: String) : WatchEvent
}

/**
 * Connects to the watch over Bluetooth Low Energy and keeps it linked.
 *
 * Finding the watch works in two steps: a fast scan for a few seconds, and when the watch isn't seen, a background
 * connection request that costs almost no battery and completes by itself when the watch starts advertising (it often
 * stops until somebody taps it). A lost link goes through the same two steps.
 *
 * All GATT operations go through one queue, because Android only allows one at a time.
 * Callers must hold the Bluetooth permissions, and call [connect], [disconnect] and [lookAgain] on the main thread.
 */
@SuppressLint("MissingPermission")
class WatchBleClient(
    private val context: Context,
    val protocol: WatchProtocol,
    /** The watch's Bluetooth address type as last seen in a scan (needed to reach it without scanning), or -1. */
    private val loadAddressType: () -> Int = { -1 },
    private val saveAddressType: (Int) -> Unit = {},
) {

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val handler = Handler(Looper.getMainLooper())

    val state = MutableStateFlow(ConnState.IDLE)
    val connectedName = MutableStateFlow<String?>(null)
    val found = MutableStateFlow<List<FoundDevice>>(emptyList())
    val characteristics = MutableStateFlow<List<GattCharInfo>>(emptyList())
    val deviceInfo = MutableStateFlow<Map<String, String>>(emptyMap())
    val logLines = MutableStateFlow<List<String>>(emptyList())

    private val _events = MutableSharedFlow<WatchEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<WatchEvent> = _events.asSharedFlow()

    private var gatt: BluetoothGatt? = null
    private var byUuid: Map<UUID, BluetoothGattCharacteristic> = emptyMap()

    /** The watch to stay linked to; null when nothing should be connected. */
    private var targetAddress: String? = null

    /** The watch as the last scan found it. */
    private var lastDevice: BluetoothDevice? = null
    private var connectedAt = 0L

    /** Failed or very short links in a row, to space out the retries. */
    private var failures = 0

    private enum class Scan { NONE, SEARCH, LIST }
    private var scan = Scan.NONE
    private var lastSearch = 0L

    /** Keeps the phone awake for the moments between a background connection and the link service taking over. */
    private val linkUpLock by lazy {
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CoreWatch:linkup").apply { setReferenceCounted(false) }
    }

    /** Negotiated ATT MTU (23 until the watch agrees to more). */
    private var mtu = 23

    /** Log every long write too (off: a watch-face upload is ~1000 writes). */
    private val verboseWrites = false

    private class Op(val name: String, val start: () -> Boolean)
    private val ops = ArrayDeque<Op>()
    private var current = ""
    private var opBusy = false

    val isBluetoothOn: Boolean get() = adapter?.isEnabled == true

    init {
        val system = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply { addAction(Intent.ACTION_SCREEN_ON) }
        ContextCompat.registerReceiver(context, SystemEvents(), system, ContextCompat.RECEIVER_NOT_EXPORTED)
        protocol.attach(object : WatchLink {
            override fun send(characteristic: UUID, bytes: ByteArray) = write(characteristic, bytes)
            override fun emit(event: WatchEvent) {
                if (event is WatchEvent.Info) deviceInfo.update { it + (event.key to event.value) }
                _events.tryEmit(event)
            }
            override fun log(message: String) = this@WatchBleClient.log(message, private = true)
            override val deviceAddress: String? get() = gatt?.device?.address
            override val maxWrite: Int get() = mtu - 3
            override fun hurry(on: Boolean) {
                gatt?.requestConnectionPriority(if (on) BluetoothGatt.CONNECTION_PRIORITY_HIGH else BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
            }
        })
    }

    // ---------- Scanning ----------

    private val scanTimeout = Runnable {
        val was = scan
        stopScanInternal()
        if (was == Scan.SEARCH && gatt == null) waitForWatch() else settle()
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name
            if (scan == Scan.LIST) {
                val d = FoundDevice(name, result.device.address, result.rssi)
                found.update { list -> (list.filterNot { it.address == d.address } + d).sortedByDescending { it.rssi } }
            }
            if (scan == Scan.SEARCH && result.device.address.equals(targetAddress, ignoreCase = true)) {
                stopScanInternal()
                lastDevice = result.device
                if (Build.VERSION.SDK_INT >= 35) saveAddressType(result.device.addressType)
                connectDevice(result.device, name)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            log("Scan failed (error $errorCode)")
            val was = scan
            stopScanInternal()
            if (was == Scan.SEARCH && gatt == null) waitForWatch() else settle()
        }
    }

    /** Lists the devices nearby (General page). A link that is up isn't touched. */
    fun startScan() {
        if (state.value == ConnState.CONNECTED || state.value == ConnState.CONNECTING) return
        found.value = emptyList()
        log("Scanning for devices…")
        if (scanFor(Scan.LIST, 20_000)) state.value = ConnState.SCANNING
    }

    private fun scanFor(purpose: Scan, millis: Long): Boolean {
        stopScanInternal()
        val scanner = adapter?.bluetoothLeScanner?.takeIf { isBluetoothOn }
        if (scanner == null) { log("Bluetooth is off"); return false }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        val started = runCatching { scanner.startScan(null, settings, scanCallback) }.onFailure { log("Can't scan: ${it.message}") }.isSuccess
        if (started) {
            scan = purpose
            handler.postDelayed(scanTimeout, millis)
        }
        return started
    }

    private fun stopScanInternal() {
        handler.removeCallbacks(scanTimeout)
        if (scan == Scan.NONE) return
        scan = Scan.NONE
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    /** The state while nothing is actively going on. */
    private fun settle() {
        if (state.value == ConnState.CONNECTED || state.value == ConnState.CONNECTING) return
        state.value = when {
            targetAddress == null -> ConnState.IDLE
            !isBluetoothOn -> ConnState.BLUETOOTH_OFF
            else -> ConnState.WAITING
        }
    }

    // ---------- Connection ----------

    /** Link to the watch with this address, now or as soon as it is in reach, and stay linked until [disconnect]. */
    fun connect(address: String) {
        val a = address.trim().uppercase()
        if (!BluetoothAdapter.checkBluetoothAddress(a)) { log("That is not a Bluetooth address: $a"); return }
        if (a != targetAddress) {
            dropLink()
            lastDevice = null
            targetAddress = a
            state.value = ConnState.IDLE
        }
        if (state.value == ConnState.CONNECTED || state.value == ConnState.CONNECTING) return
        failures = 0
        search()
    }

    /** Ends the link and stops looking for the watch. */
    fun disconnect() {
        targetAddress = null
        dropLink()
        state.value = ConnState.IDLE
    }

    /** A short extra search while the app waits for the watch, for example because the user just opened the app. */
    fun lookAgain() {
        if (state.value == ConnState.WAITING && scan == Scan.NONE) search()
    }

    /**
     * Looks for the watch with a fast scan. A background connection request that is already waiting stays active
     * meanwhile. [quiet] = without showing "Searching…".
     */
    private fun search(quiet: Boolean = false, millis: Long = 20_000) {
        val target = targetAddress ?: return
        handler.removeCallbacks(retry)
        if (!isBluetoothOn) { settle(); return }
        lastSearch = SystemClock.elapsedRealtime()
        // A watch that is bonded can be reached directly without scanning.
        val bonded = runCatching { adapter?.bondedDevices?.firstOrNull { it.address.equals(target, true) } }.getOrNull()
        when {
            bonded != null && failures == 0 -> connectDevice(bonded, bonded.name)
            scanFor(Scan.SEARCH, millis) -> {
                log("Searching for the watch…")
                if (!quiet) state.value = ConnState.SCANNING
            }
            gatt == null -> waitForWatch()
        }
    }

    /** Leaves a connection request with the phone's Bluetooth chip. It has no time limit and hardly uses battery. */
    private fun waitForWatch() {
        val target = targetAddress ?: return
        val a = adapter?.takeIf { isBluetoothOn }
        if (a == null) { settle(); return }
        closeGatt()
        val type = loadAddressType()
        val device = lastDevice
            ?: if (Build.VERSION.SDK_INT >= 33 && type in 0..1) a.getRemoteLeDevice(target, type) else a.getRemoteDevice(target)
        state.value = ConnState.WAITING
        log("The watch is asleep or out of reach. Waiting for it in the background.")
        gatt = device.connectGatt(context, true, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private fun connectDevice(device: BluetoothDevice, name: String?) {
        closeGatt()
        state.value = ConnState.CONNECTING
        name?.let { connectedName.value = it }
        log("Connecting to ${name ?: "the watch"}…")
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        handler.postDelayed(connectTimeout, 35_000)
    }

    /** Neither connected nor refused: start over. */
    private val connectTimeout = Runnable {
        if (state.value == ConnState.CONNECTING) {
            log("Connecting took too long")
            dropLink()
            linkLost()
        }
    }

    private val retry = Runnable { if (failures > 3) waitForWatch() else search() }

    /** The link ended or never came up. Tries again soon, then less and less often. */
    private fun linkLost() {
        val upFor = if (connectedAt == 0L) 0L else SystemClock.elapsedRealtime() - connectedAt
        connectedAt = 0L
        failures = if (upFor > 60_000) 1 else failures + 1
        state.value = ConnState.IDLE
        settle()
        if (state.value != ConnState.WAITING) return
        handler.removeCallbacks(retry)
        handler.postDelayed(retry, if (failures == 1) 2_000L else minOf(10_000L shl minOf(failures - 2, 5), 300_000L))
    }

    private fun closeGatt() {
        handler.removeCallbacks(connectTimeout)
        handler.removeCallbacks(opTimeout)
        ops.clear()
        opBusy = false
        val g = gatt ?: return
        gatt = null
        runCatching { g.disconnect(); g.close() }
    }

    /** Ends everything that is going on: scan, waiting request, link. */
    private fun dropLink() {
        handler.removeCallbacks(retry)
        stopScanInternal()
        val wasUp = state.value == ConnState.CONNECTED
        closeGatt()
        if (wasUp) protocol.onDisconnected()
    }

    /** Bluetooth switched on or off, and the screen turning on (the watch is probably near when the phone is used). */
    private inner class SystemEvents : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                    BluetoothAdapter.STATE_ON -> if (targetAddress != null) { failures = 0; search() }
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> if (targetAddress != null) {
                        dropLink()
                        lastDevice = null
                        state.value = ConnState.BLUETOOTH_OFF
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    val since = SystemClock.elapsedRealtime() - lastSearch
                    if (state.value == ConnState.WAITING && scan == Scan.NONE && since > 2 * 60_000) search(quiet = true, millis = 15_000)
                }
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            // A background connection can arrive while the phone sleeps: stay awake until the link service takes over.
            if (newState == BluetoothProfile.STATE_CONNECTED) runCatching { linkUpLock.acquire(60_000) }
            handler.post {
                // An answer from a connection that was already given up.
                if (g !== gatt) { runCatching { g.close() }; return@post }
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        stopScanInternal()
                        handler.removeCallbacks(retry)
                        if (state.value != ConnState.CONNECTING) {
                            state.value = ConnState.CONNECTING
                            handler.postDelayed(connectTimeout, 35_000)
                        }
                        lastDevice = g.device
                        g.device.name?.let { connectedName.value = it }
                        log("Link up, negotiating…")
                        if (!g.requestMtu(247)) g.discoverServices()
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        log("Disconnected (status $status)")
                        protocol.onDisconnected()
                        stopScanInternal()
                        closeGatt()
                        linkLost()
                    }
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            handler.post {
                log("MTU $mtu")
                if (status == BluetoothGatt.GATT_SUCCESS) this@WatchBleClient.mtu = mtu
                g.discoverServices()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            handler.post { if (g === gatt) onServicesReady(g, status) }
        }

        @Deprecated("Used on Android 12 and lower")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) handleValue(ch.uuid, ch.value ?: return, notification = true)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
            handleValue(ch.uuid, value, notification = true)
        }

        @Deprecated("Used on Android 12 and lower")
        override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < 33) {
                @Suppress("DEPRECATION")
                if (status == BluetoothGatt.GATT_SUCCESS) ch.value?.let { handleValue(ch.uuid, it, notification = false) }
                opDone()
            }
        }

        override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) handleValue(ch.uuid, value, notification = false)
            opDone()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) log("Write to ${GattUuids.shortName(ch.uuid)} failed ($status)")
            opDone()
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            opDone()
        }
    }

    private fun onServicesReady(g: BluetoothGatt, status: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            log("Service discovery failed ($status)")
            g.disconnect()
            return
        }
        handler.removeCallbacks(connectTimeout)
        connectedAt = SystemClock.elapsedRealtime()
        byUuid = g.services.flatMap { it.characteristics }.associateBy { it.uuid }
        state.value = ConnState.CONNECTED
        val chars = g.services.flatMap { s -> s.characteristics.map { GattCharInfo(s.uuid, it.uuid, it.properties) } }
        characteristics.value = chars
        log("Connected. ${g.services.size} services, ${chars.size} characteristics.")

        for (service in g.services) {
            if (service.uuid in GattUuids.IGNORED_SERVICES) continue
            for (ch in service.characteristics) {
                val p = ch.properties
                // Read device info and battery once.
                if (ch.uuid in GattUuids.DEVICE_INFO_FIELDS || (ch.uuid == GattUuids.BATTERY_LEVEL && protocol is StandardGattProtocol)) {
                    if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) read(ch)
                }
                // Subscribe to everything that notifies: standard heart rate / battery, and the vendor
                // channels so their packets show up in the log.
                if (p and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) {
                    enableNotify(ch)
                }
            }
        }
        // Runs after every subscription above has been written.
        enqueue("start") {
            handler.post { if (g === gatt) protocol.onConnected(chars) }
            false
        }
    }

    private fun handleValue(uuid: UUID, bytes: ByteArray, notification: Boolean) {
        when (uuid) {
            GattUuids.HEART_RATE_MEASUREMENT -> parseHeartRate(bytes)?.let { bpm ->
                log("♥ live heart rate $bpm bpm", private = true)
                if (bpm > 0) _events.tryEmit(WatchEvent.HeartRate(bpm))
            }
            GattUuids.BATTERY_LEVEL -> if (protocol is StandardGattProtocol) bytes.firstOrNull()?.let {
                _events.tryEmit(WatchEvent.Battery(it.toInt() and 0xFF))
            }
            in GattUuids.DEVICE_INFO_FIELDS -> {
                val key = GattUuids.DEVICE_INFO_FIELDS.getValue(uuid)
                val text = String(bytes, Charsets.UTF_8).trim { it <= ' ' }
                deviceInfo.update { it + (key to text) }
            }
            else -> {
                val ascii = String(bytes.map { b -> if (b in 32..126) b.toInt().toChar() else '.' }.toCharArray())
                // Per-block upload chatter (AT+FSS:23,n progress, 83F0/83F3 block acks) is summarised by the protocol instead.
                val chatter = ascii.startsWith("AT+FSS:23,") ||
                    (bytes.size == 20 && (bytes[6].toInt() and 0xFF) == 0x83 && (bytes[7].toInt() and 0xF0) == 0xF0) ||
                    (uuid == RealtekDfu.DFU_CONTROL && bytes.size >= 3 && bytes[1] == 0x0A.toByte() && bytes[2] == 0x01.toByte())
                if (!chatter) log("${if (notification) "◀" else "R"} ${GattUuids.shortName(uuid)}  ${bytes.toHex()}  |$ascii|", private = true)
                handler.post { runCatching { protocol.onNotification(uuid, bytes) }.onFailure { log("Protocol error: ${it.message}") } }
            }
        }
    }

    private fun parseHeartRate(b: ByteArray): Int? {
        if (b.size < 2) return null
        val sixteenBit = b[0].toInt() and 0x01 != 0
        return if (sixteenBit && b.size >= 3) (b[1].toInt() and 0xFF) or ((b[2].toInt() and 0xFF) shl 8)
        else b[1].toInt() and 0xFF
    }

    // ---------- Public operations ----------

    /** Ask the watch for fresh data (battery always; vendor history once the protocol is implemented). */
    fun requestSync() {
        if (state.value != ConnState.CONNECTED) return
        protocol.requestSync()
    }

    private fun characteristicOf(uuid: UUID): BluetoothGattCharacteristic? =
        (if (gatt == null || state.value != ConnState.CONNECTED) null else byUuid[uuid])
            ?: run { log("Characteristic ${GattUuids.shortName(uuid)} not found"); null }

    /** Send raw bytes to a characteristic (Device tab tool for exploring the vendor protocol). */
    fun write(characteristic: UUID, bytes: ByteArray): Boolean {
        val ch = characteristicOf(characteristic) ?: return false
        // Bulk transfers (watch faces) would flood the log, so only the start of long writes is shown.
        val dfuChatter = (characteristic == RealtekDfu.DFU_CONTROL && bytes.firstOrNull() == 0x0A.toByte()) ||
            characteristic == RealtekDfu.DFU_DATA
        if (dfuChatter) Unit
        else if (bytes.size <= 40) log("▶ ${GattUuids.shortName(characteristic)}  ${bytes.toHex()}", private = true)
        else if (verboseWrites) log("▶ ${GattUuids.shortName(characteristic)}  ${bytes.copyOf(24).toHex()} … (${bytes.size} bytes)", private = true)
        enqueue("write ${GattUuids.shortName(characteristic)}") {
            val g = gatt ?: return@enqueue false
            val withResponse = ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
            val type = if (withResponse) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(ch, bytes, type) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run {
                    ch.writeType = type
                    ch.value = bytes
                    g.writeCharacteristic(ch)
                }
            }
        }
        return true
    }

    /** Read a characteristic once; the value is logged as "R <char> <hex>" (debug probe). */
    fun read(characteristic: UUID): Boolean {
        read(characteristicOf(characteristic) ?: return false)
        return true
    }

    // ---------- Operation queue ----------

    private fun read(ch: BluetoothGattCharacteristic) = enqueue("read ${GattUuids.shortName(ch.uuid)}") { gatt?.readCharacteristic(ch) == true }

    private fun enableNotify(ch: BluetoothGattCharacteristic) = enqueue("subscribe ${GattUuids.shortName(ch.uuid)}") {
        val g = gatt ?: return@enqueue false
        g.setCharacteristicNotification(ch, true)
        val cccd = ch.getDescriptor(GattUuids.CCCD) ?: return@enqueue false
        val value = if (ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(cccd, value) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                cccd.value = value
                g.writeDescriptor(cccd)
            }
        }
    }

    /** [op] returns true if it started an asynchronous GATT operation that will call [opDone]. */
    private fun enqueue(name: String, op: () -> Boolean) {
        handler.post {
            ops.addLast(Op(name, op))
            if (!opBusy) next()
        }
    }

    private fun next() {
        while (ops.isNotEmpty()) {
            val op = ops.removeFirst()
            if (runCatching(op.start).getOrDefault(false)) {
                opBusy = true
                current = op.name
                handler.postDelayed(opTimeout, 4_000)
                return
            }
        }
        opBusy = false
    }

    private val opTimeout = Runnable {
        log("The watch did not answer: $current")
        opBusy = false
        next()
    }

    private fun opDone() {
        handler.post {
            handler.removeCallbacks(opTimeout)
            opBusy = false
            next()
        }
    }

    // ---------- Log ----------

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val logBuffer = ArrayDeque<String>()
    private var publishPending = false

    /**
     * Adds a line to the packet log on the General page. Lines come from several threads and in bursts, so the page
     * gets them a few times a second instead of one by one. [private] lines hold the watch's data and reach
     * Android's system log only in debug builds.
     */
    private fun log(msg: String, private: Boolean = false) {
        if (BuildConfig.DEBUG || !private) android.util.Log.i("CoreWatchBle", msg)
        val publish = synchronized(logBuffer) {
            logBuffer.addLast("${timeFmt.format(Date())}  $msg")
            if (logBuffer.size > 400) logBuffer.removeFirst()
            !publishPending.also { publishPending = true }
        }
        if (publish) handler.postDelayed({
            logLines.value = synchronized(logBuffer) { publishPending = false; logBuffer.toList() }
        }, 300)
    }

    fun clearLog() {
        synchronized(logBuffer) { logBuffer.clear() }
        logLines.value = emptyList()
    }
}
