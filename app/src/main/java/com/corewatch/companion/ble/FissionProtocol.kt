package com.corewatch.companion.ble

import android.os.Handler
import android.os.Looper
import com.corewatch.companion.data.Reading
import com.corewatch.companion.data.ReadingType
import com.corewatch.companion.data.SleepSegment
import com.corewatch.companion.data.SleepStage
import com.corewatch.companion.data.Workout
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Today's totals as the watch reports them (big-data command 0x0102). */
data class TodaySummary(
    val steps: Int,
    val calories: Int,
    val distanceM: Int,
    val heartRate: Int?,
    val maxHeartRate: Int?,
    val minHeartRate: Int?,
    val spo2: Int?,
    val systolic: Int?,
    val diastolic: Int?,
    val battery: Int?,
    val day: LocalDate = LocalDate.now(),
) {
    /** False once midnight has passed: these are yesterday's totals then. */
    val isToday get() = day == LocalDate.now()
}

/**
 * Protocol used by OnWear Pro for "Fission" based watches such as the XINJI-C1 / CORE C1.
 * Decoded from the com.szfission.wear.sdk classes in OnWear Pro 1.5.1.35.
 *
 * Two channels on service c2e6ffb0-e966-1000-8000-bef9c223df6a:
 *
 * AT channel: write ffb3, replies on ffb4. ASCII "AT+XXX?\0" reads, "AT+XXX:value\0" sets.
 *   Replies look like "AT+GBS:87,0".
 *
 * Big-data channel: write ffb1, replies on ffb2.
 *   Request: 20 bytes  FF FF 42 47 01 00 | cmd(2, BE) | 00 00 | begin(4, BE) end(4, BE) | checksum(2)
 *            checksum = bitwise NOT of the byte sum (high byte, low byte), computed with the checksum bytes at 0.
 *   Reply:   20-byte header with cmd | 0x8000 at [6..8] and the content length at [8..10] (BE),
 *            then packets of [2-byte sequence][content...] until the length is reached.
 *   Values inside the content are little-endian.
 */
class FissionProtocol(
    private val loadBindKey: () -> String? = { null },
    private val saveBindKey: (String) -> Unit = {},
    /** When the last sync that got every answer started (epoch ms, 0 = never). Decides how far back to ask. */
    private val lastCompleteSync: () -> Long = { 0L },
    /** When the last complete sync that asked for everything (see [SyncRange.needsFull]) started, 0 = never. */
    private val lastFullSync: () -> Long = { 0L },
) : WatchProtocol {
    override val name = "Fission (OnWear Pro)"

    private lateinit var link: WatchLink
    private val handler = Handler(Looper.getMainLooper())

    private var connected = false
    private var handshakeDone = false
    private var bound = false

    // Big-data request queue: one request in flight at a time.
    private data class BigRequest(val cmd: Int, val begin: Long?, val end: Long?, val retry: Boolean = false)
    private val queue = ArrayDeque<BigRequest>()
    private var inFlight: BigRequest? = null

    // The running sync: which of its requests are still open, and whether one of them was never answered.
    private val syncOpen = mutableSetOf<Int>()
    private var syncMissed = false
    private var syncFull = false

    // Reply being assembled.
    private var replyCmd = 0
    private var replyLength = 0
    private var reply = ByteArray(0)
    private var replyIndex = 0

    override fun attach(link: WatchLink) {
        this.link = link
    }

    override fun onConnected(characteristics: List<GattCharInfo>) {
        connected = true
        handshakeDone = false
        bound = false
        queue.clear()
        syncOpen.clear()
        inFlight = null
        at("AT+MTU?")
        // If the watch never answers the MTU query, carry on anyway.
        handler.postDelayed({ if (connected && !handshakeDone) finishHandshake(null) }, 3_000)
    }

    override fun onDisconnected() {
        if (upload != null) failUpload("the watch disconnected")
        dfu?.onDisconnected()
        if (dfuFile != null) finishDfu("the watch disconnected")
        connected = false
        handshakeDone = false
        queue.clear()
        syncOpen.clear()
        inFlight = null
        replyLength = 0
        handler.removeCallbacksAndMessages(null)
    }

    private fun finishHandshake(mtu: String?) {
        if (handshakeDone) return
        handshakeDone = true
        atMtu = mtu?.trim()?.toIntOrNull()
        if (mtu != null) at("AT+MTU:$mtu")
        at("AT+SPS:AND")
        // Bind: the watch only hands out health data to a phone app that has bound to it.
        at("AT+BDQ:${bindKey()}")
        handler.postDelayed({ if (connected && !bound) onBound("no reply") }, 4_000)
    }

    private fun onBound(result: String) {
        if (bound) return
        bound = true
        link.log("Bind result: $result")
        at("AT+SUT:${System.currentTimeMillis() / 1000}")
        requestSync()
        handler.postDelayed(periodicSync, SYNC_INTERVAL_MS)
    }

    /**
     * Same key scheme as OnWear Pro: "r,k" where r is a random 0..9999 and k = (r + sum of the MAC bytes) % 1000000.
     * Generated once and reused so the watch keeps recognising this phone.
     */
    private fun bindKey(): String {
        loadBindKey()?.takeIf { it.isNotBlank() }?.let { return it }
        val mac = link.deviceAddress?.replace(":", "") ?: return "0,0"
        val r = (System.currentTimeMillis() % 10_000).toInt()
        val sum = mac.chunked(2).sumOf { it.toInt(16) }
        val key = "$r,${(r + sum) % 1_000_000}"
        saveBindKey(key)
        return key
    }

    private val periodicSync: Runnable = object : Runnable {
        override fun run() {
            if (!connected) return
            requestSync()
            handler.postDelayed(this, SYNC_INTERVAL_MS)
        }
    }

    override fun requestSync() {
        if (!connected || !bound || upload != null || dfuFile != null) return
        // A sync is already running, or one finished moments ago.
        if (inFlight != null || queue.isNotEmpty()) return
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastSyncStart < 20_000) return
        lastSyncStart = nowMs
        at("AT+GBS?")
        val now = nowMs / 1000
        // Everything since the last complete sync, so days without the phone nearby leave no gap (the watch keeps a week).
        val zone = ZoneId.systemDefault()
        val last = lastCompleteSync()
        syncFull = SyncRange.needsFull(last, lastFullSync(), nowMs, zone)
        val from = if (syncFull) SyncRange.full(last, nowMs, zone) else SyncRange.quick(last, nowMs, zone)
        link.log("Sync: asking for ${if (syncFull) "everything" else "what is new"} since ${fmt(from.records)}")
        link.hurry(true)
        // Screen size and chip type, needed to build watch faces.
        if (screenInfo == null) enqueue(BigRequest(CMD_HARDWARE_INFO, null, null))
        syncMissed = false
        syncOpen.clear()
        // The totals of finished days only change at midnight.
        syncOpen += if (syncFull) SYNC_COMMANDS else SYNC_COMMANDS - CMD_DAYS_REPORT
        enqueue(BigRequest(CMD_MEASURE_INFO, null, null))
        enqueue(BigRequest(CMD_HEART_RATE_RECORD, from.records, now))
        enqueue(BigRequest(CMD_STEPS_RECORD, from.records, now))
        enqueue(BigRequest(CMD_SPO2_RECORD, from.records, now))
        enqueue(BigRequest(CMD_BLOOD_PRESSURE_RECORD, from.records, now))
        // Workouts, and their minute-by-minute heart rate.
        enqueue(BigRequest(CMD_EXERCISE_REPORT, from.workouts, now))
        if (syncFull) enqueue(BigRequest(CMD_DAYS_REPORT, from.records, now))
        enqueue(BigRequest(CMD_EXERCISE_DETAIL, from.workouts, now))
        // Spot measurements taken by hand on the watch (heart rate and SpO2), kept for 60 days on the watch.
        enqueue(BigRequest(CMD_HAND_MEASURE, from.hand, now))
        enqueue(BigRequest(CMD_SLEEP_RECORD, from.sleep, now))
        // The most recent night, which the watch may not have filed in its history yet.
        enqueue(BigRequest(CMD_CUR_SLEEP_RECORD, null, null))
    }

    /**
     * Read-only probe (debug broadcast `probe`). Sends only "get" requests for record and setting types that
     * OnWear's SDK knows (BigDataCmdID) but this app does not decode, and logs each reply as hex.
     * A type the firmware does not have shows as "No reply" (8 s timeout) or "no data". Nothing is written.
     */
    override fun probe() {
        if (!connected || !bound || upload != null || dfuFile != null) {
            link.log("Probe: not connected or busy")
            return
        }
        val now = System.currentTimeMillis() / 1000
        val from = LocalDate.now().minusDays(30).atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
        link.log("Probe: start (read-only, ${PROBE_RANGED.size + PROBE_PLAIN.size} requests)")
        PROBE_RANGED.forEach { enqueue(BigRequest(it, from, now)) }
        PROBE_PLAIN.forEach { enqueue(BigRequest(it, null, null)) }
    }

    /** Research only: one read-only big-data request by command id, with or without the last [days] days as range. */
    override fun probeBig(cmd: Int, days: Int?) {
        if (!connected || !bound || upload != null || dfuFile != null) {
            link.log("Probe: not connected or busy")
            return
        }
        val now = System.currentTimeMillis() / 1000
        val from = days?.let { LocalDate.now().minusDays(it.toLong()).atStartOfDay(ZoneId.systemDefault()).toEpochSecond() }
        rawDump += cmd or 0x8000
        enqueue(BigRequest(cmd, from, from?.let { now }))
    }

    /** Replies whose raw bytes are logged even when a decoder handles them (set by [probeBig]). */
    private val rawDump = mutableSetOf<Int>()

    private fun hexPreview(c: ByteArray, max: Int = 512): String {
        val n = minOf(c.size, max)
        val s = (0 until n).joinToString("") { "%02X".format(c[it]) }
        return if (c.size > n) "$s…" else s
    }

    private var lastSyncStart = 0L

    // ---------------- AT channel ----------------

    private fun at(command: String) {
        link.send(AT_WRITE, (command + "\u0000").toByteArray(Charsets.US_ASCII))
    }

    override val supportsWorkoutControl get() = true

    private var pendingControl = false

    /**
     * AT+ESS:<sport>,<state>,0 (OnWear's controlGpsStatus). State values were found on the live watch:
     * 1 start, 2 pause, 3 resume, 0 stop; 4 is rejected with "ERR:INVAL PARA". The watch echoes
     * "ESS:<sport>,<state>,0,<n>" and AT+GES? then reports 1 (running) / 2 (paused) / 0 (idle).
     */
    override fun controlSport(sport: Int, state: Int) {
        if (!connected || !bound) { link.emit(WatchEvent.Notice("Watch not connected")); return }
        pendingControl = true
        handler.postDelayed({ pendingControl = false }, 3_000)
        at("AT+ESS:$sport,$state,0")
        handler.postDelayed({ at("AT+GES?") }, 1_500)
    }

    override fun querySportState() {
        if (connected && bound) at("AT+GES?")
    }

    /** Standard Immediate Alert (0x2A06): level 1 for a few seconds, then back to 0. */
    override fun findWatch() {
        if (!connected) return
        val alert = java.util.UUID.fromString("00002a06-0000-1000-8000-00805f9b34fb")
        link.send(alert, byteArrayOf(1))
        handler.postDelayed({ link.send(alert, byteArrayOf(0)) }, 4_000)
    }

    /** AT+SHM:12 / AT+SHM:24 (OnWear FissionSdkBleManage.setTimeFormat). Faces draw hours and AM/PM by this setting. */
    override fun setTimeFormat(twelveHour: Boolean) {
        if (!connected || !bound) { link.emit(WatchEvent.Notice("Watch not connected")); return }
        at("AT+SHM:" + if (twelveHour) 12 else 24)
    }

    private fun onAtReply(text: String) {
        val body = text.trimEnd('\u0000').trim()
        if (!body.startsWith("AT+")) return
        val name = body.substring(3).substringBefore(':')
        val value = body.substringAfter(':', "")
        when (name) {
            "MTU" -> if (!handshakeDone) finishHandshake(value.takeIf { it.isNotBlank() })
            // "<percent>,<1 while charging>"
            "GBS" -> value.split(',').map { it.trim().toIntOrNull() }.let { p ->
                p.firstOrNull()?.let { link.emit(WatchEvent.Battery(it, charging = p.getOrNull(1) == 1)) }
            }
            "GSV" -> link.emit(WatchEvent.Info("Firmware", value))
            "BDQ", "GBK", "CSC", "AUT" -> if (!bound) onBound("$name:$value") else link.log("$name:$value")
            "SUM" -> if (dfuFile != null) onDfuReady(value) else onUploadReady(value)
            // File-transfer state: "25,1" = ready for face data, "25,0" = left that mode.
            // "23,<percent>" = transfer progress (logged every 25 %), anything else is logged as it is.
            // Workout state. Measured on this watch: GES = 0 idle, 1 running, 2 paused. The watch confirms every
            // change with "ESS:<sport>,<state>[,0][,n]" (also when the user changes it on the watch itself).
            "GES" -> value.trim().toIntOrNull()?.let { link.emit(WatchEvent.SportState(it)) }
            "ESS" -> value.split(',').mapNotNull { it.trim().toIntOrNull() }.let { p ->
                if (p.size >= 2) link.emit(WatchEvent.SportState(p[1], p[0]))
            }
            "ERR" -> {
                link.log("Watch refused a command: $value")
                if (pendingControl) { pendingControl = false; link.emit(WatchEvent.Notice("The watch refused that command ($value)")) }
            }
            "FSS" -> when {
                value.startsWith("25,") -> onTransferMode(value.endsWith(",1"))
                value.startsWith("23,") -> value.substringAfter(",").toIntOrNull()?.let { pc ->
                    if (pc % 25 == 0 && pc != lastFssPercent) link.log("Watch reports $pc% received")
                    lastFssPercent = pc
                }
                else -> link.log("FSS:$value")
            }
        }
    }

    // ---------------- Big-data channel ----------------

    private fun enqueue(r: BigRequest) {
        if (queue.none { it.cmd == r.cmd } && inFlight?.cmd != r.cmd) queue.addLast(r)
        if (inFlight == null) sendNext()
    }

    private fun sendNext() {
        val next = queue.removeFirstOrNull() ?: run { inFlight = null; return }
        inFlight = next
        link.send(BIG_WRITE, buildRequest(next.cmd, next.begin, next.end))
        handler.removeCallbacks(requestTimeout)
        handler.postDelayed(requestTimeout, 8_000)
    }

    private val requestTimeout = Runnable {
        val r = inFlight
        inFlight = null
        replyLength = 0
        if (r != null) {
            link.log("No reply to %04X%s".format(r.cmd, if (r.retry) " (second try)" else ", asking once more"))
            if (r.retry) syncPartDone(r.cmd, answered = false) else queue.addFirst(r.copy(retry = true))
        }
        sendNext()
    }

    /** The reply with command [cmd] is complete. A late one, to a request that already timed out, closes nothing. */
    private fun requestDone(cmd: Int) {
        val r = inFlight ?: return
        if ((cmd and 0x0FFF) != (r.cmd and 0x0FFF)) return
        handler.removeCallbacks(requestTimeout)
        inFlight = null
        syncPartDone(r.cmd, answered = true)
        handler.postDelayed({ if (inFlight == null) sendNext() }, REQUEST_GAP_MS)
    }

    /** Ticks off one request of the running sync; the last one says whether the sync got everything. */
    private fun syncPartDone(cmd: Int, answered: Boolean) {
        if (!syncOpen.remove(cmd)) return
        if (!answered) syncMissed = true
        if (syncOpen.isEmpty()) {
            link.log(if (syncMissed) "Sync finished, but the watch left something out" else "Sync complete in ${System.currentTimeMillis() - lastSyncStart} ms")
            link.hurry(false)
            link.emit(WatchEvent.SyncDone(lastSyncStart, complete = !syncMissed, full = syncFull))
        }
    }

    private fun onBigData(b: ByteArray) {
        val isHeader = b.size >= 10 && b[0] == 0xFF.toByte() && b[1] == 0xFF.toByte() && b[2] == 0x42.toByte() && b[3] == 0x47.toByte()
        if (isHeader && upload != null && b.size >= 18 && (b[6].toInt() and 0xFF) == 0x83 && (b[7].toInt() and 0xFF) == (upload!!.cmd and 0xFF)) {
            onBlockAck(b)
            return
        }
        if (isHeader) {
            replyCmd = ((b[6].toInt() and 0xFF) shl 8) or (b[7].toInt() and 0xFF)
            replyLength = ((b[8].toInt() and 0xFF) shl 8) or (b[9].toInt() and 0xFF)
            reply = ByteArray(replyLength)
            replyIndex = 0
            if (replyLength == 0) {
                link.log("Reply %04X: no data".format(replyCmd))
                requestDone(replyCmd)
            }
            return
        }
        if (replyLength == 0 || b.size <= 2) return
        val n = minOf(b.size - 2, replyLength - replyIndex)
        System.arraycopy(b, 2, reply, replyIndex, n)
        replyIndex += n
        if (replyIndex >= replyLength) {
            val content = reply
            val cmd = replyCmd
            replyLength = 0
            runCatching { decode(cmd, content) }.onFailure { link.log("Decode %04X failed: ${it.message}".format(cmd)) }
            requestDone(cmd)
        }
    }

    override fun onNotification(characteristic: UUID, bytes: ByteArray): Boolean = when (characteristic) {
        AT_NOTIFY -> { onAtReply(String(bytes, Charsets.US_ASCII)); true }
        BIG_NOTIFY, STREAM_NOTIFY -> { onBigData(bytes); true }
        RealtekDfu.DFU_CONTROL -> { dfu?.onControl(bytes); true }
        else -> false
    }

    // ---------------- Realtek DFU (market-style UI_v2.1 faces) ----------------
    //
    // As OnWear Pro installs a market face (FissionSdk.readyStartDfu → FissionSdkBleManage.startDfu):
    //  AT+CCS:1 (fast connection), AT+SUM:1 (the watch answers AT+SUM:1), two seconds later the Realtek
    //  silent DFU on the same connection (RealtekDfu). The watch restarts into the new face at the end.

    private var dfuFile: ByteArray? = null
    private var dfu: RealtekDfu? = null

    private fun startDfu(file: ByteArray) {
        dfuFile = file
        queue.clear()
        syncOpen.clear()
        link.log("Watch face: ${file.size} bytes, installing with Realtek DFU")
        link.emit(WatchEvent.FaceUpload(0))
        waitForIdleThenDfu(0)
    }

    private fun waitForIdleThenDfu(waitedMs: Int) {
        if (dfuFile == null) return
        if (inFlight != null && waitedMs < 10_000) {
            handler.postDelayed({ waitForIdleThenDfu(waitedMs + 200) }, 200)
            return
        }
        handler.removeCallbacks(requestTimeout)
        inFlight = null
        replyLength = 0
        at("AT+CCS:1")
        at("AT+SUM:1")
        handler.postDelayed(dfuSumTimeout, 6_000)
    }

    private val dfuSumTimeout = Runnable { onDfuReady(null) }

    private fun onDfuReady(value: String?) {
        val file = dfuFile ?: return
        if (dfu != null) return
        handler.removeCallbacks(dfuSumTimeout)
        link.log(if (value == null) "No answer to AT+SUM:1, starting DFU anyway" else "Watch ready for DFU (SUM:$value)")
        val d = RealtekDfu(link, handler, file,
            onProgress = { pc -> link.emit(WatchEvent.FaceUpload(pc.coerceAtMost(99))) },
            onFinished = { error -> finishDfu(error) })
        dfu = d
        handler.postDelayed({ if (dfu === d) d.start() }, 2_000)
    }

    private fun finishDfu(error: String?) {
        if (dfuFile == null) return
        handler.removeCallbacks(dfuSumTimeout)
        dfuFile = null
        dfu = null
        if (error == null) {
            link.log("Watch face installed; the watch is restarting")
            link.emit(WatchEvent.FaceUpload(100, done = true))
        } else {
            if (connected) at("AT+CCS:0")
            link.log("Watch face install failed: $error")
            link.emit(WatchEvent.FaceUpload(0, done = true, error = error))
        }
    }

    // ---------------- Watch-face upload ----------------
    //
    // As OnWear Pro does it (FissionSdkBleManage.startDial with type 3):
    //  1. AT+SUM:20 asks the watch to get ready for a custom face; it answers AT+SUM:<n>.
    //  2. The packed file goes in 2048-byte blocks with big-data command 03F3. The 20-byte header carries
    //     [offset BE4][block count BE2][block number BE2] and the payload length (block + 2-byte checksum).
    //     The payload follows in packets of [2-byte BE running byte count][data], and the whole frame is
    //     cut into MTU-sized writes.
    //  3. The watch acknowledges each block with an 83F3 header holding its progress; then the next block goes.

    private class Upload(val data: ByteArray, val cmd: Int) {
        val blocks = (data.size + DIAL_BLOCK - 1) / DIAL_BLOCK
        var next = 0
        var accepted = false
        var started = false
        var tries = 0
    }

    private var upload: Upload? = null
    private var atMtu: Int? = null
    private var lastFssPercent = -1
    private var screenInfo: ScreenInfo? = null

    override val supportsWatchFaceUpload = true
    override val screen: ScreenInfo? get() = screenInfo

    override fun uploadWatchFace(file: ByteArray) {
        check(connected && bound) { "The watch isn't connected" }
        check(upload == null && dfuFile == null) { "A watch face is already being sent" }
        if (RealtekDfu.isDfuImage(file)) return startDfu(file)
        // Realtek watches take the face QuickLZ-framed with command 03F3; the classic face goes as it is with 03F0.
        val realtek = screenInfo?.chip == 2
        val data = if (realtek) com.corewatch.companion.face.RtkDial.pack(file) else file
        link.log("Watch face: ${file.size} bytes, ${data.size} to send, ${(data.size + DIAL_BLOCK - 1) / DIAL_BLOCK} blocks")
        upload = Upload(data, if (realtek) CMD_DIAL_BLOCK else CMD_DIAL_BLOCK_PLAIN)
        queue.clear()
        syncOpen.clear()
        link.emit(WatchEvent.FaceUpload(0))
        waitForIdleThenStart(0)
    }

    /** Lets a health-data reply that is already on its way finish first. */
    private fun waitForIdleThenStart(waitedMs: Int) {
        val u = upload ?: return
        if (inFlight != null && waitedMs < 10_000) {
            handler.postDelayed({ waitForIdleThenStart(waitedMs + 200) }, 200)
            return
        }
        handler.removeCallbacks(requestTimeout)
        inFlight = null
        replyLength = 0
        at("AT+SUM:20")
        // Some firmware may not answer; carry on after a while like a reply had come.
        handler.postDelayed(sumTimeout, 6_000)
        link.log("Asked the watch to accept a face (AT+SUM:20), ${u.blocks} blocks to send")
    }

    private val sumTimeout = Runnable { onUploadReady(null) }

    private fun onUploadReady(value: String?) {
        val u = upload ?: run { link.log("SUM:$value"); return }
        if (u.started) return
        handler.removeCallbacks(sumTimeout)
        val v = value?.trim()?.toIntOrNull()
        if (value == null) {
            link.log("No answer to AT+SUM, sending anyway")
        } else if (v !in setOf(1, 6, 10, 11, 20, 21)) {
            failUpload("the watch refused (SUM:$value)")
            return
        }
        // The watch switches into transfer mode a moment later (AT+FSS:25,1); data sent before that is lost.
        u.accepted = true
        link.log("Watch accepted (SUM:$value), waiting for it to enter transfer mode")
        handler.postDelayed(fssTimeout, 5_000)
    }

    private val fssTimeout = Runnable { onTransferMode(true, timedOut = true) }

    private fun onTransferMode(on: Boolean, timedOut: Boolean = false) {
        val u = upload ?: return
        if (!on) {
            if (u.started) failUpload("the watch left transfer mode after block ${u.next}")
            return
        }
        if (!u.accepted || u.started) return
        handler.removeCallbacks(fssTimeout)
        if (timedOut) link.log("No transfer-mode signal, sending anyway")
        u.started = true
        // Give the watch a moment after switching modes before the first block.
        handler.postDelayed({ sendBlock() }, 300)
    }

    private fun sendBlock() {
        val u = upload ?: return
        val i = u.next
        val start = i * DIAL_BLOCK
        val chunk = u.data.copyOfRange(start, minOf(u.data.size, start + DIAL_BLOCK))
        val payload = chunk + dialChecksum(chunk)

        val param = ByteArray(8)
        for (k in 0 until 4) param[k] = (start shr (24 - 8 * k)).toByte()
        param[4] = (u.blocks shr 8).toByte(); param[5] = u.blocks.toByte()
        param[6] = ((i + 1) shr 8).toByte(); param[7] = (i + 1).toByte()

        val mtu = minOf(atMtu ?: 244, link.maxWrite).coerceAtLeast(20)
        // Like OnWear (BleComService.g → b): the 20-byte header is its own write, then the body follows in
        // MTU-sized writes, each one exactly one [running count][data] packet.
        val header = frameHeader(u.cmd, payload.size, param)
        val body = withRunningCounts(payload, mtu)
        if (u.next < 2 || u.tries > 0) {
            link.log("Block ${i + 1}/${u.blocks}${if (u.tries > 0) " (retry ${u.tries})" else ""}: header ${header.joinToString(" ") { "%02X".format(it) }}, body ${body.size} bytes in ${(body.size + mtu - 1) / mtu} writes")
        }
        link.send(BIG_WRITE, header)
        var o = 0
        while (o < body.size) {
            link.send(BIG_WRITE, body.copyOfRange(o, minOf(body.size, o + mtu)))
            o += mtu
        }
        handler.removeCallbacks(blockTimeout)
        handler.postDelayed(blockTimeout, 10_000)
    }

    private val blockTimeout = Runnable {
        val u = upload ?: return@Runnable
        if (u.tries < 2) {
            u.tries++
            sendBlock()
        } else {
            failUpload("no answer from the watch for block ${u.next + 1}")
        }
    }

    private fun onBlockAck(b: ByteArray) {
        val u = upload ?: return
        handler.removeCallbacks(blockTimeout)
        u.tries = 0
        val total = ((b[14].toInt() and 0xFF) shl 8) or (b[15].toInt() and 0xFF)
        val done = ((b[16].toInt() and 0xFF) shl 8) or (b[17].toInt() and 0xFF)
        u.next++
        val percent = (u.next * 100 / u.blocks).coerceIn(0, 100)
        if (u.next == 1 || u.next == u.blocks || u.next % 10 == 0) {
            link.log("Face block ${u.next}/${u.blocks} acknowledged (watch: $done/$total)")
        }
        if (u.next >= u.blocks) {
            upload = null
            link.log("Watch face sent")
            link.emit(WatchEvent.FaceUpload(100, done = true))
            return
        }
        link.emit(WatchEvent.FaceUpload(percent))
        sendBlock()
    }

    private fun failUpload(reason: String) {
        handler.removeCallbacks(blockTimeout)
        handler.removeCallbacks(sumTimeout)
        handler.removeCallbacks(fssTimeout)
        upload = null
        link.log("Watch face upload failed: $reason")
        link.emit(WatchEvent.FaceUpload(0, done = true, error = reason))
    }

    /** Ones'-complement 16-bit sum of the block, inverted, big-endian (NumberUtil.checkSumDial). */
    private fun dialChecksum(b: ByteArray): ByteArray {
        var sum = 0
        for (x in b) sum += x.toInt() and 0xFF
        var s = (sum shr 16) + (sum and 0xFFFF)
        s += s shr 16
        val v = s.inv() and 0xFFFF
        return byteArrayOf((v shr 8).toByte(), v.toByte())
    }

    /** Cuts [data] into packets of [mtu] bytes, each starting with the running byte count (BE) through its end. */
    private fun withRunningCounts(data: ByteArray, mtu: Int): ByteArray {
        val per = mtu - 2
        val out = java.io.ByteArrayOutputStream()
        var o = 0
        while (o < data.size) {
            val n = minOf(per, data.size - o)
            val end = o + n
            out.write(end shr 8); out.write(end and 0xFF)
            out.write(data, o, n)
            o = end
        }
        return out.toByteArray()
    }

    private fun decodeHardwareInfo(c: ByteArray) {
        link.log("Hardware info (${c.size} bytes): ${c.joinToString("") { "%02X".format(it) }}")
        if (c.size < 116) return
        fun u16(off: Int): Int {
            val le = le(c, off, 2).toInt()
            val be = ((c[off].toInt() and 0xFF) shl 8) or (c[off + 1].toInt() and 0xFF)
            return if (le in 64..1024) le else be
        }
        val s = ScreenInfo(width = u16(108), height = u16(110), previewWidth = u16(112), previewHeight = u16(114), chip = c[1].toInt() and 0xFF)
        screenInfo = s
        link.log("Screen ${s.width}x${s.height}, preview ${s.previewWidth}x${s.previewHeight}, chip type ${s.chip}")
        link.emit(WatchEvent.Info("Screen", "${s.width} × ${s.height}"))
    }

    // ---------------- Decoders ----------------

    private fun decode(cmd: Int, c: ByteArray) {
        val readings = mutableListOf<Reading>()
        if (rawDump.remove(cmd)) {
            link.log("Raw %04X: %d bytes".format(cmd, c.size))
            hexPreview(c, c.size).chunked(1000).forEachIndexed { i, s -> link.log("RAW%04X.%03d %s".format(cmd, i, s)) }
        }
        when (cmd) {
            CMD_HARDWARE_INFO or 0x8000 -> decodeHardwareInfo(c)
            CMD_MEASURE_INFO or 0x8000 -> decodeMeasureInfo(c)
            // One sample every 10 minutes. 0 = the watch looked but found no pulse (not worn), FF = still to come.
            CMD_HEART_RATE_RECORD or 0x8000 -> {
                val now = System.currentTimeMillis() / 1000
                val samples = mutableListOf<Pair<Long, Int>>()
                forBlocks(c, 76) { o ->
                    val t0 = le(c, o, 4)
                    val step = le(c, o + 8, 2) * 60L
                    for (i in 0 until 60) {
                        val t = t0 + i * step
                        val v = c[o + 16 + i].toInt() and 0xFF
                        if (v == 0xFF) continue
                        if (t <= now) samples += t to v
                        if (v != 0) readings += reading("hr", ReadingType.HEART_RATE, t, v.toDouble())
                    }
                }
                WornRule.worn(samples)?.let { link.emit(WatchEvent.Worn(it)) }
            }
            CMD_STEPS_RECORD or 0x8000 -> {
                // Each sample is the running step total since local midnight; turn it into per-interval counts.
                val samples = mutableListOf<Pair<Long, Long>>()
                var interval = 600L
                forBlocks(c, 256) { o ->
                    val t0 = le(c, o, 4)
                    val step = le(c, o + 8, 2) * 60L
                    if (step > 0) interval = step
                    val count = le(c, o + 10, 2).toInt()
                    if (le(c, o + 12, 2) != 0xFFFFL) {
                        for (i in 0 until minOf(count, 60)) {
                            val v = le(c, o + 16 + i * 4, 4)
                            if (v <= 200_000) samples += (t0 + i * step) to v
                        }
                    }
                }
                samples.sortBy { it.first }
                val zone = ZoneId.systemDefault()
                // A sample stamped t covers the interval ending at t; the one stamped 00:00 still holds the
                // previous day's total (the counter resets in the 00:10 sample), so it belongs to the day of t - 1.
                fun day(t: Long) = java.time.Instant.ofEpochSecond(t - 1).atZone(zone).toLocalDate()
                var prevT = -1L
                var prevV = 0L
                for ((t, v) in samples) {
                    val sameDay = prevT >= 0 && day(t) == day(prevT)
                    val delta = when {
                        sameDay && v >= prevV -> v - prevV
                        // First sample of a day counts from midnight, but only if it is near midnight.
                        t - day(t).atStartOfDay(zone).toEpochSecond() <= interval * 2 -> v
                        else -> -1L
                    }
                    if (delta > 0) readings += reading("sp", ReadingType.STEPS, t - interval, delta.toDouble(), end = t)
                    prevT = t
                    prevV = v
                }
            }
            CMD_SPO2_RECORD or 0x8000 -> forBlocks(c, 136) { o ->
                val t0 = le(c, o, 4)
                val step = le(c, o + 8, 2) * 60L
                val count = le(c, o + 10, 2).toInt()
                for (i in 0 until minOf(count, 60)) {
                    val v = c[o + 16 + i * 2].toInt() and 0xFF
                    if (v in 70..100) readings += reading("o2", ReadingType.SPO2, t0 + i * step, v.toDouble())
                }
            }
            CMD_BLOOD_PRESSURE_RECORD or 0x8000 -> forBlocks(c, 136) { o ->
                val t0 = le(c, o, 4)
                val step = le(c, o + 8, 2) * 60L
                val count = le(c, o + 10, 2).toInt()
                for (i in 0 until minOf(count, 60)) {
                    val sys = c[o + 16 + i * 2].toInt() and 0xFF
                    val dia = c[o + 17 + i * 2].toInt() and 0xFF
                    if (sys in 60..250 && dia in 30..180) {
                        readings += reading("bp", ReadingType.BLOOD_PRESSURE, t0 + i * step, sys.toDouble(), value2 = dia.toDouble())
                    }
                }
            }
            // Hand measurements 0x0118, 8 bytes each: [0:4] time (LE), [4] heart rate, [5] SpO2, the rest 0.
            // A measurement of one kind has the other byte 0. The ones that coincide with history samples agree with
            // them, but most are NOT in the 0x0180/0x0182 history, so they are new data. Same ids as the history
            // records, so overlaps merge.
            CMD_HAND_MEASURE or 0x8000 -> forBlocks(c, 8) { o ->
                val t = le(c, o, 4)
                val hr = c[o + 4].toInt() and 0xFF
                val o2 = c[o + 5].toInt() and 0xFF
                if (t > MIN_EPOCH) {
                    if (hr in 30..230) readings += reading("hr", ReadingType.HEART_RATE, t, hr.toDouble())
                    if (o2 in 70..100) readings += reading("o2", ReadingType.SPO2, t, o2.toDouble())
                }
            }
            // Exercise detail 0x0184: blocks of 736 bytes (padded with FF), at most 60 samples per block, one per
            // minute. Header: [0:4] time of first sample, [4:8] workout start, [8:10] interval s (60), [10:12] count,
            // [12:14] record size (12). Record: [0:4] pace s/km (guess), [4:6] kcal/min (guess), [6] heart rate,
            // rest unknown. Byte 6 is heart rate, 0 once the watch is off the wrist. Only HR is used.
            CMD_EXERCISE_DETAIL or 0x8000 -> forBlocks(c, 736) { o ->
                val t0 = le(c, o, 4)
                val step = le(c, o + 8, 2)
                val count = le(c, o + 10, 2).toInt()
                val size = le(c, o + 12, 2).toInt()
                if (t0 > MIN_EPOCH && step in 1..600 && size >= 8 && count in 1..60) {
                    for (i in 0 until count) {
                        val p = o + 16 + i * size
                        if (p + size > c.size) break
                        val hr = c[p + 6].toInt() and 0xFF
                        if (hr in 35..220) readings += reading("hr", ReadingType.HEART_RATE, t0 + i * step, hr.toDouble())
                    }
                }
            }
            // Exercise report, 256 bytes per workout (OnWear parseExerciseReport). Little-endian:
            //   [0:4] end  [8:12] begin  [12:16] end  [16:20] seconds  [20:24] steps  [24:28] kcal  [28:32] metres
            //   [36] sport code  [37] max HR  [38] min HR  [39] average HR. Verified: seconds = end - begin.
            CMD_EXERCISE_REPORT or 0x8000 -> forBlocks(c, 256) { o ->
                val begin = le(c, o + 8, 4)
                val end = le(c, o + 12, 4)
                if (begin > MIN_EPOCH && end > begin && end - begin < 24 * 3600) {
                    readings += Reading(
                        id = "ex-$begin", type = ReadingType.EXERCISE, time = begin * 1000, endTime = end * 1000,
                        value = (end - begin) / 60.0,
                        workout = Workout(
                            sportType = c[o + 36].toInt() and 0xFF,
                            steps = le(c, o + 20, 4).toInt(),
                            kcal = le(c, o + 24, 4).toInt(),
                            meters = le(c, o + 28, 4).toInt(),
                            maxHr = c[o + 37].toInt() and 0xFF,
                            minHr = c[o + 38].toInt() and 0xFF,
                            avgHr = c[o + 39].toInt() and 0xFF,
                        ),
                    )
                }
            }
            // Final totals of finished days: calories and distance replace what was known at that day's last sync.
            CMD_DAYS_REPORT or 0x8000 -> {
                val zone = ZoneId.systemDefault()
                val days = DaysReport.parse(c, zone)
                days.forEach { d ->
                    link.log(
                        "Day ${d.day}: ${d.steps} steps, ${d.kcal} kcal, ${d.metres} m, HR avg/max/min ${d.avgHr}/${d.maxHr}/${d.minHr}, " +
                            "sleep deep ${d.deepMin} light ${d.lightMin} min, sport ${d.sportMin} min",
                    )
                }
                readings += DaysReport.readings(days, LocalDate.now(), zone)
            }
            CMD_SLEEP_RECORD or 0x8000 -> readings += decodeSleep(c)
            // Same layout as one history record (OnWear: parseCurSleepRecord); its version byte says 224 or 824.
            CMD_CUR_SLEEP_RECORD or 0x8000 -> if (c.size >= 24) readings += decodeSleep(c)
            else -> link.log("Reply %04X: %d bytes (not decoded) %s".format(cmd, c.size, hexPreview(c)))
        }
        if (readings.isNotEmpty()) {
            link.log("Reply %04X: %d readings".format(cmd, readings.size))
            link.emit(WatchEvent.Readings(readings))
        }
    }

    /**
     * Sleep records (reply 8113), as OnWear's BigDataParseManage.parseSleepRecords reads them. Each record is
     * 224 bytes (layout version 0) or 824 bytes (version 1), numbers little-endian:
     *   [0:4] record time  [4] layout version  [5] 1 = has a nap  [6] index of the segment where the nap starts
     *   [8:12] sleep start  [12:16] sleep end  [16:18] deep min  [18:20] light min  [20:22] REM min
     *   [22] resting heart rate  [23] segment count  [24 + 4i] segment: stage, 0, minutes (2 bytes)
     * Segments run back to back from the start. Stage: 0 awake, 1 light, 2 deep, 3 REM, others skipped
     * (OnWear's HealthDataWriter maps the same values to Health Connect's awake / light / deep).
     * In a record with a nap, the segments after the nap index belong to the nap.
     */
    private fun decodeSleep(c: ByteArray): List<Reading> {
        val out = mutableListOf<Reading>()
        val full = if (c.size >= 5 && c[4].toInt() == 0) 224 else 824
        // A single (current) record can come shorter than the history size: read what is there.
        val size = if (c.size in 24 until full) c.size else full
        forBlocks(c, size) { o ->
            val start = le(c, o + 8, 4)
            val end = le(c, o + 12, 4)
            if (start == 0L || end <= start || end - start > 20 * 3600) return@forBlocks
            val hasNap = c[o + 5].toInt() == 1
            val napAt = c[o + 6].toInt() and 0xFF
            val deep = le(c, o + 16, 2)
            val light = le(c, o + 18, 2)
            val rem = le(c, o + 20, 2)
            val rhr = c[o + 22].toInt() and 0xFF
            val count = c[o + 23].toInt() and 0xFF

            val night = mutableListOf<SleepSegment>()
            val nap = mutableListOf<SleepSegment>()
            val raw = StringBuilder()
            var t = start
            for (i in 0 until count) {
                val d = o + 24 + 4 * i
                if (d + 4 > o + size) break
                val stage = c[d].toInt() and 0xFF
                val minutes = le(c, d + 2, 2)
                raw.append("$stage:$minutes ")
                val segEnd = t + minutes * 60
                if (minutes > 0) {
                    val inNap = hasNap && (napAt == 0 || i > napAt)
                    when {
                        inNap -> nap += SleepSegment(t * 1000, segEnd * 1000, if (stage == 0) SleepStage.AWAKE else SleepStage.NAP)
                        hasNap && i == napAt && stage == 0 -> Unit // the gap between the night and the nap
                        else -> stageOf(stage)?.let { night += SleepSegment(t * 1000, minOf(segEnd, end) * 1000, it) }
                    }
                }
                t = segEnd
            }
            val nightMin = night.filter { it.stage != SleepStage.AWAKE }.groupBy { it.stage }.mapValues { (_, s) -> s.sumOf { it.minutes } }
            link.log(
                "Sleep ${fmt(start)}–${fmt(end)}: watch says deep $deep, light $light, REM $rem min, resting HR $rhr; " +
                    "segments give deep ${nightMin[SleepStage.DEEP] ?: 0}, light ${nightMin[SleepStage.LIGHT] ?: 0}, REM ${nightMin[SleepStage.REM] ?: 0}" +
                    (if (hasNap) ", nap from segment $napAt" else "") + "  [$raw]",
            )

            if (night.isNotEmpty() || deep + light + rem > 0) {
                val asleepMin = night.filter { it.stage != SleepStage.AWAKE }.sumOf { it.minutes }.takeIf { it > 0 } ?: (deep + light + rem)
                val nightEnd = night.lastOrNull()?.end ?: (end * 1000)
                out += Reading(
                    id = "sl-$start", type = ReadingType.SLEEP, time = start * 1000, endTime = nightEnd,
                    value = asleepMin / 60.0, segments = night,
                )
                if (rhr in 30..150) {
                    out += Reading(id = "rhr-${dayOf(nightEnd / 1000)}", type = ReadingType.RESTING_HEART_RATE, time = nightEnd, value = rhr.toDouble())
                }
            }
            if (nap.any { it.stage == SleepStage.NAP }) {
                out += Reading(
                    id = "nap-${nap.first().start / 1000}", type = ReadingType.SLEEP, time = nap.first().start, endTime = nap.last().end,
                    value = nap.filter { it.stage == SleepStage.NAP }.sumOf { it.minutes } / 60.0, value2 = 1.0, segments = nap,
                )
            }
        }
        return out
    }

    private fun stageOf(v: Int): SleepStage? = when (v) {
        0 -> SleepStage.AWAKE
        1 -> SleepStage.LIGHT
        2 -> SleepStage.DEEP
        3 -> SleepStage.REM
        else -> null
    }

    private fun fmt(epochSec: Long): String =
        java.time.Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()).toLocalDateTime().toString().replace('T', ' ')

    private fun dayOf(epochSec: Long): String = java.time.Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    private fun decodeMeasureInfo(c: ByteArray) {
        // This firmware (4150) sends a 400-byte layout: time [0:4], steps [4:8], kcal [8:12], metres [12:16],
        // then today's 10-minute measurement arrays. Only the clearly identified totals are used; the latest
        // heart rate / SpO2 / blood pressure come from the history records instead.
        if (c.size < 16) return
        val dayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
        val now = System.currentTimeMillis() / 1000
        // Around midnight the counters still hold yesterday's total for a few minutes (they reset with the 00:10 sample).
        if (now - dayStart < 15 * 60) return
        val s = TodaySummary(
            steps = le(c, 4, 4).toInt(),
            calories = le(c, 8, 4).toInt(),
            distanceM = le(c, 12, 4).toInt(),
            heartRate = null,
            maxHeartRate = null,
            minHeartRate = null,
            spo2 = null,
            systolic = null,
            diastolic = null,
            battery = null,
        )
        link.log("Today: ${s.steps} steps, ${s.calories} kcal, ${s.distanceM} m")
        link.emit(WatchEvent.Summary(s))

        // Keep today's totals as day-long readings so they reach Health Connect (updated in place each sync).
        val day = s.day.toString()
        val list = mutableListOf<Reading>()
        if (s.calories > 0) list += Reading(id = "kc-$day", type = ReadingType.CALORIES, time = dayStart * 1000, endTime = now * 1000, value = s.calories.toDouble())
        if (s.distanceM > 0) list += Reading(id = "di-$day", type = ReadingType.DISTANCE, time = dayStart * 1000, endTime = now * 1000, value = s.distanceM.toDouble())
        if (list.isNotEmpty()) link.emit(WatchEvent.Readings(list))
    }

    private inline fun forBlocks(c: ByteArray, size: Int, body: (offset: Int) -> Unit) {
        var o = 0
        while (o + size <= c.size) {
            body(o)
            o += size
        }
    }

    private fun reading(prefix: String, type: ReadingType, epochSec: Long, value: Double, value2: Double? = null, end: Long? = null) =
        Reading(id = "$prefix-$epochSec", type = type, time = epochSec * 1000, value = value, value2 = value2, endTime = end?.times(1000))

    /** Little-endian unsigned number of [len] bytes at [off]. */
    private fun le(c: ByteArray, off: Int, len: Int): Long {
        var v = 0L
        for (i in 0 until len) v = v or ((c[off + i].toLong() and 0xFF) shl (8 * i))
        return v
    }

    companion object {
        private const val SYNC_INTERVAL_MS = 5 * 60_000L

        /** Pause between two requests. */
        private const val REQUEST_GAP_MS = 20L

        private fun u(short: String): UUID = UUID.fromString("c2e6$short-e966-1000-8000-bef9c223df6a")
        val SERVICE: UUID = u("ffb0")
        val BIG_WRITE: UUID = u("ffb1")
        val BIG_NOTIFY: UUID = u("ffb2")
        val AT_WRITE: UUID = u("ffb3")
        val AT_NOTIFY: UUID = u("ffb4")
        val STREAM_NOTIFY: UUID = u("ffb6")

        const val CMD_HARDWARE_INFO = 0x0101
        const val CMD_MEASURE_INFO = 0x0102
        const val CMD_DIAL_BLOCK = 0x03F3
        const val CMD_DIAL_BLOCK_PLAIN = 0x03F0
        private const val DIAL_BLOCK = 2048
        const val CMD_DAYS_REPORT = 0x0110
        const val CMD_EXERCISE_REPORT = 0x0115
        const val CMD_HAND_MEASURE = 0x0118
        const val CMD_EXERCISE_DETAIL = 0x0184
        private const val MIN_EPOCH = 1_500_000_000L
        const val CMD_SLEEP_RECORD = 0x0113
        const val CMD_CUR_SLEEP_RECORD = 0x0117
        const val CMD_HEART_RATE_RECORD = 0x0180
        const val CMD_STEPS_RECORD = 0x0181
        const val CMD_SPO2_RECORD = 0x0182
        const val CMD_BLOOD_PRESSURE_RECORD = 0x0183

        /** Every health record one sync asks for. Only when all are answered does the next sync start from here. */
        private val SYNC_COMMANDS = setOf(
            CMD_MEASURE_INFO, CMD_HEART_RATE_RECORD, CMD_STEPS_RECORD, CMD_SPO2_RECORD, CMD_BLOOD_PRESSURE_RECORD, CMD_EXERCISE_REPORT,
            CMD_DAYS_REPORT, CMD_EXERCISE_DETAIL, CMD_HAND_MEASURE, CMD_SLEEP_RECORD, CMD_CUR_SLEEP_RECORD,
        )

        // Probe targets (names from OnWear's BigDataCmdID). All are "get" commands.
        /** Need a time range: hand measurement variant 0119 (answered "no data" on this watch). */
        private val PROBE_RANGED = intArrayOf(0x0119)
        /** Settings and info: HR check 0207, HR warn 020B, HRlev algo 0204. */
        private val PROBE_PLAIN = intArrayOf(0x0207, 0x020B, 0x0204)
        // (0x0118 hand measurements are no longer probed: they are decoded in requestSync.)

        /** 20-byte big-data header announcing [length] payload bytes, with 8 command-specific bytes at [10..18]. */
        fun frameHeader(cmd: Int, length: Int, param: ByteArray): ByteArray {
            val f = ByteArray(20)
            f[0] = 0xFF.toByte(); f[1] = 0xFF.toByte(); f[2] = 0x42; f[3] = 0x47; f[4] = 0x01; f[5] = 0x00
            f[6] = (cmd shr 8).toByte(); f[7] = cmd.toByte()
            f[8] = (length shr 8).toByte(); f[9] = length.toByte()
            param.copyInto(f, 10, 0, minOf(8, param.size))
            val sum = f.sumOf { it.toInt() and 0xFF }
            f[18] = ((sum shr 8).inv()).toByte()
            f[19] = (sum.inv()).toByte()
            return f
        }

        fun buildRequest(cmd: Int, begin: Long?, end: Long?): ByteArray {
            val f = ByteArray(20)
            f[0] = 0xFF.toByte(); f[1] = 0xFF.toByte(); f[2] = 0x42; f[3] = 0x47; f[4] = 0x01; f[5] = 0x00
            f[6] = (cmd shr 8).toByte(); f[7] = cmd.toByte()
            if (begin != null && end != null) {
                for (i in 0 until 4) {
                    f[10 + i] = (begin shr (24 - 8 * i)).toByte()
                    f[14 + i] = (end shr (24 - 8 * i)).toByte()
                }
            }
            val sum = f.sumOf { it.toInt() and 0xFF }
            f[18] = ((sum shr 8).inv()).toByte()
            f[19] = (sum.inv()).toByte()
            return f
        }

        fun matches(characteristics: List<GattCharInfo>) = characteristics.any { it.serviceUuid == SERVICE }
    }
}
