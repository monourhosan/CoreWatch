package com.corewatch.companion.ble

import java.util.UUID

/** Standard Bluetooth SIG UUIDs. */
object GattUuids {
    private fun sig(short: String): UUID = UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")

    val CCCD: UUID = sig("2902")

    val HEART_RATE_SERVICE: UUID = sig("180d")
    val HEART_RATE_MEASUREMENT: UUID = sig("2a37")

    val BATTERY_SERVICE: UUID = sig("180f")
    val BATTERY_LEVEL: UUID = sig("2a19")

    val DEVICE_INFO_SERVICE: UUID = sig("180a")
    val MODEL_NUMBER: UUID = sig("2a24")
    val SERIAL_NUMBER: UUID = sig("2a25")
    val FIRMWARE_REVISION: UUID = sig("2a26")
    val HARDWARE_REVISION: UUID = sig("2a27")
    val SOFTWARE_REVISION: UUID = sig("2a28")
    val MANUFACTURER_NAME: UUID = sig("2a29")

    val DEVICE_INFO_FIELDS: Map<UUID, String> = mapOf(
        MANUFACTURER_NAME to "Manufacturer",
        MODEL_NUMBER to "Model",
        SERIAL_NUMBER to "Serial",
        HARDWARE_REVISION to "Hardware",
        FIRMWARE_REVISION to "Firmware",
        SOFTWARE_REVISION to "Software",
    )

    /**
     * Services we don't need to subscribe to: GAP / GATT housekeeping, and HID (the watch as a remote control), which
     * Android keeps for itself. A subscription to HID is never answered and cost 4 seconds on every connect.
     */
    val IGNORED_SERVICES: Set<UUID> = setOf(sig("1800"), sig("1801"), sig("1812"))

    fun shortName(uuid: UUID): String {
        val s = uuid.toString()
        return if (s.endsWith("-0000-1000-8000-00805f9b34fb") && s.startsWith("0000")) "0x" + s.substring(4, 8).uppercase() else s
    }
}

fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it) }

fun String.hexToBytesOrNull(): ByteArray? {
    val clean = replace(" ", "").replace(":", "").replace("0x", "", ignoreCase = true)
    if (clean.isEmpty() || clean.length % 2 != 0) return null
    return runCatching { ByteArray(clean.length / 2) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() } }.getOrNull()
}
