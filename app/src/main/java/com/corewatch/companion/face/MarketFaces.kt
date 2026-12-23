package com.corewatch.companion.face

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import com.corewatch.companion.ble.RealtekDfu
import java.io.File

/**
 * A library of ready-made "market" watch faces (UI_v2.1 DFU images, the files OnWear Pro downloads from its face
 * market), plus the app's own faces in the same format (assets/faces/). The watch checks a SHA-256 image hash
 * ([UiDial.seal]), not a signature, so any correctly built file installs. Files are kept in the app's private
 * storage (files/market_faces/).
 */
class MarketFaces(private val context: Context) {

    /** One face in the library. Its picture is loaded separately, when it is shown (see [FacePreviews]). */
    data class Face(val file: File, val name: String, val sizeBytes: Long, val modified: Long)

    private val dir by lazy { File(context.filesDir, "market_faces").apply { mkdirs() } }

    fun list(): List<Face> {
        importBundled()
        importFromAppFolder()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".bin") }.orEmpty()
            .map { f -> Face(f, f.nameWithoutExtension, f.length(), f.lastModified()) }
            .sortedBy { it.modified }
    }

    /** Copies a face file picked by the user. Returns its name, or throws with a readable reason. */
    fun import(uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("can't read the file")
        val shown = displayName(uri)?.substringBeforeLast('.')
        return add(bytes, shown)
    }

    fun delete(face: Face) {
        face.file.delete()
    }

    /**
     * The app's own faces (assets/faces/, made by tools/face/designs.py) are copied into the library once per
     * [BUNDLE_VERSION], so a face the user deletes stays deleted until the bundle changes.
     */
    private fun importBundled() {
        val marker = File(dir, ".bundled_v$BUNDLE_VERSION")
        if (marker.exists()) return
        // Written by name, so a rebuilt face replaces the old copy instead of being added a second time.
        context.assets.list("faces").orEmpty().filter { it.endsWith(".bin") }.forEach { n ->
            runCatching {
                val bytes = context.assets.open("faces/$n").use { it.readBytes() }
                if (isMarketFace(bytes)) File(dir, n).writeBytes(bytes)
            }
        }
        marker.createNewFile()
    }

    /** Market faces copied into the app's own external folder (for example with adb) are picked up too. */
    private fun importFromAppFolder() {
        val ext = context.getExternalFilesDir(null) ?: return
        ext.listFiles { f -> f.isFile && f.name.endsWith(".bin") && f.name != "face_last.bin" }.orEmpty().forEach { f ->
            runCatching { add(f.readBytes(), f.nameWithoutExtension) }.onSuccess { f.delete() }
        }
    }

    private fun add(bytes: ByteArray, wanted: String?): String {
        check(isMarketFace(bytes)) { "this isn't a watch-face file for this watch (UI_v2.1 face image expected)" }
        // Skip a file that is already in the library.
        dir.listFiles().orEmpty().firstOrNull { it.length() == bytes.size.toLong() && it.readBytes().contentEquals(bytes) }
            ?.let { return it.nameWithoutExtension }
        // OnWear names every download "ota", so number those.
        val base = wanted?.takeIf { it.isNotBlank() && !it.equals("ota", true) }?.replace(Regex("[^A-Za-z0-9 _-]"), "_") ?: "Market face"
        var name = base
        var n = 2
        if (base == "Market face") { n = 1; name = "Market face 1" }
        while (File(dir, "$name.bin").exists()) name = "$base ${n++}"
        File(dir, "$name.bin").writeBytes(bytes)
        return name
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    companion object {
        private const val UI = 2560
        private const val BUNDLE_VERSION = 4

        fun isMarketFace(b: ByteArray): Boolean =
            RealtekDfu.isDfuImage(b) && b.size > UI + 64 &&
                String(b, UI, 7, Charsets.US_ASCII) == "UI_v2.1" &&
                (b[512].toInt() and 0xFF) == 9

        /**
         * The face's own preview image. It is the first image in the file, so only the start of the file is read
         * (faces are up to 400 KB, the preview is a fraction of that).
         */
        fun preview(file: File): Bitmap = java.io.RandomAccessFile(file, "r").use { f ->
            val head = ByteArray(UI + 72)
            f.readFully(head)
            val next = UI + u32(head, UI + 68)
            require(next in head.size..f.length().toInt()) { "no preview image" }
            val b = head.copyOf(next)
            f.readFully(b, head.size, next - head.size)
            val (px, w, h) = previewPixels(b)
            Bitmap.createBitmap(px, w, h, Bitmap.Config.RGB_565)
        }

        /** Decodes the preview from the start of a face file (up to the end of the first image): pixels, width, height. */
        fun previewPixels(b: ByteArray): Triple<IntArray, Int, Int> {
            val w = u16(b, 1536 + 8)
            val h = u16(b, 1536 + 10)
            val start = UI + u32(b, UI + 64)
            val next = UI + u32(b, UI + 68)
            require(w in 1..480 && h in 1..480 && start < next && next <= b.size)
            val px = IntArray(w * h)
            for (y in 0 until h) {
                var p = start + u32(b, start + 4 * y)
                val end = if (y + 1 < h) start + u32(b, start + 4 * (y + 1)) else next
                var x = 0
                while (p + 1 < end && x < w) {
                    val l = b[p].toInt() and 0xFF
                    val r = b[p + 1].toInt() and 0xFF
                    p += 2
                    repeat(r) {
                        for (k in 0 until l) {
                            if (x < w) px[y * w + x++] = rgb(((b[p + 2 * k].toInt() and 0xFF) shl 8) or (b[p + 2 * k + 1].toInt() and 0xFF))
                        }
                    }
                    p += 2 * l
                }
            }
            return Triple(px, w, h)
        }

        private fun rgb(c: Int): Int {
            val r = (c shr 11) and 31
            val g = (c shr 5) and 63
            val bl = c and 31
            return (0xFF shl 24) or ((r * 255 / 31) shl 16) or ((g * 255 / 63) shl 8) or (bl * 255 / 31)
        }

        private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
        private fun u32(b: ByteArray, o: Int) = u16(b, o) or (u16(b, o + 2) shl 16)

        /**
         * Research only, for a COPY: inverts every background pixel (RGB565 bitwise NOT — a strong, clearly visible
         * colour change, not a stray byte) and returns a new array of the same size; [b] itself is never touched.
         * The background is image #1 (right after the preview), stored raw and whole-screen sized, so this changes
         * only real colour data and nothing else in the file. Used to test whether a genuine colour edit, as opposed
         * to an arbitrary single byte, can still pass the watch's integrity check.
         */
        fun recolorBackground(b: ByteArray): ByteArray {
            val out = b.copyOf()
            val w = u16(b, 1536 + 12 + 8)
            val h = u16(b, 1536 + 12 + 10)
            val bgStart = UI + u32(b, UI + 68)
            val bgEnd = bgStart + w * h * 2
            require(w in 1..480 && h in 1..480 && bgEnd <= out.size) { "background image out of range" }
            var p = bgStart
            while (p + 1 < bgEnd) {
                out[p] = out[p].toInt().inv().toByte()
                out[p + 1] = out[p + 1].toInt().inv().toByte()
                p += 2
            }
            return UiDial.seal(out)
        }
    }
}
