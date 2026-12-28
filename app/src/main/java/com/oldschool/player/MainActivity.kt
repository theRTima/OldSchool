package com.oldschool.player

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.oldschool.engine.AudioFile
import com.oldschool.engine.Covers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val dpHandler = Handler(Looper.getMainLooper())
    private var dpPressed = false
    private var dpUp = false
    private var dpRepeating = false
    private var dpTapPending = false
    private var dpTapUp = false
    private var dpTapAt = 0L
    private val dpTapRun = Runnable {
        if (dpTapPending) {
            dpTapPending = false
            stepVolume(dpTapUp)
        }
    }

    override fun onResume() {
        super.onResume()
        Dac.refresh(this)
        PlayerService.instance?.refreshNotification()
        Widgets.updateAll(this)
    }

    override fun onPause() {
        super.onPause()
        flushPendingStep()
        dpPressed = false
        dpRepeating = false
    }

    override fun onDestroy() {
        dpHandler.removeCallbacks(dpTapRun)
        super.onDestroy()
    }

    private fun gestureActive(): Boolean {
        val svc = PlayerService.instance ?: return false
        return svc.doubleGestureActive()
    }

    private fun stepVolume(up: Boolean) {
        val am = getSystemService(AudioManager::class.java) ?: return
        try {
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
        } catch (e: Exception) {
        }
    }

    private fun flushPendingStep() {
        dpHandler.removeCallbacks(dpTapRun)
        if (dpTapPending) {
            dpTapPending = false
            stepVolume(dpTapUp)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isVolume = code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN
        if (isVolume && Dac.present) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                PlayerService.adjustGain(if (code == KeyEvent.KEYCODE_VOLUME_UP) 1 else -1)
            }
            return true
        }
        if (!isVolume || !gestureActive()) {
            if (isVolume && dpPressed) {
                flushPendingStep()
                dpPressed = false
                dpRepeating = false
            }
            return super.dispatchKeyEvent(event)
        }
        val up = code == KeyEvent.KEYCODE_VOLUME_UP
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) {
                    dpPressed = true
                    dpUp = up
                    dpRepeating = false
                } else {
                    if (!dpRepeating) {
                        dpRepeating = true
                        flushPendingStep()
                        stepVolume(up)
                    }
                    stepVolume(up)
                }
                return true
            }
            KeyEvent.ACTION_UP -> {
                if (dpPressed && !dpRepeating) {
                    val now = SystemClock.uptimeMillis()
                    if (dpTapPending && dpTapUp == up && now - dpTapAt in MIN_GAP_MS..DOUBLE_WINDOW_MS) {
                        dpHandler.removeCallbacks(dpTapRun)
                        dpTapPending = false
                        val svc = PlayerService.instance
                        if (svc != null) {
                            if (up) svc.next() else svc.prevTrack()
                        }
                    } else {
                        flushPendingStep()
                        dpTapPending = true
                        dpTapUp = up
                        dpTapAt = now
                        dpHandler.removeCallbacks(dpTapRun)
                        dpHandler.postDelayed(dpTapRun, DOUBLE_WINDOW_MS)
                    }
                }
                dpPressed = false
                dpRepeating = false
                return true
            }
            else -> return true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Theme.mode = Settings.theme(this)
        Theme.accent = Settings.accent(this)
        Theme.customAccent = Settings.accentCustom(this)
        Settings.topBarBottomState = Settings.topBarBottom(this)
        com.oldschool.engine.Library.applyFolders(Settings.folders(this))
        setContent {
            val view = LocalView.current
            val light = Theme.mode == Theme.LIGHT
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = light
                controller.isAppearanceLightNavigationBars = light
            }
            MaterialTheme(colorScheme = Theme.scheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    App()
                }
            }
        }
    }

    companion object {
        private const val DOUBLE_WINDOW_MS = 350L
        private const val MIN_GAP_MS = 15L
    }
}

sealed interface Screen {
    data object Albums : Screen
    data class AlbumDetail(val path: String) : Screen
    data object Search : Screen
    data object Settings : Screen
    data object Dsp : Screen
    data object NowPlaying : Screen
    data object Playlists : Screen
    data object Servers : Screen
    data class PlaylistDetail(val id: String) : Screen
}

private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

private fun requiredPermissions(): Array<String> {
    val list = ArrayList<String>()
    list.add(audioPermission())
    if (Build.VERSION.SDK_INT >= 33) {
        list.add(Manifest.permission.READ_MEDIA_IMAGES)
        list.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    return list.toTypedArray()
}

private fun hasPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED

@Composable
fun App() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasPermission(context)) }
    var notificationsGranted by remember { mutableStateOf(Settings.notificationPermissionGranted(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasPermission(context)
        val nowGranted = Settings.notificationPermissionGranted(context)
        if (nowGranted != notificationsGranted) {
            notificationsGranted = nowGranted
            PlayerService.instance?.refreshNotification()
        }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        notificationsGranted = ok
        PlayerService.instance?.refreshNotification()
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(requiredPermissions())
        else if (Build.VERSION.SDK_INT >= 33 && !notificationsGranted) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    if (!granted) {
        Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("OldSchool needs access to your music")
                Spacer(Modifier.height(12.dp))
                Button(onClick = { launcher.launch(requiredPermissions()) }) { Text("Allow") }
            }
        }
        return
    }
    val stack = remember { mutableStateListOf<Screen>(Screen.Albums) }
    var rootTab by remember { mutableStateOf(0) }
    BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }
    LaunchedEffect(Unit) {
        if (PlayerService.instance == null && Settings.hasSession(context)) {
            PlayerService.command(context, PlayerService.ACTION_RESTORE)
        }
    }
    val current = stack.last()
    val showBar = current == Screen.Albums || current == Screen.Servers
    val barCurrent = if (current == Screen.Servers) Settings.BAR_SERVERS
        else if (rootTab == 0) Settings.BAR_ALBUMS else Settings.BAR_TRACKS
    val bar: @Composable () -> Unit = {
        AppTopBar(
            current = barCurrent,
            onAlbums = {
                rootTab = 0
                if (current == Screen.Servers) {
                    stack.clear()
                    stack.add(Screen.Albums)
                }
            },
            onTracks = {
                rootTab = 1
                if (current == Screen.Servers) {
                    stack.clear()
                    stack.add(Screen.Albums)
                }
            },
            onSearch = { stack.add(Screen.Search) },
            onPlaylists = { stack.add(Screen.Playlists) },
            onServers = { if (current != Screen.Servers) stack.add(Screen.Servers) },
            onSettings = { stack.add(Screen.Settings) }
        )
    }
    val barAtBottom = Settings.topBarBottomState
    val noticeBottom = 12.dp +
        (if (current != Screen.NowPlaying) 64.dp else 0.dp) +
        (if (showBar && barAtBottom) 48.dp else 0.dp)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            if (showBar && !barAtBottom) bar()
            Box(Modifier.weight(1f)) {
                when (val s = stack.last()) {
                    Screen.Albums -> AlbumsScreen(
                        tab = rootTab,
                        onOpen = { stack.add(Screen.AlbumDetail(it)) }
                    )
                    is Screen.AlbumDetail -> AlbumScreen(s.path)
                    Screen.Search -> SearchScreen()
                    Screen.Settings -> SettingsScreen(onOpenDsp = { stack.add(Screen.Dsp) })
                    Screen.Dsp -> DspScreen()
                    Screen.NowPlaying -> NowPlayingScreen()
                    Screen.Servers -> ServersScreen()
                    Screen.Playlists -> PlaylistsScreen(onOpen = { stack.add(Screen.PlaylistDetail(it)) })
                    is Screen.PlaylistDetail -> PlaylistScreen(s.id)
                }
            }
            if (stack.last() != Screen.NowPlaying) {
                MiniPlayer(onOpen = { stack.add(Screen.NowPlaying) })
            }
            if (showBar && barAtBottom) bar()
        }
        NoticeHost(
            Modifier
                .align(Alignment.BottomCenter)
                .imePadding()
                .navigationBarsPadding()
                .padding(start = 8.dp, end = 8.dp, bottom = noticeBottom)
        )
    }
}

@Composable
fun Cover(albumId: Long, modifier: Modifier = Modifier, sizePx: Int = 256) {
    val context = LocalContext.current
    var bmp by remember(albumId, sizePx) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(albumId, sizePx) {
        bmp = withContext(Dispatchers.IO) { Covers.load(context, albumId, sizePx) }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF222222)),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) {
            Image(
                bitmap = b.asImageBitmap(),
                contentDescription = "Cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun TrackCover(track: AudioFile, modifier: Modifier = Modifier, sizePx: Int = 256) {
    if (track.cover.isNotEmpty()) {
        RemoteCover(track.cover, modifier)
    } else {
        Cover(track.albumId, modifier, sizePx)
    }
}

@Composable
fun TrackRow(track: AudioFile, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val rowModifier = if (onLongClick != null) {
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    }
    Row(
        rowModifier.padding(horizontal = 16.dp, vertical = 10.dp),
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
                text = track.artist.ifEmpty { "Unknown artist" },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(formatDuration(track.duration), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun MiniPlayer(onOpen: () -> Unit) {
    val track = PlayerState.track ?: return
    val context = LocalContext.current
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackCover(track, Modifier.size(40.dp), 128)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { PlayerService.command(context, PlayerService.ACTION_TOGGLE) }) {
                Icon(
                    painter = painterResource(if (PlayerState.playing) R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = "Play or pause",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
