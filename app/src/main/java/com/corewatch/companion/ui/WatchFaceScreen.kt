package com.corewatch.companion.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.corewatch.companion.AppViewModel
import com.corewatch.companion.face.FaceLists
import com.corewatch.companion.face.FaceStyle
import com.corewatch.companion.face.FaceStyles
import com.corewatch.companion.face.MarketFaces

/** What a filter chip shows: everything, the newest faces, the starred ones or one style. */
private data class Filter(val id: String, val label: String, val faces: List<MarketFaces.Face>)

private const val ALL = "all"
private const val NEW = "new"
private const val FAVORITES = "fav"

/**
 * The Face Gallery tab. Title, search and filters stay in place while the faces scroll under them; the newest faces
 * come first. A tap opens [FaceSheet], where one can swipe through the same list and install.
 * [onConnect] looks for the watch (and asks for Bluetooth if needed).
 */
@Composable
fun WatchFaceScreen(
    vm: AppViewModel,
    modifier: Modifier = Modifier,
    onConnect: () -> Unit,
    goHome: Boolean = false,
    onHome: () -> Unit = {},
) {
    val grid = rememberLazyGridState()
    GoHome(goHome, onHome) {
        if (grid.firstVisibleItemIndex > 30) grid.scrollToItem(30)      // a long way: jump, then glide the rest
        grid.animateScrollToItem(0)
    }
    val faces by vm.marketFaces.collectAsStateWithLifecycle()
    val favorites by vm.favoriteFaces.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(ALL) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var opened by remember { mutableStateOf<OpenFace?>(null) }
    var showHelp by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refreshMarketFaces() }

    // Worked out again only when something in it changed, not on every redraw.
    val filters = remember(faces, favorites) {
        buildList {
            add(Filter(ALL, "All", faces))
            add(Filter(NEW, "New", faces.filter { MarketFaces.isNew(it.name) }))
            add(Filter(FAVORITES, "Favorites", faces.filter { it.name in favorites }))
            (FaceStyle.entries - FaceStyle.ALL).forEach { s -> add(Filter(s.name, s.label, faces.filter { s in FaceStyles.of(it.name) })) }
        }.filter { it.faces.isNotEmpty() || it.id == ALL || it.id == FAVORITES }
    }
    val current = filters.firstOrNull { it.id == filter } ?: filters.first()
    // A search looks through all faces, whatever filter is on.
    val shown = remember(filters, current, query) {
        if (query.isBlank()) current.faces else faces.filter { FaceLists.matches(it, query) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> vm.importMarketFaces(uris) }
    fun closeSearch() { searching = false; query = ""; grid.requestScrollToItem(0) }
    BackHandler(enabled = searching) { closeSearch() }

    Column(modifier.fillMaxSize()) {
        if (searching) {
            SearchBar(query, onChange = { query = it; grid.requestScrollToItem(0) }, onClose = ::closeSearch)
        } else {
            TitleBar(onSearch = { searching = true }, onImport = { pick.launch(arrayOf("*/*")) }, onHelp = { showHelp = true })
        }
        InstallBanner(vm)
        if (query.isBlank() && faces.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(filters, key = { it.id }) { f ->
                    FilterChip(
                        selected = f.id == current.id,
                        onClick = { filter = f.id; grid.requestScrollToItem(0) },
                        label = { Text("${f.label}  ${f.faces.size}") },
                        leadingIcon = if (f.id == FAVORITES) {
                            { Icon(Icons.Filled.Star, null, Modifier.size(FilterChipDefaults.IconSize), tint = StarYellow) }
                        } else null,
                        shape = CircleShape,
                    )
                }
            }
        }
        when {
            shown.isNotEmpty() -> LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                state = grid,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(shown, key = { _, f -> f.file.name }, contentType = { _, _ -> "face" }) { i, f ->
                    FaceTile(
                        face = f,
                        favorite = f.name in favorites,
                        onOpen = { opened = OpenFace(shown, i) },
                        onFavorite = { vm.toggleFavoriteFace(f.name) },
                    )
                }
            }
            faces.isEmpty() -> EmptyNote("Loading faces…", "This takes a moment the first time.")
            query.isNotBlank() -> EmptyNote("No face matches \"${query.trim()}\"", "Try a colour, a name or a style, for example \"red\" or \"neon analog\".")
            else -> EmptyNote("No favorites yet", "Tap the star under a face to keep it here.")
        }
    }

    opened?.let { o ->
        FaceSheet(vm, o, allFaces = faces, onConnect = onConnect, onOpen = { opened = it }, onDismiss = { opened = null })
    }
    if (showHelp) HelpDialog { showHelp = false }
}

private val StarYellow = Color(0xFFFFB300)

@Composable
private fun TitleBar(onSearch: () -> Unit, onImport: () -> Unit, onHelp: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Face Gallery", Modifier.weight(1f), fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, "Search faces") }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Import face files") },
                    leadingIcon = { Icon(Icons.Filled.Add, null) },
                    onClick = { menu = false; onImport() },
                )
                DropdownMenuItem(
                    text = { Text("How to get more faces") },
                    leadingIcon = { Icon(Icons.Filled.Info, null) },
                    onClick = { menu = false; onHelp() },
                )
            }
        }
    }
}

@Composable
private fun SearchBar(query: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalFocusManager.current
    // The keyboard opens by itself for a new search, but not when coming back to old results.
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text("Name, colour or style") },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close search") } },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp).focusRequester(focus),
    )
}

/** Shown under the title while a face is being sent. Reads the progress itself, so the grid isn't redrawn with it. */
@Composable
private fun InstallBanner(vm: AppViewModel) {
    val progress by vm.faceUploadProgress.collectAsStateWithLifecycle()
    val p = progress ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Installing ${vm.hub.pendingFaceName ?: "face"}…  $p%",
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth())
    }
}

/** One face in the grid. The name and the star are below the picture, so nothing of the face is covered. */
@Composable
private fun FaceTile(face: MarketFaces.Face, favorite: Boolean, onOpen: () -> Unit, onFavorite: () -> Unit) {
    Column {
        FaceThumb(face, Modifier.fillMaxWidth().clip(FaceFrame).clickable(onClickLabel = "Preview", onClick = onOpen))
        Row(Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                face.name,
                Modifier.weight(1f).padding(start = 4.dp),
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier.width(32.dp).height(38.dp).clip(CircleShape).clickable(onClick = onFavorite),
                contentAlignment = Alignment.Center,
            ) { FavoriteStar(favorite, 20) }
        }
    }
}

@Composable
internal fun FavoriteStar(on: Boolean, size: Int) = Icon(
    if (on) Icons.Filled.Star else Icons.Filled.StarBorder,
    if (on) "Remove from favorites" else "Add to favorites",
    tint = if (on) StarYellow else MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.size(size.dp),
)

@Composable
private fun EmptyNote(title: String, text: String) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun HelpDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Adding faces") },
        text = {
            Text(
                "The app comes with its own faces plus faces from the watch maker's face market. " +
                    "To add a market face from OnWear Pro:\n\n" +
                    "1. In OnWear Pro, open the face market and sync a face to the watch. OnWear saves it as \"ota.bin\" in " +
                    "Android/data/com.linwear.top/files/Download/ (it overwrites it with each new face).\n" +
                    "2. Copy that file somewhere you can reach, for example with your phone's file manager or a computer " +
                    "(USB), and rename it after the face.\n" +
                    "3. Close OnWear Pro so this app can reconnect, then tap ⋮ and Import face files.",
            )
        },
        confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
    )
}
