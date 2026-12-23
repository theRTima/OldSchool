package com.oldschool.player

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.oldschool.engine.AudioFile
import com.oldschool.engine.Library
import com.oldschool.engine.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    OldSchoolApp()
                }
            }
        }
    }
}

private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
fun OldSchoolApp() {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(audioPermission())
    }
    if (!granted) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("OldSchool needs access to your music")
                Spacer(Modifier.height(12.dp))
                Button(onClick = { launcher.launch(audioPermission()) }) { Text("Allow") }
            }
        }
        return
    }
    LibraryScreen()
}

@Composable
private fun LibraryScreen() {
    val context = LocalContext.current
    var tracks by remember { mutableStateOf<List<AudioFile>>(emptyList()) }
    var current by remember { mutableStateOf<AudioFile?>(null) }
    var playing by remember { mutableStateOf(false) }
    val player = remember { Player() }

    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        player.listener = object : Player.Listener {
            override fun onTrackStarted(file: AudioFile, sampleRate: Int, channels: Int) {
                main.post {
                    current = file
                    playing = true
                }
            }

            override fun onTrackEnded(file: AudioFile) {
                main.post {
                    playing = false
                    val i = tracks.indexOfFirst { it.id == file.id }
                    if (i >= 0 && i + 1 < tracks.size) player.play(tracks[i + 1])
                }
            }

            override fun onError(file: AudioFile, message: String) {
                main.post { playing = false }
            }
        }
        onDispose { player.stop() }
    }

    LaunchedEffect(Unit) {
        tracks = withContext(Dispatchers.IO) { Library.tracks(context) }
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f)) {
            items(tracks, key = { it.id }) { t ->
                TrackRow(t, selected = t.id == current?.id, onClick = { player.play(t) })
            }
        }
        PlayerBar(
            current = current,
            playing = playing,
            onToggle = {
                if (playing) player.pause() else player.resume()
            }
        )
    }
}

@Composable
private fun TrackRow(track: AudioFile, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (selected) MaterialTheme.colorScheme.primary else Color.Unspecified
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = formatDuration(track.duration),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun PlayerBar(current: AudioFile?, playing: Boolean, onToggle: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = current?.title ?: "Nothing playing",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = current?.artist ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(onClick = onToggle, enabled = current != null) {
                Text(if (playing) "Pause" else "Play")
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val total = ms / 1000
    val minutes = total / 60
    val seconds = total % 60
    return "%d:%02d".format(minutes, seconds)
}
