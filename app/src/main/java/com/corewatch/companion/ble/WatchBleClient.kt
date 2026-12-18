package com.corewatch.companion.ble

import android.annotation.SuppressLint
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
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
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
    DISCONNECTED("Disconnected"),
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
    data class Battery(val percent: Int) : WatchEvent
    data class Readings(val readings: List<Reading>) : WatchEvent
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
 * Connects to the watch over Bluetooth Low Energy.
 * All GATT operations go through one queue, because Android only allows one at a time.
 * Callers must hold the Bluetooth permissions (checked in MainActivity before any call).
 */
@SuppressLint("MissingPermission")
class WatchBleClient(private val context: Context, val protocol: WatchProtocol) {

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
    private var targetAddress: String? = null
    private var autoReconnect = false

    /** Negotiated ATT MTU (23 until the watch agrees to more). */
    private var mtu = 23

    /** Log every long write too (off: a watch-face upload is ~1000 writes). */
    private val verboseWrites = false

    private val ops = ArrayDeque<() -> Boolean>()
    private var opBusy = false

    val isBluetoothOn: Boolean get() = adapter?.isEnabled == true

    init {
        protocol.attach(object : WatchLink {
            override fun send(characteristic: UUID, bytes: ByteArray) = write(characteristic, bytes)
            override fun emit(event: WatchEvent) {
                if (event is WatchEvent.Info) deviceInfo.update { it + (event.key to event.value) }
                _events.tryEmit(event)
            }
            override fun log(message: String) = this@WatchBleClient.log(message)
            override val deviceAddress: String? get() = gatt?.device?.address
            override val maxWrite: Int get() = mtu - 3
        })
    }

    // ---------- Scanning ----------

    private val scanTimeout = Runnable {
        if (state.value == ConnState.SCANNING) {
            stopScanInternal()
            state.value = ConnState.IDLE
            if (targetAddress != null) {
                log("Watch ${targetAddress} not found. Make sure it is nearby, awake, and NOT connected to OnWear Pro " +
                    "(a watch that is already connected to another app usually stops advertising).")
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name
            val d = FoundDevice(name, result.device.address, result.rssi)
            found.update { list -> (list.filterNot { it.address == d.address } + d).sortedByDescending { it.rssi } }
            val target = targetAddress
            if (target != null && d.address.equals(target, ignoreCase = true) && state.value == ConnState.SCANNING) {
                stopScanInternal()
                connectDevice(result.device, name)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            log("Scan failed (error $errorCode)")
            state.value = ConnState.IDLE
        }
    }

    /** Scan for nearby devices. If [connectTo] is given, connect as soon as that address is seen. */
    fun startScan(connectTo: String? = null) {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null || !isBluetoothOn) {
            log("Bluetooth is off")
            return
        }
        stopScanInternal()
        targetAddress = connectTo?.uppercase()
        found.value = emptyList()
        state.value = ConnState.SCANNING
        log(if (connectTo != null) "Searching for $connectTo…" else "Scanning for devices…")
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, scanCallback)
        handler.postDelayed(scanTimeout, 20_000)
    }

    fun stopScan() {
        stopScanInternal()
        if (state.value == ConnState.SCANNING) state.value = ConnState.IDLE
    }

    private fun stopScanInternal() {
        handler.removeCallbacks(scanTimeout)
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    // ---------- Connection ----------

    /** Connect to the watch with this MAC address and keep reconnecting if the link drops. */
    fun connect(address: String) {
        autoReconnect = true
        targetAddress = address.uppercase()
        if (state.value == ConnState.CONNECTED || state.value == ConnState.CONNECTING) return
        // A watch that is already bonded can often be reached directly without scanning.
        val bonded = runCatching { adapter?.bondedDevices?.firstOrNull { it.address.equals(address, true) } }.getOrNull()
        if (bonded != null) connectDevice(bonded, bonded.name) else startScan(address)
    }

    fun disconnect() {
        autoReconnect = false
        stopScan()
        val g = gatt
        if (g != null) {
            g.disconnect()
        } else {
            state.value = ConnState.IDLE
        }
    }

    private fun connectDevice(device: BluetoothDevice, name: String?) {
        state.value = ConnState.CONNECTING
        connectedName.value = name ?: device.address
        log("Connecting to ${name ?: "device"} (${device.address})…")
        gatt?.close()
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private val reconnect = Runnable {
        val target = targetAddress
        if (autoReconnect && target != null && state.value == ConnState.DISCONNECTED) startScan(target)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            handler.post {
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        log("Link up, negotiating…")
                        if (!g.requestMtu(247)) g.discoverServices()
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        log("Disconnected (status $status)")
                        protocol.onDisconnected()
                        g.close()
                        if (gatt == g) gatt = null
                        ops.clear()
                        opBusy = false
                        handler.removeCallbacks(opTimeout)
                        state.value = if (autoReconnect) ConnState.DISCONNECTED else ConnState.IDLE
                        if (autoReconnect) handler.postDelayed(reconnect, 5_000)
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
            handler.post { onServicesReady(g, status) }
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
        state.value = ConnState.CONNECTED
        val chars = g.services.flatMap { s -> s.characteristics.map { GattCharInfo(s.uuid, it.uuid, it.properties) } }
        characteristics.value = chars
        log("Connected. ${g.services.size} services, ${chars.size} characteristics.")
        chars.forEach { log("  svc ${it.serviceUuid}  char ${it.uuid}  [${it.propsLabel}]") }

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
        enqueue {
            handler.post { protocol.onConnected(chars) }
            false
        }
    }

    private fun handleValue(uuid: UUID, bytes: ByteArray, notification: Boolean) {
        when (uuid) {
            GattUuids.HEART_RATE_MEASUREMENT -> parseHeartRate(bytes)?.let { bpm ->
                log("♥ live heart rate $bpm bpm")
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
                if (!chatter) log("${if (notification) "◀" else "R"} ${GattUuids.shortName(uuid)}  ${bytes.toHex()}  |$ascii|")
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
        if (gatt == null) return
        protocol.requestSync()
    }

    /** Send raw bytes to a characteristic (Device tab tool for exploring the vendor protocol). */
    fun write(characteristic: UUID, bytes: ByteArray): Boolean {
        val ch = gatt?.services?.flatMap { it.characteristics }?.firstOrNull { it.uuid == characteristic } ?: run {
            log("Characteristic ${GattUuids.shortName(characteristic)} not found")
            return false
        }
        // Bulk transfers (watch faces) would flood the log, so only the start of long writes is shown.
        val dfuChatter = (characteristic == RealtekDfu.DFU_CONTROL && bytes.firstOrNull() == 0x0A.toByte()) ||
            characteristic == RealtekDfu.DFU_DATA
        if (dfuChatter) Unit
        else if (bytes.size <= 40) log("▶ ${GattUuids.shortName(characteristic)}  ${bytes.toHex()}")
        else if (verboseWrites) log("▶ ${GattUuids.shortName(characteristic)}  ${bytes.copyOf(24).toHex()} … (${bytes.size} bytes)")
        enqueue {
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
        val ch = gatt?.services?.flatMap { it.characteristics }?.firstOrNull { it.uuid == characteristic } ?: run {
            log("Characteristic ${GattUuids.shortName(characteristic)} not found")
            return false
        }
        read(ch)
        return true
    }

    fun clearLog() {
        logLines.value = emptyList()
    }

    // ---------- Operation queue ----------

    private fun read(ch: BluetoothGattCharacteristic) = enqueue { gatt?.readCharacteristic(ch) == true }

    private fun enableNotify(ch: BluetoothGattCharacteristic) = enqueue {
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
    private fun enqueue(op: () -> Boolean) {
        handler.post {
            ops.addLast(op)
            if (!opBusy) next()
        }
    }

    private fun next() {
        while (ops.isNotEmpty()) {
            val op = ops.removeFirst()
            if (runCatching(op).getOrDefault(false)) {
                opBusy = true
                handler.postDelayed(opTimeout, 4_000)
                return
            }
        }
        opBusy = false
    }

    private val opTimeout = Runnable {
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

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private fun log(msg: String) {
        android.util.Log.i("CoreWatchBle", msg)
        val line = "${timeFmt.format(Date())}  $msg"
        logLines.update { (it + line).takeLast(400) }
    }
}
