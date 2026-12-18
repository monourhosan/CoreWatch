package com.corewatch.companion.face

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.corewatch.companion.face.FissionDial.Field
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil

/**
 * Turns an editor [WatchFace] into a watch-face file for the watch.
 *
 * Custom faces on these watches are a still background plus a few fields the watch updates itself:
 * hour, minute, weekday and day of the month. {time} / {time12}, {hour}, {min}, {day} and {date} become those
 * live fields, drawn in the element's own font, size and colour. Everything else (labels, and values such as
 * {hr} or {steps}) is drawn into the background with the values it has right now.
 */
object DialBuilder {

    /**
     * [chip] from the watch's hardware info: 0 = Realtek Bee (market-style UI_v2.1 face, installed by DFU),
     * 2 = Realtek RTL8773 (album face), anything else = classic Fission face.
     */
    class Result(val file: ByteArray, val frozen: List<String>)

    private sealed interface Segment {
        data class Text(val text: String) : Segment
        data class Live(val field: Field) : Segment
    }

    // Android's regex engine rejects an unescaped "}", so every token is escaped.
    private val tokenRegex = Regex(listOf("{time12}", "{time}", "{hour}", "{min}", "{day}", "{date}").joinToString("|") { Regex.escape(it) })
    private val frozenTokens = listOf("{hr}", "{steps}", "{spo2}", "{kcal}", "{battery}", "{sec}", "{ampm}", "{month}", "{year}")

    fun build(face: WatchFace, data: FaceData, backgroundImage: Bitmap?, width: Int, height: Int, previewW: Int, previewH: Int, chip: Int): Result {
        val realtek = chip == 2
        // UI_v2.1 has no colon element (a colon never changes, so it goes into the background) and opaque glyphs.
        val ui = chip == 0
        val weekTexts = if (ui) uiWeekNames() else weekNames()
        val scale = width.toFloat() / face.widthPx
        val outline = WatchFaceRenderer.outline(face, width.toFloat(), height.toFloat())

        // Background: colour, photo and every non-live piece of text.
        val bg = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        WatchFaceRenderer.draw(Canvas(bg), width.toFloat(), height.toFloat(), face.copy(elements = emptyList()), data, backgroundImage)
        val canvas = Canvas(bg)
        canvas.clipPath(outline)

        val placed = LinkedHashMap<Field, FissionDial.Placed>()
        val frozen = mutableListOf<String>()

        for (el in face.elements) {
            if (!el.visible) continue
            frozenTokens.filter { it in el.text }.forEach { frozen += "${el.name} ($it)" }
            val paint = paintFor(el, scale)
            val fm = paint.fontMetrics
            val cellH = ceil(fm.descent - fm.ascent).toInt().coerceAtLeast(1)
            val digitW = ceil(cellWidth(paint, digits)).toInt().coerceAtLeast(1)
            // The Realtek face draws HH:MM in equal cells; the classic face places the colon on its own.
            val colonW = if (realtek) digitW else ceil(paint.measureText(":")).toInt().coerceAtLeast(1)

            // Split the template into fixed text and live fields; a field the watch already shows stays fixed.
            val segments = mutableListOf<Segment>()
            var last = 0
            for (m in tokenRegex.findAll(el.text)) {
                if (m.range.first > last) segments += Segment.Text(el.text.substring(last, m.range.first))
                val fields = when (m.value) {
                    "{time}", "{time12}" -> listOf(Field.HOUR, Field.COLON, Field.MINUTE)
                    "{hour}" -> listOf(Field.HOUR)
                    "{min}" -> listOf(Field.MINUTE)
                    "{day}" -> listOf(Field.WEEK)
                    else -> listOf(Field.DAY)
                }
                val free = fields.none { it in placed || segments.any { s -> s is Segment.Live && s.field == it } } &&
                    // The Realtek face only knows the whole time.
                    !(realtek && (m.value == "{hour}" || m.value == "{min}"))
                if (free) fields.forEach { segments += Segment.Live(it) } else segments += Segment.Text(m.value)
                last = m.range.last + 1
            }
            if (last < el.text.length) segments += Segment.Text(el.text.substring(last))

            val weekW = ceil(cellWidth(paint, weekTexts)).toInt().coerceAtLeast(1)
            fun widthOf(s: Segment): Float = when (s) {
                is Segment.Text -> paint.measureText(WatchFaceRenderer.resolve(s.text, data))
                is Segment.Live -> when (s.field) {
                    Field.HOUR, Field.MINUTE, Field.DAY -> 2f * digitW
                    Field.COLON -> colonW.toFloat()
                    Field.WEEK -> weekW.toFloat()
                }
            }
            val widths = segments.map(::widthOf)
            val total = widths.sum()
            val ax = el.x * width
            val ay = el.y * height
            var x = when (el.align) {
                TextAlign.LEFT -> ax
                TextAlign.CENTER -> ax - total / 2
                TextAlign.RIGHT -> ax - total
            }
            val baseline = ay - (fm.ascent + fm.descent) / 2f
            val top = (baseline + fm.ascent).toInt().coerceAtLeast(0)

            segments.forEachIndexed { i, s ->
                when (s) {
                    is Segment.Text -> canvas.drawText(WatchFaceRenderer.resolve(s.text, data), x, baseline, paint)
                    is Segment.Live -> if (ui && s.field == Field.COLON) {
                        canvas.drawText(":", x, baseline, paint)
                    } else {
                        val (texts, w) = when (s.field) {
                            Field.HOUR, Field.MINUTE, Field.DAY -> digits to digitW
                            Field.COLON -> listOf(":") to colonW
                            Field.WEEK -> weekTexts to weekW
                        }
                        val images = texts.map { glyph(it, paint, w, cellH, -fm.ascent) }
                        placed[s.field] = FissionDial.Placed(x.toInt().coerceAtLeast(0), top, images, el.color.toInt())
                    }
                }
                x += widths[i]
            }
        }

        // Preview: the whole face as it looks now, at the watch's thumbnail size.
        val full = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        WatchFaceRenderer.draw(Canvas(full), width.toFloat(), height.toFloat(), face, data, backgroundImage)
        val preview = Bitmap.createScaledBitmap(full, previewW, previewH, true)

        val file = if (ui) {
            UiDial.build(width, height, preview, bg, uiElements(placed, bg))
        } else if (realtek) {
            RtkDial.build(width, height, preview, bg, realtekGroups(placed))
        } else {
            FissionDial.build(width, height, preview, bg, placed)
        }
        return Result(file, frozen)
    }

    private fun realtekGroups(p: Map<Field, FissionDial.Placed>): List<RtkDial.GlyphGroup> = buildList {
        val hour = p[Field.HOUR]
        val colon = p[Field.COLON]
        if (hour != null && colon != null) add(RtkDial.GlyphGroup(RtkDial.FUNC_TIME, hour.x, hour.y, hour.images + colon.images))
        p[Field.WEEK]?.let { add(RtkDial.GlyphGroup(RtkDial.FUNC_WEEK, it.x, it.y, it.images)) }
        p[Field.DAY]?.let { add(RtkDial.GlyphGroup(RtkDial.FUNC_DAY, it.x, it.y, it.images)) }
    }

    /**
     * UI_v2.1 elements. The watch draws glyphs as solid rectangles, so each glyph is painted onto the average
     * colour of the background under its element, and the element is kept fully on the screen.
     */
    private fun uiElements(p: Map<Field, FissionDial.Placed>, bg: Bitmap): List<UiDial.Element> = buildList {
        val shows = mapOf(Field.HOUR to UiDial.SHOW_HOUR, Field.MINUTE to UiDial.SHOW_MINUTE, Field.WEEK to UiDial.SHOW_WEEKDAY, Field.DAY to UiDial.SHOW_DAY)
        for ((field, show) in shows) {
            val pl = p[field] ?: continue
            val g = pl.images.first()
            val count = if (field == Field.WEEK) 1 else 2
            val w = minOf(g.width, bg.width / count)
            val h = minOf(g.height, bg.height)
            val x = pl.x.coerceIn(0, bg.width - w * count)
            val y = pl.y.coerceIn(0, bg.height - h)
            val fill = averageColor(bg, x, y, w * count, h)
            val images = pl.images.map { src ->
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                c.drawColor(fill)
                c.drawBitmap(src, 0f, 0f, null)
                out
            }
            add(UiDial.Element(show, x, y, images))
        }
    }

    private fun averageColor(bmp: Bitmap, x: Int, y: Int, w: Int, h: Int): Int {
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, x, y, w, h)
        var r = 0L; var g = 0L; var b = 0L
        for (c in px) {
            val a = c ushr 24
            r += ((c shr 16) and 0xFF) * a / 255; g += ((c shr 8) and 0xFF) * a / 255; b += (c and 0xFF) * a / 255
        }
        val n = px.size.coerceAtLeast(1)
        return android.graphics.Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    /** UI_v2.1 weekday images: Chinese names, then the phone's language, Sunday first. */
    private fun uiWeekNames(): List<String> {
        val days = listOf(DayOfWeek.SUNDAY) + DayOfWeek.entries.filter { it != DayOfWeek.SUNDAY }
        val chinese = listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")
        return chinese + days.map { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
    }

    private val digits = (0..9).map { it.toString() }

    /** Sunday first; the watch keeps one set per language, and both get the same names. */
    private fun weekNames(): List<String> {
        val days = listOf(DayOfWeek.SUNDAY) + DayOfWeek.entries.filter { it != DayOfWeek.SUNDAY }
        val names = days.map { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
        return names + names
    }

    private fun cellWidth(paint: Paint, texts: List<String>) = texts.maxOf { paint.measureText(it) }

    private fun glyph(text: String, paint: Paint, w: Int, h: Int, baseline: Float): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val p = Paint(paint).apply { textAlign = Paint.Align.CENTER }
        Canvas(b).drawText(text, w / 2f, baseline, p)
        return b
    }

    private fun paintFor(el: FaceElement, scale: Float) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        val style = when {
            el.bold && el.italic -> Typeface.BOLD_ITALIC
            el.bold -> Typeface.BOLD
            el.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        typeface = Typeface.create(el.font.family, style)
        textSize = el.sizePx * scale
        color = el.color.toInt()
        letterSpacing = el.letterSpacing
        textAlign = Paint.Align.LEFT
    }
}
