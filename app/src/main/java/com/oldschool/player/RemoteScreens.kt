package com.oldschool.player

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.Context
import androidx.activity.compose.BackHandler
import java.io.File
import com.oldschool.engine.Covers
import kotlinx.coroutines.delay

private object ServersUi {
    var tab by mutableStateOf(0)
}

private fun subsonicCacheFile(context: Context, name: String): File {
    val d = File(context.filesDir, "subsonic_cache")
    if (!d.exists()) d.mkdirs()
    return File(d, name)
}

private fun albumsCacheFile(context: Context, server: Server): File =
    subsonicCacheFile(context, "albums_" + hashName(server.url))

private fun tracksCacheFile(context: Context, album: RemoteAlbum): File =
    subsonicCacheFile(context, "tracks_" + hashName(album.id))

private fun loadAlbumsDisk(file: File): List<RemoteAlbum> {
    if (!file.exists()) return emptyList()
    return try {
        albumsFromJson(file.readText())
    } catch (e: Exception) {
        emptyList()
    }
}

private fun loadTracksDisk(file: File): List<RemoteTrack> {
    if (!file.exists()) return emptyList()
    return try {
        tracksFromJson(file.readText())
    } catch (e: Exception) {
        emptyList()
    }
}

private object SubsonicSession {
    var server by mutableStateOf<Server?>(null)
    var album by mutableStateOf<RemoteAlbum?>(null)
    var albums by mutableStateOf<List<RemoteAlbum>?>(null)
    var tracks by mutableStateOf<List<RemoteTrack>?>(null)

    fun closeServer() {
        server = null
        album = null
        albums = null
        tracks = null
    }
}

@Composable
fun ServersScreen() {
    val tab = ServersUi.tab
    Column(Modifier.fillMaxSize()) {
        androidx.compose.material3.PrimaryTabRow(selectedTabIndex = tab) {
            androidx.compose.material3.Tab(selected = tab == 0, onClick = { ServersUi.tab = 0 }, text = { Text("Subsonic") })
            androidx.compose.material3.Tab(selected = tab == 1, onClick = { ServersUi.tab = 1 }, text = { Text("MPD") })
        }
        if (tab == 0) SubsonicServersTab() else MpdTab()
    }
}

@Composable
private fun SubsonicServersTab() {
    val context = LocalContext.current
    var servers by remember { mutableStateOf(Servers.all(context)) }
    var adding by remember { mutableStateOf(servers.isEmpty() && SubsonicSession.server == null) }

    val album = SubsonicSession.album
    val server = SubsonicSession.server
    if (album != null && server != null) {
        BackHandler {
            SubsonicSession.album = null
            SubsonicSession.tracks = null
        }
        RemoteAlbumTracks(Subsonic(server), server, album) {
            SubsonicSession.album = null
            SubsonicSession.tracks = null
        }
        return
    }
    if (server != null) {
        BackHandler { SubsonicSession.closeServer() }
        RemoteAlbums(
            Subsonic(server),
            server,
            onOpen = { a ->
                SubsonicSession.album = a
                SubsonicSession.tracks = null
            },
            onBack = { SubsonicSession.closeServer() }
        )
        return
    }
    if (adding) {
        if (servers.isNotEmpty()) {
            BackHandler { adding = false }
        }
        ServerForm(
            onCancel = { if (servers.isNotEmpty()) adding = false },
            onSaved = { s ->
                servers = servers + s
                Servers.save(context, servers)
                try {
                    val u = java.net.URI(s.url)
                    val hp = u.host ?: s.url
                    val pp = if (u.port > 0) u.port else 4533
                    ConnectionHistory.add(context, ConnectionEntry("subsonic", s.name, hp, pp, s.url, s.user))
                } catch (e: Exception) {
                }
                adding = false
            }
        )
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_servers),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(12.dp))
            Text("Servers", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = { servers = Servers.all(context) }) {
                Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh")
            }
            IconButton(onClick = { adding = true }) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = "Add server")
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(servers) { s ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            SubsonicSession.closeServer()
                            SubsonicSession.server = s
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name.ifEmpty { s.url }, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            s.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = {
                        servers = servers - s
                        Servers.save(context, servers)
                        if (servers.isEmpty()) adding = true
                    }) {
                        Icon(painterResource(R.drawable.ic_delete), contentDescription = "Remove server")
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerForm(onCancel: () -> Unit, onSaved: (Server) -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    val password = rememberTextFieldState()
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<String>?>(null) }
    var history by remember { mutableStateOf(ConnectionHistory.all(context).filter { it.kind == "subsonic" }) }
    val scope = rememberCoroutineScope()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Add music server", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            "Subsonic-compatible server (Navidrome, Gonic, Airsonic, Subsonic)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Button(
            enabled = !scanning,
            onClick = {
                scanning = true
                found = null
                scope.launch {
                    val list = Discovery.scan("subsonic")
                    found = list.map { "http://${it.host}:${it.port}" }
                    scanning = false
                    if (list.isNotEmpty()) url = "http://${list[0].host}:${list[0].port}"
                }
            }
        ) { Text(if (scanning) "Scanning network…" else "Find servers on network") }
        found?.let { list ->
            Spacer(Modifier.height(8.dp))
            if (list.isEmpty()) {
                Text(
                    "No Subsonic servers found on this network",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Found on network — tap to use",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                for (f in list) {
                    FoundRow(f, "Subsonic server", R.drawable.ic_servers) { url = f }
                }
            }
        }
        if (history.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Recent",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            for (e in history) {
                FoundRow(
                    e.name.ifEmpty { e.url },
                    e.url + if (e.user.isNotEmpty()) "  ·  " + e.user else "",
                    R.drawable.ic_servers,
                    onRemove = {
                        ConnectionHistory.remove(context, e)
                        history = ConnectionHistory.all(context).filter { it.kind == "subsonic" }
                    }
                ) {
                    name = e.name
                    url = e.url
                    user = e.user
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Server URL") },
            placeholder = { Text("http://192.168.1.10:4533") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = user,
            onValueChange = { user = it },
            label = { Text("User") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedSecureTextField(
            state = password,
            label = { Text("Password") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                enabled = !busy && url.isNotBlank(),
                onClick = {
                    busy = true
                    status = "Connecting…"
                    scope.launch {
                        val s = Server(name.ifBlank { url }, url.trim(), user, password.text.toString())
                        val err = withContext(Dispatchers.IO) { Subsonic(s).pingError() }
                        busy = false
                        if (err == null) {
                            onSaved(s)
                        } else {
                            val msg = "Can't reach the server: $err"
                            status = msg
                            Notices.show(msg, key = "serverform:" + s.url)
                        }
                    }
                }
            ) { Text("Test & save") }
            if (status.isNotEmpty() || url.isBlank()) {
                Button(onClick = onCancel) { Text("Cancel") }
            }
        }
        if (status.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RemoteAlbums(
    client: Subsonic,
    server: Server,
    onOpen: (RemoteAlbum) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val albums = SubsonicSession.albums
    var error by remember { mutableStateOf("") }
    var reload by remember { mutableStateOf(0) }
    var view by remember { mutableStateOf(Settings.serverView(context)) }
    LaunchedEffect(server, reload) {
        if (SubsonicSession.albums == null) {
            try {
                // Show cached albums right away, then refresh from the server so an
                // unreachable server is reported even when the page was opened before.
                val cached = withContext(Dispatchers.IO) {
                    loadAlbumsDisk(albumsCacheFile(context, server))
                }
                if (cached.isNotEmpty()) SubsonicSession.albums = cached
                val fresh = withContext(Dispatchers.IO) {
                    val file = albumsCacheFile(context, server)
                    val list = client.albums()
                    try {
                        file.writeText(albumsToJson(list))
                    } catch (e: Exception) {
                    }
                    list
                }
                SubsonicSession.albums = fresh
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Failed to load"
                Notices.show("Can't load albums from " + server.name.ifEmpty { server.url } + ": " + msg)
                if (SubsonicSession.albums == null) {
                    error = msg
                    SubsonicSession.albums = emptyList()
                }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Text(
                server.name.ifEmpty { server.url },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                view = if (view == Settings.VIEW_GRID) Settings.VIEW_LIST else Settings.VIEW_GRID
                Settings.setServerView(context, view)
            }) {
                Icon(
                    painterResource(if (view == Settings.VIEW_GRID) R.drawable.ic_list else R.drawable.ic_grid),
                    contentDescription = if (view == Settings.VIEW_GRID) "List view" else "Grid view"
                )
            }
            IconButton(onClick = {
                SubsonicSession.albums = null
                error = ""
                try {
                    albumsCacheFile(context, server).delete()
                } catch (e: Exception) {
                }
                reload++
            }) {
                Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh")
            }
        }
        val list = albums
        if (list == null) {
            Text("Loading…", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
            return@Column
        }
        if (error.isNotEmpty()) {
            Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }
        if (view == Settings.VIEW_GRID) {
            LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                gridItems(list, key = { it.id }) { a ->
                    Column(
                        Modifier
                            .padding(6.dp)
                            .clickable { onOpen(a) }
                    ) {
                        if (a.coverId.isNotEmpty()) {
                            RemoteCover(client.coverUrl(a.coverId, 384), Modifier.fillMaxWidth().aspectRatio(1f))
                        } else {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                        }
                        Text(
                            a.name,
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
                items(list) { a ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(a) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (a.coverId.isNotEmpty()) {
                            RemoteCover(client.coverUrl(a.coverId, 256), Modifier.size(56.dp))
                        } else {
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                a.artist,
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
}

@Composable
private fun rememberRemoteCoverTint(url: String): Int? {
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
private fun RemoteAlbumTracks(client: Subsonic, server: Server, album: RemoteAlbum, onBack: () -> Unit) {
    val context = LocalContext.current
    val tracks = SubsonicSession.tracks
    var error by remember { mutableStateOf("") }
    var reload by remember { mutableStateOf(0) }
    var downloadAsk by remember { mutableStateOf<RemoteTrack?>(null) }
    LaunchedEffect(album, reload) {
        if (SubsonicSession.tracks == null) {
            try {
                val cached = withContext(Dispatchers.IO) {
                    loadTracksDisk(tracksCacheFile(context, album))
                }
                if (cached.isNotEmpty()) SubsonicSession.tracks = cached
                val fresh = withContext(Dispatchers.IO) {
                    val file = tracksCacheFile(context, album)
                    val list = client.album(album.id)
                    try {
                        file.writeText(tracksToJson(list))
                    } catch (e: Exception) {
                    }
                    list
                }
                SubsonicSession.tracks = fresh
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Failed to load"
                Notices.show("Can't load tracks of " + album.name.ifEmpty { album.id } + ": " + msg)
                if (SubsonicSession.tracks == null) {
                    error = msg
                    SubsonicSession.tracks = emptyList()
                }
            }
        }
    }
    val coverUrl = if (album.coverId.isNotEmpty()) client.coverUrl(album.coverId, 512) else ""
    val tint = rememberRemoteCoverTint(coverUrl)
    MaterialTheme(colorScheme = tint?.let { Theme.coverScheme(it) } ?: Theme.scheme()) {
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
                    .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                }
                if (album.coverId.isNotEmpty()) {
                    RemoteCover(client.coverUrl(album.coverId, 256), Modifier.size(56.dp))
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(album.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        album.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val allTracks = tracks
                val albumDone = allTracks != null && allTracks.isNotEmpty() && allTracks.all { Downloads.downloaded[it.id] == true }
                if (allTracks != null && allTracks.isNotEmpty() && !albumDone) {
                    IconButton(onClick = { Downloads.downloadAlbum(context, client, album, allTracks) }) {
                        Icon(painterResource(R.drawable.ic_download), contentDescription = "Download album")
                    }
                }
                IconButton(onClick = {
                    SubsonicSession.tracks = null
                    error = ""
                    try {
                        tracksCacheFile(context, album).delete()
                    } catch (e: Exception) {
                    }
                    reload++
                }) {
                    Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh")
                }
            }
            val list = tracks
            if (list == null) {
                Text("Loading…", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                return@Column
            }
            if (error.isNotEmpty()) {
                Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            }
            val streamQuality = Settings.streamQuality(context)
            val files = remember(list, streamQuality) { client.audioFiles(album, list, streamQuality) }
            LaunchedEffect(list, Settings.downloadQuality(context)) { Downloads.checkDownloaded(context, album, list) }
            LazyColumn(Modifier.fillMaxSize()) {
                items(list) { t ->
                    val i = list.indexOf(t)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    if (files.isNotEmpty()) PlayerService.playRemote(context, files, i)
                                },
                                onLongClick = { downloadAsk = t }
                            )
                            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                formatDuration(t.durationMs) + if (t.suffix.isNotEmpty()) "  ·  " + t.suffix.uppercase() else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val pct = Downloads.progress[t.id]
                        if (pct != null) {
                            Text(
                                pct.toString() + "%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else if (Downloads.downloaded[t.id] != true) {
                            IconButton(onClick = { Downloads.downloadTrack(context, client, album, t) }) {
                                Icon(
                                    painterResource(R.drawable.ic_download),
                                    contentDescription = "Download track",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            val ask = downloadAsk
            if (ask != null) {
                AlertDialog(
                    onDismissRequest = { downloadAsk = null },
                    title = { Text(ask.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    text = { Text("Download this track?") },
                    confirmButton = {
                        TextButton(onClick = {
                            downloadAsk = null
                            Downloads.downloadTrack(context, client, album, ask)
                        }) { Text("Download") }
                    },
                    dismissButton = {
                        TextButton(onClick = { downloadAsk = null }) { Text("Cancel") }
                    }
                )
            }
        }
    }
}

@Composable
fun RemoteCover(url: String, modifier: Modifier = Modifier) {
    var bmp by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url) {
        bmp = withContext(Dispatchers.IO) { RemoteCovers.load(url) }
    }
    Surface(
        modifier = modifier.clip(RoundedCornerShape(12.dp)),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        val b = bmp
        if (b != null) {
            Image(
                bitmap = b.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun FoundRow(
    title: String,
    subtitle: String,
    icon: Int,
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
            if (onRemove != null) {
                IconButton(onClick = onRemove) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = "Remove from history")
                }
            } else {
                Icon(
                    painterResource(R.drawable.ic_arrow_back),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(180f)
                )
            }
        }
    }
}

@Composable
private fun MpdTab() {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var host by remember { mutableStateOf(prefs.getString("mpd_host", "") ?: "") }
    var port by remember { mutableStateOf(prefs.getInt("mpd_port", Discovery.MPD_PORT).toString()) }
    var busy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<FoundServer>?>(null) }
    var history by remember { mutableStateOf(ConnectionHistory.all(context).filter { it.kind == "mpd" }) }
    var dragVol by remember { mutableStateOf<Float?>(null) }
    var view by remember { mutableStateOf(Settings.serverView(context)) }
    val scope = rememberCoroutineScope()
    val connected = MpdSession.connected
    val status = MpdSession.status
    val song = MpdSession.song
    val error = MpdSession.error

    fun connectTo(h: String, p: Int) {
        busy = true
        MpdSession.error = ""
        scope.launch {
            val ok = withContext(Dispatchers.IO) { MpdSession.connect(h.trim(), p) }
            busy = false
            if (ok) {
                prefs.edit().putString("mpd_host", h.trim()).putInt("mpd_port", p).apply()
                ConnectionHistory.add(context, ConnectionEntry("mpd", h.trim(), h.trim(), p, "", ""))
                history = ConnectionHistory.all(context).filter { it.kind == "mpd" }
                withContext(Dispatchers.IO) {
                    try {
                        MpdSession.refresh()
                        MpdSession.loadDir("")
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Notices.show("MPD: " + (e.message ?: "Failed to load library"))
                    }
                }
            } else {
                val msg = "Can't connect to ${h.trim()}:$p"
                MpdSession.error = msg
                Notices.show(msg)
            }
        }
    }

    fun run(action: () -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    action()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = e.message ?: "Command failed"
                    MpdSession.error = msg
                    Notices.show("MPD: " + msg)
                }
            }
        }
    }

    fun openDir(path: String) {
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    MpdSession.loadDir(path)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = e.message ?: "Failed to list"
                    MpdSession.error = msg
                    Notices.show("MPD: " + msg)
                }
            }
        }
    }

    if (!connected) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text("MPD remote", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "Controls a Music Player Daemon on your computer — playback stays on that computer.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text("Host") },
                placeholder = { Text("192.168.1.10") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = port,
                onValueChange = { port = it },
                label = { Text("Port") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    enabled = !busy && host.isNotBlank(),
                    onClick = { connectTo(host, port.toIntOrNull() ?: Discovery.MPD_PORT) }
                ) { Text("Connect") }
                Button(
                    enabled = !scanning,
                    onClick = {
                        scanning = true
                        found = null
                        scope.launch {
                            val list = Discovery.scan("mpd")
                            found = list
                            scanning = false
                        }
                    }
                ) { Text(if (scanning) "Scanning network…" else "Find on network") }
            }
            if (error.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            found?.let { list ->
                Spacer(Modifier.height(10.dp))
                if (list.isEmpty()) {
                    Text(
                        "No MPD servers found on this network",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "Found on network — tap to connect",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    for (f in list) {
                        FoundRow("${f.host}:${f.port}", "MPD server", R.drawable.ic_servers) {
                            host = f.host
                            port = f.port.toString()
                            connectTo(f.host, f.port)
                        }
                    }
                }
            }
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Recent",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                for (e in history) {
                    FoundRow(
                        "${e.host}:${e.port}",
                        "MPD server",
                        R.drawable.ic_servers,
                        onRemove = {
                            ConnectionHistory.remove(context, e)
                            history = ConnectionHistory.all(context).filter { it.kind == "mpd" }
                        }
                    ) {
                        host = e.host
                        port = e.port.toString()
                        connectTo(e.host, e.port)
                    }
                }
            }
        }
        return
    }

    BackHandler(enabled = MpdSession.dir.isNotEmpty()) {
        openDir(MpdSession.dir.substringBeforeLast('/', ""))
    }

    LaunchedEffect(connected) {
        while (MpdSession.connected) {
            try {
                withContext(Dispatchers.IO) { MpdSession.refresh() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                MpdSession.error = "Connection lost"
                Notices.show("Connection lost")
                MpdSession.disconnect()
            }
            delay(1000)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val curFile = song["file"] ?: ""
            if (curFile.isNotEmpty()) {
                MpdCover(curFile, false, Modifier.size(52.dp))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                val title = song["Title"]?.takeIf { it.isNotBlank() }
                    ?: song["file"]?.substringAfterLast('/')
                    ?: "Nothing playing"
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val artist = song["Artist"] ?: ""
                val state = status["state"] ?: "stop"
                val elapsed = status["elapsed"]?.toDoubleOrNull()?.toInt() ?: 0
                val duration = status["duration"]?.toDoubleOrNull()?.toInt() ?: (song["Time"]?.toIntOrNull() ?: 0)
                val line = listOf(
                    artist,
                    state,
                    formatDuration(elapsed * 1000L) + " / " + formatDuration(duration * 1000L)
                )
                    .filter { it.isNotEmpty() }
                    .joinToString("  ·  ")
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "MPD " + MpdSession.host + ":" + MpdSession.port,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = {
                view = if (view == Settings.VIEW_GRID) Settings.VIEW_LIST else Settings.VIEW_GRID
                Settings.setServerView(context, view)
            }) {
                Icon(
                    painterResource(if (view == Settings.VIEW_GRID) R.drawable.ic_list else R.drawable.ic_grid),
                    contentDescription = if (view == Settings.VIEW_GRID) "List view" else "Grid view"
                )
            }
            IconButton(onClick = {
                run {
                    MpdCovers.clear()
                    MpdSession.invalidateDirs()
                    MpdSession.refresh()
                    MpdSession.loadDir(MpdSession.dir)
                }
            }) {
                Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh")
            }
            IconButton(onClick = { MpdSession.disconnect() }) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Disconnect")
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { run { MpdSession.client?.previous() } }) {
                Icon(painterResource(R.drawable.ic_skip_previous), contentDescription = "Previous", modifier = Modifier.size(32.dp))
            }
            IconButton(onClick = {
                val state = status["state"]
                run {
                    when (state) {
                        "play" -> MpdSession.client?.pause()
                        "pause" -> MpdSession.client?.resume()
                        else -> MpdSession.client?.play()
                    }
                }
            }) {
                Icon(
                    painterResource(if (status["state"] == "play") R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = if (status["state"] == "play") "Pause" else "Play",
                    modifier = Modifier.size(32.dp)
                )
            }
            IconButton(onClick = { run { MpdSession.client?.next() } }) {
                Icon(painterResource(R.drawable.ic_skip_next), contentDescription = "Next", modifier = Modifier.size(32.dp))
            }
            IconButton(onClick = { run { MpdSession.client?.stop() } }) {
                Icon(painterResource(R.drawable.ic_stop), contentDescription = "Stop", modifier = Modifier.size(32.dp))
            }
        }
        val volume = status["volume"]?.toIntOrNull() ?: -1
        if (volume >= 0) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painterResource(R.drawable.ic_volume),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                SmoothSlider(
                    value = (dragVol ?: volume.toFloat()).coerceIn(0f, 100f),
                    valueRange = 0f..100f,
                    onValueChange = { dragVol = it },
                    onValueChangeFinished = {
                        val v = dragVol
                        dragVol = null
                        if (v != null) run { MpdSession.client?.setVol(v.toInt()) }
                    },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${(dragVol ?: volume.toFloat()).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.width(40.dp)
                )
            }
        } else {
            Text(
                "Volume is controlled on the MPD machine",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        if (MpdSession.dir.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { openDir(MpdSession.dir.substringBeforeLast('/', "")) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painterResource(R.drawable.ic_arrow_back),
                    contentDescription = "Up",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text("..", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (view == Settings.VIEW_GRID) {
            LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                gridItems(MpdSession.entries, key = { it.path }) { e ->
                    Column(
                        Modifier
                            .padding(6.dp)
                            .clickable {
                                if (e.isDir) {
                                    openDir(e.path)
                                } else {
                                    run { MpdSession.client?.playUri(e.path) }
                                }
                            }
                    ) {
                        if (e.isDir) {
                            MpdCover(e.path, true, Modifier.fillMaxWidth().aspectRatio(1f))
                        } else {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_album),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Text(
                            e.name,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        if (!e.isDir && e.artist.isNotEmpty()) {
                            Text(
                                e.artist,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(MpdSession.entries) { e ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (e.isDir) {
                                    openDir(e.path)
                                } else {
                                    run { MpdSession.client?.playUri(e.path) }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (e.isDir) {
                            MpdCover(e.path, true, Modifier.size(44.dp))
                        } else {
                            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                Icon(
                                    painterResource(R.drawable.ic_album),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!e.isDir) {
                                val sub = listOf(e.artist, if (e.time > 0) formatDuration(e.time * 1000L) else "")
                                    .filter { it.isNotEmpty() }
                                    .joinToString("  ·  ")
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
        }
    }
}

@Composable
private fun MpdCover(uri: String, isDir: Boolean = false, modifier: Modifier = Modifier) {
    var bmp by remember(uri, isDir) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri, isDir) {
        bmp = withContext(Dispatchers.IO) {
            if (isDir) MpdCovers.loadDir(MpdSession.client, uri) else MpdCovers.loadFile(MpdSession.client, uri)
        }
    }
    val b = bmp
    if (b != null) {
        Image(
            bitmap = b.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(if (uri.contains('/')) R.drawable.ic_album else R.drawable.ic_folder),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
