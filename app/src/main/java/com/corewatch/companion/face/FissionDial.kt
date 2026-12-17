package com.corewatch.companion.face

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

/**
 * The custom watch-face file for Fission watches without a Realtek/HiSilicon chip flag and without
 * compressed-face support (the XINJI-C1 / CORE C1 reports chip type 0), as built by OnWear Pro's
 * com.szfission.wear.sdk.util.FissionDialUtil.getDiaInfoBinData.
 *
 *   1024-byte fixed header
 *   1024-byte element table
 *   preview image, background image, then the image strips of each element
 *
 * Images are RGB565, 2 bytes per pixel, big-endian, no alpha. Numbers in the table are little-endian.
 * Table entries are 48 bytes apart from offset 12: x, y at +0/+2, width/height at +8/+10, image offset
 * (from the start of the preview) at +12, icon type at +16, colour (RGB565) at +42. The "what it shows"
 * and "how it is drawn" bytes for entry i sit at 780 + 2i.
 */
object FissionDial {

    enum class Field { HOUR, COLON, MINUTE, WEEK, DAY }

    /** Same-size images for one live element, drawn with the top-left at [x], [y]. */
    class Placed(val x: Int, val y: Int, val images: List<Bitmap>, val color: Int)

    private const val ICON_BACKGROUND = 0
    private const val ICON_WIDGET = 1
    private const val ICON_NUM = 4
    private const val SP_DAY = 2
    private const val SP_HOUR = 3
    private const val SP_MINUTE = 4
    private const val SP_WEEK_TEXT = 7
    private const val SP_NOTHING = 0xFF
    private const val EM_PNG_STATIC = 1
    private const val EM_DIGIT_STRING = 2
    private const val EM_PNG_OFFSET = 4

    /** How many images each element needs. */
    fun imageCount(f: Field) = when (f) {
        Field.HOUR, Field.MINUTE, Field.DAY -> 10
        Field.COLON -> 1
        Field.WEEK -> 14
    }

    fun build(
        width: Int,
        height: Int,
        preview: Bitmap,
        background: Bitmap,
        fields: Map<Field, Placed>,
        createTimeSec: Long = System.currentTimeMillis() / 1000,
    ): ByteArray {
        val previewBytes = rgb565(preview, glyph = false)
        val bgBytes = rgb565(background, glyph = false)

        // An element the face doesn't use still needs its entry: a tiny black image in the corner.
        fun placed(f: Field) = fields[f] ?: Placed(0, 0, List(imageCount(f)) { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }, 0)

        val order = listOf(Field.HOUR, Field.COLON, Field.MINUTE, Field.WEEK, Field.DAY)
        val strips = ByteArrayOutputStream()
        val offsets = HashMap<Field, Int>()
        var at = previewBytes.size + bgBytes.size
        val written = HashMap<Field, ByteArray>()
        for (f in order) {
            val data = ByteArrayOutputStream().apply { placed(f).images.forEach { write(rgb565(it, glyph = true)) } }.toByteArray()
            // OnWear points hour and minute at one shared digit strip; do the same when they look identical.
            val same = if (f == Field.MINUTE) written[Field.HOUR]?.takeIf { it.contentEquals(data) } else null
            if (same != null) {
                offsets[f] = offsets.getValue(Field.HOUR)
                continue
            }
            offsets[f] = at
            written[f] = data
            strips.write(data)
            at += data.size
        }

        val table = ByteArray(1024)
        putBe(table, 0, createTimeSec, 4)
        putLe(table, 8, preview.width.toLong(), 2)
        putLe(table, 10, preview.height.toLong(), 2)

        // Entry 0: background.
        entry(table, 0, 0, 0, width, height, previewBytes.size, ICON_BACKGROUND, null, SP_NOTHING, EM_PNG_STATIC)
        // Entries 1-5 in OnWear's order: hour, colon, minute, weekday, day of month.
        val kinds = listOf(
            Triple(ICON_NUM, SP_HOUR, EM_DIGIT_STRING),
            Triple(ICON_WIDGET, SP_NOTHING, EM_PNG_STATIC),
            Triple(ICON_NUM, SP_MINUTE, EM_DIGIT_STRING),
            Triple(ICON_WIDGET, SP_WEEK_TEXT, EM_PNG_OFFSET),
            Triple(ICON_NUM, SP_DAY, EM_DIGIT_STRING),
        )
        order.forEachIndexed { i, f ->
            val p = placed(f)
            val img = p.images.first()
            val (icon, sp, em) = kinds[i]
            entry(table, i + 1, p.x, p.y, img.width, img.height, offsets.getValue(f), icon, to565(p.color), sp, em)
        }
        table[844] = 0xC8.toByte()
        table[845] = 0
        val cs = checksumLe(table.copyOf(10))
        table[846] = cs[0]; table[847] = cs[1]
        for (i in 848 until 1024) table[i] = 0xFF.toByte()

        val out = ByteArrayOutputStream()
        out.write(header())
        out.write(table)
        out.write(previewBytes)
        out.write(bgBytes)
        out.write(strips.toByteArray())
        return out.toByteArray()
    }

    private fun entry(t: ByteArray, i: Int, x: Int, y: Int, w: Int, h: Int, offset: Int, icon: Int, color: Int?, sp: Int, em: Int) {
        val o = 12 + 48 * i
        putLe(t, o, x.toLong(), 2)
        putLe(t, o + 2, y.toLong(), 2)
        putLe(t, o + 8, w.toLong(), 2)
        putLe(t, o + 10, h.toLong(), 2)
        putLe(t, o + 12, offset.toLong(), 4)
        putLe(t, o + 16, icon.toLong(), 2)
        if (color != null) putLe(t, o + 42, color.toLong(), 2)
        t[780 + 2 * i] = sp.toByte()
        t[781 + 2 * i] = em.toByte()
    }

    /** OnWear's fixed 1024-byte header (FissionDialUtil.getHeaderByte(1024)), byte for byte. */
    private fun header(): ByteArray {
        val h = ByteArray(1024)
        fun set(from: Int, vararg v: Int) = v.forEachIndexed { k, x -> h[from + k] = x.toByte() }
        set(0, 1, 0, 2, 3, 9, 2, 0, 4, 0, 0, 0, 8, 3, 0, 32, 0)
        for (i in 16..46) h[i] = 0xFF.toByte()
        set(47, 4, 0, 4, 0x00, 0x08, 0x00, 0x00, 17, 0, 1, 1, 18, 0, 2, 0xFE, 0xFF, 20, 0, 4, 0x00, 0x08, 0x00, 0x00,
            21, 0, 1, 0, 22, 0, 4, 0, 0, 0, 8, 34, 0, 1, 2)
        set(512, 9, 0, 112, 25, 0xFE, 0xFF, 0, 0, 0x00, 0x04, 0x00, 0x00, 29, 106, 105, 0xF1, 47, 56, 0xEA, 17,
            0x82, 0xA7, 103, 55, 10, 60, 0xA3, 46)
        for (i in 540 until 608) h[i] = 0xFF.toByte()
        h[611] = 8
        for (i in 612 until 884) h[i] = 0xFF.toByte()
        for (i in 916 until 1024) h[i] = 0xFF.toByte()
        return h
    }

    private fun to565(c: Int): Int {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return ((r shr 3) shl 11) or ((g shr 2) shl 5) or (b shr 3)
    }

    /**
     * RGB565 big-endian, composited over black. For glyphs a visible pixel never becomes pure black,
     * since black is what surrounds the characters.
     */
    private fun rgb565(bmp: Bitmap, glyph: Boolean): ByteArray {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val out = ByteArray(w * h * 2)
        for (i in px.indices) {
            val c = px[i]
            val a = c ushr 24
            val r = ((c shr 16) and 0xFF) * a / 255
            val g = ((c shr 8) and 0xFF) * a / 255
            val b = (c and 0xFF) * a / 255
            var v = ((r shr 3) shl 11) or ((g shr 2) shl 5) or (b shr 3)
            if (glyph && v == 0 && a >= 128) v = 0x0841
            out[i * 2] = (v shr 8).toByte()
            out[i * 2 + 1] = v.toByte()
        }
        return out
    }

    /** NumberUtil.checkSumDialLH: inverted ones'-complement 16-bit sum, little-endian. */
    private fun checksumLe(b: ByteArray): ByteArray {
        var sum = 0
        for (x in b) sum += x.toInt() and 0xFF
        var s = (sum shr 16) + (sum and 0xFFFF)
        s += s shr 16
        val v = s.inv() and 0xFFFF
        return byteArrayOf(v.toByte(), (v shr 8).toByte())
    }

    private fun putLe(b: ByteArray, off: Int, v: Long, len: Int) {
        for (i in 0 until len) b[off + i] = (v shr (8 * i)).toByte()
    }

    private fun putBe(b: ByteArray, off: Int, v: Long, len: Int) {
        for (i in 0 until len) b[off + i] = (v shr (8 * (len - 1 - i))).toByte()
    }
}
