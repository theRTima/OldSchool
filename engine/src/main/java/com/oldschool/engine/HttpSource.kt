package com.oldschool.engine

import android.media.MediaDataSource
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class HttpSource(private val url: String) : MediaDataSource() {
    private val blockSize = 256 * 1024
    private var length = -1L
    private var blockStart = -1L
    private var block = ByteArray(0)
    private var closed = false

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (closed) throw IOException("source closed")
        if (size <= 0) return 0
        if (position < 0) return -1
        if (length >= 0 && position >= length) return -1
        if (position < blockStart || position >= blockStart + block.size) {
            if (!fetch(position)) return -1
        }
        val rel = (position - blockStart).toInt()
        if (rel < 0 || rel >= block.size) return -1
        val n = minOf(size, block.size - rel)
        System.arraycopy(block, rel, buffer, offset, n)
        return n
    }

    @Synchronized
    override fun getSize(): Long = length

    @Synchronized
    override fun close() {
        closed = true
        block = ByteArray(0)
    }

    private fun fetch(position: Long): Boolean {
        val end = position + blockSize - 1
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("Range", "bytes=$position-$end")
            conn.setRequestProperty("Accept-Encoding", "identity")
            val code = conn.responseCode
            if (code != 206 && code != 200) return false
            val input = conn.inputStream
            if (code == 200 && position > 0) {
                var skipped = 0L
                while (skipped < position) {
                    val s = input.skip(position - skipped)
                    if (s <= 0) break
                    skipped += s
                }
                if (skipped < position) return false
                block = readLimited(input, blockSize)
                blockStart = position
            } else {
                block = readLimited(input, blockSize)
                blockStart = if (code == 200) 0L else position
            }
            val total = parseTotal(conn.getHeaderField("Content-Range"))
            if (total >= 0) {
                length = total
            } else if (code == 200) {
                val cl = conn.contentLengthLong
                if (cl > 0) length = cl
            }
            return block.isNotEmpty()
        } catch (e: Exception) {
            return false
        } finally {
            try {
                conn?.disconnect()
            } catch (e: Exception) {
            }
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = ByteArray(limit)
        var total = 0
        try {
            while (total < limit) {
                val n = input.read(out, total, limit - total)
                if (n <= 0) break
                total += n
            }
        } catch (e: Exception) {
        }
        return if (total == limit) out else out.copyOf(total)
    }

    private fun parseTotal(range: String?): Long {
        if (range == null) return -1
        val slash = range.lastIndexOf('/')
        if (slash < 0) return -1
        return try {
            range.substring(slash + 1).trim().toLong()
        } catch (e: Exception) {
            -1
        }
    }
}
