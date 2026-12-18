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

/**
 * The default face for the (debug-only) face builder. The app has no ready-made faces any more: this watch only
 * installs market faces (see MarketFaces), so the editor and its templates were removed on 18 Dec 2026.
 */
object DefaultFaces {
    fun first() = WatchFace(
        name = "Plain",
        elements = listOf(
            FaceElement(name = "Time", text = "{time}", font = FaceFont.BLACK, sizePx = 64f, color = 0xFFFFFFFF, x = 0.5f, y = 0.45f),
            FaceElement(name = "Date", text = "{day} {date}", font = FaceFont.MEDIUM, sizePx = 22f, color = 0xFF00E5FF, x = 0.5f, y = 0.65f),
        ),
    )
}

/** Saves the face being edited and any named presets in app storage. */
class WatchFaceStore(context: Context) {
    private val dir = File(context.filesDir, "faces").apply { mkdirs() }
    private val currentFile = File(dir, "current.json")
    private val presetsFile = File(dir, "presets.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val backgroundDir: File = File(dir, "backgrounds").apply { mkdirs() }

    fun loadCurrent(): WatchFace =
        runCatching { json.decodeFromString<WatchFace>(currentFile.readText()) }.getOrNull()
            ?.takeIf { it.name !in retiredTemplates } ?: DefaultFaces.first()

    /** Templates removed on 18 Dec 2026; a copy left open in the editor is replaced. */
    private val retiredTemplates = setOf(
        "Classic", "Minimal", "Neon Pulse", "Stacked Bold", "Minimal Mono", "Gold Classic", "Terminal",
        "Split Accent", "Sport", "Ocean", "Rose", "Calendar", "Cyan Stack", "Volt", "Sunset", "Big Date", "Violet",
        "Rainbow", "Console", "Gold", "Racer", "Ice",
    )

    fun saveCurrent(face: WatchFace) {
        runCatching { currentFile.writeText(json.encodeToString(face)) }
    }

    fun loadPresets(): List<WatchFace> =
        runCatching { json.decodeFromString<List<WatchFace>>(presetsFile.readText()) }.getOrDefault(emptyList())

    fun savePresets(presets: List<WatchFace>) {
        runCatching { presetsFile.writeText(json.encodeToString(presets)) }
    }
}
