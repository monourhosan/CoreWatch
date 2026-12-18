package com.corewatch.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.face.FaceElement
import com.corewatch.companion.face.FaceFont
import com.corewatch.companion.face.Placeholders
import com.corewatch.companion.face.PrebuiltFaces
import com.corewatch.companion.face.TextAlign
import com.corewatch.companion.face.WatchFaceRenderer

/** Watch face Studio: pick one of 10 designs, then drag, recolour and edit every element. */
@Composable
fun StudioScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val face by vm.face.collectAsStateWithLifecycle()
    val selectedId by vm.selectedElementId.collectAsStateWithLifecycle()
    val presets by vm.presets.collectAsStateWithLifecycle()
    val bg by vm.faceBackground.collectAsStateWithLifecycle()
    val data = remember(face) { vm.currentFaceData() }
    var bounds by remember { mutableStateOf<Map<String, android.graphics.RectF>>(emptyMap()) }
    var saveName by remember { mutableStateOf("") }
    val sel = face.elements.firstOrNull { it.id == selectedId }

    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Studio", style = MaterialTheme.typography.headlineMedium)
        Text("Pick a design, then drag items on the preview or edit them below.", color = MaterialTheme.colorScheme.onSurfaceVariant)

        // Preview (tap to select, drag to move)
        Canvas(
            Modifier
                .fillMaxWidth(0.62f)
                .align(androidx.compose.ui.Alignment.CenterHorizontally)
                .aspectRatio(face.widthPx.toFloat() / face.heightPx)
                .background(Color.Black)
                .pointerInput(face.elements.size) {
                    detectTapGestures { p ->
                        val hit = bounds.entries.lastOrNull { it.value.contains(p.x, p.y) }
                        vm.selectElement(hit?.key)
                    }
                }
                .pointerInput(selectedId) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        vm.moveSelected(drag.x / size.width, drag.y / size.height)
                    }
                },
        ) {
            drawIntoCanvas { c ->
                bounds = WatchFaceRenderer.draw(c.nativeCanvas, size.width, size.height, face, data, bg, selectedId)
            }
        }

        Text("Designs", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrebuiltFaces.all.forEach { t ->
                val thumb = remember(t) { WatchFaceRenderer.renderBitmap(t, data, null).asImageBitmap() }
                Column(Modifier.width(84.dp).clickable { vm.resetFace(t) }) {
                    Image(
                        thumb, t.name,
                        Modifier.fillMaxWidth().aspectRatio(t.widthPx.toFloat() / t.heightPx).clip(RoundedCornerShape(10.dp))
                            .border(1.dp, if (face.name == t.name) Teal else Color(0x33FFFFFF), RoundedCornerShape(10.dp)),
                    )
                    Text(t.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }

        Text("Items", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            face.elements.forEach { e ->
                FilterChip(selected = e.id == selectedId, onClick = { vm.selectElement(e.id) }, label = { Text(e.name) })
            }
            OutlinedButton(onClick = { vm.addElement("Text", "{time}") }) { Text("+ Add") }
        }

        if (sel != null) ElementEditor(vm, sel)

        Text("Background", style = MaterialTheme.typography.titleMedium)
        ColorPicker(face.backgroundColor) { c -> vm.updateFace { it.copy(backgroundColor = c) } }
        Text("The watch shows black best; keep the background dark so the digits stay bright.", style = MaterialTheme.typography.bodySmall)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(saveName, { saveName = it }, label = { Text("Save as") }, singleLine = true, modifier = Modifier.weight(1f))
            Button(onClick = { vm.savePreset(saveName); saveName = "" }) { Text("Save") }
        }
        Button(onClick = { vm.exportFacePng() }, modifier = Modifier.fillMaxWidth()) { Text("Export PNG to Pictures/CoreWatch") }
        if (presets.isNotEmpty()) {
            Text("My faces", style = MaterialTheme.typography.titleMedium)
            presets.forEach { p ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(p.name, Modifier.weight(1f).clickable { vm.loadFace(p) })
                    TextButton(onClick = { vm.deletePreset(p.name) }) { Text("Delete") }
                }
            }
        }
        Text(
            "Note: this watch (firmware 4150) only installs faces signed by the maker, so Studio faces can be " +
                "designed and exported here but not yet sent to the watch.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ElementEditor(vm: AppViewModel, e: FaceElement) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            e.text, { v -> vm.updateElement(e.id) { it.copy(text = v) } },
            label = { Text("Text (use fields below)") }, modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Placeholders.all.forEach { (key, label) ->
                FilterChip(false, { vm.updateElement(e.id) { it.copy(text = it.text + key) } }, label = { Text(label) })
            }
        }
        Text("Size ${e.sizePx.toInt()}", style = MaterialTheme.typography.bodySmall)
        Slider(e.sizePx, { v -> vm.updateElement(e.id) { it.copy(sizePx = v) } }, valueRange = 8f..120f)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FaceFont.values().forEach { f ->
                FilterChip(e.font == f, { vm.updateElement(e.id) { it.copy(font = f) } }, label = { Text(f.label) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextAlign.values().forEach { a ->
                FilterChip(e.align == a, { vm.updateElement(e.id) { it.copy(align = a) } }, label = { Text(a.label) })
            }
        }
        ColorPicker(e.color) { c -> vm.updateElement(e.id) { it.copy(color = c) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.duplicateElement(e.id) }) { Text("Duplicate") }
            OutlinedButton(onClick = { vm.deleteElement(e.id) }) { Text("Delete") }
            OutlinedButton(onClick = { vm.reorderElement(e.id, 1) }) { Text("Front") }
        }
    }
}
