package com.oldschool.player

import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object Downloads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val progress = mutableStateMapOf<String, Int>()
    val downloaded = mutableStateMapOf<String, Boolean>()

    private fun toast(ctx: Context, text: String) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show() }
    }

    private fun sanitize(s: String): String {
        return s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(80)
    }

    private fun mime(ext: String): String {
        return when (ext) {
            "flac" -> "audio/flac"
            "mp3" -> "audio/mpeg"
            "m4a", "mp4" -> "audio/mp4"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            "wav" -> "audio/x-wav"
            "aac" -> "audio/aac"
            "dsf" -> "audio/x-dsf"
            else -> "audio/" + ext
        }
    }

    fun downloadTrack(context: Context, server: Subsonic, album: RemoteAlbum, track: RemoteTrack) {
        val app = context.applicationContext
        if (progress.containsKey(track.id)) return
        progress[track.id] = 0
        scope.launch {
            val err = save(app, server, album, track)
            progress.remove(track.id)
            downloaded[track.id] = err == null
            if (err == null) toast(app, "Saved " + track.title)
            else Notices.show("Download failed: " + track.title + " — " + err)
        }
    }

    fun downloadAlbum(context: Context, server: Subsonic, album: RemoteAlbum, tracks: List<RemoteTrack>) {
        val app = context.applicationContext
        val todo = tracks.filter { !progress.containsKey(it.id) }
        if (todo.isEmpty()) return
        for (t in todo) progress[t.id] = 0
        toast(app, "Downloading " + todo.size + " tracks")
        scope.launch {
            val results = todo.map { t ->
                async {
                    val err = save(app, server, album, t)
                    progress.remove(t.id)
                    downloaded[t.id] = err == null
                    err
                }
            }.awaitAll()
            val ok = results.count { it == null }
            val first = results.firstOrNull { it != null }
            if (first == null) toast(app, "Album saved (" + ok + ")")
            else Notices.show("Download failed: ${todo.size - ok} of ${todo.size} tracks — $first")
        }
    }

    private fun fileName(t: RemoteTrack, quality: Int): String {
        val ext = downloadExt(t.suffix, quality)
        return sanitize(t.title.ifEmpty { t.id }) + "." + ext
    }

    private fun folderRel(album: RemoteAlbum, t: RemoteTrack): String {
        val artist = album.artist.ifEmpty { t.artist }
        val albumName = album.name.ifEmpty { t.album }
        return Environment.DIRECTORY_MUSIC + "/OldSchool/" +
            sanitize(artist).ifEmpty { "Unknown artist" } + " - " +
            sanitize(albumName).ifEmpty { "Unknown album" } + "/"
    }

    fun checkDownloaded(context: Context, album: RemoteAlbum, tracks: List<RemoteTrack>) {
        if (tracks.isEmpty()) return
        val app = context.applicationContext
        scope.launch {
            val quality = Settings.downloadQuality(app)
            val folder = folderRel(album, tracks[0])
            if (Build.VERSION.SDK_INT >= 29) {
                val names = HashSet<String>()
                try {
                    val cols = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sel = MediaStore.MediaColumns.RELATIVE_PATH + "=?"
                    app.contentResolver.query(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, sel, arrayOf(folder), null
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val n = c.getString(0)
                            if (n != null) names.add(n)
                        }
                    }
                } catch (e: Exception) {
                }
                for (t in tracks) {
                    if (!progress.containsKey(t.id)) downloaded[t.id] = names.contains(fileName(t, quality))
                }
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), folder.removePrefix(Environment.DIRECTORY_MUSIC + "/"))
                for (t in tracks) {
                    if (!progress.containsKey(t.id)) downloaded[t.id] = File(dir, fileName(t, quality)).exists()
                }
            }
        }
    }

    private fun save(app: Context, server: Subsonic, album: RemoteAlbum, t: RemoteTrack): String? {
        val quality = Settings.downloadQuality(app)
        val ext = downloadExt(t.suffix, quality)
        val artist = t.artist.ifEmpty { album.artist }
        val albumName = t.album.ifEmpty { album.name }
        val name = fileName(t, quality)
        val folder = folderRel(album, t).removePrefix(Environment.DIRECTORY_MUSIC + "/").trimEnd('/')
        val url = server.streamUrl(t.id, quality)
        if (Build.VERSION.SDK_INT >= 29) {
            return saveModern(app, url, t, artist, albumName, folder, name, ext)
        }
        return saveLegacy(app, url, t, folder, name)
    }

    private fun exists(r: ContentResolver, dirRel: String, name: String): Boolean {
        try {
            val cols = arrayOf(MediaStore.MediaColumns._ID)
            val sel = MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.DISPLAY_NAME + "=?"
            r.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, sel, arrayOf(dirRel, name), null)?.use { c ->
                if (c.moveToFirst()) return true
            }
        } catch (e: Exception) {
        }
        return false
    }

    private fun saveModern(
        app: Context,
        url: String,
        t: RemoteTrack,
        artist: String,
        albumName: String,
        folder: String,
        name: String,
        ext: String
    ): String? {
        val resolver = app.contentResolver
        val dirRel = Environment.DIRECTORY_MUSIC + "/" + folder + "/"
        if (exists(resolver, dirRel, name)) return null
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime(ext))
            put(MediaStore.MediaColumns.RELATIVE_PATH, dirRel)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            put(MediaStore.Audio.Media.TITLE, t.title)
            put(MediaStore.Audio.Media.ARTIST, artist)
            put(MediaStore.Audio.Media.ALBUM, albumName)
        }
        var uri: Uri? = null
        try {
            uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return "Cannot create file"
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 30000
            var err: String? = null
            try {
                if (conn.responseCode != 200) {
                    err = "HTTP " + conn.responseCode
                } else {
                    val total = conn.contentLengthLong
                    val out = resolver.openOutputStream(uri)
                    if (out == null) {
                        err = "Cannot open file"
                    } else {
                        out.use { o ->
                            conn.inputStream.use { input ->
                                val buf = ByteArray(64 * 1024)
                                var done = 0L
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    o.write(buf, 0, n)
                                    done += n
                                    if (total > 0) progress[t.id] = ((done * 100) / total).toInt()
                                }
                            }
                        }
                    }
                }
            } finally {
                try {
                    conn.disconnect()
                } catch (e: Exception) {
                }
            }
            if (err != null) {
                try {
                    resolver.delete(uri, null, null)
                } catch (e: Exception) {
                }
                return err
            }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return null
        } catch (e: Exception) {
            if (uri != null) {
                try {
                    resolver.delete(uri, null, null)
                } catch (x: Exception) {
                }
            }
            return e.message ?: "Download failed"
        }
    }

    private fun saveLegacy(app: Context, url: String, t: RemoteTrack, folder: String, name: String): String? {
        if (app.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            return "Storage permission needed"
        }
        try {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), folder)
            dir.mkdirs()
            val file = File(dir, name)
            if (file.exists()) return null
            val tmp = File(dir, name + ".part")
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 30000
            try {
                if (conn.responseCode != 200) return "HTTP " + conn.responseCode
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    tmp.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            done += n
                            if (total > 0) progress[t.id] = ((done * 100) / total).toInt()
                        }
                    }
                }
            } finally {
                try {
                    conn.disconnect()
                } catch (e: Exception) {
                }
            }
            if (!tmp.renameTo(file)) {
                tmp.delete()
                return "Cannot write file"
            }
            MediaScannerConnection.scanFile(app, arrayOf(file.absolutePath), null, null)
            return null
        } catch (e: Exception) {
            return e.message ?: "Download failed"
        }
    }
}
