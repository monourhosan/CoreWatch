package com.corewatch.companion.face

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
enum class FaceShape(val label: String) { ROUNDED("Rounded"), SQUARE("Square"), CIRCLE("Round") }

@Serializable
enum class FaceFont(val label: String, val family: String) {
    SANS("Sans", "sans-serif"),
    MEDIUM("Medium", "sans-serif-medium"),
    BLACK("Black", "sans-serif-black"),
    LIGHT("Light", "sans-serif-light"),
    THIN("Thin", "sans-serif-thin"),
    CONDENSED("Condensed", "sans-serif-condensed"),
    SERIF("Serif", "serif"),
    MONO("Mono", "monospace"),
    CURSIVE("Cursive", "cursive"),
    CASUAL("Casual", "casual"),
}

@Serializable
enum class TextAlign(val label: String) { LEFT("Left"), CENTER("Center"), RIGHT("Right") }

/**
 * A piece of text on the watch face. [text] is a template: placeholders such as {time} or {hr}
 * are filled with live values (see [Placeholders]). Position is the anchor point as a fraction
 * of the face (0..1), so a face keeps its layout at any resolution.
 */
@Serializable
data class FaceElement(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val text: String,
    val font: FaceFont = FaceFont.SANS,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val sizePx: Float = 24f,
    val color: Long = 0xFFFFFFFF,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val align: TextAlign = TextAlign.CENTER,
    val letterSpacing: Float = 0f,
    val visible: Boolean = true,
)

@Serializable
data class WatchFace(
    val name: String = "My face",
    val widthPx: Int = 240,
    val heightPx: Int = 280,
    val shape: FaceShape = FaceShape.ROUNDED,
    val backgroundColor: Long = 0xFF000000,
    val backgroundImage: String? = null,
    val elements: List<FaceElement> = emptyList(),
)

object Placeholders {
    val all = listOf(
        "{time}" to "Time 24h",
        "{time12}" to "Time 12h",
        "{ampm}" to "AM/PM",
        "{hour}" to "Hour",
        "{min}" to "Minute",
        "{sec}" to "Seconds",
        "{date}" to "Day of month",
        "{day}" to "Weekday",
        "{month}" to "Month",
        "{year}" to "Year",
        "{hr}" to "Heart rate",
        "{steps}" to "Steps",
        "{spo2}" to "SpO2",
        "{kcal}" to "Calories",
        "{battery}" to "Battery",
    )
}

object DefaultFaces {
    fun classic() = WatchFace(
        name = "Classic",
        elements = listOf(
            FaceElement(name = "Battery", text = "{battery}%", sizePx = 16f, color = 0xFF9AA5B1, x = 0.5f, y = 0.08f),
            FaceElement(name = "Time", text = "{time}", font = FaceFont.BLACK, sizePx = 72f, x = 0.5f, y = 0.34f),
            FaceElement(name = "Date", text = "{day}, {date}", sizePx = 20f, color = 0xFFB8C4CF, x = 0.5f, y = 0.52f),
            FaceElement(name = "Heart rate", text = "♥ {hr}", font = FaceFont.MEDIUM, sizePx = 24f, color = 0xFFFF5A6E, x = 0.28f, y = 0.76f),
            FaceElement(name = "Steps", text = "{steps}", font = FaceFont.MEDIUM, sizePx = 24f, color = 0xFF3DDC97, x = 0.72f, y = 0.76f),
            FaceElement(name = "Steps label", text = "STEPS", sizePx = 11f, color = 0xFF7D8A96, x = 0.72f, y = 0.85f, letterSpacing = 0.15f),
            FaceElement(name = "HR label", text = "BPM", sizePx = 11f, color = 0xFF7D8A96, x = 0.28f, y = 0.85f, letterSpacing = 0.15f),
        ),
    )

    fun minimal() = WatchFace(
        name = "Minimal",
        backgroundColor = 0xFF0B1F33,
        elements = listOf(
            FaceElement(name = "Hour", text = "{hour}", font = FaceFont.THIN, sizePx = 96f, color = 0xFFFFFFFF, x = 0.5f, y = 0.30f),
            FaceElement(name = "Minute", text = "{min}", font = FaceFont.BLACK, sizePx = 96f, color = 0xFF00C2A8, x = 0.5f, y = 0.62f),
            FaceElement(name = "Date", text = "{day} {date}", font = FaceFont.CONDENSED, sizePx = 18f, color = 0xFF9AB3C7, x = 0.5f, y = 0.88f),
        ),
    )

    // ---- Ready-made faces on black. They use the fields the watch keeps live ({time}, {hour}, {min}, {day},
    // {date}) plus fixed decoration, so what you see in the app is what the watch shows all day. ----

    private fun black(name: String, vararg elements: FaceElement) =
        WatchFace(name = name, backgroundColor = 0xFF000000, elements = elements.toList())

    private fun el(
        name: String, text: String, font: FaceFont, size: Float, color: Long, x: Float, y: Float,
        align: TextAlign = TextAlign.CENTER, bold: Boolean = false, italic: Boolean = false, spacing: Float = 0f,
    ) = FaceElement(name = name, text = text, font = font, sizePx = size, color = color, x = x, y = y,
        align = align, bold = bold, italic = italic, letterSpacing = spacing)

    fun neonPulse() = black(
        "Neon Pulse",
        el("Weekday", "{day}", FaceFont.MEDIUM, 20f, 0xFFFF2BD6, 0.5f, 0.22f, spacing = 0.3f),
        el("Time", "{time}", FaceFont.BLACK, 76f, 0xFF00E5FF, 0.5f, 0.46f),
        el("Date", "{date}", FaceFont.MEDIUM, 26f, 0xFFFF2BD6, 0.5f, 0.70f),
        el("Line", "━━━━━━", FaceFont.SANS, 14f, 0xFF00838F, 0.5f, 0.84f),
    )

    fun stackedBold() = black(
        "Stacked Bold",
        el("Hour", "{hour}", FaceFont.BLACK, 112f, 0xFFFFFFFF, 0.5f, 0.28f),
        el("Minute", "{min}", FaceFont.BLACK, 112f, 0xFFFF6D00, 0.5f, 0.66f),
        el("Day & date", "{day} {date}", FaceFont.CONDENSED, 20f, 0xFF9E9E9E, 0.5f, 0.91f, bold = true),
    )

    fun minimalMono() = black(
        "Minimal Mono",
        el("Time", "{time}", FaceFont.MONO, 58f, 0xFFE0E0E0, 0.5f, 0.45f),
        el("Day & date", "{day} {date}", FaceFont.MONO, 18f, 0xFF757575, 0.5f, 0.60f),
    )

    fun goldClassic() = black(
        "Gold Classic",
        el("Weekday", "{day}", FaceFont.SERIF, 22f, 0xFFB8963E, 0.5f, 0.24f, italic = true),
        el("Time", "{time}", FaceFont.SERIF, 66f, 0xFFD4AF37, 0.5f, 0.46f, bold = true),
        el("Ornament", "— ✦ —", FaceFont.SERIF, 18f, 0xFF8D7330, 0.5f, 0.62f),
        el("Date", "{date}", FaceFont.SERIF, 28f, 0xFFD4AF37, 0.5f, 0.76f),
    )

    fun terminal() = black(
        "Terminal",
        el("Prompt", "user@watch:~$", FaceFont.MONO, 14f, 0xFF1B9E3E, 0.08f, 0.16f, align = TextAlign.LEFT),
        el("Time", "> {time}", FaceFont.MONO, 50f, 0xFF39FF14, 0.08f, 0.40f, align = TextAlign.LEFT, bold = true),
        el("Day", "day  {day}", FaceFont.MONO, 18f, 0xFF39FF14, 0.08f, 0.58f, align = TextAlign.LEFT),
        el("Date", "date {date}", FaceFont.MONO, 18f, 0xFF39FF14, 0.08f, 0.68f, align = TextAlign.LEFT),
        el("Status", "[ SYSTEM OK ]", FaceFont.MONO, 14f, 0xFF1B9E3E, 0.08f, 0.86f, align = TextAlign.LEFT),
    )

    fun splitAccent() = black(
        "Split Accent",
        el("Weekday", "{day}", FaceFont.MEDIUM, 18f, 0xFFBDBDBD, 0.5f, 0.20f, spacing = 0.25f),
        el("Hour", "{hour}", FaceFont.THIN, 88f, 0xFFFFFFFF, 0.49f, 0.47f, align = TextAlign.RIGHT),
        el("Minute", "{min}", FaceFont.BLACK, 88f, 0xFFFF1744, 0.51f, 0.47f, align = TextAlign.LEFT),
        el("Date", "{date}", FaceFont.MEDIUM, 22f, 0xFFFF1744, 0.5f, 0.74f),
    )

    fun sport() = black(
        "Sport",
        el("Label", "ACTIVE", FaceFont.CONDENSED, 16f, 0xFF76FF03, 0.5f, 0.16f, bold = true, spacing = 0.4f),
        el("Time", "{time}", FaceFont.CONDENSED, 84f, 0xFFC6FF00, 0.5f, 0.44f, bold = true, italic = true),
        el("Day", "{day}", FaceFont.CONDENSED, 24f, 0xFFFFFFFF, 0.30f, 0.72f, bold = true),
        el("Date", "{date}", FaceFont.CONDENSED, 24f, 0xFFFFFFFF, 0.70f, 0.72f, bold = true),
        el("Bar", "▬▬▬▬▬▬▬▬", FaceFont.SANS, 12f, 0xFF33691E, 0.5f, 0.86f),
    )

    fun ocean() = black(
        "Ocean",
        el("Time", "{time}", FaceFont.LIGHT, 74f, 0xFF4FC3F7, 0.5f, 0.42f),
        el("Weekday", "{day}", FaceFont.MEDIUM, 22f, 0xFF0288D1, 0.5f, 0.62f, spacing = 0.2f),
        el("Date", "{date}", FaceFont.LIGHT, 30f, 0xFF81D4FA, 0.5f, 0.76f),
        el("Wave", "∿∿∿∿∿∿", FaceFont.SANS, 18f, 0xFF01579B, 0.5f, 0.90f),
    )

    fun rose() = black(
        "Rose",
        el("Flower", "❀", FaceFont.SANS, 30f, 0xFFFF4081, 0.5f, 0.17f),
        el("Time", "{time}", FaceFont.MEDIUM, 68f, 0xFFFF80AB, 0.5f, 0.43f),
        el("Day & date", "{day} · {date}", FaceFont.CURSIVE, 26f, 0xFFF8BBD0, 0.5f, 0.64f),
    )

    fun calendar() = black(
        "Calendar",
        el("Weekday", "{day}", FaceFont.BLACK, 40f, 0xFFFF5252, 0.5f, 0.20f),
        el("Date", "{date}", FaceFont.BLACK, 96f, 0xFFFFFFFF, 0.5f, 0.47f),
        el("Divider", "────────", FaceFont.SANS, 14f, 0xFF424242, 0.5f, 0.68f),
        el("Time", "{time}", FaceFont.MEDIUM, 40f, 0xFFB0BEC5, 0.5f, 0.82f),
    )

    /** The ten ready-made black faces. */
    val blackFaces get() = listOf(
        neonPulse(), stackedBold(), minimalMono(), goldClassic(), terminal(),
        splitAccent(), sport(), ocean(), rose(), calendar(),
    )

    val all get() = listOf(classic(), minimal()) + blackFaces
}

/** Saves the face being edited and any named presets in app storage. */
class WatchFaceStore(context: Context) {
    private val dir = File(context.filesDir, "faces").apply { mkdirs() }
    private val currentFile = File(dir, "current.json")
    private val presetsFile = File(dir, "presets.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val backgroundDir: File = File(dir, "backgrounds").apply { mkdirs() }

    fun loadCurrent(): WatchFace =
        runCatching { json.decodeFromString<WatchFace>(currentFile.readText()) }.getOrElse { DefaultFaces.classic() }

    fun saveCurrent(face: WatchFace) {
        runCatching { currentFile.writeText(json.encodeToString(face)) }
    }

    fun loadPresets(): List<WatchFace> =
        runCatching { json.decodeFromString<List<WatchFace>>(presetsFile.readText()) }.getOrDefault(emptyList())

    fun savePresets(presets: List<WatchFace>) {
        runCatching { presetsFile.writeText(json.encodeToString(presets)) }
    }
}
