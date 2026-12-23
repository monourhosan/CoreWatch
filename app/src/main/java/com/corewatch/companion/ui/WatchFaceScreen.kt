package com.corewatch.companion.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.saveable.rememberSaveable
import com.corewatch.companion.face.FaceStyle
import com.corewatch.companion.face.FaceStyles
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.face.MarketFaces

/**
 * The Watch face tab: the faces this watch accepts (market faces, see [MarketFaces]). Tap one to install it,
 * Import to add more. The app's own faces are made on a computer by tools/face/designs.py and shipped in assets.
 */
@Composable
fun WatchFaceScreen(vm: AppViewModel, modifier: Modifier = Modifier, goHome: Boolean = false, onHome: () -> Unit = {}) {
    val grid = rememberLazyGridState()
    GoHome(goHome, onHome) { grid.animateScrollToItem(0) }
    val faces by vm.marketFaces.collectAsStateWithLifecycle()
    val uploading by vm.faceUploadProgress.collectAsStateWithLifecycle()
    var chosen by remember { mutableStateOf<MarketFaces.Face?>(null) }
    var showHelp by remember { mutableStateOf(false) }
    var style by rememberSaveable { mutableStateOf(FaceStyle.ALL) }
    var search by rememberSaveable { mutableStateOf("") }
    var onlyFav by rememberSaveable { mutableStateOf(false) }
    val favorites by vm.favoriteFaces.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshMarketFaces() }
    // Worked out again only when something in it changed, not on every redraw.
    val styles = remember(faces) { FaceStyle.entries.map { s -> s to faces.count { s in FaceStyles.of(it.name) } }.filter { it.second > 0 } }
    val shown = remember(faces, style, onlyFav, favorites, search) {
        faces.filter {
            style in FaceStyles.of(it.name) && (!onlyFav || it.name in favorites) &&
                (search.isBlank() || it.name.contains(search.trim(), ignoreCase = true))
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.importMarketFaces(uris)
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = grid,
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Face Gallery", fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(
                            uploading?.let { "Installing… $it%" } ?: "Tap a face to install it",
                            color = if (uploading != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { showHelp = true }) { Icon(Icons.Filled.Info, "How to get more faces") }
                    FilledTonalButton(onClick = { pick.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Filled.Add, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Import")
                    }
                }
                uploading?.let { LinearProgressIndicator(progress = { it / 100f }, modifier = Modifier.fillMaxWidth()) }
                androidx.compose.material3.OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search faces") },
                    leadingIcon = { Icon(androidx.compose.material.icons.Icons.Filled.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (faces.isNotEmpty()) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (favorites.isNotEmpty()) {
                            FilterChip(
                                selected = onlyFav,
                                onClick = { onlyFav = !onlyFav },
                                label = { Text("★ Favorites · ${favorites.size}") },
                            )
                        }
                        styles.forEach { (s, count) ->
                            FilterChip(
                                selected = style == s,
                                onClick = { style = s },
                                label = { Text("${s.label} · $count") },
                            )
                        }
                    }
                }
                if (faces.isEmpty()) {
                    Text(
                        "No faces yet. Tap ⓘ to see how to add faces from OnWear Pro's face market.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(shown, key = { it.file.name }, contentType = { "face" }) { f ->
            Column(
                Modifier.clickable(enabled = uploading == null) { chosen = f },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    FaceThumb(f, Modifier.fillMaxWidth())
                    val fav = f.name in favorites
                    IconButton(onClick = { vm.toggleFavoriteFace(f.name) }, modifier = Modifier.align(Alignment.TopEnd).size(34.dp)) {
                        Icon(
                            if (fav) androidx.compose.material.icons.Icons.Filled.Star else androidx.compose.material.icons.Icons.Filled.StarBorder,
                            if (fav) "Remove from favorites" else "Add to favorites",
                            tint = if (fav) Color(0xFFFFC107) else Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Text(
                    f.name,
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    chosen?.let { f ->
        FacePreviewDialog(
            face = f,
            onInstall = { vm.installMarketFace(f); chosen = null },
            onDismiss = { chosen = null },
            onDelete = { vm.deleteMarketFace(f); chosen = null },
        )
    }
    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text("Adding faces") },
            text = {
                Text(
                    "The app comes with its own faces plus faces from the watch maker's face market. " +
                        "To add a market face from OnWear Pro:\n\n" +
                        "1. In OnWear Pro, open the face market and sync a face to the watch. OnWear saves it as \"ota.bin\" in " +
                        "Android/data/com.linwear.top/files/Download/ (it overwrites it with each new face).\n" +
                        "2. Copy that file somewhere you can reach, for example with your phone's file manager or a computer " +
                        "(USB), and rename it after the face.\n" +
                        "3. Close OnWear Pro so this app can reconnect, then tap Import and pick the files.",
                )
            },
            confirmButton = { TextButton(onClick = { showHelp = false }) { Text("OK") } },
        )
    }
}
