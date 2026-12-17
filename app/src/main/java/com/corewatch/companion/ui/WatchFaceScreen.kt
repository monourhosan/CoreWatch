package com.corewatch.companion.ui

import android.graphics.RectF
import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.face.DefaultFaces
import com.corewatch.companion.face.FaceElement
import com.corewatch.companion.face.FaceFont
import com.corewatch.companion.face.FaceShape
import com.corewatch.companion.face.Placeholders
import com.corewatch.companion.face.WatchFaceRenderer
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import kotlin.math.roundToInt
import com.corewatch.companion.face.TextAlign as FaceAlign

private class BoundsHolder {
    var bounds: Map<String, RectF> = emptyMap()

    /** Top-most element under the point, with a little slack so small text is easy to grab. */
    fun hit(x: Float, y: Float): String? =
        bounds.entries.reversed().firstOrNull { (_, r) -> RectF(r).apply { inset(-16f, -12f) }.contains(x, y) }?.key
}

private val elementTemplates = listOf(
    "Custom text" to "Hello",
    "Time" to "{time}",
    "12h time" to "{time12} {ampm}",
    "Seconds" to "{sec}",
    "Date" to "{date}",
    "Weekday" to "{day}",
    "Month" to "{month}",
    "Heart rate" to "♥ {hr}",
    "Steps" to "{steps} steps",
    "Blood oxygen" to "SpO2 {spo2}%",
    "Calories" to "{kcal} kcal",
    "Battery" to "{battery}%",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchFaceScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val face by vm.face.collectAsStateWithLifecycle()
    val selectedId by vm.selectedElementId.collectAsStateWithLifecycle()
    val background by vm.faceBackground.collectAsStateWithLifecycle()
    val presets by vm.presets.collectAsStateWithLifecycle()
    val liveHr by vm.liveHeartRate.collectAsStateWithLifecycle()
    val battery by vm.battery.collectAsStateWithLifecycle()

    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = LocalDateTime.now()
        }
    }
    val data = remember(now, liveHr, battery) { vm.currentFaceData().copy(now = now) }
    val holder = remember { BoundsHolder() }
    val selected = face.elements.firstOrNull { it.id == selectedId }

    var showSave by remember { mutableStateOf(false) }
    var showPresets by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.setBackgroundImage(uri)
    }

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- Header & actions ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Watch face", style = MaterialTheme.typography.headlineMedium)
                Text(face.name, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { showPresets = true }) { Icon(Icons.Filled.FolderOpen, "Open face") }
                DropdownMenu(expanded = showPresets, onDismissRequest = { showPresets = false }) {
                    Text("Templates", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                    DefaultFaces.all.forEach { t ->
                        DropdownMenuItem(text = { Text(t.name) }, onClick = { vm.resetFace(t); showPresets = false })
                    }
                    if (presets.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Saved", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                        presets.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.name) },
                                onClick = { vm.loadFace(p); showPresets = false },
                                trailingIcon = {
                                    IconButton(onClick = { vm.deletePreset(p.name) }) { Icon(Icons.Filled.Delete, "Delete ${p.name}") }
                                },
                            )
                        }
                    }
                }
            }
            IconButton(onClick = { showSave = true }) { Icon(Icons.Filled.Save, "Save face") }
        }

        // ---- Live preview ----
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier
                    .width(if (face.widthPx >= face.heightPx) 280.dp else 240.dp)
                    .aspectRatio(face.widthPx.toFloat() / face.heightPx)
                    .pointerInputTap(holder, vm)
                    .pointerInputDrag(holder, vm),
            ) {
                drawIntoCanvas { c ->
                    holder.bounds = WatchFaceRenderer.draw(c.nativeCanvas, size.width, size.height, face, data, background, selectedId)
                }
            }
        }
        // ---- Ready-made faces ----
        Text("Ready-made faces", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DefaultFaces.blackFaces.forEach { t ->
                Column(
                    Modifier
                        .width(76.dp)
                        .clickable { vm.resetFace(t) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(t.widthPx.toFloat() / t.heightPx),
                    ) {
                        drawIntoCanvas { c -> WatchFaceRenderer.draw(c.nativeCanvas, size.width, size.height, t, data, null) }
                    }
                    Text(
                        t.name,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        color = if (face.name == t.name) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            "Tap text to select it, drag to move it. Preview uses sample values where the watch hasn't sent data yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::exportFacePng, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Image, null)
                Spacer(Modifier.width(6.dp))
                Text("Export PNG")
            }
            val uploading by vm.faceUploadProgress.collectAsState()
            FilledTonalButton(onClick = vm::sendFaceToWatch, enabled = uploading == null, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Send, null)
                Spacer(Modifier.width(6.dp))
                Text(uploading?.let { "Sending $it%" } ?: "Send to watch")
            }
        }
        Text(
            "On the watch, {time}, {hour}, {min}, {day} and {date} keep updating. Other values such as heart rate or steps " +
                "are saved into the face as they are when you send it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // ---- Element picker ----
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            face.elements.forEach { el ->
                FilterChip(
                    selected = el.id == selectedId,
                    onClick = { vm.selectElement(el.id) },
                    label = { Text(if (el.visible) el.name else "${el.name} (hidden)") },
                )
            }
            Box {
                AssistChip(onClick = { showAdd = true }, label = { Text("Add text") }, leadingIcon = { Icon(Icons.Filled.Add, null) })
                DropdownMenu(expanded = showAdd, onDismissRequest = { showAdd = false }) {
                    elementTemplates.forEach { (name, text) ->
                        DropdownMenuItem(text = { Text(name) }, onClick = { vm.addElement(name, text); showAdd = false })
                    }
                }
            }
        }

        if (selected != null) ElementEditor(vm, selected, face.widthPx, face.heightPx)

        // ---- Face settings ----
        SectionCard {
            Text("Face", style = MaterialTheme.typography.titleMedium)
            Label("Shape")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FaceShape.entries.forEach { s ->
                    FilterChip(selected = face.shape == s, onClick = { vm.updateFace { it.copy(shape = s) } }, label = { Text(s.label) })
                }
            }
            Label("Screen resolution (pixels)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NumberField("Width", face.widthPx, Modifier.weight(1f)) { v -> vm.updateFace { it.copy(widthPx = v) } }
                Text("×")
                NumberField("Height", face.heightPx, Modifier.weight(1f)) { v -> vm.updateFace { it.copy(heightPx = v) } }
            }
            Text(
                "Set this to your watch's screen size so exported images match it exactly.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Label("Background colour")
            ColorPicker(face.backgroundColor) { c -> vm.updateFace { it.copy(backgroundColor = c) } }
            Label("Background image")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(if (face.backgroundImage == null) "Choose photo" else "Change photo") }
                if (face.backgroundImage != null) TextButton(onClick = { vm.setBackgroundImage(null) }) { Text("Remove") }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showSave) {
        var name by remember { mutableStateOf(face.name) }
        AlertDialog(
            onDismissRequest = { showSave = false },
            title = { Text("Save watch face") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.savePreset(name); showSave = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showSave = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ElementEditor(vm: AppViewModel, el: FaceElement, faceW: Int, faceH: Int) {
    fun edit(t: (FaceElement) -> FaceElement) = vm.updateElement(el.id, t)

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(el.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { edit { it.copy(visible = !it.visible) } }) {
                Icon(if (el.visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, if (el.visible) "Hide" else "Show")
            }
            IconButton(onClick = { vm.reorderElement(el.id, 1) }) { Icon(Icons.Filled.ArrowUpward, "Bring forward") }
            IconButton(onClick = { vm.reorderElement(el.id, -1) }) { Icon(Icons.Filled.ArrowDownward, "Send backward") }
            IconButton(onClick = { vm.duplicateElement(el.id) }) { Icon(Icons.Filled.ContentCopy, "Duplicate") }
            IconButton(onClick = { vm.deleteElement(el.id) }) { Icon(Icons.Filled.Delete, "Delete") }
        }

        // Text
        OutlinedTextField(
            value = el.text,
            onValueChange = { v -> edit { it.copy(text = v) } },
            label = { Text("Text") },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Placeholders.all.forEach { (token, label) ->
                AssistChip(onClick = { edit { it.copy(text = it.text + token) } }, label = { Text(label) })
            }
        }
        OutlinedTextField(
            value = el.name,
            onValueChange = { v -> edit { it.copy(name = v) } },
            label = { Text("Layer name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        // Font
        Label("Font")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FaceFont.entries.forEach { f ->
                FilterChip(
                    selected = el.font == f,
                    onClick = { edit { it.copy(font = f) } },
                    label = { Text(f.label, fontFamily = FontFamily(Typeface.create(f.family, Typeface.NORMAL))) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = el.bold, onClick = { edit { it.copy(bold = !it.bold) } }, label = { Text("Bold") })
            FilterChip(selected = el.italic, onClick = { edit { it.copy(italic = !it.italic) } }, label = { Text("Italic") })
            Spacer(Modifier.width(8.dp))
            FaceAlign.entries.forEach { a ->
                FilterChip(selected = el.align == a, onClick = { edit { it.copy(align = a) } }, label = { Text(a.label) })
            }
        }

        // Size
        LabeledSlider("Size", el.sizePx, 6f..160f, "${el.sizePx.roundToInt()} px") { v -> edit { it.copy(sizePx = v) } }
        LabeledSlider("Letter spacing", el.letterSpacing, -0.1f..0.6f, "%.2f".format(el.letterSpacing)) { v -> edit { it.copy(letterSpacing = v) } }

        // Colour
        Label("Colour")
        ColorPicker(el.color) { c -> edit { it.copy(color = c) } }

        // Position
        Label("Position")
        LabeledSlider("X", el.x, 0f..1f, "${(el.x * faceW).roundToInt()} px") { v -> edit { it.copy(x = v) } }
        LabeledSlider("Y", el.y, 0f..1f, "${(el.y * faceH).roundToInt()} px") { v -> edit { it.copy(y = v) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { edit { it.copy(x = 0.5f, align = FaceAlign.CENTER) } }) { Text("Center horizontally") }
            OutlinedButton(onClick = { edit { it.copy(y = 0.5f) } }) { Text("Center vertically") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Visible", Modifier.weight(1f))
            Switch(checked = el.visible, onCheckedChange = { v -> edit { it.copy(visible = v) } })
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Teal, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(92.dp), style = MaterialTheme.typography.bodySmall)
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        Box(
            Modifier
                .padding(start = 6.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) { Text(display, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun NumberField(label: String, value: Int, modifier: Modifier, onValid: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    val valid = text.toIntOrNull()?.let { it in 64..1024 } == true
    OutlinedTextField(
        value = text,
        onValueChange = { v ->
            text = v.filter(Char::isDigit).take(4)
            text.toIntOrNull()?.takeIf { it in 64..1024 }?.let(onValid)
        },
        label = { Text(label) },
        isError = !valid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

// Gesture helpers kept separate so each pointerInput has a stable key.
private fun Modifier.pointerInputTap(holder: BoundsHolder, vm: AppViewModel): Modifier =
    this.then(
        Modifier.pointerInput(holder) {
            detectTapGestures { p -> vm.selectElement(holder.hit(p.x, p.y)) }
        },
    )

private fun Modifier.pointerInputDrag(holder: BoundsHolder, vm: AppViewModel): Modifier =
    this.then(
        Modifier.pointerInput(vm) {
            detectDragGestures(
                onDragStart = { p -> holder.hit(p.x, p.y)?.let(vm::selectElement) },
                onDrag = { change, d ->
                    change.consume()
                    vm.moveSelected(d.x / size.width, d.y / size.height)
                },
            )
        },
    )

