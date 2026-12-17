package com.corewatch.companion.face

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min

/** Live values shown in the preview (and baked into an exported image). */
data class FaceData(
    val now: LocalDateTime = LocalDateTime.now(),
    val heartRate: Int? = null,
    val steps: Int? = null,
    val spo2: Int? = null,
    val kcal: Int? = null,
    val battery: Int? = null,
)

/**
 * Draws a [WatchFace] onto an Android canvas. The editor preview and the exported image use this
 * same code, so what you see is what you get.
 */
object WatchFaceRenderer {

    private val typefaceCache = HashMap<String, Typeface>()

    private fun typeface(el: FaceElement): Typeface {
        val style = when {
            el.bold && el.italic -> Typeface.BOLD_ITALIC
            el.bold -> Typeface.BOLD
            el.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return typefaceCache.getOrPut("${el.font.family}/$style") { Typeface.create(el.font.family, style) }
    }

    fun resolve(template: String, d: FaceData): String {
        val loc = Locale.getDefault()
        fun f(p: String) = d.now.format(DateTimeFormatter.ofPattern(p, loc))
        return template
            .replace("{time12}", f("h:mm"))
            .replace("{time}", f("HH:mm"))
            .replace("{ampm}", f("a"))
            .replace("{hour}", f("HH"))
            .replace("{min}", f("mm"))
            .replace("{sec}", f("ss"))
            // Day of the month only: that is what the watch can keep live.
            .replace("{date}", f("dd"))
            .replace("{day}", f("EEE"))
            .replace("{month}", f("MMMM"))
            .replace("{year}", f("yyyy"))
            .replace("{hr}", d.heartRate?.toString() ?: "--")
            .replace("{steps}", d.steps?.let { "%,d".format(loc, it) } ?: "--")
            .replace("{spo2}", d.spo2?.toString() ?: "--")
            .replace("{kcal}", d.kcal?.toString() ?: "--")
            .replace("{battery}", d.battery?.toString() ?: "--")
    }

    fun outline(face: WatchFace, w: Float, h: Float): Path = Path().apply {
        when (face.shape) {
            FaceShape.SQUARE -> addRect(0f, 0f, w, h, Path.Direction.CW)
            FaceShape.ROUNDED -> {
                val r = min(w, h) * 0.16f
                addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW)
            }
            FaceShape.CIRCLE -> addCircle(w / 2, h / 2, min(w, h) / 2, Path.Direction.CW)
        }
    }

    /**
     * Draws the face filling a [w] x [h] area. Returns each visible element's bounds (canvas pixels)
     * so the editor can hit-test taps and drags.
     */
    fun draw(
        canvas: Canvas,
        w: Float,
        h: Float,
        face: WatchFace,
        data: FaceData,
        background: Bitmap?,
        selectedId: String? = null,
    ): Map<String, RectF> {
        val scale = w / face.widthPx
        val bounds = LinkedHashMap<String, RectF>()

        canvas.save()
        canvas.clipPath(outline(face, w, h))
        canvas.drawColor(face.backgroundColor.toInt())
        if (background != null) {
            canvas.drawBitmap(background, null, centerCrop(background, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        for (el in face.elements) {
            if (!el.visible) continue
            paint.typeface = typeface(el)
            paint.textSize = el.sizePx * scale
            paint.color = el.color.toInt()
            paint.letterSpacing = el.letterSpacing
            paint.textAlign = when (el.align) {
                TextAlign.LEFT -> Paint.Align.LEFT
                TextAlign.CENTER -> Paint.Align.CENTER
                TextAlign.RIGHT -> Paint.Align.RIGHT
            }
            val text = resolve(el.text, data)
            val ax = el.x * w
            val ay = el.y * h
            val fm = paint.fontMetrics
            val baseline = ay - (fm.ascent + fm.descent) / 2f
            canvas.drawText(text, ax, baseline, paint)

            val tw = paint.measureText(text)
            val left = when (el.align) {
                TextAlign.LEFT -> ax
                TextAlign.CENTER -> ax - tw / 2
                TextAlign.RIGHT -> ax - tw
            }
            bounds[el.id] = RectF(left, baseline + fm.ascent, left + tw, baseline + fm.descent)
        }
        canvas.restore()

        // Selection box drawn outside the clip so it stays visible at the edges.
        selectedId?.let { bounds[it] }?.let { r ->
            val sel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f * (w / 300f).coerceAtLeast(1f)
                color = 0xFF00C2A8.toInt()
                pathEffect = DashPathEffect(floatArrayOf(10f, 6f), 0f)
            }
            canvas.drawRect(RectF(r).apply { inset(-6f, -4f) }, sel)
        }
        return bounds
    }

    /** Renders the face at its native watch resolution, without any editor decoration. */
    fun renderBitmap(face: WatchFace, data: FaceData, background: Bitmap?): Bitmap {
        val bmp = Bitmap.createBitmap(face.widthPx, face.heightPx, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp), face.widthPx.toFloat(), face.heightPx.toFloat(), face, data, background, null)
        return bmp
    }

    private fun centerCrop(b: Bitmap, w: Float, h: Float): RectF {
        val s = maxOf(w / b.width, h / b.height)
        val bw = b.width * s
        val bh = b.height * s
        return RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2)
    }
}
