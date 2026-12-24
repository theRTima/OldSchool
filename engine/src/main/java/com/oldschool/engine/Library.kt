package com.oldschool.engine

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object Library {
    const val SORT_TITLE = 0
    const val SORT_ARTIST = 1
    const val SORT_ALBUM = 2
    const val SORT_LENGTH = 3

    private val CI = String.CASE_INSENSITIVE_ORDER
    private const val CACHE_MS = 30_000L
    private const val DISK_FILE = "library_tracks.json"

    private var cachedTracks: List<AudioFile>? = null
    private var cachedAlbums: List<Album>? = null
    private var cachedAt = 0L
    private var diskFile: File? = null
    private var skipDisk = false

    @Synchronized
    fun invalidate() {
        cachedTracks = null
        cachedAlbums = null
        skipDisk = true
        try {
            diskFile?.delete()
        } catch (e: Exception) {
        }
    }

    @Synchronized
    fun tracks(context: Context): List<AudioFile> {
        val now = SystemClock.elapsedRealtime()
        val c = cachedTracks
        if (c != null && now - cachedAt < CACHE_MS) return c
        val file = File(context.filesDir, DISK_FILE)
        diskFile = file
        val key = folders.joinToString("\n")
        val fromDisk = if (skipDisk) null else readDisk(file, key)
        if (fromDisk != null) {
            cachedTracks = fromDisk
            cachedAlbums = null
            cachedAt = now
            return fromDisk
        }
        val out = queryTracks(context)
        cachedTracks = out
        cachedAlbums = null
        cachedAt = now
        skipDisk = false
        writeDisk(file, out, key)
        return out
    }

    @Volatile
    var folders: List<String> = emptyList()

    fun applyFolders(list: List<String>) {
        val next = list.map { if (it.endsWith("/")) it else "$it/" }
        if (next == folders) return
        folders = next
        cachedTracks = null
        cachedAlbums = null
    }

    private fun readDisk(file: File, key: String): List<AudioFile>? {
        if (!file.exists()) return null
        return try {
            val o = JSONObject(file.readText())
            if (o.optString("folders") != key) return null
            val a = o.optJSONArray("tracks") ?: return null
            val out = ArrayList<AudioFile>(a.length())
            for (i in 0 until a.length()) {
                val t = a.getJSONObject(i)
                out.add(
                    AudioFile(
                        id = t.optLong("id"),
                        path = t.optString("path"),
                        title = t.optString("title"),
                        artist = t.optString("artist"),
                        album = t.optString("album"),
                        albumId = t.optLong("albumId"),
                        duration = t.optLong("duration"),
                        size = t.optLong("size"),
                        bitrate = t.optInt("bitrate"),
                        sampleRate = t.optInt("sampleRate"),
                        bits = t.optInt("bits"),
                        mime = t.optString("mime")
                    )
                )
            }
            out
        } catch (e: Exception) {
            null
        }
    }

    private fun writeDisk(file: File, list: List<AudioFile>, key: String) {
        try {
            val a = JSONArray()
            for (t in list) {
                val o = JSONObject()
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
                a.put(o)
            }
            val root = JSONObject()
            root.put("folders", key)
            root.put("tracks", a)
            file.writeText(root.toString())
        } catch (e: Exception) {
        }
    }

    private fun queryTracks(context: Context): List<AudioFile> {
        val out = ArrayList<AudioFile>()
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = ArrayList<String>()
        projection.add(MediaStore.Audio.Media._ID)
        projection.add(MediaStore.Audio.Media.DATA)
        projection.add(MediaStore.Audio.Media.TITLE)
        projection.add(MediaStore.Audio.Media.ARTIST)
        projection.add(MediaStore.Audio.Media.ALBUM)
        projection.add(MediaStore.Audio.Media.ALBUM_ID)
        projection.add(MediaStore.Audio.Media.DURATION)
        projection.add(MediaStore.Audio.Media.SIZE)
        projection.add(MediaStore.Audio.Media.MIME_TYPE)
        if (Build.VERSION.SDK_INT >= 30) projection.add(MediaStore.Audio.Media.BITRATE)
        if (Build.VERSION.SDK_INT >= 31) {
            projection.add(MediaStore.Audio.AudioColumns.SAMPLERATE)
            projection.add(MediaStore.Audio.AudioColumns.BITS_PER_SAMPLE)
        }
        val selection = MediaStore.Audio.Media.IS_MUSIC + " != 0"
        val order = MediaStore.Audio.Media.TITLE + " COLLATE NOCASE"
        val filter = folders
        context.contentResolver.query(uri, projection.toTypedArray(), selection, null, order)?.use { c ->
            val iBitrate = c.getColumnIndex(MediaStore.Audio.Media.BITRATE)
            val iRate = if (Build.VERSION.SDK_INT >= 31) c.getColumnIndex(MediaStore.Audio.AudioColumns.SAMPLERATE) else -1
            val iBits = if (Build.VERSION.SDK_INT >= 31) c.getColumnIndex(MediaStore.Audio.AudioColumns.BITS_PER_SAMPLE) else -1
            while (c.moveToNext()) {
                val path = c.getString(1) ?: continue
                if (filter.isNotEmpty() && filter.none { path.startsWith(it) }) continue
                out.add(
                    AudioFile(
                        id = c.getLong(0),
                        path = path,
                        title = c.getString(2) ?: path.substringAfterLast('/'),
                        artist = c.getString(3) ?: "",
                        album = c.getString(4) ?: "",
                        albumId = c.getLong(5),
                        duration = c.getLong(6),
                        size = c.getLong(7),
                        mime = c.getString(8) ?: "",
                        bitrate = if (iBitrate >= 0) c.getInt(iBitrate) else 0,
                        sampleRate = if (iRate >= 0) c.getInt(iRate) else 0,
                        bits = if (iBits >= 0) c.getInt(iBits) else 0
                    )
                )
            }
        }
        return out
    }

    @Synchronized
    fun albums(context: Context): List<Album> {
        val now = SystemClock.elapsedRealtime()
        val c = cachedAlbums
        if (c != null && now - cachedAt < CACHE_MS) return c
        val byDir = LinkedHashMap<String, MutableList<AudioFile>>()
        for (t in tracks(context)) {
            val dir = t.path.substringBeforeLast('/', "")
            byDir.getOrPut(dir) { ArrayList() }.add(t)
        }
        val out = ArrayList<Album>()
        for ((dir, list) in byDir) {
            list.sortWith(compareBy(CI) { it.path })
            val folder = dir.substringAfterLast('/')
            val (artistFromName, year, title) = parseFolder(folder)
            val artist = artistFromName.ifEmpty {
                list.firstOrNull { it.artist.isNotEmpty() && it.artist != "<unknown>" }?.artist ?: ""
            }
            out.add(Album(dir, folder, title, artist, year, list, list[0].albumId))
        }
        out.sortWith(compareBy(CI) { it.name })
        cachedAlbums = out
        return out
    }

    fun parseFolder(folder: String): Triple<String, String, String> {
        val open = folder.lastIndexOf(" [")
        if (open > 0) {
            val close = folder.indexOf(']', open)
            if (close == open + 6) {
                val year = folder.substring(open + 2, close)
                if (year.length == 4 && year.all { it.isDigit() }) {
                    val dash = folder.indexOf(" - ", close)
                    if (dash >= 0) {
                        val title = folder.substring(dash + 3).trim()
                        if (title.isNotEmpty()) {
                            return Triple(folder.substring(0, open).trim(), year, title)
                        }
                    }
                }
            }
        }
        return Triple("", "", folder.trim())
    }

    fun sortedBy(src: List<AudioFile>, mode: Int): List<AudioFile> = when (mode) {
        SORT_ARTIST -> src.sortedWith(compareBy(CI, { t: AudioFile -> t.artist }).thenBy(CI, { t: AudioFile -> t.title }))
        SORT_ALBUM -> src.sortedWith(compareBy(CI, { t: AudioFile -> t.album }).thenBy(CI, { t: AudioFile -> t.title }))
        SORT_LENGTH -> src.sortedWith(compareBy<AudioFile> { it.duration }.thenBy(CI, { t: AudioFile -> t.title }))
        else -> src.sortedWith(compareBy(CI, { t: AudioFile -> t.title }))
    }

    fun search(src: List<AudioFile>, query: String): List<AudioFile> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val hit = src.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }
        return sortedBy(hit, SORT_TITLE)
    }
}
