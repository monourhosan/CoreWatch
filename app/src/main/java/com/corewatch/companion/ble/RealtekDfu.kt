package com.corewatch.companion.ble

import android.os.Handler
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Realtek "silent" GATT DFU (protocol type 0x0012, OTA work mode 0x10), the way OnWear Pro installs market
 * watch faces on Realtek Bee watches. The watch stays connected and keeps running; it reboots into the new
 * image at the end.
 *
 * Reconstructed from the Realtek DFU SDK inside OnWear Pro (com.realsil.sdk.dfu 3.10.5, classes n.e / n.g) and
 * checked byte for byte against the SDK's own log of a successful install on this watch.
 *
 * Control point 0x6487 (write with response, answers by notification [0x10][opcode][status=1 ok][data...]):
 *   09                          enable buffer-check mode → status, max buffer size u16, MTU u16
 *   06 <image id u16>           report target image info  → status, version, update offset u32
 *   01 <AES(ctrl header 12 + 4 zero)>  start DFU
 *   02 <image id u16> <offset u32>     receive image from offset (12: the control header went with 01)
 *   0A <size u16> <crc16>       after each buffer of data: size and XOR-of-16-bit-words check → status, offset u32
 *   03 <image id u16>           validate image
 *   04                          activate image and reset (the watch reboots, so no answer)
 * Data 0x6387 (write without response): the image after its 12-byte control header, in buffers of the size the
 * watch asked for, each cut into packets of (MTU - 3) rounded down to 16 bytes. With AES on, every whole 16-byte
 * block of every packet is AES-256-ECB encrypted; the check value is computed over the encrypted bytes.
 */
class RealtekDfu(
    private val link: WatchLink,
    private val handler: Handler,
    file: ByteArray,
    private val onProgress: (Int) -> Unit,
    private val onFinished: (error: String?) -> Unit,
) {
    companion object {
        val DFU_DATA: UUID = UUID.fromString("00006387-3c17-d293-8e48-14fe2e4da212")
        val DFU_CONTROL: UUID = UUID.fromString("00006487-3c17-d293-8e48-14fe2e4da212")

        /** The key OnWear Pro gives the Realtek SDK (FissionSdkBleManage.b → DfuConfig.setSecretKey). */
        private val KEY = com.corewatch.companion.BuildConfig.DFU_KEY
            .chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        private const val MP_HEADER = 512
        private const val CTRL_HEADER = 12

        /** A Realtek MP image: starts with the MP header's bin-id item (id 1, length 2). */
        fun isDfuImage(b: ByteArray) =
            b.size > MP_HEADER + CTRL_HEADER && b[0].toInt() == 1 && b[1].toInt() == 0 && b[2].toInt() == 2
    }

    private val image = file.copyOfRange(MP_HEADER, file.size)
    private val ctrlHeader = image.copyOfRange(0, CTRL_HEADER)
    private val imageId = (image[4].toInt() and 0xFF) or ((image[5].toInt() and 0xFF) shl 8)
    private val body = image.copyOfRange(CTRL_HEADER, image.size)

    private val aes = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(KEY, "AES")) }

    private enum class Step { BUFFER_CHECK, TARGET_INFO, START, RECEIVE, DATA, VALIDATE, DONE }

    private var step = Step.BUFFER_CHECK
    private var bufferSize = 2048
    private var packetSize = 240
    private var sent = 0           // bytes of [body] the watch has confirmed
    private var bufferLen = 0      // size of the buffer waiting for its check
    private var retries = 0
    private var rejects = 0        // all rejected buffers of this transfer
    private var lastPercent = -1
    private var finished = false

    fun start() {
        link.log("Realtek DFU: image 0x%04X, %d bytes, header %s".format(imageId, image.size, ctrlHeader.toHexString()))
        command(byteArrayOf(0x09), Step.BUFFER_CHECK)
    }

    fun cancel(reason: String) = finish(reason)

    /** The watch restarts after the activate command, so losing the link then means success. */
    fun onDisconnected() = finish(if (step == Step.DONE) null else "the watch disconnected")

    /** Notifications from the DFU control point. */
    fun onControl(b: ByteArray) {
        if (finished || b.size < 3 || b[0] != 0x10.toByte()) return
        val opcode = b[1].toInt() and 0xFF
        val ok = b[2].toInt() == 1
        handler.removeCallbacks(timeout)
        when (step) {
            Step.BUFFER_CHECK -> {
                if (opcode != 0x09) return
                if (!ok || b.size < 7) return finish("the watch has no buffer-check mode (${b.toHexString()})")
                bufferSize = u16(b, 3).takeIf { it > 0 } ?: 2048
                val watchMtu = u16(b, 5)
                val limit = minOf(link.maxWrite, if (watchMtu > 3) watchMtu - 3 else link.maxWrite)
                packetSize = (limit / 16 * 16).coerceAtLeast(16)
                link.log("Realtek DFU: buffer $bufferSize bytes, packets of $packetSize")
                command(byteArrayOf(0x06, imageId.toByte(), (imageId shr 8).toByte()), Step.TARGET_INFO)
            }
            Step.TARGET_INFO -> {
                if (opcode != 0x06) return
                if (!ok) return finish("the watch refused image 0x%04X (${b.toHexString()})".format(imageId))
                // Start from the beginning every time, as OnWear does (breakpoint resume off).
                val start = ByteArray(17)
                start[0] = 0x01
                encrypt(ctrlHeader + ByteArray(4)).copyInto(start, 1)
                command(start, Step.START)
            }
            Step.START -> {
                if (opcode != 0x01) return
                if (!ok) return finish("the watch refused to start (${b.toHexString()})")
                val p = ByteArray(7)
                p[0] = 0x02; p[1] = imageId.toByte(); p[2] = (imageId shr 8).toByte()
                putLe(p, 3, CTRL_HEADER)
                // The watch does not answer 02; the SDK only waits for the write to go through, then streams.
                // Writes are queued in order, so the data simply follows it.
                link.send(DFU_CONTROL, p)
                step = Step.DATA
                sent = 0
                sendBuffer()
            }
            Step.RECEIVE -> Unit
            Step.DATA -> {
                if (opcode != 0x0A) return
                val offset = if (b.size >= 7) le32(b, 3) - CTRL_HEADER else sent + bufferLen
                if (ok) {
                    retries = 0
                    sent = offset.coerceIn(0, body.size)
                    progress()
                    if (sent >= body.size) {
                        link.log("Realtek DFU: all data sent, validating")
                        command(byteArrayOf(0x03, imageId.toByte(), (imageId shr 8).toByte()), Step.VALIDATE, 15_000)
                    } else {
                        sendBuffer()
                    }
                } else {
                    // Also cap the total: on 21 Dec the watch kept rewinding to a 4 KB sector start and the per-offset
                    // counter never ran out, so the transfer looped forever.
                    if (++retries > 3 || ++rejects > 8) return finish("buffer check failed at $sent (${b.toHexString()})")
                    link.log("Realtek DFU: buffer at $sent rejected (${b.toHexString()}), resending")
                    sent = offset.coerceIn(0, sent)
                    sendBuffer()
                }
            }
            Step.VALIDATE -> {
                if (opcode != 0x03) return
                if (!ok) return finish("the watch rejected the image (${b.toHexString()})")
                link.log("Realtek DFU: image valid, activating (the watch restarts)")
                step = Step.DONE
                link.send(DFU_CONTROL, byteArrayOf(0x04))
                handler.postDelayed({ finish(null) }, 1_000)
            }
            Step.DONE -> Unit
        }
    }

    private fun sendBuffer() {
        val len = minOf(bufferSize, body.size - sent)
        bufferLen = len
        val enc = ByteArray(len)
        var o = 0
        while (o < len) {
            val n = minOf(packetSize, len - o)
            val packet = body.copyOfRange(sent + o, sent + o + n)
            val whole = n / 16 * 16
            if (whole > 0) encrypt(packet.copyOfRange(0, whole)).copyInto(packet, 0)
            packet.copyInto(enc, o)
            link.send(DFU_DATA, packet)
            o += n
        }
        val crc = check(enc)
        val cmd = byteArrayOf(0x0A, len.toByte(), (len shr 8).toByte(), crc[0], crc[1])
        command(cmd, Step.DATA)
    }

    /** XOR of the little-endian 16-bit words, sent high byte first (SDK m.l.b). */
    private fun check(b: ByteArray): ByteArray {
        var x = 0
        var i = 0
        while (i + 1 < b.size) {
            x = x xor ((b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8))
            i += 2
        }
        return byteArrayOf((x shr 8).toByte(), x.toByte())
    }

    private fun encrypt(b: ByteArray): ByteArray = aes.doFinal(b)

    private fun command(bytes: ByteArray, next: Step, timeoutMs: Long = 8_000) {
        step = next
        link.send(DFU_CONTROL, bytes)
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, timeoutMs)
    }

    private val timeout = Runnable { finish("no answer from the watch (${step.name.lowercase()})") }

    private fun progress() {
        val pc = (sent.toLong() * 100 / body.size).toInt()
        if (pc != lastPercent) {
            lastPercent = pc
            onProgress(pc)
        }
    }

    private fun finish(error: String?) {
        if (finished) return
        finished = true
        handler.removeCallbacks(timeout)
        link.log(if (error == null) "Realtek DFU: done" else "Realtek DFU failed: $error")
        onFinished(error)
    }

    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    private fun le32(b: ByteArray, o: Int) =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)
    private fun putLe(b: ByteArray, o: Int, v: Int) { for (i in 0 until 4) b[o + i] = (v shr (8 * i)).toByte() }
    private fun ByteArray.toHexString() = joinToString("") { "%02X".format(it) }
}
