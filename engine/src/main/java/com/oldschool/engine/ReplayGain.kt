package com.oldschool.engine

import java.io.ByteArrayOutputStream
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.math.log10

enum class ReplayGainMode { OFF, AUTO, TRACK, ALBUM }

data class ReplayGainConfig(
    val mode: ReplayGainMode = ReplayGainMode.OFF,
    val preventClipping: Boolean = true
)

data class RgTags(
    val trackGainDb: Double? = null,
    val trackPeak: Double? = null,
    val albumGainDb: Double? = null,
    val albumPeak: Double? = null
)

object ReplayGain {
    private const val MAX_ID3_SIZE = 8 * 1024 * 1024
    private const val MAX_TAG_BYTES = 8 * 1024 * 1024
    private const val MAX_MP4_DEPTH = 8

    private val UTF16 = Charset.forName("UTF-16")
    private val UTF16BE = Charset.forName("UTF-16BE")
    private val GAIN_REGEX = Regex("""^\s*([+-]?\d+(?:[.,]\d+)?)\s*(?:db)?\s*$""", RegexOption.IGNORE_CASE)

    fun read(path: String): RgTags? {
        var raf: RandomAccessFile? = null
        return try {
            raf = RandomAccessFile(path, "r")
            val len = raf.length()
            if (len < 12) return null
            val head = readAt(raf, 0, 12) ?: return null
            val s0 = String(head, 0, 4, StandardCharsets.ISO_8859_1)
            val s1 = String(head, 4, 4, StandardCharsets.ISO_8859_1)
            val s2 = String(head, 8, 4, StandardCharsets.ISO_8859_1)
            when {
                s0 == "fLaC" -> parseFlac(raf, len)
                startsWith(head, 0, "ID3") -> {
                    val major = u8(head, 3)
                    if (major !in 2..4) null else parseId3At(raf, 0, len)
                }
                s0 == "OggS" -> parseOgg(raf, len)
                s0 == "RIFF" && s2 == "WAVE" -> parseWav(raf, len)
                s0 == "DSD " -> parseDsf(raf, len)
                s1 == "ftyp" -> parseMp4(raf, len)
                else -> null
            }
        } catch (e: Throwable) {
            null
        } finally {
            try { raf?.close() } catch (e: Throwable) { /* ignore */ }
        }
    }

    fun gainDb(tags: RgTags?, cfg: ReplayGainConfig): Double {
        if (cfg.mode == ReplayGainMode.OFF || tags == null) return 0.0
        var db: Double
        var peak: Double?
        when (cfg.mode) {
            ReplayGainMode.OFF -> return 0.0
            ReplayGainMode.ALBUM -> {
                if (tags.albumGainDb != null) {
                    db = tags.albumGainDb
                    peak = tags.albumPeak
                } else if (tags.trackGainDb != null) {
                    db = tags.trackGainDb
                    peak = tags.trackPeak
                } else {
                    return 0.0
                }
            }
            ReplayGainMode.AUTO, ReplayGainMode.TRACK -> {
                if (tags.trackGainDb != null) {
                    db = tags.trackGainDb
                    peak = tags.trackPeak
                } else if (tags.albumGainDb != null) {
                    db = tags.albumGainDb
                    peak = tags.albumPeak
                } else {
                    return 0.0
                }
            }
        }
        if (!db.isFinite()) return 0.0
        if (db > 20.0) db = 20.0
        if (db < -20.0) db = -20.0
        if (cfg.preventClipping && peak != null && peak.isFinite() && peak > 0.0) {
            val limit = -20.0 * log10(peak)
            if (db > limit) db = limit
        }
        if (db < -24.0) db = -24.0
        return db
    }

    fun parseGainDb(text: String): Double? {
        val m = GAIN_REGEX.matchEntire(text) ?: return null
        val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        if (!v.isFinite()) return null
        return v.coerceIn(-20.0, 20.0)
    }

    fun parsePeak(text: String): Double? {
        val v = text.trim().toDoubleOrNull() ?: return null
        if (!v.isFinite() || v <= 0.0 || v > 4.0) return null
        return v
    }

    fun parseR128(text: String): Double? {
        val v = text.trim().toIntOrNull() ?: return null
        return (v / 256.0 + 5.0).coerceIn(-20.0, 20.0)
    }

    // --- tag collection -----------------------------------------------------

    private class TagsBuilder {
        private var trackGain: Double? = null
        private var trackPeak: Double? = null
        private var albumGain: Double? = null
        private var albumPeak: Double? = null
        private var r128Track: Double? = null
        private var r128Album: Double? = null
        private var seenTrackGain = false
        private var seenTrackPeak = false
        private var seenAlbumGain = false
        private var seenAlbumPeak = false
        private var seenR128Track = false
        private var seenR128Album = false

        fun put(key: String, raw: String) {
            val value = clean(raw)
            if (value.isEmpty()) return
            when (key.uppercase()) {
                "REPLAYGAIN_TRACK_GAIN" -> if (!seenTrackGain) {
                    seenTrackGain = true
                    trackGain = parseGainDb(value)
                }
                "REPLAYGAIN_TRACK_PEAK" -> if (!seenTrackPeak) {
                    seenTrackPeak = true
                    trackPeak = parsePeak(value)
                }
                "REPLAYGAIN_ALBUM_GAIN" -> if (!seenAlbumGain) {
                    seenAlbumGain = true
                    albumGain = parseGainDb(value)
                }
                "REPLAYGAIN_ALBUM_PEAK" -> if (!seenAlbumPeak) {
                    seenAlbumPeak = true
                    albumPeak = parsePeak(value)
                }
                "R128_TRACK_GAIN" -> if (!seenR128Track) {
                    seenR128Track = true
                    r128Track = parseR128(value)
                }
                "R128_ALBUM_GAIN" -> if (!seenR128Album) {
                    seenR128Album = true
                    r128Album = parseR128(value)
                }
            }
        }

        fun putRva2(gainDb: Double, peak: Double?) {
            if (!gainDb.isFinite()) return
            if (!seenTrackGain) {
                seenTrackGain = true
                trackGain = gainDb
            }
            if (peak != null && peak.isFinite() && !seenTrackPeak) {
                seenTrackPeak = true
                trackPeak = peak
            }
        }

        fun build(allowR128: Boolean): RgTags = RgTags(
            trackGainDb = trackGain ?: if (allowR128) r128Track else null,
            trackPeak = trackPeak,
            albumGainDb = albumGain ?: if (allowR128) r128Album else null,
            albumPeak = albumPeak
        )
    }

    // --- FLAC ---------------------------------------------------------------

    private fun parseFlac(raf: RandomAccessFile, fileLen: Long): RgTags? {
        var pos = 4L
        var blocks = 0
        while (pos + 4 <= fileLen && blocks < 100000) {
            val hdr = readAt(raf, pos, 4) ?: return null
            val b0 = u8(hdr, 0)
            val last = (b0 and 0x80) != 0
            val type = b0 and 0x7F
            val length = be24(hdr, 1).toLong()
            val dataPos = pos + 4
            if (dataPos + length > fileLen) return null
            if (type == 4) {
                if (length > MAX_TAG_BYTES) return null
                val data = readAt(raf, dataPos, length.toInt()) ?: return null
                return parseVorbisComment(data, 0, data.size, allowR128 = false) ?: RgTags()
            }
            pos = dataPos + length
            blocks++
            if (last) break
        }
        return RgTags()
    }

    // --- Vorbis comment -----------------------------------------------------

    private fun parseVorbisComment(data: ByteArray, offset: Int, limit: Int, allowR128: Boolean): RgTags? {
        val tags = TagsBuilder()
        var p = offset
        if (p + 4 > limit) return null
        val vendorLen = le32u(data, p)
        p += 4
        if (vendorLen < 0 || vendorLen > (limit - p).toLong()) return null
        p += vendorLen.toInt()
        if (p + 4 > limit) return null
        val count = le32u(data, p)
        p += 4
        if (count < 0 || count > 1000000L) return null
        var i = 0L
        while (i < count) {
            if (p + 4 > limit) break
            val entryLen = le32u(data, p)
            p += 4
            if (entryLen < 0 || entryLen > (limit - p).toLong()) break
            val s = String(data, p, entryLen.toInt(), StandardCharsets.UTF_8)
            p += entryLen.toInt()
            val eq = s.indexOf('=')
            if (eq > 0) {
                val key = clean(s.substring(0, eq))
                val value = s.substring(eq + 1)
                tags.put(key, value)
            }
            i++
        }
        return tags.build(allowR128)
    }

    // --- Ogg ----------------------------------------------------------------

    private fun parseOgg(raf: RandomAccessFile, fileLen: Long): RgTags? {
        var pos = 0L
        var pageCount = 0
        var packetIndex = 0
        val packet = ByteArrayOutputStream()
        while (pos + 27 <= fileLen && pageCount < 20000) {
            val hdr = readAt(raf, pos, 27) ?: return null
            if (!startsWith(hdr, 0, "OggS")) return null
            val segCount = u8(hdr, 26)
            val segBytes = readAt(raf, pos + 27, segCount) ?: return null
            var payloadLen = 0
            var i = 0
            while (i < segCount) {
                payloadLen += u8(segBytes, i)
                i++
            }
            val payloadStart = pos + 27 + segCount
            if (payloadStart + payloadLen > fileLen) return null
            val payload = if (payloadLen > 0) {
                readAt(raf, payloadStart, payloadLen) ?: return null
            } else {
                ByteArray(0)
            }
            var p = 0
            i = 0
            while (i < segCount) {
                val l = u8(segBytes, i)
                if (l > 0) {
                    if (packet.size() + l > MAX_TAG_BYTES) return null
                    packet.write(payload, p, l)
                }
                p += l
                if (l < 255) {
                    if (packetIndex == 1) {
                        val data = packet.toByteArray()
                        return parseOggCommentPacket(data)
                    }
                    packet.reset()
                    packetIndex++
                    if (packetIndex > 1) return null
                }
                i++
            }
            pos = payloadStart + payloadLen
            pageCount++
        }
        return null
    }

    private fun parseOggCommentPacket(data: ByteArray): RgTags? {
        if (data.size >= 7 && u8(data, 0) == 3 &&
            data[1] == 'v'.code.toByte() && data[2] == 'o'.code.toByte() &&
            data[3] == 'r'.code.toByte() && data[4] == 'b'.code.toByte() &&
            data[5] == 'i'.code.toByte() && data[6] == 's'.code.toByte()
        ) {
            return parseVorbisComment(data, 7, data.size, allowR128 = false)
        }
        if (data.size >= 8 && startsWith(data, 0, "OpusTags")) {
            return parseVorbisComment(data, 8, data.size, allowR128 = true)
        }
        return null
    }

    // --- ID3v2 --------------------------------------------------------------

    private fun parseId3At(raf: RandomAccessFile, offset: Long, fileLen: Long): RgTags? {
        val header = readAt(raf, offset, 10) ?: return null
        if (!startsWith(header, 0, "ID3")) return null
        val major = u8(header, 3)
        if (major !in 2..4) return null
        val size = syncsafe(header, 6)
        if (size < 0 || size > MAX_ID3_SIZE) return null
        if (offset + 10 + size > fileLen) return null
        val body = if (size > 0) readAt(raf, offset + 10, size) ?: return null else ByteArray(0)
        return parseId3Tag(major, u8(header, 5), body)
    }

    private fun parseId3Bytes(bytes: ByteArray): RgTags? {
        if (bytes.size < 10) return null
        if (!startsWith(bytes, 0, "ID3")) return null
        val major = u8(bytes, 3)
        if (major !in 2..4) return null
        val size = syncsafe(bytes, 6)
        if (size < 0 || size > MAX_ID3_SIZE) return null
        if (size > bytes.size - 10) return null
        val body = bytes.copyOfRange(10, 10 + size)
        return parseId3Tag(major, u8(bytes, 5), body)
    }

    private fun parseId3Tag(major: Int, flags: Int, rawBody: ByteArray): RgTags? {
        val body = if ((flags and 0x80) != 0) deunsynchronise(rawBody) else rawBody
        val tags = TagsBuilder()
        var p = 0
        if (major >= 3 && (flags and 0x40) != 0) {
            if (body.size >= 4) {
                p = if (major == 3) {
                    val extSize = be32u(body, 0)
                    if (extSize > body.size) return tags.build(false)
                    4 + extSize.toInt()
                } else {
                    val extSize = syncsafe(body, 0)
                    if (extSize > body.size) return tags.build(false)
                    extSize
                }
            }
        }
        if (major == 2) {
            while (p + 6 <= body.size) {
                if (body[p].toInt() == 0) break
                val id = String(body, p, 3, StandardCharsets.ISO_8859_1)
                val size = be24(body, p + 3)
                val frameStart = p + 6
                if (size <= 0 || frameStart + size > body.size) break
                val frame = body.copyOfRange(frameStart, frameStart + size)
                when (id.uppercase()) {
                    "TXX" -> parseTxxx(frame, tags)
                    "RVA" -> { /* v2.2 RVA frame not supported */ }
                }
                p = frameStart + size
            }
        } else {
            while (p + 10 <= body.size) {
                if (body[p].toInt() == 0) break
                val id = String(body, p, 4, StandardCharsets.ISO_8859_1)
                val size = if (major == 4) syncsafe(body, p + 4) else be32(body, p + 4)
                if (size <= 0 || p + 10 + size > body.size) break
                val formatFlags = u8(body, p + 9)
                var frameStart = p + 10
                var frameEnd = frameStart + size
                var unsync = (flags and 0x80) != 0
                if (major == 4) {
                    if ((formatFlags and 0x02) != 0) unsync = true
                    if ((formatFlags and 0x01) != 0) {
                        frameStart += 4
                    }
                }
                if (frameStart <= frameEnd) {
                    var frame = body.copyOfRange(frameStart, frameEnd)
                    if (unsync && (flags and 0x80) == 0) frame = deunsynchronise(frame)
                    when (id.uppercase()) {
                        "TXXX" -> parseTxxx(frame, tags)
                        "RVA2" -> parseRva2(frame, tags)
                    }
                }
                p += 10 + size
            }
        }
        return tags.build(false)
    }

    private fun deunsynchronise(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size)
        var i = 0
        while (i < data.size) {
            val b = data[i].toInt() and 0xFF
            out.write(b)
            if (b == 0xFF && i + 1 < data.size && (data[i + 1].toInt() and 0xFF) == 0x00) {
                i += 2
            } else {
                i++
            }
        }
        return out.toByteArray()
    }

    private fun parseTxxx(body: ByteArray, tags: TagsBuilder) {
        if (body.isEmpty()) return
        val enc = u8(body, 0)
        val desc: String
        val value: String
        when (enc) {
            0, 3 -> {
                val cs = if (enc == 0) StandardCharsets.ISO_8859_1 else StandardCharsets.UTF_8
                var i = 1
                while (i < body.size && body[i].toInt() != 0) i++
                if (i >= body.size) {
                    desc = String(body, 1, body.size - 1, cs)
                    value = ""
                } else {
                    desc = String(body, 1, i - 1, cs)
                    value = String(body, i + 1, body.size - i - 1, cs)
                }
            }
            1, 2 -> {
                val cs = if (enc == 1) UTF16 else UTF16BE
                var i = 1
                var term = -1
                while (i + 1 < body.size) {
                    if (body[i].toInt() == 0 && body[i + 1].toInt() == 0) {
                        term = i
                        break
                    }
                    i += 2
                }
                if (term < 0) {
                    desc = String(body, 1, body.size - 1, cs)
                    value = ""
                } else {
                    desc = String(body, 1, term - 1, cs)
                    value = String(body, term + 2, body.size - term - 2, cs)
                }
            }
            else -> return
        }
        tags.put(clean(desc), value)
    }

    private fun parseRva2(body: ByteArray, tags: TagsBuilder) {
        var i = 0
        while (i < body.size && body[i].toInt() != 0) i++
        if (i >= body.size) return
        i++ // terminate ident
        if (i + 3 > body.size) return
        val channel = u8(body, i)
        i++
        val volRaw = (u8(body, i) shl 8) or u8(body, i + 1)
        i += 2
        val gain = volRaw.toShort().toInt() / 512.0
        var peak: Double? = null
        if (i < body.size) {
            val bits = u8(body, i)
            i++
            if (bits > 0) {
                val n = (bits + 7) / 8
                if (i + n <= body.size) {
                    var v = 0.0
                    var k = 0
                    while (k < n) {
                        v = v * 256.0 + u8(body, i + k)
                        k++
                    }
                    peak = v / Math.pow(2.0, (bits - 1).toDouble())
                }
            }
        }
        if (channel == 1) tags.putRva2(gain, peak)
    }

    // --- MP4 / M4A ----------------------------------------------------------

    private fun parseMp4(raf: RandomAccessFile, fileLen: Long): RgTags? {
        val tags = TagsBuilder()
        if (!walkMp4(raf, 0L, fileLen, 0, tags)) return null
        return tags.build(false)
    }

    private fun walkMp4(raf: RandomAccessFile, start: Long, end: Long, depth: Int, tags: TagsBuilder): Boolean {
        if (depth > MAX_MP4_DEPTH) return false
        var pos = start
        while (pos + 8 <= end) {
            val hdr = readAt(raf, pos, 8) ?: return false
            var size = be32u(hdr, 0)
            val type = String(hdr, 4, 4, StandardCharsets.ISO_8859_1)
            var headerSize = 8L
            if (size == 1L) {
                if (pos + 16 > end) return false
                val ext = readAt(raf, pos + 8, 8) ?: return false
                size = be64(ext, 0)
                if (size < 0) return false
                headerSize = 16L
            } else if (size == 0L) {
                size = end - pos
            }
            if (size < headerSize || pos + size > end) return false
            val cs = pos + headerSize
            val ce = pos + size
            when (type) {
                "moov", "udta", "ilst" -> {
                    if (!walkMp4(raf, cs, ce, depth + 1, tags)) return false
                }
                "meta" -> {
                    if (cs + 4 > ce) return false
                    if (!walkMp4(raf, cs + 4, ce, depth + 1, tags)) return false
                }
                "----" -> {
                    if (!parseMp4Freeform(raf, cs, ce, tags)) return false
                }
            }
            pos += size
        }
        return true
    }

    private fun parseMp4Freeform(raf: RandomAccessFile, start: Long, end: Long, tags: TagsBuilder): Boolean {
        var pos = start
        var name: String? = null
        var dataText: String? = null
        while (pos + 8 <= end) {
            val hdr = readAt(raf, pos, 8) ?: return false
            var size = be32u(hdr, 0)
            val type = String(hdr, 4, 4, StandardCharsets.ISO_8859_1)
            var headerSize = 8L
            if (size == 1L) {
                if (pos + 16 > end) return false
                val ext = readAt(raf, pos + 8, 8) ?: return false
                size = be64(ext, 0)
                if (size < 0) return false
                headerSize = 16L
            } else if (size == 0L) {
                size = end - pos
            }
            if (size < headerSize || pos + size > end) return false
            val cs = pos + headerSize
            val ce = pos + size
            val payloadLen = (ce - cs).coerceAtMost(1024L * 1024L).toInt()
            when (type) {
                "name" -> {
                    val b = if (payloadLen > 0) readAt(raf, cs, payloadLen) ?: return false else ByteArray(0)
                    name = decodeMp4Text(b)
                }
                "data" -> {
                    val b = if (payloadLen > 0) readAt(raf, cs, payloadLen) ?: return false else ByteArray(0)
                    if (b.size >= 8) {
                        dataText = clean(String(b, 8, b.size - 8, StandardCharsets.UTF_8))
                    }
                }
            }
            pos += size
        }
        if (name != null && dataText != null) {
            val key = clean(name).lowercase()
            if (key.isNotEmpty()) tags.put(key, dataText)
        }
        return true
    }

    private fun decodeMp4Text(b: ByteArray): String {
        val start = if (b.size >= 4 && u8(b, 0) == 0 && u8(b, 1) == 0 && u8(b, 2) == 0 && u8(b, 3) == 0) 4 else 0
        return clean(String(b, start, b.size - start, StandardCharsets.UTF_8))
    }

    // --- WAV ----------------------------------------------------------------

    private fun parseWav(raf: RandomAccessFile, fileLen: Long): RgTags? {
        var pos = 12L
        var result: RgTags? = null
        var chunks = 0
        while (pos + 8 <= fileLen && chunks < 100000) {
            val h = readAt(raf, pos, 8) ?: return null
            val id = String(h, 0, 4, StandardCharsets.ISO_8859_1)
            val size = le32u(h, 4)
            val dataStart = pos + 8
            if (dataStart + size > fileLen) return null
            if ((id == "id3 " || id == "ID3 ") && result == null) {
                if (size > MAX_ID3_SIZE) return null
                val bytes = if (size > 0) readAt(raf, dataStart, size.toInt()) ?: return null else ByteArray(0)
                result = parseId3Bytes(bytes) ?: return null
            }
            pos = dataStart + size + (size and 1L)
            chunks++
        }
        return result ?: RgTags()
    }

    // --- DSF ----------------------------------------------------------------

    private fun parseDsf(raf: RandomAccessFile, fileLen: Long): RgTags? {
        if (fileLen < 28) return null
        val ptrBytes = readAt(raf, 20, 8) ?: return null
        val ptr = le64(ptrBytes, 0)
        if (ptr == 0L) return RgTags()
        if (ptr < 0 || ptr >= fileLen) return null
        return parseId3At(raf, ptr, fileLen)
    }

    // --- helpers ------------------------------------------------------------

    private fun readAt(raf: RandomAccessFile, pos: Long, length: Int): ByteArray? {
        if (pos < 0 || length < 0) return null
        val len = raf.length()
        if (pos > len || pos + length > len) return null
        if (length == 0) return ByteArray(0)
        val buf = ByteArray(length)
        raf.seek(pos)
        raf.readFully(buf)
        return buf
    }

    private fun startsWith(b: ByteArray, off: Int, s: String): Boolean {
        if (off < 0 || off + s.length > b.size) return false
        var i = 0
        while (i < s.length) {
            if ((b[off + i].toInt() and 0xFF) != s[i].code) return false
            i++
        }
        return true
    }

    private fun clean(s: String): String = s.trim().trim('\u0000').trim()

    private fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 0xFF

    private fun be24(b: ByteArray, o: Int): Int =
        (u8(b, o) shl 16) or (u8(b, o + 1) shl 8) or u8(b, o + 2)

    private fun be32(b: ByteArray, o: Int): Int =
        (u8(b, o) shl 24) or (u8(b, o + 1) shl 16) or (u8(b, o + 2) shl 8) or u8(b, o + 3)

    private fun be32u(b: ByteArray, o: Int): Long =
        (u8(b, o).toLong() shl 24) or (u8(b, o + 1).toLong() shl 16) or
            (u8(b, o + 2).toLong() shl 8) or u8(b, o + 3).toLong()

    private fun be64(b: ByteArray, o: Int): Long {
        var v = 0L
        var i = 0
        while (i < 8) {
            v = (v shl 8) or u8(b, o + i).toLong()
            i++
        }
        return v
    }

    private fun le32u(b: ByteArray, o: Int): Long =
        u8(b, o).toLong() or (u8(b, o + 1).toLong() shl 8) or
            (u8(b, o + 2).toLong() shl 16) or (u8(b, o + 3).toLong() shl 24)

    private fun le64(b: ByteArray, o: Int): Long {
        var v = 0L
        var i = 7
        while (i >= 0) {
            v = (v shl 8) or u8(b, o + i).toLong()
            i--
        }
        return v
    }

    private fun syncsafe(b: ByteArray, o: Int): Int =
        ((u8(b, o) and 0x7F) shl 21) or ((u8(b, o + 1) and 0x7F) shl 14) or
            ((u8(b, o + 2) and 0x7F) shl 7) or (u8(b, o + 3) and 0x7F)
}
