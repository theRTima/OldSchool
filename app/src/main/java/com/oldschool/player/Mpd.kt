package com.oldschool.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class MpdEntry(
    val path: String,
    val name: String,
    val isDir: Boolean,
    val title: String,
    val artist: String,
    val album: String,
    val time: Int
)

fun mpdAlbumPlaylist(entries: List<MpdEntry>, selectedPath: String): Pair<List<String>, Int>? {
    val files = entries.filter { !it.isDir }
    val start = files.indexOfFirst { it.path == selectedPath }
    if (start < 0) return null
    val uris = ArrayList<String>()
    for (i in start until files.size) uris.add(files[i].path)
    return uris to 0
}

class MpdClient(val host: String, val port: Int = 6600) : Closeable {
    private var socket: Socket? = null
    private var input: BufferedInputStream? = null
    private var output: OutputStream? = null

    @Synchronized
    fun connect(timeoutMs: Int = 4000): Boolean {
        try {
            val s = Socket()
            s.connect(InetSocketAddress(host, port), timeoutMs)
            s.soTimeout = 5000
            socket = s
            input = BufferedInputStream(s.getInputStream())
            output = s.getOutputStream()
            val greeting = readLine() ?: return false
            if (!greeting.startsWith("OK MPD")) {
                close()
                return false
            }
            return true
        } catch (e: Exception) {
            close()
            return false
        }
    }

    private fun readLine(): String? {
        val inp = input ?: return null
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val b = inp.read()
            if (b < 0) return if (out.size() == 0) null else String(out.toByteArray(), Charsets.UTF_8)
            if (b == '\n'.code) return String(out.toByteArray(), Charsets.UTF_8)
            if (b != '\r'.code) out.write(b)
        }
    }

    @Synchronized
    fun command(vararg lines: String): List<String> {
        val out = output ?: throw IllegalStateException("Not connected")
        for (l in lines) {
            out.write((l + "\n").toByteArray(Charsets.UTF_8))
        }
        out.flush()
        val res = ArrayList<String>()
        while (true) {
            val line = readLine() ?: throw IllegalStateException("Connection closed")
            if (line == "OK") break
            if (line.startsWith("ACK")) throw IllegalStateException(line)
            res.add(line)
        }
        return res
    }

    @Synchronized
    fun albumart(uri: String, offset: Int = 0, timeoutMs: Int = 6000): Pair<ByteArray, Int>? {
        val out = output ?: return null
        val inp = input ?: return null
        try {
            socket?.soTimeout = timeoutMs
            out.write(("albumart " + quote(uri) + " " + offset + "\n").toByteArray(Charsets.UTF_8))
            out.flush()
            var total = -1
            while (true) {
                val line = readLine() ?: return null
                if (line == "OK") return null
                if (line.startsWith("ACK")) return null
                if (line.startsWith("size: ")) {
                    total = line.substring(6).trim().toIntOrNull() ?: -1
                }
                if (line.startsWith("binary: ")) {
                    val n = line.substring(8).trim().toIntOrNull() ?: return null
                    if (n <= 0) return null
                    val data = ByteArray(n)
                    var read = 0
                    while (read < n) {
                        val r = inp.read(data, read, n - read)
                        if (r < 0) break
                        read += r
                    }
                    while (true) {
                        val l = readLine() ?: break
                        if (l == "OK") break
                    }
                    return if (read == n) data to total else null
                }
            }
        } catch (e: Exception) {
            return null
        } finally {
            try {
                socket?.soTimeout = 5000
            } catch (e: Exception) {
            }
        }
    }

    fun status(): Map<String, String> = pairs(command("status"))

    fun currentsong(): Map<String, String> = pairs(command("currentsong"))

    fun setVol(v: Int) {
        command("setvol ${v.coerceIn(0, 100)}")
    }

    fun pause() {
        command("pause 1")
    }

    fun resume() {
        command("pause 0")
    }

    fun play() {
        command("play")
    }

    fun stop() {
        command("stop")
    }

    fun next() {
        command("next")
    }

    fun previous() {
        command("previous")
    }

    fun playUri(uri: String) {
        playUris(listOf(uri), 0)
    }

    fun playUris(uris: List<String>, start: Int = 0) {
        if (uris.isEmpty()) return
        val lines = ArrayList<String>()
        lines.add("command_list_begin")
        lines.add("repeat 0")
        lines.add("random 0")
        lines.add("single 0")
        lines.add("clear")
        for (u in uris) lines.add("add ${quote(u)}")
        lines.add("play ${start.coerceIn(0, uris.size - 1)}")
        lines.add("command_list_end")
        command(*lines.toTypedArray())
    }

    @Synchronized
    fun searchSongs(query: String): List<MpdEntry> {
        return parseEntries(command("search any " + quote(query)))
    }

    fun list(dir: String?): List<MpdEntry> {
        val lines = if (dir.isNullOrEmpty()) command("lsinfo") else command("lsinfo ${quote(dir)}")
        return parseEntries(lines)
    }

    private fun parseEntries(lines: List<String>): List<MpdEntry> {
        val out = ArrayList<MpdEntry>()
        var cur = HashMap<String, String>()
        var kind = ""
        fun flush() {
            if (kind.isEmpty()) return
            val path = cur[kind] ?: ""
            if (kind == "directory") {
                out.add(MpdEntry(path, path.substringAfterLast('/'), true, "", "", "", 0))
            } else if (kind == "file") {
                val title = cur["Title"]?.takeIf { it.isNotBlank() } ?: path.substringAfterLast('/')
                val time = cur["Time"]?.toIntOrNull() ?: 0
                out.add(
                    MpdEntry(
                        path,
                        title,
                        false,
                        cur["Title"] ?: "",
                        cur["Artist"] ?: "",
                        cur["Album"] ?: "",
                        time
                    )
                )
            }
        }
        for (line in lines) {
            val i = line.indexOf(": ")
            val key = if (i > 0) line.substring(0, i) else line.trimEnd(':')
            val value = if (i > 0) line.substring(i + 2) else ""
            if (key == "directory" || key == "file") {
                flush()
                cur = HashMap()
                kind = key
                cur[key] = value
            } else if (kind.isNotEmpty()) {
                cur[key] = value
            }
        }
        flush()
        return out
    }

    private fun pairs(lines: List<String>): Map<String, String> {
        val out = HashMap<String, String>()
        for (l in lines) {
            val i = l.indexOf(": ")
            if (i > 0) out[l.substring(0, i)] = l.substring(i + 2)
        }
        return out
    }

    private fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            if (c == '"' || c == '\\') sb.append('\\')
            sb.append(c)
        }
        sb.append('"')
        return sb.toString()
    }

    @Synchronized
    override fun close() {
        try {
            socket?.close()
        } catch (e: Exception) {
        }
        socket = null
        input = null
        output = null
    }
}

data class FoundServer(val kind: String, val host: String, val port: Int)

object Discovery {
    const val SUBSONIC_PORT = 4533
    const val MPD_PORT = 6600

    fun localPrefix(): String? {
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (nif in Collections.list(ifaces)) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in Collections.list(nif.inetAddresses)) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val dot = ip.lastIndexOf('.')
                        if (dot > 0) return ip.substring(0, dot + 1)
                    }
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    suspend fun scan(kind: String): List<FoundServer> = withContext(Dispatchers.IO) {
        val prefix = localPrefix() ?: return@withContext emptyList()
        val port = if (kind == "mpd") MPD_PORT else SUBSONIC_PORT
        val found = Collections.synchronizedList(ArrayList<FoundServer>())
        val latch = CountDownLatch(254)
        val pool = Executors.newFixedThreadPool(48)
        for (i in 1..254) {
            val host = prefix + i
            pool.execute {
                try {
                    if (probe(host, port, kind)) found.add(FoundServer(kind, host, port))
                } finally {
                    latch.countDown()
                }
            }
        }
        latch.await(15, TimeUnit.SECONDS)
        pool.shutdownNow()
        found.toList()
    }

    private fun probe(host: String, port: Int, kind: String): Boolean {
        return try {
            val s = Socket()
            try {
                s.connect(InetSocketAddress(host, port), 250)
                s.soTimeout = 1200
                if (kind == "mpd") {
                    val buf = ByteArray(16)
                    val n = s.getInputStream().read(buf)
                    n > 0 && String(buf, 0, n).startsWith("OK MPD")
                } else {
                    val req = "GET /rest/ping.view?f=json&u=x&t=x&s=x&v=1.16.1&c=OldSchool HTTP/1.0\r\nHost: $host\r\nConnection: close\r\n\r\n"
                    val os = s.getOutputStream()
                    os.write(req.toByteArray())
                    os.flush()
                    val text = s.getInputStream().readBytes().toString(Charsets.UTF_8)
                    text.contains("subsonic-response")
                }
            } finally {
                try {
                    s.close()
                } catch (e: Exception) {
                }
            }
        } catch (e: Exception) {
            false
        }
    }
}

object MpdSession {
    var client: MpdClient? = null
    var connected by mutableStateOf(false)
    var status by mutableStateOf<Map<String, String>>(emptyMap())
    var song by mutableStateOf<Map<String, String>>(emptyMap())
    var entries by mutableStateOf<List<MpdEntry>>(emptyList())
    var dir by mutableStateOf("")
    var error by mutableStateOf("")
    var host by mutableStateOf("")
    var port by mutableStateOf(6600)
    private val dirCache = HashMap<String, List<MpdEntry>>()

    fun invalidateDirs() {
        dirCache.clear()
    }

    fun connect(h: String, p: Int): Boolean {
        disconnect()
        dirCache.clear()
        val c = MpdClient(h, p)
        val ok = c.connect()
        if (!ok) return false
        client = c
        host = h
        port = p
        status = emptyMap()
        song = emptyMap()
        entries = emptyList()
        dir = ""
        error = ""
        connected = true
        return true
    }

    fun disconnect() {
        try {
            client?.close()
        } catch (e: Exception) {
        }
        client = null
        connected = false
        status = emptyMap()
        song = emptyMap()
        entries = emptyList()
        dir = ""
        dirCache.clear()
    }

    fun refresh() {
        val c = client ?: return
        status = c.status()
        song = c.currentsong()
    }

    fun playFrom(entry: MpdEntry) {
        val c = client ?: return
        val plan = mpdAlbumPlaylist(entries.toList(), entry.path)
        if (plan == null) {
            c.playUri(entry.path)
            return
        }
        c.playUris(plan.first, plan.second)
    }

    fun loadDir(path: String) {
        val c = client ?: return
        val cached = dirCache[path]
        if (cached != null) {
            entries = cached
            dir = path
            return
        }
        val list = c.list(path.ifEmpty { null })
        dirCache[path] = list
        entries = list
        dir = path
    }
}

data class ConnectionEntry(
    val kind: String,
    val name: String,
    val host: String,
    val port: Int,
    val url: String,
    val user: String
)

object ConnectionHistory {
    private const val MAX = 8

    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun all(c: Context): List<ConnectionEntry> {
        val raw = prefs(c).getString("connection_history", null) ?: return emptyList()
        val out = ArrayList<ConnectionEntry>()
        try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(
                    ConnectionEntry(
                        o.optString("kind"),
                        o.optString("name"),
                        o.optString("host"),
                        o.optInt("port"),
                        o.optString("url"),
                        o.optString("user")
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun same(a: ConnectionEntry, b: ConnectionEntry): Boolean =
        a.kind == b.kind && a.host == b.host && a.port == b.port && a.url == b.url

    private fun save(c: Context, list: List<ConnectionEntry>) {
        val a = JSONArray()
        for (e in list) {
            val o = JSONObject()
            o.put("kind", e.kind)
            o.put("name", e.name)
            o.put("host", e.host)
            o.put("port", e.port)
            o.put("url", e.url)
            o.put("user", e.user)
            a.put(o)
        }
        prefs(c).edit().putString("connection_history", a.toString()).apply()
    }

    fun add(c: Context, e: ConnectionEntry) {
        val list = all(c).filterNot { same(it, e) }.toMutableList()
        list.add(0, e)
        while (list.size > MAX) list.removeAt(list.size - 1)
        save(c, list)
    }

    fun remove(c: Context, e: ConnectionEntry) {
        save(c, all(c).filterNot { same(it, e) })
    }
}

object MpdCovers {
    private val cache = object : android.util.LruCache<String, android.graphics.Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount
    }
    private val misses = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var dirFile: File? = null

    fun attach(context: Context) {
        val d = File(context.cacheDir, "mpd_covers")
        d.mkdirs()
        dirFile = d
    }

    fun clearDisk() {
        try {
            dirFile?.listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
        }
    }

    private fun diskFile(base: String): File? = dirFile?.let { File(it, hashName(base)) }

    private fun readDisk(base: String, maxPx: Int): android.graphics.Bitmap? {
        val f = diskFile(base) ?: return null
        if (!f.exists()) return null
        return try {
            val bytes = f.readBytes()
            if (bytes.isEmpty()) null else decodeToBitmap(bytes, maxPx)
        } catch (e: Exception) {
            null
        }
    }

    private fun writeDisk(base: String, bytes: ByteArray) {
        val f = diskFile(base) ?: return
        try {
            f.writeBytes(bytes)
        } catch (e: Exception) {
        }
    }

    fun loadFile(client: MpdClient?, uri: String, maxPx: Int = 384): android.graphics.Bitmap? {
        if (client == null || uri.isEmpty()) return null
        val base = "f:" + uri
        val key = base + ":" + maxPx
        cache.get(key)?.let { return it }
        if (key in misses) return null
        readDisk(base, maxPx)?.let {
            cache.put(key, it)
            return it
        }
        val bytes = fetch(client, uri)
        val bmp = decodeToBitmap(bytes, maxPx)
        if (bmp == null) {
            rememberMiss(key)
            return null
        }
        if (bytes != null) writeDisk(base, bytes)
        cache.put(key, bmp)
        return bmp
    }

    fun loadDir(client: MpdClient?, dir: String, maxPx: Int = 256): android.graphics.Bitmap? {
        if (client == null || dir.isEmpty()) return null
        val base = "d:" + dir
        val key = base + ":" + maxPx
        cache.get(key)?.let { return it }
        if (key in misses) return null
        readDisk(base, maxPx)?.let {
            cache.put(key, it)
            return it
        }
        val first = firstFile(client, dir, 0)
        if (first == null) {
            rememberMiss(key)
            return null
        }
        val bytes = fetch(client, first)
        val bmp = decodeToBitmap(bytes, maxPx)
        if (bmp == null) {
            rememberMiss(key)
            return null
        }
        if (bytes != null) writeDisk(base, bytes)
        cache.put(key, bmp)
        return bmp
    }

    private fun firstFile(client: MpdClient, dir: String, depth: Int): String? {
        val entries = try {
            client.list(dir)
        } catch (e: Exception) {
            return null
        }
        entries.firstOrNull { !it.isDir }?.let { return it.path }
        if (depth >= 2) return null
        val sub = entries.firstOrNull { it.isDir } ?: return null
        return firstFile(client, sub.path, depth + 1)
    }

    fun clear() {
        cache.evictAll()
        misses.clear()
    }

    private fun rememberMiss(key: String) {
        if (misses.size > 200) misses.clear()
        misses.add(key)
    }

    private fun fetch(client: MpdClient, uri: String): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        var offset = 0
        var total = -1
        while (true) {
            val res = try {
                client.albumart(uri, offset)
            } catch (e: Exception) {
                null
            } ?: break
            val data = res.first
            if (res.second > 0) total = res.second
            out.write(data)
            offset += data.size
            if (data.isEmpty()) break
            if (total > 0 && offset >= total) break
            if (offset > 8 * 1024 * 1024) break
            if (offset == data.size && total <= 0 && data.size < 8192) break
        }
        val bytes = out.toByteArray()
        return if (bytes.isNotEmpty()) bytes else null
    }

    private fun decodeToBitmap(bytes: ByteArray?, maxPx: Int): android.graphics.Bitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        return try {
            val opts = android.graphics.BitmapFactory.Options()
            opts.inJustDecodeBounds = true
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            val max = maxOf(opts.outWidth, opts.outHeight)
            if (max <= 0) return null
            var sample = 1
            while (max / (sample * 2) >= maxPx) sample *= 2
            val o = android.graphics.BitmapFactory.Options()
            o.inSampleSize = sample
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        } catch (e: Exception) {
            null
        }
    }
}
