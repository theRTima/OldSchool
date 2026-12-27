package com.oldschool.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class MpdQueueTest {
    private fun entry(path: String, isDir: Boolean = false) =
        MpdEntry(path, path.substringAfterLast('/'), isDir, "", "", "", 0)

    @Test
    fun albumPlaylistStartsAtSelectedAndKeepsOrder() {
        val entries = listOf(
            entry("Artist/Album/01.flac"),
            entry("Artist/Album/02.flac"),
            entry("Artist/Album/03.flac")
        )
        val plan = mpdAlbumPlaylist(entries, "Artist/Album/02.flac")
        assertEquals(listOf("Artist/Album/02.flac", "Artist/Album/03.flac"), plan?.first)
        assertEquals(0, plan?.second)
    }

    @Test
    fun albumPlaylistLastTrackIsSingleItem() {
        val entries = listOf(entry("a/1.flac"), entry("a/2.flac"))
        val plan = mpdAlbumPlaylist(entries, "a/2.flac")
        assertEquals(listOf("a/2.flac"), plan?.first)
    }

    @Test
    fun albumPlaylistSkipsDirectoriesAndUnknownSelection() {
        val entries = listOf(entry("Artist/Album", true), entry("Artist/Album/01.flac"))
        assertEquals(listOf("Artist/Album/01.flac"), mpdAlbumPlaylist(entries, "Artist/Album/01.flac")?.first)
        assertNull(mpdAlbumPlaylist(entries, "Artist/Album"))
        assertNull(mpdAlbumPlaylist(entries, "missing.flac"))
    }

    @Test
    fun playUrisClearsQueueAddsTracksAndStartsAtPosition() {
        val server = ServerSocket(0)
        val received = Collections.synchronizedList(ArrayList<String>())
        val done = CountDownLatch(1)
        val worker = Thread {
            server.accept().use { s ->
                val out = OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)
                val inp = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                out.write("OK MPD 0.23.15\n")
                out.flush()
                val lines = ArrayList<String>()
                while (true) {
                    val line = inp.readLine() ?: break
                    lines.add(line)
                    if (line == "command_list_end") break
                }
                received.addAll(lines)
                var sub = 0
                for (l in lines) if (l != "command_list_begin" && l != "command_list_end") sub++
                for (i in 0 until sub) out.write("list_OK\n")
                out.write("OK\n")
                out.flush()
                done.countDown()
            }
        }
        worker.isDaemon = true
        worker.start()
        val client = MpdClient("127.0.0.1", server.localPort)
        assertTrue(client.connect())
        client.playUris(listOf("Artist/Album/01.flac", "Artist/Album/02 \"q\".flac"), 1)
        assertTrue(done.await(3, TimeUnit.SECONDS))
        client.close()
        server.close()
        val expected = listOf(
            "command_list_begin",
            "repeat 0",
            "random 0",
            "single 0",
            "clear",
            "add \"Artist/Album/01.flac\"",
            "add \"Artist/Album/02 \\\"q\\\".flac\"",
            "play 1",
            "command_list_end"
        )
        assertEquals(expected, received)
    }
}
