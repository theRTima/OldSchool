package com.oldschool.player

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ServersScreen() {
    val context = LocalContext.current
    var servers by remember { mutableStateOf(Servers.all(context)) }
    var adding by remember { mutableStateOf(servers.isEmpty()) }
    var openServer by remember { mutableStateOf<Server?>(null) }
    var openAlbum by remember { mutableStateOf<RemoteAlbum?>(null) }

    val album = openAlbum
    val server = openServer
    if (album != null && server != null) {
        RemoteAlbumTracks(Subsonic(server), server, album) { openAlbum = null }
        return
    }
    if (server != null) {
        RemoteAlbums(Subsonic(server), server) { openAlbum = it }
        return
    }
    if (adding) {
        ServerForm(
            onCancel = { if (servers.isNotEmpty()) adding = false },
            onSaved = { s ->
                servers = servers + s
                Servers.save(context, servers)
                adding = false
            }
        )
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_servers),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(10.dp))
            Text("Servers", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = { adding = true }) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = "Add server")
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(servers) { s ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { openServer = s }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name.ifEmpty { s.url }, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            s.url,
                            style = MaterialTheme.typography.labelSmall,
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
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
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
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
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
                        val s = Server(name.ifBlank { url }, url.trim(), user, password)
                        val ok = withContext(Dispatchers.IO) { Subsonic(s).ping() }
                        busy = false
                        if (ok) {
                            onSaved(s)
                        } else {
                            status = "Can't reach the server. Check the URL and credentials."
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
private fun RemoteAlbums(client: Subsonic, server: Server, onOpen: (RemoteAlbum) -> Unit) {
    var albums by remember { mutableStateOf<List<RemoteAlbum>?>(null) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(server) {
        try {
            albums = withContext(Dispatchers.IO) { client.albums() }
        } catch (e: Exception) {
            error = e.message ?: "Failed to load"
            albums = emptyList()
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                server.name.ifEmpty { server.url },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        val list = albums
        if (list == null) {
            Text("Loading…", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
            return@Column
        }
        if (error.isNotEmpty()) {
            Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(list) { a ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(a) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (a.coverId.isNotEmpty()) {
                        RemoteCover(client.coverUrl(a.coverId, 256), Modifier.size(56.dp))
                    } else {
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        }
    }
}

@Composable
private fun RemoteAlbumTracks(client: Subsonic, server: Server, album: RemoteAlbum, onBack: () -> Unit) {
    val context = LocalContext.current
    var tracks by remember { mutableStateOf<List<RemoteTrack>?>(null) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(album) {
        try {
            tracks = withContext(Dispatchers.IO) { client.album(album.id) }
        } catch (e: Exception) {
            error = e.message ?: "Failed to load"
            tracks = emptyList()
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text(album.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    album.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
        val files = remember(list) { client.audioFiles(album, list) }
        LazyColumn(Modifier.fillMaxSize()) {
            items(list) { t ->
                val i = list.indexOf(t)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (files.isNotEmpty()) PlayerService.playRemote(context, files, i)
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            formatDuration(t.durationMs) + if (t.suffix.isNotEmpty()) "  ·  " + t.suffix.uppercase() else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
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
        modifier = modifier.clip(RoundedCornerShape(8.dp)),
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
