package com.corewatch.companion.face

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

/**
 * The "album" (custom photo) watch-face file used by Realtek RTL8773 based Fission watches, as built by
 * OnWear Pro's RtkDialUtil.getSimpleDialBinFile, and the QuickLZ block framing it is sent in
 * (QuickLZUtils.compressFission).
 *
 * File layout (all numbers little-endian):
 *   64-byte header: "HGWF", create time, preview length, resource length, JSON length, ..., [60:64] data length
 *   preview resource   (ARGB8565, preview size)
 *   background resource (RGB565, screen size)
 *   glyph resources    (ARGB8565: time digits 0-9 + colon, 14 weekday names, date digits 0-9)
 *   JSON describing where each glyph group goes
 *   CRC-32 of everything above
 *
 * Each resource is an 8-byte header (options, type, width, height, version) followed by the pixels.
 */
object RtkDial {

    const val FUNC_DAY = 2
    const val FUNC_WEEK = 8
    const val FUNC_BACKGROUND = 43
    const val FUNC_TIME = 47

    private const val TYPE_RGB565 = 0
    private const val TYPE_ARGB8565 = 1

    /** A group of same-size images the watch picks from (e.g. digits 0-9), drawn with its top-left at [x], [y]. */
    class GlyphGroup(val func: Int, val x: Int, val y: Int, val images: List<Bitmap>)

    fun build(
        width: Int,
        height: Int,
        preview: Bitmap,
        background: Bitmap,
        groups: List<GlyphGroup>,
        createTimeSec: Long = System.currentTimeMillis() / 1000,
    ): ByteArray {
        val previewRes = resource(TYPE_ARGB8565, preview.width, preview.height, argb8565(preview))
        val res = ByteArrayOutputStream()
        val json = StringBuilder()

        // Background first: its offset in the resource area is 0.
        res.write(resource(TYPE_RGB565, width, height, rgb565(background)))
        json.append(element(FUNC_BACKGROUND, width, height, 0, 0, listOf(0)))

        for (g in groups) {
            val offsets = g.images.map { img ->
                val at = res.size()
                res.write(resource(TYPE_ARGB8565, img.width, img.height, argb8565(img)))
                at
            }
            json.append(',').append(element(g.func, width, height, g.x, g.y, offsets))
        }
        val jsonBytes = "{\"watchface\":[$json]}".toByteArray(Charsets.UTF_8)
        val resBytes = res.toByteArray()

        val dataLen = 64 + previewRes.size + resBytes.size + jsonBytes.size
        val out = ByteArray(dataLen + 4)
        out[0] = 'H'.code.toByte(); out[1] = 'G'.code.toByte(); out[2] = 'W'.code.toByte(); out[3] = 'F'.code.toByte()
        putLe(out, 4, createTimeSec, 4)
        putLe(out, 8, previewRes.size.toLong(), 4)
        putLe(out, 12, resBytes.size.toLong(), 4)
        putLe(out, 16, jsonBytes.size.toLong(), 4)
        putLe(out, 60, dataLen.toLong(), 4)
        var o = 64
        previewRes.copyInto(out, o); o += previewRes.size
        resBytes.copyInto(out, o); o += resBytes.size
        jsonBytes.copyInto(out, o); o += jsonBytes.size
        putLe(out, o, crc32(out, dataLen), 4)
        return out
    }

    // Gson output of OnWear's element class: keys in alphabetical order, no spaces.
    private fun element(func: Int, w: Int, h: Int, x: Int, y: Int, offsets: List<Int>) =
        "{\"func\":$func,\"h\":$h,\"mode\":1,\"res\":{\"img\":[${offsets.joinToString(",")}]},\"w\":$w,\"x\":$x,\"y\":$y}"

    /** 8-byte resource header + pixels. Options are 0: no scan/align/resize flags, not compressed. */
    private fun resource(type: Int, w: Int, h: Int, pixels: ByteArray): ByteArray {
        val r = ByteArray(8 + pixels.size)
        r[0] = 0
        r[1] = type.toByte()
        putLe(r, 2, w.toLong(), 2)
        putLe(r, 4, h.toLong(), 2)
        pixels.copyInto(r, 8)
        return r
    }

    private fun to565(c: Int): Int {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return ((r shr 3) shl 11) or ((g shr 2) shl 5) or (b shr 3)
    }

    /** RGB565, 2 bytes per pixel little-endian; mostly transparent pixels become black. */
    private fun rgb565(bmp: Bitmap): ByteArray {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val out = ByteArray(w * h * 2)
        for (i in px.indices) {
            val c = px[i]
            val v = if ((c ushr 24) < 128) 0 else to565(c)
            out[i * 2] = v.toByte()
            out[i * 2 + 1] = (v shr 8).toByte()
        }
        return out
    }

    /** ARGB8565: RGB565 (little-endian) then 8-bit alpha, 3 bytes per pixel. */
    private fun argb8565(bmp: Bitmap): ByteArray {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val out = ByteArray(w * h * 3)
        for (i in px.indices) {
            val c = px[i]
            val a = c ushr 24
            if (a == 0) continue
            val v = to565(c)
            out[i * 3] = v.toByte()
            out[i * 3 + 1] = (v shr 8).toByte()
            out[i * 3 + 2] = a.toByte()
        }
        return out
    }

    private fun putLe(b: ByteArray, off: Int, v: Long, len: Int) {
        for (i in 0 until len) b[off + i] = (v shr (8 * i)).toByte()
    }

    private val crcTable = LongArray(256) { n ->
        var c = n.toLong()
        repeat(8) { c = if (c and 1L != 0L) 0xEDB88320L xor (c ushr 1) else c ushr 1 }
        c
    }

    /** CRC-32 (standard table) started from 0 with no final inversion, as the vendor library computes it. */
    fun crc32(b: ByteArray, len: Int): Long {
        var crc = 0L
        for (i in 0 until len) crc = crcTable[((crc xor b[i].toLong()) and 0xFF).toInt()] xor (crc ushr 8)
        return crc and 0xFFFFFFFFL
    }

    /**
     * Splits [data] into 2048-byte blocks, each with a 32-byte "PCBL" header and stored as a QuickLZ (level 3) block.
     * Blocks are written in QuickLZ's uncompressed (stored) form, which every QuickLZ decompressor accepts.
     */
    fun pack(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val count = (data.size + 2047) / 2048
        for (i in 0 until count) {
            val start = i * 2048
            val chunk = data.copyOfRange(start, minOf(data.size, start + 2048))
            val qlz = ByteArray(chunk.size + 9)
            qlz[0] = 0x4E // 0x40 | level 3 << 2 | 9-byte header (0x02) | not compressed
            putLe(qlz, 1, qlz.size.toLong(), 4)
            putLe(qlz, 5, chunk.size.toLong(), 4)
            chunk.copyInto(qlz, 9)

            val head = ByteArray(32)
            putLe(head, 0, 0x4C424350L, 4)
            head[8] = 1
            putLe(head, 16, data.size.toLong(), 4)
            putLe(head, 20, start.toLong(), 4)
            putLe(head, 24, count.toLong(), 2)
            putLe(head, 26, i.toLong(), 2)
            putLe(head, 28, chunk.size.toLong(), 2)
            putLe(head, 30, qlz.size.toLong(), 2)
            out.write(head)
            out.write(qlz)
        }
        return out.toByteArray()
    }
}
