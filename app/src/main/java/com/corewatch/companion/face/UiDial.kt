package com.corewatch.companion.face

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

/**
 * The "UI_v2.1" watch-face image used by Realtek Bee based Fission watches (chip type 0, e.g. XINJI-C1 /
 * CORE C1). This is the format of the faces in OnWear Pro's face market. The watch does not take it over the
 * Fission file channel: it is installed as Realtek image 0xFFFE with Realtek's silent DFU (see RealtekDfu).
 *
 * Layout, reverse-engineered from a market face that this watch shows (all numbers little-endian):
 *   [0, 512)      Realtek MP header: id/length/value items (bin id 0x0903, version, image id 0xFFFE, sizes).
 *   [512, 1536)   Realtek image header: 12-byte control header (ic type 9, flags 0x1970, image id 0xFFFE,
 *                 payload length = file - 1536), a fixed UUID, version; the rest erased (0xFF) or zero.
 *   [1536, 2560)  Element table: create time, preview size, then 16 entries of 48 bytes from offset 12
 *                 (x, y at +0/+2; one glyph's width/height at +8/+10; index of its first image at +12;
 *                 icon at +16; 1 at +18; 1 at +19 when the images are compressed). What each entry shows
 *                 and how many glyphs it draws are the two bytes at 780 + 2i. A checksum of the first
 *                 10 bytes sits at 846.
 *   [2560, ...)   "UI_v2.1" block: count, header size, data size, time, one offset per image (from 2560),
 *                 the images, and an 18-byte footer.
 *
 * Images are RGB565 big-endian. The background is stored raw. Everything else is compressed per row:
 * a table of row offsets (u32, from the image start), then for each row a list of [L][R][L colours],
 * meaning "these L colours, R times". Glyphs are opaque: the colour behind them is part of the image.
 */
object UiDial {

    /** What an element shows (byte 780 + 2i), with the number of glyphs it draws (781 + 2i). */
    const val SHOW_BACKGROUND = 0xFF
    const val SHOW_MONTH = 1
    const val SHOW_DAY = 2
    const val SHOW_HOUR = 3
    const val SHOW_MINUTE = 4
    const val SHOW_WEEKDAY = 7

    /** Weekday images: 7 Chinese names then 7 in the second language, Sunday first. */
    const val WEEKDAY_IMAGES = 14

    /**
     * A live element: [images] are its glyphs (digits 0-9, or the 14 weekday names), all the same size,
     * drawn side by side from [x], [y]. Elements given the very same list share the images.
     */
    class Element(val show: Int, val x: Int, val y: Int, val images: List<Bitmap>)

    private val UUID = intArrayOf(0x1D, 0x6A, 0x69, 0xF1, 0x2F, 0x38, 0xEA, 0x11, 0x82, 0xA7, 0x67, 0x37, 0x0A, 0x3C, 0xA3, 0x2E)
    private const val IMAGE_ID = 0xFFFE
    private const val VERSION = 0x08000000L
    private const val UI_START = 2560

    fun build(
        width: Int,
        height: Int,
        preview: Bitmap,
        background: Bitmap,
        elements: List<Element>,
        timeSec: Long = System.currentTimeMillis() / 1000,
    ): ByteArray {
        require(elements.size <= 15) { "too many elements" }
        // The order the market faces use.
        val order = listOf(SHOW_HOUR, SHOW_MINUTE, SHOW_WEEKDAY, SHOW_DAY, SHOW_MONTH)
        val sorted = elements.sortedBy { order.indexOf(it.show).let { i -> if (i < 0) 99 else i } }

        // ---- Images ----
        val images = ArrayList<ByteArray>()
        images += compressed(preview)
        images += raw(background, width, height)
        val firstIndex = IntArray(sorted.size)
        sorted.forEachIndexed { i, e ->
            val shared = sorted.subList(0, i).indexOfFirst { it.images === e.images }
            if (shared >= 0) {
                firstIndex[i] = firstIndex[shared]
            } else {
                firstIndex[i] = images.size
                e.images.forEach { images += compressed(it) }
            }
        }

        // ---- UI block ----
        val headerSize = 64 + 4 * images.size
        val dataSize = images.sumOf { it.size }
        val ui = ByteArrayOutputStream()
        val head = ByteArray(headerSize)
        "UI_v2.1".toByteArray(Charsets.US_ASCII).copyInto(head, 0)
        putLe(head, 12, images.size.toLong(), 4)
        putLe(head, 52, headerSize.toLong(), 4)
        putLe(head, 56, dataSize.toLong(), 4)
        putLe(head, 60, timeSec, 4)
        var at = headerSize
        images.forEachIndexed { i, img ->
            putLe(head, 64 + 4 * i, at.toLong(), 4)
            at += img.size
        }
        ui.write(head)
        images.forEach { ui.write(it) }
        val footer = ByteArray(16)
        "UI_v2.1".toByteArray(Charsets.US_ASCII).copyInto(footer, 0)
        putLe(footer, 12, timeSec, 4)
        ui.write(footer)
        // FF padding to a multiple of 4 bytes, as in the market faces: the watch rejects a last DFU buffer whose
        // length isn't word-aligned (0A status 07).
        while ((UI_START + ui.size()) % 4 != 0) ui.write(0xFF)
        val uiBytes = ui.toByteArray()

        val total = UI_START + uiBytes.size
        val out = ByteArray(total)

        // ---- MP header ----
        var p = 0
        fun item(id: Int, vararg value: Int) {
            out[p++] = id.toByte(); out[p++] = (id shr 8).toByte(); out[p++] = value.size.toByte()
            value.forEach { out[p++] = it.toByte() }
        }
        fun le4(v: Long) = IntArray(4) { ((v shr (8 * it)) and 0xFF).toInt() }
        val mpLength = (total - 512).toLong()
        item(0x01, 0x03, 0x09)                       // bin id 0x0903
        item(0x02, *le4(VERSION))                    // bin version
        item(0x03, *IntArray(32) { if (it == 0) 0x00 else 0xFF }) // part number (blank)
        item(0x04, *le4(mpLength))                   // data length
        item(0x11, 0x01)                             // OTA version
        item(0x12, IMAGE_ID and 0xFF, IMAGE_ID shr 8)
        item(0x14, *le4(mpLength))                   // image size
        item(0x15, 0x00)                             // secure version
        item(0x16, *le4(VERSION))                    // image version
        item(0x22, 0x02)                             // image size mechanism

        // ---- Image header ----
        for (i in 512 until 1536) out[i] = 0xFF.toByte()
        val ctrl = intArrayOf(0x09, 0x00, 0x70, 0x19, IMAGE_ID and 0xFF, IMAGE_ID shr 8, 0x00, 0x00)
        ctrl.forEachIndexed { k, v -> out[512 + k] = v.toByte() }
        putLe(out, 520, (total - 1536).toLong(), 4)
        UUID.forEachIndexed { k, v -> out[524 + k] = v.toByte() }
        putLe(out, 608, VERSION, 4)
        for (i in 884 until 916) out[i] = 0

        // ---- Element table ----
        val t = ByteArray(1024)
        putLe(t, 0, timeSec, 4)
        putLe(t, 8, preview.width.toLong(), 2)
        putLe(t, 10, preview.height.toLong(), 2)
        for (i in 0 until 16) t[12 + 48 * i + 18] = 1
        entry(t, 0, 0, 0, width, height, 1, icon = 0, compressed = false, show = SHOW_BACKGROUND, count = 1)
        sorted.forEachIndexed { i, e ->
            val g = e.images.first()
            val (icon, count) = if (e.show == SHOW_WEEKDAY) 1 to 4 else 4 to 2
            entry(t, i + 1, e.x, e.y, g.width, g.height, firstIndex[i], icon, compressed = true, show = e.show, count = count)
        }
        val sum = (0 until 10).sumOf { t[it].toInt() and 0xFF }
        putLe(t, 846, (sum.inv() and 0xFFFF).toLong(), 2)
        t.copyInto(out, 1536)

        uiBytes.copyInto(out, UI_START)
        return seal(out)
    }

    /**
     * Writes the Realtek image hash the watch checks at validate (`10 03 05` when wrong): SHA-256 over
     * [524, 884) + [1172, end), stored raw at [884, 916). [1172 - 256, 1172) is the unused RSA signature slot
     * (all FF). Found 21 Dec 2026; matches all 18 market faces. Changes [b] in place and returns it.
     */
    fun seal(b: ByteArray): ByteArray {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        md.update(b, 524, 884 - 524)
        md.update(b, 1172, b.size - 1172)
        md.digest().copyInto(b, 884)
        return b
    }

    private fun entry(t: ByteArray, i: Int, x: Int, y: Int, w: Int, h: Int, index: Int, icon: Int, compressed: Boolean, show: Int, count: Int) {
        val o = 12 + 48 * i
        putLe(t, o, x.toLong(), 2)
        putLe(t, o + 2, y.toLong(), 2)
        putLe(t, o + 8, w.toLong(), 2)
        putLe(t, o + 10, h.toLong(), 2)
        putLe(t, o + 12, index.toLong(), 4)
        putLe(t, o + 16, icon.toLong(), 2)
        t[o + 18] = 1
        t[o + 19] = if (compressed) 1 else 0
        t[780 + 2 * i] = show.toByte()
        t[781 + 2 * i] = count.toByte()
    }

    /** RGB565 big-endian, composited over black. */
    private fun pixels565(bmp: Bitmap): IntArray {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            val a = c ushr 24
            val r = ((c shr 16) and 0xFF) * a / 255
            val g = ((c shr 8) and 0xFF) * a / 255
            val b = (c and 0xFF) * a / 255
            px[i] = ((r shr 3) shl 11) or ((g shr 2) shl 5) or (b shr 3)
        }
        return px
    }

    private fun raw(bmp: Bitmap, w: Int, h: Int): ByteArray {
        val src = if (bmp.width == w && bmp.height == h) bmp else Bitmap.createScaledBitmap(bmp, w, h, true)
        val px = pixels565(src)
        val out = ByteArray(px.size * 2)
        for (i in px.indices) {
            out[2 * i] = (px[i] shr 8).toByte()
            out[2 * i + 1] = px[i].toByte()
        }
        return out
    }

    /** Row-compressed image: runs of 3+ equal pixels as [1][n][colour], everything else as [n][1][colours]. */
    fun compressed(bmp: Bitmap): ByteArray {
        val w = bmp.width
        val h = bmp.height
        val px = pixels565(bmp)
        val body = ByteArrayOutputStream()
        val rowOffsets = IntArray(h)
        val lit = IntArray(255)
        for (y in 0 until h) {
            rowOffsets[y] = 4 * h + body.size()
            val row = y * w
            var n = 0 // pending literal pixels
            fun flush() {
                if (n == 0) return
                body.write(n); body.write(1)
                for (k in 0 until n) { body.write(lit[k] shr 8); body.write(lit[k] and 0xFF) }
                n = 0
            }
            var x = 0
            while (x < w) {
                val c = px[row + x]
                var run = 1
                while (x + run < w && run < 255 && px[row + x + run] == c) run++
                if (run >= 3) {
                    flush()
                    body.write(1); body.write(run); body.write(c shr 8); body.write(c and 0xFF)
                    x += run
                } else {
                    lit[n++] = c
                    if (n == 255) flush()
                    x++
                }
            }
            flush()
        }
        val out = ByteArray(4 * h + body.size())
        rowOffsets.forEachIndexed { y, o -> putLe(out, 4 * y, o.toLong(), 4) }
        body.toByteArray().copyInto(out, 4 * h)
        return out
    }

    private fun putLe(b: ByteArray, off: Int, v: Long, len: Int) {
        for (i in 0 until len) b[off + i] = (v shr (8 * i)).toByte()
    }
}
