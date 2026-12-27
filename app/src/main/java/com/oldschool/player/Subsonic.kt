package com.oldschool.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.oldschool.engine.AudioFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

const val QUALITY_NATIVE = 0
const val QUALITY_MID = 1
const val QUALITY_FAST = 2

fun hashName(input: String): String {
    val md = MessageDigest.getInstance("SHA-1")
    val bytes = md.digest(input.toByteArray())
    val sb = StringBuilder()
    for (b in bytes) sb.append("%02x".format(b.toInt() and 0xFF))
    return sb.toString()
}

fun withStreamQuality(url: String, quality: Int): String {
    if (!url.contains("/rest/stream.view")) return url
    val base = url.substringBefore('?')
    val query = url.substringAfter('?', "")
    val params = query.split('&')
        .filter { it.isNotEmpty() && !it.startsWith("format=") && !it.startsWith("maxBitRate=") }
        .toMutableList()
    if (quality == QUALITY_NATIVE) {
        params.add("format=raw")
    } else {
        params.add("format=mp3")
        params.add("maxBitRate=" + if (quality == QUALITY_FAST) "96" else "192")
    }
    return base + "?" + params.joinToString("&")
}

fun downloadExt(suffix: String, quality: Int): String {
    if (quality == QUALITY_NATIVE) return suffix.ifEmpty { "flac" }.lowercase()
    return "mp3"
}

data class Server(val name: String, val url: String, val user: String, val password: String)

object Servers {
    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun all(c: Context): List<Server> {
        val raw = prefs(c).getString("servers", null) ?: return emptyList()
        val out = ArrayList<Server>()
        try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(
                    Server(
                        o.optString("name"),
                        o.optString("url"),
                        o.optString("user"),
                        o.optString("password")
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun save(c: Context, list: List<Server>) {
        val a = JSONArray()
        for (s in list) {
            val o = JSONObject()
            o.put("name", s.name)
            o.put("url", s.url)
            o.put("user", s.user)
            o.put("password", s.password)
            a.put(o)
        }
        prefs(c).edit().putString("servers", a.toString()).apply()
    }
}

data class RemoteAlbum(val id: String, val name: String, val artist: String, val coverId: String)

data class RemoteTrack(
    val id: String,
    val title: String,
    val album: String,
    val artist: String,
    val durationMs: Long,
    val suffix: String,
    val size: Long,
    val bitRate: Int,
    val coverId: String = ""
)

private fun js(o: JSONObject, key: String): String {
    val v = o.optString(key, "")
    return if (v == "null") "" else v
}

fun albumsToJson(list: List<RemoteAlbum>): String {
    val a = JSONArray()
    for (x in list) {
        val o = JSONObject()
        o.put("id", x.id)
        o.put("name", x.name)
        o.put("artist", x.artist)
        o.put("coverId", x.coverId)
        a.put(o)
    }
    return a.toString()
}

fun albumsFromJson(text: String): List<RemoteAlbum> {
    val out = ArrayList<RemoteAlbum>()
    try {
        val a = JSONArray(text)
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(
                RemoteAlbum(
                    o.optString("id"),
                    o.optString("name"),
                    o.optString("artist"),
                    o.optString("coverId")
                )
            )
        }
    } catch (e: Exception) {
    }
    return out
}

fun tracksToJson(list: List<RemoteTrack>): String {
    val a = JSONArray()
    for (t in list) {
        val o = JSONObject()
        o.put("id", t.id)
        o.put("title", t.title)
        o.put("album", t.album)
        o.put("artist", t.artist)
        o.put("durationMs", t.durationMs)
        o.put("suffix", t.suffix)
        o.put("size", t.size)
        o.put("bitRate", t.bitRate)
        o.put("coverId", t.coverId)
        a.put(o)
    }
    return a.toString()
}

fun tracksFromJson(text: String): List<RemoteTrack> {
    val out = ArrayList<RemoteTrack>()
    try {
        val a = JSONArray(text)
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(
                RemoteTrack(
                    o.optString("id"),
                    o.optString("title"),
                    o.optString("album"),
                    o.optString("artist"),
                    o.optLong("durationMs"),
                    o.optString("suffix"),
                    o.optLong("size"),
                    o.optInt("bitRate"),
                    o.optString("coverId")
                )
            )
        }
    } catch (e: Exception) {
    }
    return out
}

class Subsonic(val server: Server) {
    private val base = server.url.trim().trimEnd('/')
    private val salt = "oldschool"
    private val token = md5(server.password + salt)

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private fun url(method: String, params: List<Pair<String, String>>): String {
        val sb = StringBuilder("$base/rest/$method.view?v=1.16.1&c=OldSchool&f=json&u=")
        sb.append(enc(server.user)).append("&t=").append(token).append("&s=").append(salt)
        for ((k, v) in params) sb.append('&').append(k).append('=').append(enc(v))
        return sb.toString()
    }

    private fun call(method: String, params: List<Pair<String, String>> = emptyList()): JSONObject {
        val conn = URL(url(method, params)).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 20000
        try {
            val code = conn.responseCode
            if (code != 200) throw IllegalStateException("HTTP $code")
            val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            val root = JSONObject(text)
            val r = root.optJSONObject("subsonic-response") ?: throw IllegalStateException("Bad response")
            if (r.optString("status") != "ok") {
                throw IllegalStateException(r.optJSONObject("error")?.optString("message") ?: "Server error")
            }
            return r
        } finally {
            try {
                conn.disconnect()
            } catch (e: Exception) {
            }
        }
    }

    fun ping(): Boolean = pingError() == null

    /** Null when the server answered the ping, otherwise a short reason ("HTTP 401", timeout, ...). */
    fun pingError(): String? {
        return try {
            if (call("ping").optString("status") == "ok") null else "Server error"
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    fun albums(offset: Int = 0, size: Int = 200): List<RemoteAlbum> {
        val r = call(
            "getAlbumList2",
            listOf("type" to "alphabeticalByName", "size" to size.toString(), "offset" to offset.toString())
        )
        val arr = r.optJSONObject("albumList2")?.optJSONArray("album") ?: return emptyList()
        val out = ArrayList<RemoteAlbum>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                RemoteAlbum(
                    js(o, "id"),
                    js(o, "name"),
                    js(o, "artist"),
                    js(o, "coverArt")
                )
            )
        }
        return out
    }

    fun album(id: String): List<RemoteTrack> {
        val r = call("getAlbum", listOf("id" to id))
        val arr = r.optJSONObject("album")?.optJSONArray("song") ?: return emptyList()
        val out = ArrayList<RemoteTrack>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                RemoteTrack(
                    js(o, "id"),
                    js(o, "title"),
                    js(o, "album"),
                    js(o, "artist"),
                    o.optLong("duration") * 1000L,
                    js(o, "suffix"),
                    o.optLong("size"),
                    o.optInt("bitRate"),
                    js(o, "coverArt")
                )
            )
        }
        return out
    }

    fun search(query: String): List<RemoteTrack> {
        val r = call(
            "search3",
            listOf(
                "query" to query,
                "songCount" to "40",
                "albumCount" to "0",
                "artistCount" to "0"
            )
        )
        val arr = r.optJSONObject("searchResult3")?.optJSONArray("song") ?: return emptyList()
        val out = ArrayList<RemoteTrack>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                RemoteTrack(
                    js(o, "id"),
                    js(o, "title"),
                    js(o, "album"),
                    js(o, "artist"),
                    o.optLong("duration") * 1000L,
                    js(o, "suffix"),
                    o.optLong("size"),
                    o.optInt("bitRate"),
                    js(o, "coverArt")
                )
            )
        }
        return out
    }

    fun coverUrl(coverId: String, size: Int): String =
        url("getCoverArt", listOf("id" to coverId, "size" to size.toString()))

    fun streamUrl(trackId: String, quality: Int = QUALITY_NATIVE): String {
        if (quality == QUALITY_NATIVE) return url("stream", listOf("id" to trackId, "format" to "raw"))
        val bitrate = if (quality == QUALITY_FAST) "96" else "192"
        return url("stream", listOf("id" to trackId, "format" to "mp3", "maxBitRate" to bitrate))
    }

    fun audioFiles(album: RemoteAlbum, tracks: List<RemoteTrack>, quality: Int = QUALITY_NATIVE): List<AudioFile> {
        val albumId = album.id.hashCode().toLong()
        val out = ArrayList<AudioFile>()
        for (t in tracks) {
            out.add(
                AudioFile(
                    id = t.id.hashCode().toLong(),
                    path = streamUrl(t.id, quality),
                    title = t.title.ifEmpty { t.id },
                    artist = t.artist.ifEmpty { album.artist },
                    album = t.album.ifEmpty { album.name },
                    albumId = albumId,
                    duration = t.durationMs,
                    size = t.size,
                    bitrate = t.bitRate * 1000,
                    sampleRate = 0,
                    bits = 0,
                    mime = t.suffix,
                    cover = run {
                        val cid = t.coverId.ifEmpty { album.coverId }
                        if (cid.isNotEmpty()) coverUrl(cid, 1024) else ""
                    },
                    source = server.name.ifEmpty { server.url }
                )
            )
        }
        return out
    }

    private fun md5(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val bytes = md.digest(input.toByteArray())
        val sb = StringBuilder()
        for (b in bytes) sb.append("%02x".format(b.toInt() and 0xFF))
        return sb.toString()
    }
}

object RemoteCovers {
    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private var dir: File? = null

    fun attach(context: Context) {
        val d = File(context.cacheDir, "remote_covers")
        d.mkdirs()
        dir = d
    }

    fun clearDisk() {
        try {
            dir?.listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
        }
    }

    fun load(url: String): Bitmap? {
        cache.get(url)?.let { return it }
        val file = dir?.let { File(it, hashName(url)) }
        if (file != null && file.exists()) {
            try {
                val bytes = file.readBytes()
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp != null) {
                    cache.put(url, bmp)
                    return bmp
                }
            } catch (e: Exception) {
            }
        }
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 20000
            try {
                if (conn.responseCode != 200) return null
                val bytes = conn.inputStream.use { it.readBytes() }
                if (file != null) {
                    try {
                        file.writeBytes(bytes)
                    } catch (e: Exception) {
                    }
                }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
                cache.put(url, bmp)
                bmp
            } finally {
                try {
                    conn.disconnect()
                } catch (e: Exception) {
                }
            }
        } catch (e: Exception) {
            null
        }
    }
}
