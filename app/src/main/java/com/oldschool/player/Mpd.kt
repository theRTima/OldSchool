package com.oldschool.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable
import java.io.InputStreamReader
import java.io.OutputStreamWriter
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

class MpdClient(val host: String, val port: Int = 6600) : Closeable {
    private var socket: Socket? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null

    @Synchronized
    fun connect(timeoutMs: Int = 4000): Boolean {
        try {
            val s = Socket()
            s.connect(InetSocketAddress(host, port), timeoutMs)
            s.soTimeout = 5000
            socket = s
            reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            writer = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
            val greeting = reader?.readLine() ?: return false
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

    @Synchronized
    fun command(vararg lines: String): List<String> {
        val w = writer ?: throw IllegalStateException("Not connected")
        val r = reader ?: throw IllegalStateException("Not connected")
        for (l in lines) {
            w.write(l)
            w.write("\n")
        }
        w.flush()
        val out = ArrayList<String>()
        while (true) {
            val line = r.readLine() ?: throw IllegalStateException("Connection closed")
            if (line == "OK") break
            if (line.startsWith("ACK")) throw IllegalStateException(line)
            out.add(line)
        }
        return out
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
        command("command_list_begin", "clear", "add ${quote(uri)}", "play", "command_list_end")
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
        reader = null
        writer = null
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
