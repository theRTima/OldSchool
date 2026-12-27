package com.oldschool.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.math.log10

class ReplayGainTest {

    private val tmpDir: File by lazy { Files.createTempDirectory("replaygain-test").toFile() }

    private fun writeTemp(name: String, data: ByteArray): String {
        val f = File(tmpDir, name)
        f.writeBytes(data)
        return f.absolutePath
    }

    private fun assertClose(expected: Double, actual: Double?, delta: Double = 1e-9) {
        assertNotNull(actual)
        assertEquals(expected, actual!!, delta)
    }

    // --- encoding helpers ---------------------------------------------------

    private fun le32Bytes(v: Long): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte()
    )

    private fun le64Bytes(v: Long): ByteArray = ByteArray(8) { i -> ((v shr (8 * i)) and 0xFF).toByte() }

    private fun be32Bytes(v: Long): ByteArray = byteArrayOf(
        ((v shr 24) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte()
    )

    private fun be64Bytes(v: Long): ByteArray = ByteArray(8) { i -> ((v shr (8 * (7 - i))) and 0xFF).toByte() }

    private fun be24Bytes(v: Int): ByteArray = byteArrayOf(
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte()
    )

    private fun syncsafeBytes(v: Int): ByteArray = byteArrayOf(
        ((v shr 21) and 0x7F).toByte(),
        ((v shr 14) and 0x7F).toByte(),
        ((v shr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte()
    )

    private fun ByteArrayOutputStream.w(b: ByteArray) = write(b, 0, b.size)

    private fun vorbisCommentBlock(vendor: String, entries: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        val v = vendor.toByteArray(StandardCharsets.UTF_8)
        out.w(le32Bytes(v.size.toLong()))
        out.w(v)
        out.w(le32Bytes(entries.size.toLong()))
        for (e in entries) {
            val b = e.toByteArray(StandardCharsets.UTF_8)
            out.w(le32Bytes(b.size.toLong()))
            out.w(b)
        }
        return out.toByteArray()
    }

    // FLAC: STREAMINFO zero block + PADDING + VORBIS_COMMENT (last)
    private fun flacFile(comments: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        out.w("fLaC".toByteArray(StandardCharsets.ISO_8859_1))
        out.write(0x00) // STREAMINFO, not last
        out.w(be24Bytes(34))
        out.w(ByteArray(34))
        out.write(0x01) // PADDING, not last
        out.w(be24Bytes(10))
        out.w(ByteArray(10))
        val vc = vorbisCommentBlock("oldschool-test", comments)
        out.write(0x84) // VORBIS_COMMENT + last flag
        out.w(be24Bytes(vc.size))
        out.w(vc)
        return out.toByteArray()
    }

    // --- ID3 helpers --------------------------------------------------------

    private fun id3Frame(major: Int, id: String, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        if (major == 2) {
            out.w(id.toByteArray(StandardCharsets.ISO_8859_1))
            out.w(be24Bytes(body.size))
        } else {
            out.w(id.toByteArray(StandardCharsets.ISO_8859_1))
            out.w(if (major == 4) syncsafeBytes(body.size) else be32Bytes(body.size.toLong()))
            out.write(0)
            out.write(0)
        }
        out.w(body)
        return out.toByteArray()
    }

    private fun id3Tag(major: Int, frames: ByteArray, flags: Int = 0): ByteArray {
        val out = ByteArrayOutputStream()
        out.w("ID3".toByteArray(StandardCharsets.ISO_8859_1))
        out.write(major)
        out.write(0)
        out.write(flags)
        out.w(syncsafeBytes(frames.size))
        out.w(frames)
        return out.toByteArray()
    }

    private fun txxxBody(enc: Int, desc: String, value: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(enc)
        when (enc) {
            0 -> {
                out.w(desc.toByteArray(StandardCharsets.ISO_8859_1))
                out.write(0)
                out.w(value.toByteArray(StandardCharsets.ISO_8859_1))
            }
            1 -> {
                out.w(desc.toByteArray(Charsets.UTF_16))
                out.write(0)
                out.write(0)
                out.w(value.toByteArray(Charsets.UTF_16))
            }
            2 -> {
                out.w(desc.toByteArray(Charsets.UTF_16BE))
                out.write(0)
                out.write(0)
                out.w(value.toByteArray(Charsets.UTF_16BE))
            }
            3 -> {
                out.w(desc.toByteArray(StandardCharsets.UTF_8))
                out.write(0)
                out.w(value.toByteArray(StandardCharsets.UTF_8))
            }
        }
        return out.toByteArray()
    }

    private fun rva2Body(ident: String, channel: Int, gainDb: Double, peakBits: Int, peakValue: Long): ByteArray {
        val out = ByteArrayOutputStream()
        out.w(ident.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(0)
        out.write(channel)
        val raw = Math.round(gainDb * 512.0).toInt() and 0xFFFF
        out.write((raw shr 8) and 0xFF)
        out.write(raw and 0xFF)
        out.write(peakBits)
        if (peakBits > 0) {
            val n = (peakBits + 7) / 8
            var k = n - 1
            while (k >= 0) {
                out.write(((peakValue shr (8 * k)) and 0xFF).toInt())
                k--
            }
        }
        return out.toByteArray()
    }

    // --- Ogg helpers --------------------------------------------------------

    private fun oggPage(headerType: Int, seq: Int, packet: ByteArray, serial: Int = 0x1234): ByteArray {
        val lacing = ByteArrayOutputStream()
        var remaining = packet.size
        while (remaining >= 255) {
            lacing.write(255)
            remaining -= 255
        }
        lacing.write(remaining)
        val segs = lacing.toByteArray()
        val out = ByteArrayOutputStream()
        out.w("OggS".toByteArray(StandardCharsets.ISO_8859_1))
        out.write(0) // version
        out.write(headerType)
        out.w(ByteArray(8)) // granule
        out.w(le32Bytes(serial.toLong()))
        out.w(le32Bytes(seq.toLong()))
        out.w(ByteArray(4)) // crc
        out.write(segs.size)
        out.w(segs)
        out.w(packet)
        return out.toByteArray()
    }

    private fun opusFile(comments: List<String>): ByteArray {
        val head = ByteArrayOutputStream().apply {
            w("OpusHead".toByteArray(StandardCharsets.ISO_8859_1))
            write(1) // version
            write(2) // channels
            w(ByteArray(2)) // pre-skip
            w(byteArrayOf(0x80.toByte(), 0xBB.toByte(), 0, 0)) // rate
            w(ByteArray(2)) // output gain
            write(0) // mapping family
        }.toByteArray()
        val tags = ByteArrayOutputStream().apply {
            w("OpusTags".toByteArray(StandardCharsets.ISO_8859_1))
            w(vorbisCommentBlock("opus-test", comments))
        }.toByteArray()
        val out = ByteArrayOutputStream()
        out.w(oggPage(0x02, 0, head))
        out.w(oggPage(0x00, 1, tags))
        return out.toByteArray()
    }

    private fun vorbisFile(comments: List<String>): ByteArray {
        val ident = ByteArrayOutputStream().apply {
            write(1)
            w("vorbis".toByteArray(StandardCharsets.ISO_8859_1))
            w(ByteArray(8))
        }.toByteArray()
        val comment = ByteArrayOutputStream().apply {
            write(3)
            w("vorbis".toByteArray(StandardCharsets.ISO_8859_1))
            w(vorbisCommentBlock("vorbis-test", comments))
        }.toByteArray()
        val out = ByteArrayOutputStream()
        out.w(oggPage(0x02, 0, ident))
        out.w(oggPage(0x00, 1, comment))
        return out.toByteArray()
    }

    // --- MP4 helpers --------------------------------------------------------

    private fun mp4Box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.w(be32Bytes(8L + payload.size))
        out.w(type.toByteArray(StandardCharsets.ISO_8859_1))
        out.w(payload)
        return out.toByteArray()
    }

    private fun mp4LargeBox(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.w(be32Bytes(1L))
        out.w(type.toByteArray(StandardCharsets.ISO_8859_1))
        out.w(be64Bytes(16L + payload.size))
        out.w(payload)
        return out.toByteArray()
    }

    private fun mp4Freeform(name: String, value: String): ByteArray {
        val inner = ByteArrayOutputStream()
        inner.w(mp4Box("mean", ByteArray(4) + "com.apple.iTunes".toByteArray(StandardCharsets.UTF_8)))
        inner.w(mp4Box("name", ByteArray(4) + name.toByteArray(StandardCharsets.UTF_8)))
        val data = ByteArrayOutputStream().apply {
            w(be32Bytes(1)) // type indicator: UTF-8
            w(ByteArray(4)) // locale
            w(value.toByteArray(StandardCharsets.UTF_8))
        }.toByteArray()
        inner.w(mp4Box("data", data))
        return mp4Box("----", inner.toByteArray())
    }

    private fun mp4File(items: List<Pair<String, String>>, withUdta: Boolean): ByteArray {
        var ilstPayload = ByteArrayOutputStream()
        for ((k, v) in items) ilstPayload.w(mp4Freeform(k, v))
        val ilst = mp4Box("ilst", ilstPayload.toByteArray())
        val meta = mp4Box("meta", ByteArray(4) + ilst)
        val inner = if (withUdta) mp4Box("udta", meta) else meta
        val moov = mp4Box("moov", inner)
        val ftyp = mp4Box("ftyp", "M4A ".toByteArray(StandardCharsets.ISO_8859_1) + ByteArray(4) +
            byteArrayOf(0, 0, 0, 0))
        val free = mp4LargeBox("free", ByteArray(8))
        val out = ByteArrayOutputStream()
        out.w(ftyp)
        out.w(free)
        out.w(moov)
        return out.toByteArray()
    }

    // --- WAV / DSF helpers --------------------------------------------------

    private fun wavWithId3(tag: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        body.w("WAVE".toByteArray(StandardCharsets.ISO_8859_1))
        body.w("fmt ".toByteArray(StandardCharsets.ISO_8859_1))
        body.w(le32Bytes(16))
        body.w(ByteArray(16))
        body.w("id3 ".toByteArray(StandardCharsets.ISO_8859_1))
        body.w(le32Bytes(tag.size.toLong()))
        body.w(tag)
        if (tag.size % 2 != 0) body.write(0)
        val out = ByteArrayOutputStream()
        out.w("RIFF".toByteArray(StandardCharsets.ISO_8859_1))
        out.w(le32Bytes(body.size().toLong()))
        out.w(body.toByteArray())
        return out.toByteArray()
    }

    private fun dsfFile(tag: ByteArray?, pointer: Long? = null): ByteArray {
        val header = ByteArray(28)
        "DSD ".toByteArray(StandardCharsets.ISO_8859_1).copyInto(header, 0)
        val ptr = pointer ?: if (tag != null) 28L + 4 else 0L
        le64Bytes(ptr).copyInto(header, 20)
        val out = ByteArrayOutputStream()
        out.w(header)
        if (tag != null) {
            out.w(ByteArray(4))
            out.w(tag)
        }
        return out.toByteArray()
    }

    // --- parseGainDb --------------------------------------------------------

    @Test
    fun parseGainDbCases() {
        assertClose(-6.5, ReplayGain.parseGainDb("-6.50 dB"))
        assertClose(3.25, ReplayGain.parseGainDb("+3,25db"))
        assertClose(2.0, ReplayGain.parseGainDb("  2.0 DB "))
        assertClose(-2.0, ReplayGain.parseGainDb("-2"))
        assertClose(20.0, ReplayGain.parseGainDb("25.0 dB"))
        assertClose(-20.0, ReplayGain.parseGainDb("-30 dB"))
        assertNull(ReplayGain.parseGainDb(""))
        assertNull(ReplayGain.parseGainDb("abc"))
        assertNull(ReplayGain.parseGainDb("1.2.3 dB"))
        assertNull(ReplayGain.parseGainDb("5 dB extra"))
        assertNull(ReplayGain.parseGainDb("dB"))
    }

    // --- parsePeak ----------------------------------------------------------

    @Test
    fun parsePeakCases() {
        assertClose(0.987, ReplayGain.parsePeak("0.987"))
        assertClose(1.2, ReplayGain.parsePeak(" 1.2 "))
        assertClose(4.0, ReplayGain.parsePeak("4.0"))
        assertNull(ReplayGain.parsePeak("0"))
        assertNull(ReplayGain.parsePeak("-1.0"))
        assertNull(ReplayGain.parsePeak("4.01"))
        assertNull(ReplayGain.parsePeak("abc"))
        assertNull(ReplayGain.parsePeak(""))
        assertNull(ReplayGain.parsePeak("NaN"))
        assertNull(ReplayGain.parsePeak("Infinity"))
    }

    // --- parseR128 ----------------------------------------------------------

    @Test
    fun parseR128Cases() {
        assertClose(5.0, ReplayGain.parseR128("0"))
        assertClose(6.0, ReplayGain.parseR128("256"))
        assertClose(0.0, ReplayGain.parseR128("-1280"))
        assertClose(3.0, ReplayGain.parseR128("-512"))
        assertClose(20.0, ReplayGain.parseR128("100000"))
        assertClose(-20.0, ReplayGain.parseR128("-100000"))
        assertNull(ReplayGain.parseR128("abc"))
        assertNull(ReplayGain.parseR128(""))
        assertNull(ReplayGain.parseR128("1.5"))
    }

    // --- gainDb matrix ------------------------------------------------------

    @Test
    fun gainDbMatrix() {
        val tags = RgTags(
            trackGainDb = -6.5,
            trackPeak = 0.9,
            albumGainDb = -8.0,
            albumPeak = 0.99
        )
        assertEquals(0.0, ReplayGain.gainDb(tags, ReplayGainConfig(ReplayGainMode.OFF)), 1e-9)
        assertEquals(0.0, ReplayGain.gainDb(null, ReplayGainConfig(ReplayGainMode.AUTO)), 1e-9)
        assertEquals(-6.5, ReplayGain.gainDb(tags, ReplayGainConfig(ReplayGainMode.AUTO)), 1e-9)
        assertEquals(-6.5, ReplayGain.gainDb(tags, ReplayGainConfig(ReplayGainMode.TRACK)), 1e-9)
        assertEquals(-8.0, ReplayGain.gainDb(tags, ReplayGainConfig(ReplayGainMode.ALBUM)), 1e-9)

        // AUTO/TRACK fall back to album when track gain absent
        val albumOnly = RgTags(albumGainDb = -5.0, albumPeak = 0.95)
        assertEquals(-5.0, ReplayGain.gainDb(albumOnly, ReplayGainConfig(ReplayGainMode.AUTO)), 1e-9)
        assertEquals(-5.0, ReplayGain.gainDb(albumOnly, ReplayGainConfig(ReplayGainMode.TRACK)), 1e-9)

        // ALBUM falls back to track when album gain absent
        val trackOnly = RgTags(trackGainDb = -3.0, trackPeak = 0.95)
        assertEquals(-3.0, ReplayGain.gainDb(trackOnly, ReplayGainConfig(ReplayGainMode.ALBUM)), 1e-9)

        // no gains at all
        assertEquals(0.0, ReplayGain.gainDb(RgTags(), ReplayGainConfig(ReplayGainMode.AUTO)), 1e-9)

        // clamp to [-20, 20]
        assertEquals(20.0, ReplayGain.gainDb(RgTags(trackGainDb = 35.0), ReplayGainConfig(ReplayGainMode.TRACK, preventClipping = false)), 1e-9)
        assertEquals(-20.0, ReplayGain.gainDb(RgTags(trackGainDb = -40.0), ReplayGainConfig(ReplayGainMode.TRACK, preventClipping = false)), 1e-9)
    }

    @Test
    fun gainDbClippingPreventsClipping() {
        // peak 0.8 => limit = -20*log10(0.8) ~= 1.9382
        val tags = RgTags(trackGainDb = 6.0, trackPeak = 0.8)
        val limit = -20.0 * log10(0.8)
        assertClose(limit, ReplayGain.gainDb(tags, ReplayGainConfig(ReplayGainMode.TRACK, preventClipping = true)))
        assertEquals(6.0, ReplayGain.gainDb(tags, ReplayGainConfig(ReplayGainMode.TRACK, preventClipping = false)), 1e-9)

        // album peak used when album gain used
        val albumTags = RgTags(trackGainDb = 6.0, trackPeak = 0.8, albumGainDb = 4.0, albumPeak = 0.5)
        // album choice: limit = 6.0206, gain 4 stays
        assertEquals(4.0, ReplayGain.gainDb(albumTags, ReplayGainConfig(ReplayGainMode.ALBUM, preventClipping = true)), 1e-9)
        val albumTags2 = RgTags(albumGainDb = 4.0, albumPeak = 0.8)
        assertClose(limit, ReplayGain.gainDb(albumTags2, ReplayGainConfig(ReplayGainMode.ALBUM, preventClipping = true)))

        // extreme peak pushes below -24 => floor at -24
        val extreme = RgTags(trackGainDb = 5.0, trackPeak = 1000.0)
        assertEquals(-24.0, ReplayGain.gainDb(extreme, ReplayGainConfig(ReplayGainMode.TRACK, preventClipping = true)), 1e-9)

        // tiny peak => limit above gain, gain unchanged
        val quiet = RgTags(trackGainDb = 5.0, trackPeak = 0.01)
        assertEquals(5.0, ReplayGain.gainDb(quiet, ReplayGainConfig(ReplayGainMode.TRACK, preventClipping = true)), 1e-9)
    }

    // --- FLAC ---------------------------------------------------------------

    @Test
    fun readsFlacVorbisComment() {
        val bytes = flacFile(listOf(
            "REPLAYGAIN_TRACK_GAIN=-6.50 dB",
            "REPLAYGAIN_TRACK_PEAK=0.988",
            "REPLAYGAIN_ALBUM_GAIN=-7.1 dB",
            "REPLAYGAIN_ALBUM_PEAK=1.02",
            "ARTIST=Someone"
        ))
        val tags = ReplayGain.read(writeTemp("a.flac", bytes))
        assertNotNull(tags)
        assertClose(-6.5, tags!!.trackGainDb)
        assertClose(0.988, tags.trackPeak)
        assertClose(-7.1, tags.albumGainDb)
        assertClose(1.02, tags.albumPeak)
    }

    @Test
    fun flacDuplicateKeyKeepsFirstNonBlank() {
        val bytes = flacFile(listOf(
            "REPLAYGAIN_TRACK_GAIN=",
            "REPLAYGAIN_TRACK_GAIN=-2.5 dB",
            "REPLAYGAIN_TRACK_GAIN=-9.0 dB"
        ))
        val tags = ReplayGain.read(writeTemp("dup.flac", bytes))
        assertNotNull(tags)
        assertClose(-2.5, tags!!.trackGainDb)
    }

    // --- MP3 / ID3v2 --------------------------------------------------------

    @Test
    fun readsId3v23TxxxUtf16Bom() {
        val frames = ByteArrayOutputStream().apply {
            w(id3Frame(3, "TXXX", txxxBody(1, "REPLAYGAIN_TRACK_GAIN", "-6.50 dB")))
            w(id3Frame(3, "TXXX", txxxBody(1, "REPLAYGAIN_ALBUM_GAIN", "-5.25 dB")))
        }.toByteArray()
        val tags = ReplayGain.read(writeTemp("v23.mp3", id3Tag(3, frames)))
        assertNotNull(tags)
        assertClose(-6.5, tags!!.trackGainDb)
        assertClose(-5.25, tags.albumGainDb)
        assertNull(tags.trackPeak)
    }

    @Test
    fun readsId3v24TxxxUtf8() {
        val frames = ByteArrayOutputStream().apply {
            w(id3Frame(4, "TXXX", txxxBody(3, "replaygain_track_gain", " -3.20 dB ")))
            w(id3Frame(4, "TXXX", txxxBody(3, "REPLAYGAIN_TRACK_PEAK", "0.97")))
        }.toByteArray()
        val tags = ReplayGain.read(writeTemp("v24.mp3", id3Tag(4, frames)))
        assertNotNull(tags)
        assertClose(-3.2, tags!!.trackGainDb)
        assertClose(0.97, tags.trackPeak)
    }

    @Test
    fun readsId3v24TxxxUtf16Be() {
        val frames = id3Frame(4, "TXXX", txxxBody(2, "REPLAYGAIN_TRACK_GAIN", "-1.75 dB"))
        val tags = ReplayGain.read(writeTemp("v24be.mp3", id3Tag(4, frames)))
        assertNotNull(tags)
        assertClose(-1.75, tags!!.trackGainDb)
    }

    @Test
    fun readsId3v22TxxFrame() {
        val frames = id3Frame(2, "TXX", txxxBody(0, "REPLAYGAIN_TRACK_GAIN", "-4.00 dB"))
        val tags = ReplayGain.read(writeTemp("v22.mp3", id3Tag(2, frames)))
        assertNotNull(tags)
        assertClose(-4.0, tags!!.trackGainDb)
    }

    @Test
    fun readsTxxxAfterLargeApic() {
        val apicBody = ByteArrayOutputStream().apply {
            write(0) // encoding
            w("image/jpeg".toByteArray(StandardCharsets.ISO_8859_1))
            write(0)
            write(3) // front cover
            write(0) // empty description
            w(ByteArray(300 * 1024) { 0x5A })
        }.toByteArray()
        val frames = ByteArrayOutputStream().apply {
            w(id3Frame(3, "APIC", apicBody))
            w(id3Frame(3, "TXXX", txxxBody(0, "REPLAYGAIN_TRACK_GAIN", "-8.40 dB")))
            w(id3Frame(3, "TXXX", txxxBody(0, "REPLAYGAIN_TRACK_PEAK", "0.85")))
        }.toByteArray()
        val tags = ReplayGain.read(writeTemp("apic.mp3", id3Tag(3, frames)))
        assertNotNull(tags)
        assertClose(-8.4, tags!!.trackGainDb)
        assertClose(0.85, tags.trackPeak)
    }

    @Test
    fun readsRva2MasterChannelOnly() {
        val frames = ByteArrayOutputStream().apply {
            // non-master channel first: must be ignored
            w(id3Frame(3, "RVA2", rva2Body("front", 2, 7.0, 16, 65000)))
            w(id3Frame(3, "RVA2", rva2Body("master", 1, -5.0, 16, Math.round(0.9921875 * 32768.0))))
        }.toByteArray()
        val tags = ReplayGain.read(writeTemp("rva2.mp3", id3Tag(3, frames)))
        assertNotNull(tags)
        assertClose(-5.0, tags!!.trackGainDb)
        assertClose(0.9921875, tags.trackPeak, 1e-6)
    }

    @Test
    fun rva2NoPeakBitsMeansNullPeak() {
        val frames = id3Frame(3, "RVA2", rva2Body("master", 1, 2.5, 0, 0))
        val tags = ReplayGain.read(writeTemp("rva2nopeak.mp3", id3Tag(3, frames)))
        assertNotNull(tags)
        assertClose(2.5, tags!!.trackGainDb)
        assertNull(tags.trackPeak)
    }

    // --- MP4 ----------------------------------------------------------------

    @Test
    fun readsMp4UdtaMetaIlst() {
        val bytes = mp4File(listOf(
            "replaygain_track_gain" to "-6.20 dB",
            "replaygain_track_peak" to "0.955",
            "replaygain_album_gain" to "-7.80 dB",
            "replaygain_album_peak" to "1.005"
        ), withUdta = true)
        val tags = ReplayGain.read(writeTemp("a.m4a", bytes))
        assertNotNull(tags)
        assertClose(-6.2, tags!!.trackGainDb)
        assertClose(0.955, tags.trackPeak)
        assertClose(-7.8, tags.albumGainDb)
        assertClose(1.005, tags.albumPeak)
    }

    @Test
    fun readsMp4MetaIlstWithoutUdta() {
        val bytes = mp4File(listOf(
            "replaygain_track_gain" to "-1.50 dB",
            "replaygain_track_peak" to "0.90"
        ), withUdta = false)
        val tags = ReplayGain.read(writeTemp("b.m4a", bytes))
        assertNotNull(tags)
        assertClose(-1.5, tags!!.trackGainDb)
        assertClose(0.9, tags.trackPeak)
        assertNull(tags.albumGainDb)
    }

    // --- Ogg Opus -----------------------------------------------------------

    @Test
    fun readsOggOpusR128AndPrecedence() {
        val bytes = opusFile(listOf(
            "R128_TRACK_GAIN=0",
            "R128_ALBUM_GAIN=-512",
            "REPLAYGAIN_TRACK_GAIN=-6.50 dB",
            "REPLAYGAIN_TRACK_PEAK=0.90"
        ))
        val tags = ReplayGain.read(writeTemp("opus.ogg", bytes))
        assertNotNull(tags)
        // REPLAYGAIN_* wins over R128_* for track
        assertClose(-6.5, tags!!.trackGainDb)
        assertClose(0.9, tags.trackPeak)
        // no REPLAYGAIN_ALBUM_GAIN: R128 album (-512/256+5 = 3.0) used
        assertClose(3.0, tags.albumGainDb)
    }

    @Test
    fun readsOggVorbisComment() {
        val bytes = vorbisFile(listOf(
            "REPLAYGAIN_TRACK_GAIN=-4.20 dB",
            "REPLAYGAIN_TRACK_PEAK=0.98",
            "REPLAYGAIN_ALBUM_GAIN=-5.30 dB"
        ))
        val tags = ReplayGain.read(writeTemp("vorbis.ogg", bytes))
        assertNotNull(tags)
        assertClose(-4.2, tags!!.trackGainDb)
        assertClose(0.98, tags.trackPeak)
        assertClose(-5.3, tags.albumGainDb)
    }

    // --- WAV ----------------------------------------------------------------

    @Test
    fun readsWavId3Chunk() {
        val tag = id3Tag(3, id3Frame(3, "TXXX", txxxBody(3, "REPLAYGAIN_TRACK_GAIN", "-7.00 dB")))
        val tags = ReplayGain.read(writeTemp("a.wav", wavWithId3(tag)))
        assertNotNull(tags)
        assertClose(-7.0, tags!!.trackGainDb)
    }

    @Test
    fun readsWavOddSizedId3ChunkWithPadding() {
        // frame body length chosen odd so id3 chunk size is odd
        val tag = id3Tag(3, id3Frame(3, "TXXX", txxxBody(0, "REPLAYGAIN_TRACK_GAIN", "-2 dB")))
        assertNotNull(wavWithId3(tag))
        val tags = ReplayGain.read(writeTemp("odd.wav", wavWithId3(tag)))
        assertNotNull(tags)
        assertClose(-2.0, tags!!.trackGainDb)
    }

    // --- DSF ----------------------------------------------------------------

    @Test
    fun readsDsfMetadataPointer() {
        val tag = id3Tag(3, id3Frame(3, "TXXX", txxxBody(1, "REPLAYGAIN_TRACK_GAIN", "-9.10 dB")))
        val tags = ReplayGain.read(writeTemp("a.dsf", dsfFile(tag)))
        assertNotNull(tags)
        assertClose(-9.1, tags!!.trackGainDb)
    }

    @Test
    fun dsfZeroPointerYieldsEmptyTags() {
        val tags = ReplayGain.read(writeTemp("nometa.dsf", dsfFile(null, 0L)))
        assertNotNull(tags)
        assertNull(tags!!.trackGainDb)
        assertNull(tags.trackPeak)
        assertNull(tags.albumGainDb)
        assertNull(tags.albumPeak)
    }

    @Test
    fun dsfPointerOutOfRangeYieldsNull() {
        val tag = id3Tag(3, id3Frame(3, "TXXX", txxxBody(0, "REPLAYGAIN_TRACK_GAIN", "-1 dB")))
        assertNull(ReplayGain.read(writeTemp("baddsf.dsf", dsfFile(tag, 999999L))))
    }

    // --- error handling -----------------------------------------------------

    @Test
    fun missingFileReturnsNull() {
        assertNull(ReplayGain.read(File(tmpDir, "does-not-exist-xyz.bin").absolutePath))
    }

    @Test
    fun emptyAndGarbageReturnNull() {
        assertNull(ReplayGain.read(writeTemp("empty.bin", ByteArray(0))))
        assertNull(ReplayGain.read(writeTemp("garbage.bin", ByteArray(128) { (it * 37 + 11).toByte() })))
        assertNull(ReplayGain.read(writeTemp("zeros.bin", ByteArray(256))))
    }

    @Test
    fun truncatedFilesReturnNull() {
        // FLAC with block length exceeding file
        val flac = ByteArrayOutputStream().apply {
            w("fLaC".toByteArray(StandardCharsets.ISO_8859_1))
            write(0x00)
            w(be24Bytes(34))
            w(ByteArray(4))
        }.toByteArray()
        assertNull(ReplayGain.read(writeTemp("trunc.flac", flac)))

        // ID3 header declaring more bytes than exist
        val id3 = ByteArrayOutputStream().apply {
            w("ID3".toByteArray(StandardCharsets.ISO_8859_1))
            write(3)
            write(0)
            write(0)
            w(syncsafeBytes(100))
            w(ByteArray(6))
        }.toByteArray()
        assertNull(ReplayGain.read(writeTemp("trunc.mp3", id3)))

        // MP4 box size exceeding file
        val mp4 = ByteArrayOutputStream().apply {
            w(be32Bytes(1000))
            w("ftyp".toByteArray(StandardCharsets.ISO_8859_1))
            w(ByteArray(4))
        }.toByteArray()
        assertNull(ReplayGain.read(writeTemp("trunc.m4a", mp4)))

        // WAV chunk size exceeding file
        val wav = ByteArrayOutputStream().apply {
            w("RIFF".toByteArray(StandardCharsets.ISO_8859_1))
            w(ByteArray(4))
            w("WAVE".toByteArray(StandardCharsets.ISO_8859_1))
            w("id3 ".toByteArray(StandardCharsets.ISO_8859_1))
            w(le32Bytes(100))
            w(ByteArray(4))
        }.toByteArray()
        assertNull(ReplayGain.read(writeTemp("trunc.wav", wav)))

        // Ogg page payload truncated
        val ogg = ByteArrayOutputStream().apply {
            w("OggS".toByteArray(StandardCharsets.ISO_8859_1))
            write(0)
            write(0x02)
            w(ByteArray(8))
            w(le32Bytes(1))
            w(le32Bytes(0))
            w(ByteArray(4))
            write(1)
            write(200)
            w(ByteArray(10))
        }.toByteArray()
        assertNull(ReplayGain.read(writeTemp("trunc.ogg", ogg)))
    }

    @Test
    fun malformedCommentsYieldNullFieldsNotThrow() {
        // FLAC with a VORBIS_COMMENT block whose vendor length overruns
        val badComment = byteArrayOf(-1, -1, -1, 0x0F)
        val bytes = ByteArrayOutputStream().apply {
            w("fLaC".toByteArray(StandardCharsets.ISO_8859_1))
            write(0x84)
            w(be24Bytes(badComment.size))
            w(badComment)
        }.toByteArray()
        val tags = ReplayGain.read(writeTemp("badcomment.flac", bytes))
        assertNotNull(tags)
        assertNull(tags!!.trackGainDb)
        assertNull(tags.albumGainDb)
    }
}
