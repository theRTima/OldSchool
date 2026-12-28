package com.oldschool.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.VolumeProviderCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.core.content.ContextCompat
import com.oldschool.engine.AudioFile
import com.oldschool.engine.Covers
import com.oldschool.engine.KeepAlive
import com.oldschool.engine.Library
import com.oldschool.engine.Player
import kotlin.math.roundToInt

class PlayerService : Service() {

    companion object {
        fun updateDsp(ctx: android.content.Context) {
            val svc = instance ?: return
            svc.player.setDsp(Settings.dspSettings(ctx))
            svc.player.setReplayGain(Settings.rgConfig(ctx))
            svc.player.setOutputFormat(Settings.outputBits(ctx), Settings.dither(ctx))
            svc.publish()
        }

        fun updateDiag(ctx: android.content.Context) {
            val svc = instance ?: return
            svc.player.diagnostics = Settings.audioDiag(ctx) || (svc.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        }

        fun setVisualizer(on: Boolean) {
            instance?.player?.visualizerEnabled = on
        }

        fun spectrum(): FloatArray = instance?.player?.spectrum() ?: FloatArray(64)

        fun setGain(percent: Int) {
            val svc = instance ?: return
            svc.applyGain(percent)
            svc.remoteGain?.setCurrentVolume((percent.coerceIn(0, 100) * GAIN_STEPS / 100f).roundToInt().coerceIn(0, GAIN_STEPS))
        }

        fun adjustGain(direction: Int) {
            val svc = instance ?: return
            val step = (PlayerState.gain * GAIN_STEPS / 100f).roundToInt() + direction
            svc.applyGainStep(step)
        }

        const val GAIN_STEPS = 25

        fun setVolume(index: Int) {
            val svc = instance ?: return
            try {
                val am = svc.audioManager
                val min = android.os.Build.VERSION.SDK_INT.takeIf { it >= 28 }?.let { am.getStreamMinVolume(AudioManager.STREAM_MUSIC) } ?: 0
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, index.coerceIn(min, max), 0)
            } catch (e: Exception) {
            }
            svc.syncVolume()
        }

        const val ACTION_PLAY = "com.oldschool.player.PLAY"
        const val ACTION_TOGGLE = "com.oldschool.player.TOGGLE"
        const val ACTION_NEXT = "com.oldschool.player.NEXT"
        const val ACTION_PREV = "com.oldschool.player.PREV"
        const val ACTION_STOP = "com.oldschool.player.STOP"
        const val ACTION_ENQUEUE = "com.oldschool.player.ENQUEUE"
        const val ACTION_RESTORE = "com.oldschool.player.RESTORE"
        const val EXTRA_INDEX = "index"
        const val EXTRA_ALBUM = "album"
        const val EXTRA_ALL = "all"
        const val EXTRA_QUERY = "query"
        const val EXTRA_PATH = "path"
        const val EXTRA_NEXT = "next"
        const val EXTRA_PLAYLIST = "playlist"
        const val EXTRA_SHUFFLE = "shuffle"
        const val ACTION_PLAY_REMOTE = "com.oldschool.player.PLAY_REMOTE"
        const val EXTRA_REMOTE = "remote"
        const val EXTRA_REMOTE_INDEX = "remote_index"

        fun playRemote(context: Context, tracks: List<AudioFile>, index: Int) {
            val arr = org.json.JSONArray()
            for (t in tracks) {
                val o = org.json.JSONObject()
                o.put("id", t.id)
                o.put("path", t.path)
                o.put("title", t.title)
                o.put("artist", t.artist)
                o.put("album", t.album)
                o.put("albumId", t.albumId)
                o.put("duration", t.duration)
                o.put("size", t.size)
                o.put("bitrate", t.bitrate)
                o.put("sampleRate", t.sampleRate)
                o.put("bits", t.bits)
                o.put("mime", t.mime)
                o.put("cover", t.cover)
                o.put("source", t.source)
                arr.put(o)
            }
            val i = Intent(context, PlayerService::class.java).setAction(ACTION_PLAY_REMOTE)
            i.putExtra(EXTRA_REMOTE, arr.toString())
            i.putExtra(EXTRA_REMOTE_INDEX, index)
            context.startService(i)
        }

        private const val CHANNEL_ID = "playback"
        private const val NOTIF_ID = 1
        private const val TICK_MS = 1000L

        @Volatile
        var instance: PlayerService? = null
            private set

        fun command(
            ctx: Context,
            action: String,
            index: Int = -1,
            album: String? = null,
            all: Boolean = false,
            query: String? = null,
            path: String? = null,
            next: Boolean = false,
            playlistId: String? = null,
            shuffle: Boolean = false
        ) {
            val i = Intent(ctx, PlayerService::class.java).setAction(action)
            if (index >= 0) i.putExtra(EXTRA_INDEX, index)
            if (album != null) i.putExtra(EXTRA_ALBUM, album)
            if (all) i.putExtra(EXTRA_ALL, true)
            if (query != null) i.putExtra(EXTRA_QUERY, query)
            if (path != null) i.putExtra(EXTRA_PATH, path)
            if (next) i.putExtra(EXTRA_NEXT, true)
            if (playlistId != null) i.putExtra(EXTRA_PLAYLIST, playlistId)
            if (shuffle) i.putExtra(EXTRA_SHUFFLE, true)
            ContextCompat.startForegroundService(ctx, i)
        }

        fun albums(ctx: Context): List<com.oldschool.engine.Album> = Library.albums(ctx)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val player = Player()
    private val playlist = ArrayList<AudioFile>()
    private val queue = ArrayList<AudioFile>()

    private lateinit var audioManager: AudioManager
    private lateinit var session: MediaSessionCompat
    private var index = -1
    private var srcAlbum: String? = null
    private var srcAll = false
    private var srcQuery: String? = null
    private var srcPlaylist: String? = null
    private var foregrounded = false
    private var channelVisibility = -1
    private var errorCount = 0
    private var resumeOnFocus = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var cover: Bitmap? = null
    private var coverFor: Long = -1
    private var volumeSkip: VolumeSkip? = null
    private var volumeKeys: VolumeKeys? = null
    private var remoteGain: VolumeProviderCompat? = null
    private var usbGain = false
    private var appliedGesture = -1
    private val queueLock = Any()
    private var focusRequest: AudioFocusRequest? = null
    private var usbReceiver: BroadcastReceiver? = null
    private var lastUsb = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (player.isPlaying()) pause()
        }
    }

    private val volumeChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != AudioManager.STREAM_MUSIC) return
            syncVolume()
        }
    }

    private val audioDevices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = onRouteChanged()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = onRouteChanged()
    }

    private var ticks = 0
    private var widgetTrack: Long = -1
    private var widgetPlaying = false

    private val tick = object : Runnable {
        override fun run() {
            if (player.isPlaying()) {
                publish()
                ticks++
                Widgets.rotateRecord(this@PlayerService)
                if (ticks % 10 == 0) Widgets.updateProgress(this@PlayerService)
                handler.postDelayed(this, TICK_MS)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        audioManager = getSystemService(AudioManager::class.java)
        session = MediaSessionCompat(this, "OldSchool")
        session.setCallback(object : MediaSessionCompat.Callback() {
            override fun onPlay() = resume()
            override fun onPause() = pause()
            override fun onSkipToNext() = next()
            override fun onSkipToPrevious() = prev()
            override fun onStop() = stopPlayback()
            override fun onSeekTo(pos: Long) {
                player.seekTo(pos.toInt())
            }
        })
        session.setPlaybackToLocal(AudioManager.STREAM_MUSIC)
        session.isActive = true
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        ContextCompat.registerReceiver(this, noisyReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        if (VolumeKeys.remoteEligible()) {
            volumeKeys = VolumeKeys(this, audioManager) { dir -> if (dir > 0) next() else prevTrack() }
            volumeKeys?.attach()
        } else {
            volumeSkip = VolumeSkip(this, audioManager)
            volumeSkip?.start()
        }
        registerUsbReceiver()
        registerVolumeObservers()
        Library.applyFolders(Settings.folders(this))
        player.audioManager = audioManager
        player.setGain(1f)
        player.diagnostics = Settings.audioDiag(this) || (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        player.setDsp(Settings.dspSettings(this))
        player.setReplayGain(Settings.rgConfig(this))
        player.setOutputFormat(Settings.outputBits(this), Settings.dither(this))
        player.nextProvider = { file -> nextForOnMain(file) }
        player.listener = object : Player.Listener {
            override fun onTrackStarted(file: AudioFile, sampleRate: Int, channels: Int) {
                handler.post { onStarted(file, sampleRate) }
            }

            override fun onTrackEnded(file: AudioFile) {
                handler.post { onEnded(file) }
            }

            override fun onError(file: AudioFile, message: String) {
                handler.post { onError(file, message) }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foregrounded) {
            startForeground(NOTIF_ID, buildNotification())
            foregrounded = true
        }
        if (intent != null) {
            when (intent.action) {
                ACTION_PLAY -> {
                    val album = intent.getStringExtra(EXTRA_ALBUM)
                    val query = intent.getStringExtra(EXTRA_QUERY)
                    val playlistId = intent.getStringExtra(EXTRA_PLAYLIST)
                    val shuffle = intent.getBooleanExtra(EXTRA_SHUFFLE, false)
                    when {
                        playlistId != null -> playPlaylist(playlistId, intent.getIntExtra(EXTRA_INDEX, 0), shuffle)
                        album != null -> playAlbum(album, intent.getIntExtra(EXTRA_INDEX, 0), shuffle)
                        query != null -> playSearch(query, intent.getIntExtra(EXTRA_INDEX, 0), shuffle)
                        intent.getBooleanExtra(EXTRA_ALL, false) -> playAll(intent.getIntExtra(EXTRA_INDEX, 0), shuffle)
                        else -> playAt(intent.getIntExtra(EXTRA_INDEX, 0))
                    }
                }
                ACTION_PLAY_REMOTE -> {
                    val raw = intent.getStringExtra(EXTRA_REMOTE)
                    if (raw != null) playRemoteTracks(raw, intent.getIntExtra(EXTRA_REMOTE_INDEX, 0))
                }
                ACTION_ENQUEUE -> enqueue(intent.getStringExtra(EXTRA_PATH), intent.getBooleanExtra(EXTRA_NEXT, false))
                ACTION_RESTORE -> restore()
                ACTION_TOGGLE -> toggle()
                ACTION_NEXT -> next()
                ACTION_PREV -> prev()
                ACTION_STOP -> stopPlayback()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        KeepAlive.stop()
        player.stop()
        PlayerState.bitPerfect = false
        PlayerState.dspActive = false
        player.listener = null
        try {
            unregisterReceiver(noisyReceiver)
        } catch (e: Exception) {
        }
        try {
            usbReceiver?.let { unregisterReceiver(it) }
        } catch (e: Exception) {
        }
        usbReceiver = null
        try {
            unregisterReceiver(volumeChanged)
        } catch (e: Exception) {
        }
        try {
            audioManager.unregisterAudioDeviceCallback(audioDevices)
        } catch (e: Exception) {
        }
        volumeSkip?.stop()
        volumeKeys?.detach()
        releaseWakeLock()
        session.isActive = false
        session.release()
        audioManager.abandonAudioFocusRequestCompat(focusRequest)
        instance = null
        super.onDestroy()
    }

    private fun AudioManager.abandonAudioFocusRequestCompat(req: AudioFocusRequest?) {
        if (req != null) abandonAudioFocusRequest(req)
    }

    private fun requestFocus(): Boolean {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        if (focusRequest == null) {
            focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener { focus ->
                    when (focus) {
                        AudioManager.AUDIOFOCUS_LOSS -> pause()
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (player.isPlaying()) {
                            resumeOnFocus = true
                            pause()
                        }
                        AudioManager.AUDIOFOCUS_GAIN -> if (resumeOnFocus) {
                            resumeOnFocus = false
                            resume()
                        }
                    }
                }
                .build()
        }
        return audioManager.requestAudioFocus(focusRequest!!) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OldSchool:playback")
            wakeLock?.setReferenceCounted(false)
        }
        wakeLock?.acquire()
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (e: Exception) {
        }
    }

    private fun nextFor(file: AudioFile): AudioFile? {
        if (queue.isNotEmpty()) {
            val t = queue.removeAt(0)
            PlayerState.queueSize = queue.size
            val i = playlist.indexOfFirst { it.path == file.path }
            val at = if (i >= 0) i + 1 else playlist.size
            playlist.add(minOf(at, playlist.size), t)
            return t
        }
        if (playlist.isEmpty()) return null
        val i = playlist.indexOfFirst { it.path == file.path }
        if (i < 0) return null
        return when (Settings.repeat(this)) {
            Settings.REPEAT_ONE -> file
            Settings.REPEAT_OFF -> if (i < playlist.size - 1) playlist[i + 1] else null
            else -> playlist[(i + 1) % playlist.size]
        }
    }

    private fun nextForOnMain(file: AudioFile): AudioFile? {
        if (Looper.myLooper() == Looper.getMainLooper()) return nextFor(file)
        val next = synchronized(queueLock) { nextFor(file) }
        handler.post { PlayerState.queueSize = queue.size }
        return next
    }

    private fun onStarted(file: AudioFile, rate: Int) {
        PlayerState.rate = rate
        RecentAlbums.record(this, file)
        Dac.refresh(this)
        updateVolumeControl()
        val found = playlist.indexOfFirst { it.path == file.path }
        if (found >= 0) index = found
        keepAliveIfNeeded()
        acquireWakeLock()
        updateSession(file)
        publish()
        saveSession()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, TICK_MS)
        val key = if (file.cover.isNotEmpty()) file.cover.hashCode().toLong() else file.albumId
        if (coverFor != key) {
            coverFor = key
            cover = null
            Thread({
                val c = if (file.cover.isNotEmpty()) RemoteCovers.load(file.cover) else Covers.load(this, file.albumId, 512)
                val b = if (file.isRemote || file.bits > 0) 0 else com.oldschool.engine.Probe.bits(file.path)
                handler.post {
                    if (coverFor == key) {
                        cover = c
                        PlayerState.bits = b
                        updateSession(file)
                        publish()
                    }
                }
            }, "OldSchool-cover").start()
        }
    }

    private fun onEnded(file: AudioFile) {
        val i = playlist.indexOfFirst { it.path == file.path }
        if (i >= 0 && i < playlist.size - 1) {
            playAt(i + 1)
        } else if (i >= 0 && Settings.repeat(this) != Settings.REPEAT_OFF && playlist.isNotEmpty()) {
            playAt(0)
        } else {
            pause()
        }
    }

    private fun onError(file: AudioFile, message: String) {
        Notices.show("Can't play " + file.title.ifEmpty { file.path } + ": " + message)
        if (errorCount >= playlist.size) {
            errorCount = 0
            pause()
            return
        }
        errorCount++
        if (index + 1 < playlist.size) playAt(index + 1) else pause()
    }

    private fun toggle() {
        if (player.isPlaying()) pause()
        else if (PlayerState.track != null) resume()
        else if (playlist.isEmpty()) playAll(0) else playAt(if (index < 0) 0 else index)
    }

    private fun resume() {
        if (player.isPlaying()) return
        if (!requestFocus()) return
        player.resume()
        keepAliveIfNeeded()
        acquireWakeLock()
        publish()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, TICK_MS)
    }

    private fun pause() {
        player.pause()
        handler.removeCallbacks(tick)
        KeepAlive.stop()
        releaseWakeLock()
        publish()
        saveSession()
    }

    internal fun next() {
        if (playlist.isEmpty()) return
        playAt((index + 1) % playlist.size)
    }

    internal fun prev() {
        if (playlist.isEmpty()) return
        if (player.positionMs() > 3000) player.seekTo(0)
        else playAt((index - 1 + playlist.size) % playlist.size)
    }

    internal fun prevTrack() {
        if (playlist.isEmpty()) return
        playAt((index - 1 + playlist.size) % playlist.size)
    }

    private fun stopPlayback() {
        pause()
        PlayerState.bitPerfect = false
        PlayerState.dspActive = false
        Settings.clearSession(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        foregrounded = false
        stopSelf()
    }

    private fun playAlbum(albumPath: String, startIndex: Int, shuffle: Boolean = false) {
        val albums = Library.albums(this)
        val album = albums.firstOrNull { it.path == albumPath }
        if (album != null) {
            playlist.clear()
            playlist.addAll(album.tracks)
            srcAlbum = albumPath
            srcAll = false
            srcQuery = null
            srcPlaylist = null
            playAt(arrange(startIndex, shuffle))
        }
    }

    private fun playAll(startIndex: Int, shuffle: Boolean = false) {
        playlist.clear()
        playlist.addAll(Library.sortedBy(Library.tracks(this), Settings.trackSort(this)))
        srcAlbum = null
        srcAll = true
        srcQuery = null
        srcPlaylist = null
        if (playlist.isNotEmpty()) playAt(arrange(startIndex, shuffle))
    }

    private fun playSearch(query: String, startIndex: Int, shuffle: Boolean = false) {
        playlist.clear()
        playlist.addAll(Library.search(Library.tracks(this), query))
        srcAlbum = null
        srcAll = false
        srcQuery = query
        srcPlaylist = null
        if (playlist.isNotEmpty()) playAt(arrange(startIndex, shuffle))
    }

    private fun playPlaylist(id: String, startIndex: Int, shuffle: Boolean = false) {
        val p = Playlists.byId(this, id) ?: return
        val all = Library.tracks(this).associateBy { it.path }
        val tracks = p.paths.mapNotNull { all[it] }
        if (tracks.isEmpty()) return
        playlist.clear()
        playlist.addAll(tracks)
        srcAlbum = null
        srcAll = false
        srcQuery = null
        srcPlaylist = id
        playAt(arrange(startIndex.coerceIn(0, tracks.size - 1), shuffle))
    }

    private fun arrange(startIndex: Int, force: Boolean = false): Int {
        if (playlist.size <= 1 || !force) return startIndex
        val previous = PlayerState.track?.path
        var tries = 0
        do {
            playlist.shuffle()
            tries++
        } while (playlist[0].path == previous && tries < 8)
        return 0
    }

    private fun playRemoteTracks(raw: String, index: Int) {
        try {
            val arr = org.json.JSONArray(raw)
            val list = ArrayList<AudioFile>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    AudioFile(
                        o.optLong("id"),
                        o.optString("path"),
                        o.optString("title"),
                        o.optString("artist"),
                        o.optString("album"),
                        o.optLong("albumId"),
                        o.optLong("duration"),
                        o.optLong("size"),
                        o.optInt("bitrate"),
                        o.optInt("sampleRate"),
                        o.optInt("bits"),
                        o.optString("mime"),
                        o.optString("cover"),
                        o.optString("source")
                    )
                )
            }
            if (list.isEmpty()) return
            playlist.clear()
            playlist.addAll(list)
            queue.clear()
            PlayerState.queueSize = 0
            srcAlbum = null
            srcAll = false
            srcQuery = null
            srcPlaylist = null
            playAt(index.coerceIn(0, list.size - 1))
        } catch (e: Exception) {
            Notices.show("Can't play remote queue: " + (e.message ?: "invalid data"))
        }
    }

    private fun playAt(i: Int) {
        if (playlist.isEmpty()) return
        index = ((i % playlist.size) + playlist.size) % playlist.size
        errorCount = 0
        if (!requestFocus()) return
        var file = playlist[index]
        if (file.isRemote) {
            val adjusted = file.copy(path = withStreamQuality(file.path, Settings.streamQuality(this)))
            if (adjusted.path != file.path) {
                playlist[index] = adjusted
                file = adjusted
            }
        }
        player.play(file)
    }

    private fun enqueue(path: String?, next: Boolean) {
        val t = findTrack(path) ?: return
        if (next) queue.add(0, t) else queue.add(t)
        PlayerState.queueSize = queue.size
    }

    private fun findTrack(path: String?): AudioFile? {
        if (path == null) return null
        return playlist.firstOrNull { it.path == path }
            ?: Library.tracks(this).firstOrNull { it.path == path }
    }

    fun clearQueue() {
        queue.clear()
        PlayerState.queueSize = 0
    }

    fun seekTo(ms: Int) {
        player.seekTo(ms)
        publish()
    }

    fun enqueueItem(t: AudioFile, next: Boolean) {
        if (next) queue.add(0, t) else queue.add(t)
        PlayerState.queueSize = queue.size
    }

    private fun restore() {
        if (player.isPlaying() || playlist.isNotEmpty()) return
        val album = Settings.sessionAlbum(this)
        val all = Settings.sessionAll(this)
        val query = Settings.sessionQuery(this)
        val playlistId = Settings.sessionPlaylist(this)
        if (album == null && !all && query == null && playlistId == null) return
        srcAlbum = album
        srcAll = all
        srcQuery = query
        srcPlaylist = playlistId
        if (album != null) {
            Library.albums(this).firstOrNull { it.path == album }?.let { playlist.addAll(it.tracks) }
        } else if (all) {
            playlist.addAll(Library.sortedBy(Library.tracks(this), Settings.trackSort(this)))
        } else if (query != null) {
            playlist.addAll(Library.search(Library.tracks(this), query))
        } else if (playlistId != null) {
            val p = Playlists.byId(this, playlistId)
            val all = Library.tracks(this).associateBy { it.path }
            p?.paths?.forEach { path -> all[path]?.let { playlist.add(it) } }
        }
        if (playlist.isEmpty()) return
        index = Settings.sessionIndex(this).coerceIn(0, playlist.size - 1)
        player.play(playlist[index], Settings.sessionPos(this), true)
    }

    private fun saveSession() {
        val t = playlist.getOrNull(index) ?: return
        Settings.saveSession(this, srcAlbum, srcAll, srcQuery, srcPlaylist, index, t.path, player.positionMs())
    }

    private fun usbRouteActive(): Boolean {
        if (!Dac.present) return false
        val t = PlayerState.outputType
        if (t == AudioDeviceInfo.TYPE_USB_DEVICE || t == AudioDeviceInfo.TYPE_USB_HEADSET) return true
        if (PlayerState.track != null && t > 0) return false
        return try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun updateVolumeControl() {
        val gesture = Settings.volumeGesture(this)
        val usb = usbRouteActive()
        lastUsb = usb
        appliedGesture = gesture
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        if (usb) {
            usbGain = true
            prepareDacStream(prefs)
            val gain = prefs.getInt("dac_gain", 100).coerceIn(0, 100)
            val current = (gain * GAIN_STEPS / 100f).roundToInt().coerceIn(0, GAIN_STEPS)
            val vp = object : VolumeProviderCompat(
                VolumeProviderCompat.VOLUME_CONTROL_ABSOLUTE, GAIN_STEPS, current
            ) {
                override fun onSetVolumeTo(volume: Int) {
                    applyGainStep(volume)
                }

                override fun onAdjustVolume(direction: Int) {
                    applyGainStep(currentVolume + direction)
                }
            }
            remoteGain = vp
            session.setPlaybackToRemote(vp)
            applyGain(gain, pulse = false)
        } else {
            if (usbGain || remoteGain != null) {
                usbGain = false
                remoteGain = null
                player.setGain(1f)
                PlayerState.gain = 100
                restoreStreamVolume(prefs)
            }
            val vk = volumeKeys
            if (vk != null && gesture == Settings.VOLUME_GESTURE_HOLD) {
                vk.syncNow()
                session.setPlaybackToRemote(vk.provider)
            } else {
                session.setPlaybackToLocal(AudioManager.STREAM_MUSIC)
            }
        }
        syncVolume()
    }

    private fun prepareDacStream(prefs: SharedPreferences) {
        val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val current = try {
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        } catch (e: Exception) {
            max
        }
        if (prefs.getInt("pre_dac_stream_vol", -1) < 0) {
            prefs.edit().putInt("pre_dac_stream_vol", current).apply()
        }
        if (!prefs.contains("dac_gain")) {
            val saved = prefs.getInt("pre_dac_stream_vol", max)
            val frac = if (max > min) ((saved - min).toFloat() / (max - min).coerceAtLeast(1)).coerceIn(0f, 1f) else 1f
            prefs.edit().putInt("dac_gain", (frac * 100f).roundToInt()).apply()
        }
        try {
            if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) != max) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
            }
        } catch (e: Exception) {
        }
    }

    private fun applyGainStep(step: Int) {
        val v = step.coerceIn(0, GAIN_STEPS)
        applyGain((v * 100f / GAIN_STEPS).roundToInt())
        remoteGain?.setCurrentVolume(v)
    }

    private fun applyGain(percent: Int, pulse: Boolean = true) {
        val p = percent.coerceIn(0, 100)
        PlayerState.gain = p
        if (pulse) PlayerState.gainPulse++
        player.setGain(p / 100f)
        getSharedPreferences("settings", MODE_PRIVATE).edit().putInt("dac_gain", p).apply()
        refreshBitPerfect()
    }

    private fun restoreStreamVolume(prefs: SharedPreferences) {
        val saved = prefs.getInt("pre_dac_stream_vol", -1)
        if (saved < 0) return
        try {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, saved.coerceIn(0, max), 0)
        } catch (e: Exception) {
        }
        prefs.edit().putInt("pre_dac_stream_vol", -1).apply()
    }

    fun refreshVolumeControl() {
        updateVolumeControl()
    }

    fun refreshNotification() {
        if (!foregrounded) return
        notify(buildNotification())
    }

    fun doubleGestureActive(): Boolean =
        Settings.volumeGesture(this) == Settings.VOLUME_GESTURE_DOUBLE && !usbRouteActive() && PlayerState.playing

    private fun syncVolume() {
        try {
            val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val idx = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            PlayerState.volumeMin = min
            PlayerState.volumeMax = max
            PlayerState.volumeIndex = idx
            PlayerState.volumeDb = volumeDbFor(min, max, idx)
            refreshBitPerfect()
        } catch (e: Exception) {
        }
    }

    private fun refreshBitPerfect() {
        PlayerState.bitPerfect = player.isBitPerfect() &&
            PlayerState.gain >= 100 &&
            PlayerState.volumeIndex >= PlayerState.volumeMax &&
            !lossyRoute(player.outputType)
    }

    private fun lossyRoute(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
            type == AudioDeviceInfo.TYPE_BLE_BROADCAST
    }

    private fun volumeDbFor(min: Int, max: Int, idx: Int): Float {
        if (idx <= min) return Float.NEGATIVE_INFINITY
        if (max == min) return 0f
        if (idx >= max) return 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val t = if (Dac.type != AudioDeviceInfo.TYPE_UNKNOWN) Dac.type else AudioDeviceInfo.TYPE_USB_HEADSET
                val db = audioManager.getStreamVolumeDb(AudioManager.STREAM_MUSIC, idx, t)
                if (db.isFinite()) return db
            } catch (e: Exception) {
            }
        }
        val frac = (idx - min).toDouble() / (max - min).toDouble()
        return (20.0 * kotlin.math.log10(frac.coerceAtLeast(1e-4))).toFloat()
    }

    private fun registerVolumeObservers() {
        val f = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        ContextCompat.registerReceiver(this, volumeChanged, f, ContextCompat.RECEIVER_EXPORTED)
        try {
            audioManager.registerAudioDeviceCallback(audioDevices, handler)
        } catch (e: Exception) {
        }
    }

    private fun onRouteChanged() {
        Dac.refresh(this)
        updateVolumeControl()
    }

    private fun registerUsbReceiver() {
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                onRouteChanged()
            }
        }
        usbReceiver = r
        ContextCompat.registerReceiver(this, r, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    private fun keepAliveIfNeeded() {
        if (Settings.keepAlive(this) && player.isPlaying()) KeepAlive.start()
    }

    private fun publish() {
        val t = playlist.getOrNull(index)
        val playing = player.isPlaying()
        PlayerState.update(t, playing, player.positionMs(), t?.duration?.toInt() ?: 0, queue.size)
        val idxNow = try {
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        } catch (e: Exception) {
            -1
        }
        if (idxNow >= 0 && idxNow != PlayerState.volumeIndex) syncVolume()
        PlayerState.outputType = player.outputType
        PlayerState.outputName = player.outputName
        refreshBitPerfect()
        PlayerState.dspActive = player.isDspActive()
        if (usbRouteActive() != lastUsb || Settings.volumeGesture(this) != appliedGesture) updateVolumeControl()
        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or PlaybackStateCompat.ACTION_SEEK_TO
                )
                .setState(
                    if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                    player.positionMs().toLong(), 1f
                )
                .build()
        )
        if (foregrounded) notify(buildNotification())
        if (t?.id != widgetTrack || playing != widgetPlaying) {
            widgetTrack = t?.id ?: -1
            widgetPlaying = playing
            Widgets.updateAll(this)
        }
    }

    private fun updateSession(file: AudioFile) {
        val subtitle = listOf(file.artist, file.sourceLabel).filter { it.isNotEmpty() }.joinToString("  ·  ")
        session.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, file.title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, subtitle)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, file.album)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, file.title)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, file.duration)
                .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, cover)
                .putBitmap(MediaMetadataCompat.METADATA_KEY_ART, cover)
                .build()
        )
    }

    private fun buildNotification(): Notification {
        val t = playlist.getOrNull(index)
        val playing = player.isPlaying()
        val desiredVis =
            if (Settings.lockScreen(this)) Notification.VISIBILITY_PUBLIC else Notification.VISIBILITY_PRIVATE
        if (channelVisibility != desiredVis) {
            val ch = NotificationChannel(CHANNEL_ID, "Playback", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            ch.lockscreenVisibility = desiredVis
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
            channelVisibility = desiredVis
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggle = PendingIntent.getService(
            this, 1, Intent(this, PlayerService::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val prev = PendingIntent.getService(
            this, 2, Intent(this, PlayerService::class.java).setAction(ACTION_PREV),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val next = PendingIntent.getService(
            this, 3, Intent(this, PlayerService::class.java).setAction(ACTION_NEXT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val vis = if (Settings.lockScreen(this)) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE
        val content = t?.let {
            listOf(it.artist, it.sourceLabel).filter { s -> s.isNotEmpty() }.joinToString("  ·  ")
        }.orEmpty()
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_album)
            .setContentTitle(t?.title ?: "OldSchool")
            .setContentText(content.ifEmpty { "Nothing playing" })
            .setContentIntent(open)
            .setVisibility(vis)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addAction(R.drawable.ic_skip_previous, "Previous", prev)
            .addAction(
                if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                if (playing) "Pause" else "Play", toggle
            )
            .addAction(R.drawable.ic_skip_next, "Next", next)
        if (cover != null) b.setLargeIcon(cover)
        b.setStyle(
            MediaStyle()
                .setMediaSession(session.sessionToken)
                .setShowActionsInCompactView(0, 1, 2)
        )
        b.setOngoing(playing)
        return b.build()
    }

    private fun notify(n: Notification) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, n)
    }
}
