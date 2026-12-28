package com.oldschool.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.oldschool.engine.Album
import com.oldschool.engine.AudioFile
import com.oldschool.engine.AutoEq
import com.oldschool.engine.AutoEqEntry
import com.oldschool.engine.AutoEqProfile
import com.oldschool.engine.BandType
import com.oldschool.engine.CrossfeedPreset
import com.oldschool.engine.EqBand
import com.oldschool.engine.ReplayGainMode
import com.oldschool.engine.Library
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.oldschool.engine.Covers
import com.oldschool.engine.Spectrum

@Composable
fun AppTopBar(
    current: String,
    onAlbums: () -> Unit,
    onTracks: () -> Unit,
    onSearch: () -> Unit,
    onPlaylists: () -> Unit,
    onServers: () -> Unit,
    onSettings: () -> Unit
) {
    val context = LocalContext.current
    val bar = Settings.topBar(context)
    val keys = if (PlayerState.queueSize > 0) bar + "clear" else bar
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (key in keys) {
            val tint = if (key == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                when (key) {
                    Settings.BAR_ALBUMS -> IconButton(onClick = onAlbums) {
                        Icon(painterResource(R.drawable.ic_album), contentDescription = "Albums", tint = tint)
                    }
                    Settings.BAR_TRACKS -> IconButton(onClick = onTracks) {
                        Icon(painterResource(R.drawable.ic_list), contentDescription = "Tracks", tint = tint)
                    }
                    Settings.BAR_SEARCH -> IconButton(onClick = onSearch) {
                        Icon(painterResource(R.drawable.ic_search), contentDescription = "Search", tint = tint)
                    }
                    Settings.BAR_PLAYLISTS -> IconButton(onClick = onPlaylists) {
                        Icon(painterResource(R.drawable.ic_playlist_add), contentDescription = "Playlists", tint = tint)
                    }
                    Settings.BAR_SERVERS -> IconButton(onClick = onServers) {
                        Icon(painterResource(R.drawable.ic_servers), contentDescription = "Servers", tint = tint)
                    }
                    Settings.BAR_SETTINGS -> IconButton(onClick = onSettings) {
                        Icon(painterResource(R.drawable.ic_tune), contentDescription = "Settings", tint = tint)
                    }
                    else -> IconButton(onClick = { PlayerService.instance?.clearQueue() }) {
                        Icon(painterResource(R.drawable.ic_queue_music), contentDescription = "Clear queue", tint = tint)
                    }
                }
            }
        }
    }
}

@Composable
fun AlbumsScreen(
    tab: Int,
    onOpen: (String) -> Unit
) {
    val context = LocalContext.current
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var view by remember { mutableStateOf(Settings.view(context)) }
    var cols by remember { mutableStateOf(Settings.gridCols(context)) }
    LaunchedEffect(Unit) {
        albums = withContext(Dispatchers.IO) { Library.albums(context) }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (tab == 0) "Albums (${albums.size})" else "Tracks",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (tab == 0) {
                IconButton(onClick = {
                    view = if (view == Settings.VIEW_GRID) Settings.VIEW_LIST else Settings.VIEW_GRID
                    Settings.setView(context, view)
                    cols = Settings.gridCols(context)
                }) {
                    Icon(
                        painterResource(if (view == Settings.VIEW_GRID) R.drawable.ic_list else R.drawable.ic_grid),
                        contentDescription = if (view == Settings.VIEW_GRID) "List view" else "Grid view"
                    )
                }
            } else {
                IconButton(onClick = {
                    PlayerService.command(context, PlayerService.ACTION_PLAY, index = 0, all = true, shuffle = true)
                }) {
                    Icon(painterResource(R.drawable.ic_shuffle), contentDescription = "Shuffle tracks")
                }
            }
        }
        if (tab == 1) {
            TracksContent()
            return@Column
        }
        if (view == Settings.VIEW_GRID) {
            LazyVerticalGrid(columns = GridCells.Fixed(cols), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                gridItems(albums, key = { it.path }) { a ->
                    Column(
                        Modifier
                            .padding(6.dp)
                            .clickable { onOpen(a.path) }
                    ) {
                        Cover(a.coverId, Modifier.fillMaxWidth().aspectRatio(1f), 768)
                        Text(
                            a.title,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Text(
                            a.artist,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(albums, key = { it.path }) { a ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(a.path) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Cover(a.coverId, Modifier.size(56.dp), 128)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                a.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            "${a.tracks.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AlbumScreen(path: String) {
    val context = LocalContext.current
    var album by remember(path) { mutableStateOf<Album?>(null) }
    LaunchedEffect(path) {
        album = withContext(Dispatchers.IO) { Library.albums(context).firstOrNull { it.path == path } }
    }
    val a = album ?: return
    val coverTint = rememberCoverTint(a.coverId)
    MaterialTheme(colorScheme = coverTint?.let { Theme.coverScheme(it) } ?: Theme.scheme()) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                            Color.Transparent
                        )
                    )
                )
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Cover(a.coverId, Modifier.size(88.dp), 512)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row {
                    Text(a.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (a.year.isNotEmpty()) {
                        Text(a.year, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            IconButton(onClick = {
                PlayerService.command(context, PlayerService.ACTION_PLAY, index = 0, album = a.path, shuffle = true)
            }) {
                Icon(
                    painterResource(R.drawable.ic_shuffle),
                    contentDescription = "Shuffle album",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(a.tracks, key = { it.id }) { t ->
                QueueableTrack(
                    t = t,
                    selected = PlayerState.track?.id == t.id,
                    onClick = {
                        PlayerService.command(
                            context, PlayerService.ACTION_PLAY,
                            index = a.tracks.indexOf(t), album = a.path
                        )
                    }
                )
            }
        }
    }
    }
}

@Composable
private fun TracksContent() {
    val context = LocalContext.current
    var all by remember { mutableStateOf<List<AudioFile>>(emptyList()) }
    var sort by remember { mutableStateOf(Settings.trackSort(context)) }
    val names = listOf("Title", "Artist", "Album", "Length")
    LaunchedEffect(Unit) {
        all = withContext(Dispatchers.IO) { Library.tracks(context) }
    }
    val sorted = remember(all, sort) { Library.sortedBy(all, sort) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable {
                    sort = (sort + 1) % 4
                    Settings.setTrackSort(context, sort)
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_list),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text("Sort: ${names.getOrElse(sort) { "Title" }}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("tap to change", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(sorted, key = { it.id }) { t ->
                QueueableTrack(
                    t = t,
                    selected = PlayerState.track?.id == t.id,
                    onClick = {
                        PlayerService.command(
                            context, PlayerService.ACTION_PLAY,
                            index = sorted.indexOf(t), all = true
                        )
                    }
                )
            }
        }
    }
}

private data class RemoteGroup(
    val kind: String,
    val label: String,
    val files: List<AudioFile> = emptyList(),
    val mpdEntries: List<MpdEntry> = emptyList()
)

private fun searchServers(context: Context, query: String): List<RemoteGroup> {
    val out = ArrayList<RemoteGroup>()
    for (srv in Servers.all(context)) {
        try {
            val client = Subsonic(srv)
            val songs = client.search(query)
            if (songs.isNotEmpty()) {
                val files = client.audioFiles(RemoteAlbum("search", "", "", ""), songs, Settings.streamQuality(context))
                out.add(RemoteGroup("subsonic", "Subsonic · " + srv.name.ifEmpty { srv.url }, files = files))
            }
        } catch (e: Exception) {
            Notices.show(
                "Can't search " + srv.name.ifEmpty { srv.url } + ": " + (e.message ?: "failed"),
                key = "search:" + srv.url,
                minIntervalMs = 15_000L
            )
        }
    }
    val mpd = MpdSession.client
    if (MpdSession.connected && mpd != null) {
        try {
            val found = mpd.searchSongs(query)
            if (found.isNotEmpty()) {
                out.add(RemoteGroup("mpd", "MPD · " + MpdSession.host, mpdEntries = found))
            }
        } catch (e: Exception) {
            Notices.show(
                "MPD search failed: " + (e.message ?: "failed"),
                key = "search:mpd",
                minIntervalMs = 15_000L
            )
        }
    }
    return out
}

@Composable
private fun SearchSectionHeader(label: String, count: Int, collapsed: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "$label · $count",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        Icon(
            painterResource(if (collapsed) R.drawable.ic_arrow_down else R.drawable.ic_arrow_up),
            contentDescription = if (collapsed) "Show $label" else "Hide $label",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun SearchScreen() {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var all by remember { mutableStateOf<List<AudioFile>>(emptyList()) }
    var remote by remember { mutableStateOf<List<RemoteGroup>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(setOf<String>()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        all = withContext(Dispatchers.IO) { Library.tracks(context) }
    }
    val results = remember(all, query) { Library.search(all, query) }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            remote = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(450)
        try {
            remote = withContext(Dispatchers.IO) { searchServers(context, q) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            remote = emptyList()
            Notices.show("Search failed: " + (e.message ?: "unknown error"), key = "search", minIntervalMs = 15_000L)
        }
        searching = false
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            singleLine = true,
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            label = { Text("Search title, artist, album") }
        )
        LazyColumn(Modifier.fillMaxSize()) {
            if (results.isNotEmpty()) {
                item(key = "hlocal") {
                    SearchSectionHeader("Local", results.size, "local" in hidden) {
                        hidden = if ("local" in hidden) hidden - "local" else hidden + "local"
                    }
                }
                if ("local" !in hidden) {
                    items(results, key = { "l" + it.id }) { t ->
                        QueueableTrack(
                            t = t,
                            selected = PlayerState.track?.id == t.id,
                            onClick = {
                                PlayerService.command(
                                    context, PlayerService.ACTION_PLAY,
                                    index = results.indexOf(t), query = query
                                )
                            }
                        )
                    }
                }
            }
            for (g in remote) {
                val gkey = g.kind + "|" + g.label
                val count = if (g.kind == "mpd") g.mpdEntries.size else g.files.size
                item(key = "h" + gkey) {
                    SearchSectionHeader(g.label, count, gkey in hidden) {
                        hidden = if (gkey in hidden) hidden - gkey else hidden + gkey
                    }
                }
                if (gkey !in hidden) {
                if (g.kind == "mpd") {
                    items(g.mpdEntries.size, key = { "m" + g.mpdEntries[it].path }) { i ->
                        val e = g.mpdEntries[i]
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            try {
                                                MpdSession.client?.playUri(e.path)
                                            } catch (ex: kotlinx.coroutines.CancellationException) {
                                                throw ex
                                            } catch (ex: Exception) {
                                                Notices.show("MPD: " + (ex.message ?: "Command failed"))
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(e.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = listOf(e.artist, e.album).filter { it.isNotEmpty() }.joinToString("  ·  ")
                            if (sub.isNotEmpty()) {
                                Text(
                                    sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else {
                    items(g.files.size, key = { "s" + g.files[it].path }) { i ->
                        val f = g.files[i]
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { PlayerService.playRemote(context, g.files, i) }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(f.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = listOf(f.artist, f.album).filter { it.isNotEmpty() }.joinToString("  ·  ")
                            if (sub.isNotEmpty()) {
                                Text(
                                    sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                }
            }
            if (searching) {
                item {
                    Text(
                        "Searching servers…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueableTrack(t: AudioFile, selected: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(false) }
    Box {
        TrackRow(t, selected, onClick, onLongClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Play next") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_skip_next), null) },
                onClick = {
                    PlayerService.command(context, PlayerService.ACTION_ENQUEUE, path = t.path, next = true)
                    open = false
                }
            )
            DropdownMenuItem(
                text = { Text("Add to queue") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_queue_music), null) },
                onClick = {
                    PlayerService.command(context, PlayerService.ACTION_ENQUEUE, path = t.path)
                    open = false
                }
            )
            DropdownMenuItem(
                text = { Text("Add to playlist") },
                leadingIcon = { Icon(painterResource(R.drawable.ic_playlist_add), null) },
                onClick = {
                    open = false
                    pick = true
                }
            )
        }
    }
    if (pick) {
        PlaylistPicker(t.path) { pick = false }
    }
}

@Composable
private fun PlaylistPicker(path: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val items = remember { mutableStateOf(Playlists.list(context)) }
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (creating) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text("Name") }
                    )
                    TextButton(onClick = {
                        val p = Playlists.create(context, name.trim().ifEmpty { "Playlist" })
                        Playlists.add(context, p.id, path)
                        onDismiss()
                    }) { Text("Create and add") }
                } else {
                    for (p in items.value) {
                        Text(
                            p.name,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    Playlists.add(context, p.id, path)
                                    onDismiss()
                                }
                                .padding(vertical = 10.dp)
                        )
                    }
                    TextButton(onClick = { creating = true }) { Text("New playlist") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun PlaylistsScreen(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val items = remember { mutableStateOf(Playlists.list(context)) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_playlist_add),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text("Playlists", style = MaterialTheme.typography.titleMedium)
        }
        if (items.value.isEmpty()) {
            Text(
                "Long-press a track to add it to a playlist",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(items.value, key = { it.id }) { p ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(p.id) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painterResource(R.drawable.ic_album),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(p.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${p.paths.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun PlaylistScreen(id: String) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var tracks by remember { mutableStateOf<List<AudioFile>>(emptyList()) }
    LaunchedEffect(id) {
        val p = Playlists.byId(context, id)
        name = p?.name ?: ""
        if (p != null) {
            val all = withContext(Dispatchers.IO) { Library.tracks(context) }
            val byPath = all.associateBy { it.path }
            tracks = p.paths.mapNotNull { byPath[it] }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text("${tracks.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(tracks, key = { it.id }) { t ->
                QueueableTrack(
                    t = t,
                    selected = PlayerState.track?.id == t.id,
                    onClick = {
                        PlayerService.command(
                            context, PlayerService.ACTION_PLAY,
                            index = tracks.indexOf(t), playlistId = id
                        )
                    }
                )
            }
        }
    }
}

@Composable
fun SettingsScreen(onOpenDsp: () -> Unit = {}) {
    val context = LocalContext.current
    var cols by remember { mutableStateOf(Settings.gridCols(context)) }
    var lock by remember { mutableStateOf(Settings.lockScreen(context)) }
    var repeat by remember { mutableStateOf(Settings.repeat(context)) }
    var streamQuality by remember { mutableStateOf(Settings.streamQuality(context)) }
    var downloadQuality by remember { mutableStateOf(Settings.downloadQuality(context)) }
    var volGesture by remember { mutableStateOf(Settings.volumeGesture(context)) }
    var audioDiag by remember { mutableStateOf(Settings.audioDiag(context)) }
    var outBits by remember { mutableStateOf(Settings.outputBits(context)) }
    var dither by remember { mutableStateOf(Settings.dither(context)) }
    var keepAlive by remember { mutableStateOf(Settings.keepAlive(context)) }
    var recRecent by remember { mutableStateOf(Settings.widgetRecordRecent(context)) }
    var recControls by remember { mutableStateOf(Settings.widgetRecordControls(context)) }
    var recBg by remember { mutableStateOf(Settings.widgetRecordBg(context)) }
    var recTheme by remember { mutableStateOf(Settings.widgetRecordTheme(context)) }
    var recColor by remember { mutableStateOf(Settings.widgetRecordColor(context)) }
    var playerBg by remember { mutableStateOf(Settings.widgetPlayerBg(context)) }
    var playerTheme by remember { mutableStateOf(Settings.widgetPlayerTheme(context)) }
    var playerColor by remember { mutableStateOf(Settings.widgetPlayerColor(context)) }
    var folders by remember { mutableStateOf(Settings.folders(context)) }
    var bar by remember { mutableStateOf(Settings.topBar(context)) }
    var barRowPx by remember { mutableStateOf(0) }
    var dragAcc by remember { mutableStateOf(0f) }
    fun moveBar(key: String, dir: Int) {
        val i = bar.indexOf(key)
        val j = i + dir
        if (i < 0 || j < 0 || j >= bar.size) return
        val list = bar.toMutableList()
        val t = list[i]
        list[i] = list[j]
        list[j] = t
        bar = list
        Settings.setTopBar(context, bar)
    }
    var coverTheme by remember { mutableStateOf(Settings.coverTheme(context)) }
    var rescan by remember { mutableStateOf(0) }
    var counts by remember { mutableStateOf("") }
    var dialog by remember { mutableStateOf<String?>(null) }
    val repeatNames = listOf("Off", "All", "One")
    val volumeNames = listOf("Off", "Double-press", "Hold")
    val qualityNames = listOf("Native", "Mid", "Fastest")
    val bitsNames = listOf("Auto", "16-bit", "24-bit", "32-bit")
    val widgetThemeNames = listOf("App theme", "System colors", "Custom")
    val accentName = if (Theme.accent == Theme.CUSTOM) "Custom" else Theme.accents.getOrElse(Theme.accent) { Theme.accents[0] }.name
    val appearanceSummary = "${Theme.modeNames.getOrElse(Theme.mode) { "" }} · $accentName · ${cols} covers"
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val path = treeToPath(uri)
            if (path != null && !folders.contains(path)) {
                folders = folders + path
                Settings.setFolders(context, folders)
                Library.applyFolders(folders)
                rescan++
            } else if (path == null) {
                Notices.show("Can't use the selected folder")
            }
        }
    }
    LaunchedEffect(rescan) {
        val text = withContext(Dispatchers.IO) {
            if (rescan > 0) {
                Library.applyFolders(Settings.folders(context))
                Library.invalidate()
            }
            "${Library.tracks(context).size} tracks, ${Library.albums(context).size} albums"
        }
        counts = text
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            Modifier.padding(start = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_tune), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }

        Section("General") {
            ActionRow(R.drawable.ic_brightness, "Appearance", appearanceSummary) { dialog = "appearance" }
            ActionRow(
                R.drawable.ic_more_vert,
                "Top bar",
                "${if (Settings.topBarBottomState) "Bottom" else "Top"} · ${bar.size} items"
            ) { dialog = "topbar" }
            ActionRow(
                R.drawable.ic_folder,
                "Music folders",
                if (folders.isEmpty()) "All folders" else "${folders.size} folders"
            ) { dialog = "library" }
            ActionRow(R.drawable.ic_lock, "Lock screen player", if (lock) "Shown" else "Hidden") { dialog = "lock" }
        }

        Section("Playback") {
            ActionRow(
                R.drawable.ic_repeat,
                "Repeat & volume buttons",
                "${repeatNames[repeat.coerceIn(0, 2)]} · ${volumeNames[volGesture.coerceIn(0, 2)]}"
            ) { dialog = "playback" }
            ActionRow(
                R.drawable.ic_servers,
                "Server quality",
                "Stream ${qualityNames[streamQuality.coerceIn(0, 2)]} · Download ${qualityNames[downloadQuality.coerceIn(0, 2)]}"
            ) { dialog = "quality" }
        }

        Section("Audio") {
            ActionRow(R.drawable.ic_tune, "Equalizer & DSP", if (Settings.dspEnabled(context)) "On" else "Off") {
                onOpenDsp()
            }
            ActionRow(
                R.drawable.ic_volume,
                "Audio output",
                "${bitsNames[outBits.coerceIn(0, 3)]} · Dither ${if (dither) "on" else "off"}"
            ) { dialog = "audio" }
        }

        Section("Widgets") {
            ActionRow(
                R.drawable.ic_album,
                "Turntable widget",
                "${widgetThemeNames[recTheme.coerceIn(0, 2)]} · ${if (recBg) "background" else "no background"}"
            ) { dialog = "record" }
            ActionRow(
                R.drawable.ic_album,
                "Player widget",
                "${widgetThemeNames[playerTheme.coerceIn(0, 2)]} · ${if (playerBg) "background" else "no background"}"
            ) { dialog = "player" }
        }
    }

    when (dialog) {
        "appearance" -> SettingsDialog("Appearance", { dialog = null }) {
            ChoiceRow(R.drawable.ic_brightness, "Theme", Theme.modeNames, Theme.mode) { i ->
                Theme.mode = i
                Settings.setTheme(context, i)
                Widgets.updateAll(context)
            }
            AccentRow()
            ToggleRow(R.drawable.ic_palette, "Colors from album cover", coverTheme) {
                coverTheme = it
                Settings.setCoverTheme(context, it)
            }
            ChoiceRow(R.drawable.ic_album, "Covers per row", listOf("2", "3", "4"), cols - 2) { i ->
                cols = i + 2
                Settings.setGridCols(context, cols)
            }
        }
        "topbar" -> SettingsDialog("Top bar", { dialog = null }) {
            ChoiceRow(
                R.drawable.ic_more_vert,
                "Top bar position",
                listOf("Top", "Bottom"),
                if (Settings.topBarBottomState) 1 else 0
            ) { i ->
                Settings.topBarBottomState = i == 1
                Settings.setTopBarBottom(context, i == 1)
            }
            for (key in bar) {
                key(key) {
                    TopBarRow(
                        key = key,
                        shown = true,
                        canUp = bar.indexOf(key) > 0,
                        canDown = bar.indexOf(key) < bar.size - 1,
                        onUp = { moveBar(key, -1) },
                        onDown = { moveBar(key, 1) },
                        onToggle = {
                            bar = bar - key
                            Settings.setTopBar(context, bar)
                        },
                        onMeasured = { barRowPx = it },
                        dragModifier = Modifier.pointerInput(key) {
                            detectDragGestures(
                                onDragStart = { dragAcc = 0f },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragAcc += amount.y
                                    val step = barRowPx.coerceAtLeast(1).toFloat()
                                    while (dragAcc >= step && bar.indexOf(key) in 0 until bar.size - 1) {
                                        dragAcc -= step
                                        moveBar(key, 1)
                                    }
                                    while (dragAcc <= -step && bar.indexOf(key) > 0) {
                                        dragAcc += step
                                        moveBar(key, -1)
                                    }
                                },
                                onDragEnd = { dragAcc = 0f },
                                onDragCancel = { dragAcc = 0f }
                            )
                        }
                    )
                }
            }
            for (key in Settings.barDefault) {
                if (key in bar) continue
                TopBarRow(
                    key = key,
                    shown = false,
                    canUp = false,
                    canDown = false,
                    onUp = {},
                    onDown = {},
                    onToggle = {
                        bar = bar + key
                        Settings.setTopBar(context, bar)
                    }
                )
            }
        }
        "library" -> SettingsDialog("Music folders", { dialog = null }) {
            for (f in folders) {
                FolderRow(f) {
                    folders = folders.filter { it != f }
                    Settings.setFolders(context, folders)
                    Library.applyFolders(folders)
                    rescan++
                }
            }
            ActionRow(R.drawable.ic_folder, "Add folder", "") { picker.launch(null) }
            ActionRow(R.drawable.ic_refresh, "Rescan library", counts) { rescan++ }
            Text(
                "Folders limit where music is scanned. With none selected, every folder is used.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 4.dp, end = 14.dp, bottom = 8.dp)
            )
        }
        "playback" -> SettingsDialog("Playback", { dialog = null }) {
            ChoiceRow(R.drawable.ic_repeat, "Repeat", repeatNames, repeat) { i ->
                repeat = i
                Settings.setRepeat(context, i)
            }
            ChoiceRow(R.drawable.ic_volume, "Volume buttons", volumeNames, volGesture) { i ->
                volGesture = i
                Settings.setVolumeGesture(context, i)
                PlayerService.instance?.refreshVolumeControl()
            }
            Text(
                "Double-press works while OldSchool is open. Hold works anywhere (in Hold mode Android shows an extra remote volume slider in the volume panel). With a USB DAC connected the keys show and move the brief vertical Gain control on Now Playing and the Android volume panel stays hidden.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 4.dp, end = 14.dp, bottom = 8.dp)
            )
        }
        "quality" -> SettingsDialog("Server quality", { dialog = null }) {
            ChoiceRow(R.drawable.ic_volume, "Streaming quality", qualityNames, streamQuality) { i ->
                streamQuality = i
                Settings.setStreamQuality(context, i)
            }
            Text(
                "Native streams the original file (highest quality). Mid converts to MP3 at 192 kbps and Fastest at 96 kbps. Applies to the next remote track.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 2.dp, end = 14.dp, bottom = 6.dp)
            )
            ChoiceRow(R.drawable.ic_download, "Download quality", qualityNames, downloadQuality) { i ->
                downloadQuality = i
                Settings.setDownloadQuality(context, i)
            }
            Text(
                "Native downloads the original file. Mid saves MP3 at 192 kbps and Fastest at 96 kbps (smaller files).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 2.dp, end = 14.dp, bottom = 8.dp)
            )
        }
        "audio" -> SettingsDialog("Audio output", { dialog = null }) {
            ToggleRow(R.drawable.ic_power, "Keep audio output alive", keepAlive) {
                keepAlive = it
                Settings.setKeepAlive(context, it)
            }
            ChoiceRow(R.drawable.ic_tune, "Output bit depth", bitsNames, outBits) { i ->
                outBits = i
                Settings.setOutputBits(context, i)
                PlayerService.updateDsp(context)
            }
            ToggleRow(R.drawable.ic_tune, "Dither", dither) {
                dither = it
                Settings.setDither(context, it)
                PlayerService.updateDsp(context)
            }
            Text(
                "Bit depth applies when the next track starts; dither changes take effect right away. 24-bit and 32-bit output need Android 12+ and use the DSP pipeline (bit-perfect turns off); dither shapes the rounding noise on 16/24/32-bit output.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 2.dp, end = 14.dp, bottom = 6.dp)
            )
            ToggleRow(R.drawable.ic_tune, "Playback diagnostics (logcat OSAudio)", audioDiag) {
                audioDiag = it
                Settings.setAudioDiag(context, it)
                PlayerService.updateDiag(context)
            }
            Text(
                "Bit-perfect appears when a track reaches the output untouched: native 16-bit PCM at the file's own sample rate and channels, no EQ, ReplayGain or resampling, media volume at maximum, and a wired or USB output. Below maximum Android attenuates in the mixer; DSP, rate conversion, 24/32-bit output, Bluetooth or any attenuation turn it off.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 2.dp, end = 14.dp, bottom = 8.dp)
            )
        }
        "record" -> SettingsDialog("Turntable widget", { dialog = null }) {
            ChoiceRow(R.drawable.ic_palette, "Theme", widgetThemeNames, recTheme) { i ->
                recTheme = i
                Settings.setWidgetRecordTheme(context, i)
                Widgets.updateAll(context)
            }
            if (recTheme == Settings.WIDGET_THEME_CUSTOM) {
                ColorPicker(recColor) { c ->
                    recColor = c
                    Settings.setWidgetRecordColor(context, c)
                    Widgets.updateAll(context)
                }
            }
            ToggleRow(R.drawable.ic_album, "Latest albums", recRecent) {
                recRecent = it
                Settings.setWidgetRecordRecent(context, it)
                Widgets.updateAll(context)
            }
            ToggleRow(R.drawable.ic_play, "Controls", recControls) {
                recControls = it
                Settings.setWidgetRecordControls(context, it)
                Widgets.updateAll(context)
            }
            ToggleRow(R.drawable.ic_brightness, "Background", recBg) {
                recBg = it
                Settings.setWidgetRecordBg(context, it)
                Widgets.updateAll(context)
            }
        }
        "player" -> SettingsDialog("Player widget", { dialog = null }) {
            ChoiceRow(R.drawable.ic_palette, "Theme", widgetThemeNames, playerTheme) { i ->
                playerTheme = i
                Settings.setWidgetPlayerTheme(context, i)
                Widgets.updateAll(context)
            }
            if (playerTheme == Settings.WIDGET_THEME_CUSTOM) {
                ColorPicker(playerColor) { c ->
                    playerColor = c
                    Settings.setWidgetPlayerColor(context, c)
                    Widgets.updateAll(context)
                }
            }
            ToggleRow(R.drawable.ic_brightness, "Background", playerBg) {
                playerBg = it
                Settings.setWidgetPlayerBg(context, it)
                Widgets.updateAll(context)
            }
        }
        "lock" -> SettingsDialog("Lock screen", { dialog = null }) {
            ToggleRow(R.drawable.ic_lock, "Show player on the lock screen", lock) {
                lock = it
                Settings.setLockScreen(context, it)
                PlayerService.instance?.refreshNotification()
            }
            if (Build.VERSION.SDK_INT >= 33 && !Settings.notificationPermissionGranted(context)) {
                ActionRow(R.drawable.ic_lock, "Notifications are off", "Allow notifications so the player can appear on the lock screen") {
                    dialog = null
                    context.startActivity(
                        Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(
                            painterResource(R.drawable.ic_close),
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
internal fun SmoothSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null
) {
    key(valueRange, steps) {
        val state = rememberSliderState(value, steps, valueRange)
        LaunchedEffect(value) {
            if (state.value != value) state.value = value
        }
        Slider(
            state = state,
            onValueChange = {
                state.value = it
                onValueChange(it)
            },
            onValueChangeFinished = onValueChangeFinished,
            modifier = modifier
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 14.dp, bottom = 6.dp)
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), content = content)
        }
    }
}

@Composable
private fun ToggleRow(icon: Int, title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceRow(icon: Int, title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(
            Modifier.padding(start = 34.dp, end = 14.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEachIndexed { i, s ->
                Chip(s, i == selected) { onSelect(i) }
            }
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AccentRow() {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_palette),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text("Accent color", style = MaterialTheme.typography.bodyMedium)
        }
        Row(
            Modifier.padding(start = 34.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Theme.accents.forEachIndexed { i, a ->
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(a.color))
                        .semantics { contentDescription = "Accent ${a.name}" }
                        .clickable {
                            Theme.accent = i
                            Settings.setAccent(context, i)
                            Widgets.updateAll(context)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (Theme.accent == i) {
                        Icon(
                            painterResource(R.drawable.ic_check),
                            contentDescription = "Selected",
                            tint = Color(a.on),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.sweepGradient(
                            listOf(
                                Color(0xFFF44336), Color(0xFFFFEB3B), Color(0xFF4CAF50),
                                Color(0xFF00BCD4), Color(0xFF2196F3), Color(0xFF9C27B0), Color(0xFFF44336)
                            )
                        ),
                        CircleShape
                    )
                    .semantics { contentDescription = "Accent Custom" }
                    .clickable {
                        Theme.accent = Theme.CUSTOM
                        Settings.setAccent(context, Theme.CUSTOM)
                        Widgets.updateAll(context)
                    },
                contentAlignment = Alignment.Center
            ) {
                if (Theme.accent == Theme.CUSTOM) {
                    Box(
                        Modifier.size(18.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_check),
                            contentDescription = "Selected",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
        if (Theme.accent == Theme.CUSTOM) {
            ColorPicker(Theme.customAccent) { c ->
                Theme.customAccent = c
                Settings.setAccentCustom(context, c)
                Widgets.updateAll(context)
            }
        }
    }
}

private fun Modifier.colorTouch(onPick: (Offset, IntSize) -> Unit): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onPick(down.position, size)
        down.consume()
        while (true) {
            val ev = awaitPointerEvent()
            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (!ch.pressed) break
            onPick(ch.position, size)
            ch.consume()
        }
    }
}

@Composable
private fun ColorPicker(color: Int, onChange: (Int) -> Unit) {
    val init = remember {
        val a = FloatArray(3)
        android.graphics.Color.colorToHSV(color, a)
        a
    }
    var hue by remember { mutableStateOf(init[0]) }
    var sat by remember { mutableStateOf(init[1]) }
    var value by remember { mutableStateOf(init[2]) }
    fun hsvColor(h: Float, s: Float, v: Float): Color =
        Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))))
    fun emit(h: Float, s: Float, v: Float) {
        onChange(android.graphics.Color.HSVToColor(floatArrayOf(h, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))))
    }
    Column(Modifier.padding(start = 34.dp, top = 8.dp, end = 14.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(8.dp))
                .semantics { contentDescription = "Color area" }
                .colorTouch { pos, sz ->
                    sat = (pos.x / sz.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    value = 1f - (pos.y / sz.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    emit(hue, sat, value)
                }
        ) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, hsvColor(hue, 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val cx = sat * size.width
            val cy = (1f - value) * size.height
            drawCircle(Color.Black, radius = 12f, center = Offset(cx, cy), style = Stroke(2f))
            drawCircle(Color.White, radius = 10f, center = Offset(cx, cy), style = Stroke(3f))
        }
        Spacer(Modifier.height(10.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .semantics { contentDescription = "Color spectrum" }
                .colorTouch { pos, sz ->
                    hue = ((pos.x / sz.width.coerceAtLeast(1)) * 360f).coerceIn(0f, 359.9f)
                    emit(hue, sat.coerceAtLeast(0.05f), value.coerceAtLeast(0.05f))
                }
        ) {
            val rainbow = (0..6).map { hsvColor((it * 60f) % 360f, 1f, 1f) }
            drawRect(Brush.horizontalGradient(rainbow))
            val x = hue / 360f * size.width
            val cy = size.height / 2f
            drawCircle(Color.Black, radius = 15f, center = Offset(x, cy), style = Stroke(2f))
            drawCircle(Color.White, radius = 12f, center = Offset(x, cy), style = Stroke(3f))
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(Color(color)))
            Spacer(Modifier.width(8.dp))
            Text(
                "Drag the spectrum and the square",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun DspScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(Settings.dspEnabled(context)) }
    var preamp by remember { mutableStateOf(Settings.dspPreamp(context).toFloat()) }
    var balance by remember { mutableStateOf(Settings.dspBalance(context).toFloat()) }
    var mono by remember { mutableStateOf(Settings.dspMono(context)) }
    var gains by remember { mutableStateOf(Settings.dspGains(context)) }
    var rgMode by remember { mutableStateOf(Settings.rgMode(context)) }
    var rgClip by remember { mutableStateOf(Settings.rgPreventClipping(context)) }
    var cfOn by remember { mutableStateOf(Settings.crossfeedEnabled(context)) }
    var cfPreset by remember { mutableStateOf(Settings.crossfeedPreset(context)) }
    var profile by remember { mutableStateOf(Settings.dspAutoEqProfile(context)) }
    var saved by remember { mutableStateOf(Settings.dspAutoEqProfiles(context)) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AutoEqEntry>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    fun apply() {
        Settings.setDspEnabled(context, enabled)
        Settings.setDspPreamp(context, preamp.toDouble())
        Settings.setDspBalance(context, balance.toDouble())
        Settings.setDspMono(context, mono)
        Settings.setDspGains(context, gains)
        Settings.setRgMode(context, rgMode)
        Settings.setRgPreventClipping(context, rgClip)
        Settings.setCrossfeedEnabled(context, cfOn)
        Settings.setCrossfeedPreset(context, cfPreset)
        PlayerService.updateDsp(context)
    }
    fun search() {
        if (busy || query.trim().length < 2) return
        busy = true
        status = "Loading AutoEQ index..."
        results = emptyList()
        searched = false
        val q = query
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO + NonCancellable) {
                    val entries = loadAutoEqIndex(context)
                    AutoEq.searchResult(entries, q)
                }
                results = found.items
                searched = true
                status = if (found.total == 0) "No matches"
                else if (found.total <= found.items.size) found.total.toString() + " matches"
                else "Showing " + found.items.size + " of " + found.total + " matches, refine the query"
                busy = false
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                status = "Failed: " + (e.message ?: "network")
                busy = false
            }
        }
    }
    fun download(e: AutoEqEntry) {
        if (busy) return
        busy = true
        status = "Downloading " + e.name + "..."
        scope.launch {
            var applied: AutoEqProfile? = null
            var err: String? = null
            try {
                applied = withContext(Dispatchers.IO + NonCancellable) {
                    try {
                        val text = httpGetText(AutoEq.fileUrl(e), 20000)
                        val p = AutoEq.parseProfile(e.name, text)
                        if (p == null) {
                            err = "Could not parse preset"
                            null
                        } else {
                            Settings.saveDspAutoEq(context, e.name, text)
                            PlayerService.updateDsp(context)
                            p
                        }
                    } catch (ex: Exception) {
                        err = ex.message ?: "network"
                        null
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            }
            if (applied != null) {
                profile = applied
                saved = Settings.dspAutoEqProfiles(context)
                results = emptyList()
                searched = false
                status = ""
            } else if (err != null) {
                status = "Failed: " + err
            }
            busy = false
        }
    }
    fun half(v: Float): Float = (v * 2f).roundToInt() / 2f
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            Modifier.padding(start = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_tune), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text("Equalizer & DSP", style = MaterialTheme.typography.titleLarge)
        }
        Section("DSP") {
            ToggleRow(R.drawable.ic_tune, "Enable DSP", enabled) {
                enabled = it
                apply()
            }
            if (profile == null) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 48.dp, top = 4.dp, end = 14.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Preamp", Modifier.width(72.dp), style = MaterialTheme.typography.bodyMedium)
                    SmoothSlider(
                        value = preamp,
                        onValueChange = { preamp = half(it) },
                        onValueChangeFinished = { apply() },
                        valueRange = -12f..12f,
                        modifier = Modifier.weight(1f)
                    )
                    Text("%+.1f dB".format(preamp), Modifier.width(56.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Section("ReplayGain") {
            val modes = listOf(ReplayGainMode.OFF, ReplayGainMode.AUTO, ReplayGainMode.TRACK, ReplayGainMode.ALBUM)
            ChoiceRow(R.drawable.ic_volume, "Mode", listOf("Off", "Auto", "Track", "Album"), modes.indexOf(rgMode).coerceAtLeast(0)) { i ->
                rgMode = modes[i]
                apply()
            }
            ToggleRow(R.drawable.ic_tune, "Prevent clipping", rgClip) {
                rgClip = it
                apply()
            }
            Text(
                "Uses ReplayGain tags in local files (track or album). Only tracks with a non-zero tag are changed; those use the DSP path, so bit-perfect turns off.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 48.dp, top = 2.dp, end = 14.dp, bottom = 6.dp)
            )
        }
        Section("Crossfeed") {
            ToggleRow(R.drawable.ic_tune, "Crossfeed for headphones", cfOn) {
                cfOn = it
                apply()
            }
            if (cfOn) {
                val presets = listOf(CrossfeedPreset.LOW, CrossfeedPreset.MEDIUM, CrossfeedPreset.HIGH)
                ChoiceRow(R.drawable.ic_tune, "Amount", listOf("Low", "Medium", "High"), presets.indexOf(cfPreset).coerceAtLeast(0)) { i ->
                    cfPreset = presets[i]
                    apply()
                }
                Text(
                    "Blends each channel a little into the other for a more speaker-like stereo image on headphones. Stereo only; affected tracks use the DSP path.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 48.dp, top = 2.dp, end = 14.dp, bottom = 6.dp)
                )
            }
        }
        Section("AutoEQ") {
            val p = profile
            if (p != null) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
                    Text(p.name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Preamp " + "%+.1f dB".format(p.preampDb) + " · " + p.bands.size + " filters",
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    for (b in p.bands) {
                        Text(
                            bandLabel(b),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = {
                        Settings.setDspAutoEqActive(context, "")
                        profile = null
                        PlayerService.updateDsp(context)
                    }) {
                        Text("Deactivate")
                    }
                }
            }
            if (saved.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
                    Text(
                        "Saved profiles",
                        Modifier.padding(top = 4.dp, bottom = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    for (item in saved) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (Settings.dspAutoEqActiveName(context) != item.name) {
                                            Settings.setDspAutoEqActive(context, item.name)
                                            profile = AutoEq.parseProfile(item.name, item.text)
                                            PlayerService.updateDsp(context)
                                        }
                                    }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text(
                                    item.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (p != null && p.name == item.name) {
                                    Text(
                                        "Active",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            TextButton(onClick = {
                                Settings.removeDspAutoEq(context, item.name)
                                saved = Settings.dspAutoEqProfiles(context)
                                profile = Settings.dspAutoEqProfile(context)
                                PlayerService.updateDsp(context)
                            }) {
                                Text("Delete")
                            }
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
                if (saved.isEmpty()) {
                    Text(
                        "Find AutoEQ profiles for your headphones, download them and switch between saved ones anytime.",
                        Modifier.padding(bottom = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Headphone model") },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(enabled = !busy && query.trim().length >= 2, onClick = { search() }) {
                        Text("Search")
                    }
                }
                if (query.isNotEmpty() && query.trim().length < 2) {
                    Text(
                        "Type at least 2 characters",
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (status.isNotEmpty()) {
                    Text(
                        status,
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                for (e in results) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !busy) { download(e) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(e.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (e.rig.isEmpty()) e.source else e.source + " · " + e.rig,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (searched && results.isNotEmpty()) {
                    Text(
                        "Tap a result to download and save it",
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        val p2 = profile
        if (p2 == null) {
            Section("Equalizer") {
                for (i in Settings.eqFreqs.indices) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 48.dp, top = 4.dp, end = 14.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(freqLabel(Settings.eqFreqs[i]), Modifier.width(48.dp), style = MaterialTheme.typography.bodyMedium)
                        SmoothSlider(
                            value = gains[i].toFloat(),
                            onValueChange = {
                                val copy = gains.copyOf()
                                copy[i] = half(it).toDouble()
                                gains = copy
                            },
                            onValueChangeFinished = { apply() },
                            valueRange = -12f..12f,
                            modifier = Modifier.weight(1f)
                        )
                        Text("%+.1f".format(gains[i]), Modifier.width(56.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Section("Output") {
            Row(
                Modifier.fillMaxWidth().padding(start = 48.dp, top = 4.dp, end = 14.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Balance", Modifier.width(72.dp), style = MaterialTheme.typography.bodyMedium)
                SmoothSlider(
                    value = balance,
                    onValueChange = { balance = (it * 10f).roundToInt() / 10f },
                    onValueChangeFinished = { apply() },
                    valueRange = -1f..1f,
                    modifier = Modifier.weight(1f)
                )
                Text(balanceText(balance), Modifier.width(56.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall)
            }
            ToggleRow(R.drawable.ic_volume, "Mono", mono) {
                mono = it
                apply()
            }
        }
    }
}

private fun bandLabel(b: EqBand): String {
    val type = when (b.type) {
        BandType.PEAKING -> "PK"
        BandType.LOW_SHELF -> "Low shelf"
        BandType.HIGH_SHELF -> "High shelf"
    }
    val fc = if (b.freq >= 1000.0) "%.1f kHz".format(b.freq / 1000.0) else b.freq.roundToInt().toString() + " Hz"
    val q = if (b.type == BandType.PEAKING) " Q %.2f".format(b.q) else ""
    return type + " " + fc + " " + "%+.1f dB".format(b.gainDb) + q
}

private fun httpGetText(url: String, timeoutMs: Int): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("User-Agent", "OldSchool")
        val code = conn.responseCode
        if (code != 200) throw IllegalStateException("HTTP " + code)
        val reader = conn.inputStream.bufferedReader(Charsets.UTF_8)
        try {
            val sb = StringBuilder()
            val buf = CharArray(8192)
            while (true) {
                val r = reader.read(buf)
                if (r < 0) break
                sb.append(buf, 0, r)
                if (sb.length > 4_000_000) throw IllegalStateException("Response too large")
            }
            return sb.toString()
        } finally {
            reader.close()
        }
    } finally {
        conn.disconnect()
    }
}

private const val AUTO_EQ_INDEX_MAX_AGE_MS = 14L * 24L * 60L * 60L * 1000L

private fun loadAutoEqIndex(context: Context): List<AutoEqEntry> {
    val cache = File(context.filesDir, "autoeq_index.md")
    val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < AUTO_EQ_INDEX_MAX_AGE_MS
    if (fresh) {
        val cached = runCatching { cache.readText() }.getOrNull()
        if (cached != null) {
            val items = AutoEq.parseIndex(cached)
            if (items.isNotEmpty()) return items
        }
    }
    val text = httpGetText(AutoEq.INDEX_URL, 30000)
    val items = AutoEq.parseIndex(text)
    if (items.isEmpty()) throw IllegalStateException("Invalid AutoEQ index")
    try {
        val tmp = File(context.filesDir, "autoeq_index.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(cache)) {
            cache.writeText(text)
            tmp.delete()
        }
    } catch (e: Exception) {
    }
    return items
}

private fun freqLabel(f: Double): String = when {
    f >= 1000.0 -> (f / 1000.0).toInt().toString() + "k"
    else -> f.toInt().toString()
}

private fun balanceText(b: Float): String = when {
    b > 0f -> "L " + ((1f - b) * 100f).roundToInt() + "%"
    b < 0f -> "R " + ((1f + b) * 100f).roundToInt() + "%"
    else -> "C"
}

@Composable
fun NowPlayingScreen() {
    val context = LocalContext.current
    val t = PlayerState.track
    if (t == null) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                painterResource(R.drawable.ic_album),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(64.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text("Nothing playing")
        }
        return
    }
    var drag by remember { mutableStateOf<Float?>(null) }
    var gainVisible by remember { mutableStateOf(false) }
    var lastGainPulse by remember { mutableStateOf(PlayerState.gainPulse) }
    LaunchedEffect(PlayerState.gainPulse) {
        val pulse = PlayerState.gainPulse
        if (pulse == lastGainPulse) return@LaunchedEffect
        lastGainPulse = pulse
        gainVisible = true
        delay(2000)
        gainVisible = false
    }
    val coverTint = rememberTrackTint(t)
    LaunchedEffect(Unit) { Dac.refresh(context) }
    MaterialTheme(colorScheme = coverTint?.let { Theme.coverScheme(it) } ?: Theme.scheme()) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = { PlayerService.command(context, PlayerService.ACTION_STOP) }) {
                Icon(
                    painterResource(R.drawable.ic_stop),
                    contentDescription = "Stop",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        var showGraph by remember { mutableStateOf(false) }
        var bands by remember { mutableStateOf(FloatArray(Spectrum.BANDS)) }
        DisposableEffect(showGraph) {
            PlayerService.setVisualizer(showGraph)
            onDispose { PlayerService.setVisualizer(false) }
        }
        LaunchedEffect(showGraph) {
            while (showGraph) {
                bands = PlayerService.spectrum().copyOf()
                delay(50)
            }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .semantics { contentDescription = if (showGraph) "Graph" else "Cover" }
                .clickable { showGraph = !showGraph },
            contentAlignment = Alignment.Center
        ) {
            if (showGraph) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    Box(Modifier.requiredWidth(maxWidth + 32.dp).fillMaxHeight().wrapContentWidth(Alignment.CenterHorizontally)) {
                        SpectrumGraph(bands, coverTint, Modifier.fillMaxSize())
                        IconButton(
                            onClick = { showGraph = false },
                            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_close),
                                contentDescription = "Close graph",
                                tint = Color(0xCCFFFFFF)
                            )
                        }
                    }
                }
            } else {
                TrackCover(t, Modifier.fillMaxHeight().aspectRatio(1f), 1536)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (PlayerState.bitPerfect) {
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)) {
                Text(
                    "Bit-perfect",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        Text(t.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            t.artist,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val info = trackInfo(t)
        if (info.isNotEmpty()) {
            Text(
                info,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        val out = outputLabel(PlayerState.outputType, PlayerState.outputName)
        if (out.isNotEmpty()) {
            Text(
                "Output: $out",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        val dur = PlayerState.duration.coerceAtLeast(1)
        SmoothSlider(
            value = (drag ?: PlayerState.position.toFloat()).coerceIn(0f, dur.toFloat()),
            onValueChange = { drag = it },
            valueRange = 0f..dur.toFloat(),
            onValueChangeFinished = {
                val v = drag
                if (v != null) PlayerService.instance?.seekTo(v.toInt())
                drag = null
            }
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration(PlayerState.position.toLong().toInt().toLong()), style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(PlayerState.duration.toLong()), style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { PlayerService.command(context, PlayerService.ACTION_PREV) }, modifier = Modifier.size(52.dp)) {
                Icon(painterResource(R.drawable.ic_skip_previous), contentDescription = "Previous", modifier = Modifier.size(34.dp))
            }
            IconButton(
                onClick = { PlayerService.command(context, PlayerService.ACTION_TOGGLE) },
                modifier = Modifier
                    .size(64.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            ) {
                Icon(
                    painterResource(if (PlayerState.playing) R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = if (PlayerState.playing) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(34.dp)
                )
            }
            IconButton(onClick = { PlayerService.command(context, PlayerService.ACTION_NEXT) }, modifier = Modifier.size(52.dp)) {
                Icon(painterResource(R.drawable.ic_skip_next), contentDescription = "Next", modifier = Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
    }
    if (Dac.present && gainVisible) {
        GainSlider(Modifier.align(Alignment.CenterEnd).padding(end = 2.dp))
    }
    }
    }
}

@Composable
private fun ActionRow(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FolderRow(path: String, onRemove: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 48.dp, top = 4.dp, end = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            path,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRemove) {
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = "Remove folder",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun treeToPath(uri: Uri): String? {
    try {
        val docId = DocumentsContract.getTreeDocumentId(uri)
        val parts = docId.split(":", limit = 2)
        if (parts.size == 2) {
            val volume = parts[0]
            val rest = parts[1]
            val base = if (volume.equals("primary", true)) "/storage/emulated/0" else "/storage/$volume"
            return if (rest.isEmpty()) base else "$base/$rest"
        }
    } catch (e: Exception) {
    }
    return null
}

fun trackInfo(t: AudioFile): String {
    val parts = ArrayList<String>()
    if (t.size > 0) parts.add(formatSize(t.size))
    val current = PlayerState.track?.id == t.id
    val rate = if (t.sampleRate > 0) t.sampleRate else if (current) PlayerState.rate else 0
    if (rate > 0) parts.add(formatRate(rate))
    val bits = if (t.bits > 0) t.bits else if (current) PlayerState.bits else 0
    if (bits > 0) parts.add("$bits bit")
    if (t.bitrate > 0) parts.add("${t.bitrate / 1000} kbps")
    val fmt = formatName(t)
    if (fmt.isNotEmpty()) parts.add(fmt)
    return parts.joinToString("  ·  ")
}

@Composable
private fun GainSlider(modifier: Modifier = Modifier) {
    val gain = PlayerState.gain.coerceIn(0, 100)
    val primary = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val red = Color(0xFFE53935)
    val frac = gain / 100f
    var heightPx by remember { mutableStateOf(1) }
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f))
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "Gain",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "$gain",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (gain >= 100) red else MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .width(36.dp)
                .height(230.dp)
                .onSizeChanged { heightPx = it.height.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        setGainFromY(change.position.y, heightPx)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { pos -> setGainFromY(pos.y, heightPx) }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val trackW = 10.dp.toPx()
                val x = (w - trackW) / 2f
                val radius = CornerRadius(trackW / 2f, trackW / 2f)
                drawRoundRect(trackColor, topLeft = Offset(x, 0f), size = Size(trackW, h), cornerRadius = radius)
                val fillH = h * frac
                if (fillH > 0f) {
                    val fillColor = lerp(primary, red, frac)
                    drawRoundRect(fillColor, topLeft = Offset(x, h - fillH), size = Size(trackW, fillH), cornerRadius = radius)
                }
                val knobY = (h - fillH).coerceIn(0f, h)
                val knobColor = if (gain >= 100) red else Color.White
                drawCircle(knobColor, radius = 9.dp.toPx(), center = Offset(w / 2f, knobY))
            }
        }
    }
}

private fun setGainFromY(y: Float, heightPx: Int) {
    val frac = 1f - (y / heightPx.toFloat()).coerceIn(0f, 1f)
    PlayerService.setGain((frac * 100f).roundToInt())
}

@Composable
private fun SpectrumGraph(bands: FloatArray, tint: Int?, modifier: Modifier = Modifier) {
    val base = if (tint != null) Color(tint) else MaterialTheme.colorScheme.primary
    val hsv = remember(tint) {
        val a = FloatArray(3)
        android.graphics.Color.colorToHSV(tint ?: 0xFF3D8BFF.toInt(), a)
        a
    }
    val c1 = Color.hsv((hsv[0] + 360f - 25f) % 360f, (hsv[1] * 0.85f).coerceIn(0f, 1f), (hsv[2] * 0.95f).coerceIn(0.3f, 1f))
    val c2 = base
    val c3 = Color.hsv((hsv[0] + 35f) % 360f, (hsv[1] * 0.9f).coerceIn(0f, 1f), (hsv[2] * 1.2f).coerceIn(0.45f, 1f))
    val bg = Color.hsv(hsv[0], (hsv[1] * 0.55f).coerceIn(0f, 1f), 0.09f)
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val grid = Color(0x26FFFFFF)
            for (i in 0..2) {
                val y = h * i / 2f
                drawLine(grid, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }
            val n = bands.size
            val mid = h / 2f
            val maxAmp = h * 0.44f
            val amp = FloatArray(n)
            for (i in 0 until n) {
                val v = if (bands[i].isFinite()) bands[i].coerceIn(0f, 1f) else 0f
                amp[i] = v
            }
            val sm = FloatArray(n)
            for (i in 0 until n) {
                val a = amp[if (i > 0) i - 1 else 0]
                val c = amp[i]
                val b = amp[if (i < n - 1) i + 1 else n - 1]
                sm[i] = (a * 0.25f + c * 0.5f + b * 0.25f) * maxAmp
            }
            fun xAt(idx: Int): Float = if (n <= 1) w / 2f else w * idx / (n - 1).toFloat()
            val top = Path()
            val bottom = Path()
            top.moveTo(0f, mid)
            bottom.moveTo(0f, mid)
            top.lineTo(0f, mid - sm[0])
            bottom.lineTo(0f, mid + sm[0])
            for (i in 1 until n) {
                val x0 = xAt(i - 1)
                val x1 = xAt(i)
                val mx = (x0 + x1) / 2f
                top.cubicTo(mx, mid - sm[i - 1], mx, mid - sm[i], x1, mid - sm[i])
                bottom.cubicTo(mx, mid + sm[i - 1], mx, mid + sm[i], x1, mid + sm[i])
            }
            top.lineTo(w, mid)
            bottom.lineTo(w, mid)
            top.close()
            bottom.close()
            val brush = Brush.horizontalGradient(listOf(c1, c2, c3), startX = 0f, endX = w)
            drawPath(bottom, brush, alpha = 0.45f)
            drawPath(top, brush, alpha = 0.95f)
            drawLine(Color(0x33FFFFFF), Offset(0f, mid), Offset(w, mid), strokeWidth = 1f)
        }
        Text(
            "0.64",
            color = Color(0x99FFFFFF),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 34.dp)
        )
    }
}

private fun barInfo(key: String): Pair<Int, String> = when (key) {
    Settings.BAR_ALBUMS -> R.drawable.ic_album to "Albums"
    Settings.BAR_TRACKS -> R.drawable.ic_list to "Tracks"
    Settings.BAR_SEARCH -> R.drawable.ic_search to "Search"
    Settings.BAR_PLAYLISTS -> R.drawable.ic_playlist_add to "Playlists"
    Settings.BAR_SERVERS -> R.drawable.ic_servers to "Servers"
    else -> R.drawable.ic_tune to "Settings"
}

@Composable
private fun TopBarRow(
    key: String,
    shown: Boolean,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onToggle: () -> Unit,
    dragModifier: Modifier = Modifier,
    onMeasured: ((Int) -> Unit)? = null
) {
    val info = barInfo(key)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onMeasured != null) Modifier.onGloballyPositioned { onMeasured(it.size.height) } else Modifier)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(info.first),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(info.second, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (shown) {
            Box(
                dragModifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.ic_more_vert),
                    contentDescription = "Drag ${info.second}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onUp, enabled = canUp) {
                Icon(painterResource(R.drawable.ic_arrow_up), contentDescription = "Move ${info.second} up")
            }
            IconButton(onClick = onDown, enabled = canDown) {
                Icon(painterResource(R.drawable.ic_arrow_down), contentDescription = "Move ${info.second} down")
            }
        }
        Switch(checked = shown, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun rememberCoverTint(albumId: Long): Int? {
    val context = LocalContext.current
    val enabled = Settings.coverTheme(context)
    var tint by remember(albumId, enabled) { mutableStateOf<Int?>(null) }
    LaunchedEffect(albumId, enabled) {
        tint = if (enabled) withContext(Dispatchers.IO) { Covers.dominantColor(context, albumId) } else null
    }
    return tint
}

@Composable
private fun rememberCoverUrlTint(url: String): Int? {
    val context = LocalContext.current
    val enabled = Settings.coverTheme(context)
    var tint by remember(url, enabled) { mutableStateOf<Int?>(null) }
    LaunchedEffect(url, enabled) {
        tint = if (enabled && url.isNotEmpty()) {
            withContext(Dispatchers.IO) { RemoteCovers.load(url)?.let { Covers.dominantOf(it) } }
        } else null
    }
    return tint
}

@Composable
private fun rememberTrackTint(t: AudioFile): Int? {
    if (t.cover.isEmpty()) return rememberCoverTint(t.albumId)
    return rememberCoverUrlTint(t.cover)
}
