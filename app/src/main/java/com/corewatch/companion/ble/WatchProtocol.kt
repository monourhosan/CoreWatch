package com.corewatch.companion.ble

import java.util.UUID

/** What a protocol can do with the connection it is attached to. */
interface WatchLink {
    fun send(characteristic: UUID, bytes: ByteArray): Boolean
    fun emit(event: WatchEvent)
    fun log(message: String)
    val deviceAddress: String? get() = null
    /** Largest write that fits in one packet (ATT MTU - 3). */
    val maxWrite: Int get() = 20
    /** Faster packets for a transfer, at the cost of some battery. Switch it off again when done. */
    fun hurry(on: Boolean) {}
}

/** What the watch says about its screen, needed to build a watch face for it. */
data class ScreenInfo(
    val width: Int,
    val height: Int,
    val previewWidth: Int,
    val previewHeight: Int,
    /** 1 = HiSilicon, 2 = Realtek (the chip decides the watch-face file format). */
    val chip: Int,
)

/**
 * The watch-specific (vendor) part of talking to the watch: handshake, commands and decoding.
 * [WatchBleClient] handles connecting, the GATT queue and the standard Bluetooth services.
 */
interface WatchProtocol {
    val name: String

    fun attach(link: WatchLink) {}

    /** Called once all notifications are enabled. */
    fun onConnected(characteristics: List<GattCharInfo>) {}

    fun onDisconnected() {}

    /** A notification from a non-standard characteristic. Return true if it was understood. */
    fun onNotification(characteristic: UUID, bytes: ByteArray): Boolean = false

    /** Ask the watch for fresh data. */
    fun requestSync() {}

    /** Research only: asks the watch for record types the app does not decode yet and logs the raw replies. Read-only. */
    fun probe() {}

    /** Research only: one read-only big-data request by command id ([days] = time range, null = none). */
    fun probeBig(cmd: Int, days: Int?) {}

    /** Starts (1), pauses (2), resumes (3) or stops (0) a workout of [sport] on the watch. The watch answers with its new state. */
    fun controlSport(sport: Int, state: Int) {}

    /** Asks the watch which workout state it is in. */
    fun querySportState() {}

    /** Makes the watch vibrate / ring so it can be found. */
    fun findWatch() {}

    /** Switches the watch clock between 12-hour (AM/PM) and 24-hour time. */
    fun setTimeFormat(twelveHour: Boolean) {}

    val supportsWorkoutControl: Boolean get() = false

    val supportsWatchFaceUpload: Boolean get() = false

    /** Screen details reported by the watch, once known. */
    val screen: ScreenInfo? get() = null

    /** Sends a finished watch-face file. Progress arrives as [WatchEvent.FaceUpload]. */
    fun uploadWatchFace(file: ByteArray): Unit =
        throw UnsupportedOperationException("Watch face upload is not supported by $name")
}

/** Uses only the standard Bluetooth services. */
class StandardGattProtocol : WatchProtocol {
    override val name = "Standard Bluetooth services"
}
