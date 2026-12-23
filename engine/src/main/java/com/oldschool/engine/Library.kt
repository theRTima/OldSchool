package com.oldschool.engine

import android.content.Context
import android.os.SystemClock
import android.provider.MediaStore

object Library {
    const val SORT_TITLE = 0
    const val SORT_ARTIST = 1
    const val SORT_ALBUM = 2
    const val SORT_LENGTH = 3

    private val CI = String.CASE_INSENSITIVE_ORDER
    private const val CACHE_MS = 30_000L

    private var cachedTracks: List<AudioFile>? = null
    private var cachedAlbums: List<Album>? = null
    private var cachedAt = 0L

    @Synchronized
    fun invalidate() {
        cachedTracks = null
        cachedAlbums = null
    }

    @Synchronized
    fun tracks(context: Context): List<AudioFile> {
        val now = SystemClock.elapsedRealtime()
        val c = cachedTracks
        if (c != null && now - cachedAt < CACHE_MS) return c
        val out = queryTracks(context)
        cachedTracks = out
        cachedAlbums = null
        cachedAt = now
        return out
    }

    private fun queryTracks(context: Context): List<AudioFile> {
        val out = ArrayList<AudioFile>()
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION
        )
        val selection = MediaStore.Audio.Media.IS_MUSIC + " != 0"
        val order = MediaStore.Audio.Media.TITLE + " COLLATE NOCASE"
        context.contentResolver.query(uri, projection, selection, null, order)?.use { c ->
            while (c.moveToNext()) {
                val path = c.getString(1) ?: continue
                out.add(
                    AudioFile(
                        id = c.getLong(0),
                        path = path,
                        title = c.getString(2) ?: path.substringAfterLast('/'),
                        artist = c.getString(3) ?: "",
                        album = c.getString(4) ?: "",
                        albumId = c.getLong(5),
                        duration = c.getLong(6)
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
