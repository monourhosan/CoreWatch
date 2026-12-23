package com.corewatch.companion.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.ble.ConnState
import com.corewatch.companion.face.FaceLists
import com.corewatch.companion.face.FacePreviews
import com.corewatch.companion.face.MarketFaces
import com.corewatch.companion.face.rememberFacePreview

/** The list that was on screen when a face was opened, and which one of it. The list doesn't change while it is open. */
data class OpenFace(val faces: List<MarketFaces.Face>, val index: Int)

/**
 * A face worn on a drawn watch, shown before it is sent. Swipe sideways for the next face of the same list, swipe down
 * to close. It stays open during the installation and shows the progress and the result.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FaceSheet(
    vm: AppViewModel,
    open: OpenFace,
    allFaces: List<MarketFaces.Face>,
    onConnect: () -> Unit,
    onOpen: (OpenFace) -> Unit,
    onDismiss: () -> Unit,
    canDelete: Boolean = true,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        key(open) { FacePages(vm, open, allFaces, onConnect, onOpen, onDismiss, canDelete) }
    }
}

@Composable
private fun FacePages(
    vm: AppViewModel,
    open: OpenFace,
    allFaces: List<MarketFaces.Face>,
    onConnect: () -> Unit,
    onOpen: (OpenFace) -> Unit,
    onDismiss: () -> Unit,
    canDelete: Boolean,
) {
    val pager = rememberPagerState(initialPage = open.index) { open.faces.size }
    val face = open.faces[pager.currentPage]
    val favorites by vm.favoriteFaces.collectAsStateWithLifecycle()
    var note by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    // The app's messages normally appear at the bottom of the screen, which this sheet covers.
    LaunchedEffect(Unit) { vm.messages.collect { note = it } }
    LaunchedEffect(pager.currentPage) { if (vm.faceUploadProgress.value == null) note = null }

    Column(Modifier.fillMaxWidth().fillMaxHeight(0.94f), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canDelete) {
                IconButton(onClick = { askDelete = true }) {
                    Icon(Icons.Filled.DeleteOutline, "Delete ${face.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else Box(Modifier.width(48.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(face.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${pager.currentPage + 1} of ${open.faces.size}" + if (open.faces.size > 1) "  ·  swipe for more" else "",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { vm.toggleFavoriteFace(face.name) }) { FavoriteStar(face.name in favorites, 26) }
        }
        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 48.dp),
            beyondViewportPageCount = 1,
            key = { open.faces[it].file.name },
        ) { page -> WatchMock(open.faces[page]) }

        val similar = remember(face, allFaces) { FaceLists.similar(face, allFaces) }
        // Always the same height, so the watch doesn't jump while swiping.
        Column(Modifier.fillMaxWidth().height(118.dp)) {
            if (similar.isNotEmpty()) {
                Text(
                    "Same design, other colours",
                    Modifier.padding(start = 20.dp, bottom = 6.dp),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(similar, key = { it.file.name }) { f ->
                        FaceThumb(
                            f,
                            Modifier.width(66.dp).clip(FaceFrame).clickable {
                                val at = open.faces.indexOf(f)
                                onOpen(if (at >= 0) OpenFace(open.faces, at) else OpenFace(allFaces, allFaces.indexOf(f)))
                            },
                        )
                    }
                }
            }
        }
        InstallBar(vm, face, note, onConnect)
    }

    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text("Delete ${face.name}?") },
            text = { Text("It is removed from this phone's gallery and can't be undone here. A copy on the watch stays.") },
            confirmButton = {
                TextButton(onClick = { askDelete = false; vm.deleteMarketFace(face); onDismiss() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Keep") } },
        )
    }
}

/** The one button that matters: install, or connect first. Its text line says what is going on. */
@Composable
private fun InstallBar(vm: AppViewModel, face: MarketFaces.Face, note: String?, onConnect: () -> Unit) {
    val state by vm.ble.state.collectAsStateWithLifecycle()
    val progress by vm.faceUploadProgress.collectAsStateWithLifecycle()
    val mine by vm.myFaces.collectAsStateWithLifecycle()
    val p = progress
    val connected = state == ConnState.CONNECTED
    val searching = state == ConnState.SCANNING || state == ConnState.CONNECTING
    Column(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.height(40.dp), contentAlignment = Alignment.Center) {
            if (p != null) {
                LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth())
            } else {
                Text(
                    note ?: when {
                        !connected && !searching -> "The watch isn't connected. Keep it near the phone."
                        searching -> state.label
                        else -> "Takes about 15 seconds. The watch restarts with the new face."
                    },
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (note != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Button(
            onClick = { if (connected) vm.installMarketFace(face) else onConnect() },
            enabled = p == null && !searching,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(27.dp),
        ) {
            Text(
                when {
                    p != null -> "Installing…  $p%"
                    searching -> state.label
                    !connected -> "Connect watch"
                    mine.firstOrNull() == face.name -> "Install again"
                    else -> "Install on watch"
                },
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** A drawn watch: straps, case, crown and the face on the screen, as big as the room allows. */
@Composable
private fun WatchMock(face: MarketFaces.Face) {
    val bmp = rememberFacePreview(face)
    val strap = Brush.verticalGradient(listOf(Color(0xFF3A3A3E), Color(0xFF232326)))
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val rim = 15.dp
        val width: Dp = min(min(maxWidth - 20.dp, 270.dp), (maxHeight - 56.dp - rim * 2) * FacePreviews.ASPECT + rim * 2).coerceAtLeast(80.dp)
        val case = (width - rim * 2) / FacePreviews.ASPECT + rim * 2
        val strapHeight = ((maxHeight - case) / 2).coerceIn(0.dp, 60.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(width * 0.46f).height(strapHeight).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(strap))
            Box(contentAlignment = Alignment.CenterEnd) {
                Box(
                    Modifier.padding(end = 6.dp).width(width)
                        .clip(RoundedCornerShape(52.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF8E8E93), Color(0xFF3A3A3C), Color(0xFF8E8E93))))
                        .padding(7.dp)
                        .clip(RoundedCornerShape(46.dp))
                        .background(Color.Black)
                        .padding(8.dp),
                ) {
                    val screen = Modifier.fillMaxWidth().aspectRatio(FacePreviews.ASPECT)
                    if (bmp != null) Image(bmp, face.name, screen.clip(RoundedCornerShape(38.dp))) else Box(screen)
                }
                Box(
                    Modifier.width(7.dp).height(46.dp)
                        .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                        .background(Color(0xFF7C7C80)),
                )
            }
            Box(Modifier.width(width * 0.46f).height(strapHeight).clip(RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)).background(strap))
        }
    }
}