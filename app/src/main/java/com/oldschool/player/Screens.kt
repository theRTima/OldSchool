package com.oldschool.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oldschool.engine.Album
import com.oldschool.engine.AudioFile
import com.oldschool.engine.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AlbumsScreen(
    onOpen: (String) -> Unit,
    onTracks: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onPlaylists: () -> Unit
) {
    val context = LocalContext.current
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var view by remember { mutableStateOf(Settings.view(context)) }
    var cols by remember { mutableStateOf(Settings.gridCols(context)) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        albums = withContext(Dispatchers.IO) { Library.albums(context) }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Albums (${albums.size})",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                view = if (view == Settings.VIEW_GRID) Settings.VIEW_LIST else Settings.VIEW_GRID
                Settings.setView(context, view)
                cols = Settings.gridCols(context)
            }) {
                Text(if (view == Settings.VIEW_GRID) "List" else "Grid")
            }
            TextButton(onClick = onSearch) { Text("Search") }
            Box {
                TextButton(onClick = { menu = true }) { Text("Menu") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("All tracks") },
                        onClick = { menu = false; onTracks() }
                    )
                    DropdownMenuItem(
                        text = { Text("Playlists") },
                        onClick = { menu = false; onPlaylists() }
                    )
                    if (PlayerState.queueSize > 0) {
                        DropdownMenuItem(
                            text = { Text("Clear queue (${PlayerState.queueSize})") },
                            onClick = {
                                menu = false
                                PlayerService.instance?.clearQueue()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Settings") },
                        onClick = { menu = false; onSettings() }
                    )
                }
            }
        }
        if (view == Settings.VIEW_GRID) {
            LazyVerticalGrid(columns = GridCells.Fixed(cols), modifier = Modifier.fillMaxSize()) {
                gridItems(albums, key = { it.path }) { a ->
                    Column(
                        Modifier
                            .padding(6.dp)
                            .clickable { onOpen(a.path) }
                    ) {
                        Cover(a.coverId, Modifier.fillMaxWidth().aspectRatio(1f))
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
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Cover(a.coverId, Modifier.size(56.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                a.artist,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            "${a.tracks.size}",
                            style = MaterialTheme.typography.bodySmall,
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
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Cover(a.coverId, Modifier.size(88.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row {
                    Text(a.artist, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (a.year.isNotEmpty()) {
                        Text("  ${a.year}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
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

@Composable
fun TracksScreen() {
    val context = LocalContext.current
    var all by remember { mutableStateOf<List<AudioFile>>(emptyList()) }
    var sort by remember { mutableStateOf(Settings.trackSort(context)) }
    val names = listOf("Title", "Artist", "Album", "Length")
    LaunchedEffect(Unit) {
        all = withContext(Dispatchers.IO) { Library.tracks(context) }
    }
    val sorted = remember(all, sort) { Library.sortedBy(all, sort) }
    Column(Modifier.fillMaxSize()) {
        Text(
            "Sort: ${names.getOrElse(sort) { "Title" }}  (tap to change)",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    sort = (sort + 1) % 4
                    Settings.setTrackSort(context, sort)
                }
                .padding(16.dp)
        )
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

@Composable
fun SearchScreen() {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var all by remember { mutableStateOf<List<AudioFile>>(emptyList()) }
    LaunchedEffect(Unit) {
        all = withContext(Dispatchers.IO) { Library.tracks(context) }
    }
    val results = remember(all, query) { Library.search(all, query) }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            singleLine = true,
            label = { Text("Search title, artist, album") }
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(results, key = { it.id }) { t ->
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
                onClick = {
                    PlayerService.command(context, PlayerService.ACTION_ENQUEUE, path = t.path, next = true)
                    open = false
                }
            )
            DropdownMenuItem(
                text = { Text("Add to queue") },
                onClick = {
                    PlayerService.command(context, PlayerService.ACTION_ENQUEUE, path = t.path)
                    open = false
                }
            )
            DropdownMenuItem(
                text = { Text("Add to playlist") },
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
        Text(
            "Playlists",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(16.dp)
        )
        if (items.value.isEmpty()) {
            Text(
                "Long-press a track to add it to a playlist",
                style = MaterialTheme.typography.bodySmall,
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
                    Text(p.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${p.paths.size}", style = MaterialTheme.typography.bodySmall)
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
            Text("${tracks.size}", style = MaterialTheme.typography.bodySmall)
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
fun SettingsScreen() {
    val context = LocalContext.current
    var view by remember { mutableStateOf(Settings.view(context)) }
    var cols by remember { mutableStateOf(Settings.gridCols(context)) }
    var lock by remember { mutableStateOf(Settings.lockScreen(context)) }
    var shuffle by remember { mutableStateOf(Settings.shuffle(context)) }
    var repeat by remember { mutableStateOf(Settings.repeat(context)) }
    var volSkip by remember { mutableStateOf(Settings.volumeSkip(context)) }
    var keepAlive by remember { mutableStateOf(Settings.keepAlive(context)) }
    val repeatNames = listOf("Off", "All", "One")

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)

        SectionTitle("Album view")
        Row {
            RadioButton(selected = view == Settings.VIEW_LIST, onClick = {
                view = Settings.VIEW_LIST
                Settings.setView(context, view)
            })
            Text("List", Modifier.padding(top = 14.dp))
            Spacer(Modifier.width(12.dp))
            RadioButton(selected = view == Settings.VIEW_GRID, onClick = {
                view = Settings.VIEW_GRID
                Settings.setView(context, view)
            })
            Text("Grid", Modifier.padding(top = 14.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Covers per row")
            Spacer(Modifier.width(12.dp))
            for (n in 2..4) {
                RadioButton(selected = cols == n, onClick = {
                    cols = n
                    Settings.setGridCols(context, n)
                })
                Text("$n", Modifier.padding(top = 14.dp))
            }
        }

        SectionTitle("Lock screen")
        SwitchRow("Show player on the lock screen", lock) {
            lock = it
            Settings.setLockScreen(context, it)
        }

        SectionTitle("Playback")
        SwitchRow("Shuffle album", shuffle) {
            shuffle = it
            Settings.setShuffle(context, it)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Repeat")
            Spacer(Modifier.width(8.dp))
            for (m in 0..2) {
                RadioButton(selected = repeat == m, onClick = {
                    repeat = m
                    Settings.setRepeat(context, m)
                })
                Text(repeatNames[m], Modifier.padding(top = 14.dp))
            }
        }
        SwitchRow("Volume buttons change track", volSkip) {
            volSkip = it
            Settings.setVolumeSkip(context, it)
        }
        SwitchRow("Keep audio output alive (no pop between tracks)", keepAlive) {
            keepAlive = it
            Settings.setKeepAlive(context, it)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Switch(checked = checked, onCheckedChange = onChange)
        Spacer(Modifier.width(12.dp))
        Text(text)
    }
}

@Composable
fun NowPlayingScreen() {
    val context = LocalContext.current
    val t = PlayerState.track
    var drag by remember { mutableStateOf<Float?>(null) }
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (t == null) {
            Text("Nothing playing")
            return
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Cover(t.albumId, Modifier.fillMaxHeight().aspectRatio(1f))
        }
        Spacer(Modifier.height(8.dp))
        Text(t.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(t.artist, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        val dur = PlayerState.duration.coerceAtLeast(1)
        Slider(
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
            Text(formatDuration(PlayerState.position.toLong().toInt().toLong()))
            Spacer(Modifier.weight(1f))
            Text(formatDuration(PlayerState.duration.toLong()))
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { PlayerService.command(context, PlayerService.ACTION_PREV) }) { Text("Prev") }
            Button(onClick = { PlayerService.command(context, PlayerService.ACTION_TOGGLE) }) {
                Text(if (PlayerState.playing) "Pause" else "Play")
            }
            TextButton(onClick = { PlayerService.command(context, PlayerService.ACTION_NEXT) }) { Text("Next") }
        }
    }
}
