package com.oldschool.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DsfTest {

    private fun buildDsf(
        bitsPerSample: Int,
        channels: Int,
        sampleRate: Int,
        blockSize: Int,
        blocks: List<ByteArray>, // each entry: one block group, layout channel c at c*blockSize
        sampleCount: Long? = null
    ): ByteArray {
        var dataBytes = 0
        for (b in blocks) dataBytes += b.size
        val fmtPayload = ByteArray(40)
        putLe32(fmtPayload, 0, 1) // format version
        putLe32(fmtPayload, 4, 0) // format id: DSD raw
        putLe32(fmtPayload, 8, if (channels == 1) 1 else 2) // channel type
        putLe32(fmtPayload, 12, channels)
        putLe32(fmtPayload, 16, sampleRate)
        putLe32(fmtPayload, 20, bitsPerSample)
        putLe64(fmtPayload, 24, sampleCount ?: (dataBytes / channels * 8L))
        putLe32(fmtPayload, 32, blockSize)
        putLe32(fmtPayload, 36, 0)

        val dsdChunk = 28
        val fmtChunk = 12 + fmtPayload.size
        val dataChunk = 12 + dataBytes
        val total = dsdChunk + fmtChunk + dataChunk
        val out = ByteArray(total)
        var p = 0
        "DSD ".toByteArray(Charsets.US_ASCII).copyInto(out, p)
        putLe64(out, p + 4, dsdChunk.toLong())
        putLe64(out, p + 12, total.toLong())
        putLe64(out, p + 20, 0)
        p += dsdChunk

        "fmt ".toByteArray(Charsets.US_ASCII).copyInto(out, p)
        putLe64(out, p + 4, fmtChunk.toLong())
        fmtPayload.copyInto(out, p + 12)
        p += fmtChunk

        "data".toByteArray(Charsets.US_ASCII).copyInto(out, p)
        putLe64(out, p + 4, dataChunk.toLong())
        p += 12
        for (b in blocks) {
            b.copyInto(out, p)
            p += b.size
        }
        return out
    }

    private fun putLe32(b: ByteArray, o: Int, v: Int) {
        b[o] = (v and 0xFF).toByte()
        b[o + 1] = ((v ushr 8) and 0xFF).toByte()
        b[o + 2] = ((v ushr 16) and 0xFF).toByte()
        b[o + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun putLe64(b: ByteArray, o: Int, v: Long) {
        putLe32(b, o, (v and 0xFFFFFFFFL).toInt())
        putLe32(b, o + 4, ((v ushr 32) and 0xFFFFFFFFL).toInt())
    }

    private fun block(channels: Int, blockSize: Int, fill: (Int) -> Int): ByteArray {
        val b = ByteArray(channels * blockSize)
        for (c in 0 until channels) {
            val v = fill(c).toByte()
            for (i in 0 until blockSize) b[c * blockSize + i] = v
        }
        return b
    }

    private fun decodeAll(d: DsfDecoder): ByteArray {
        val out = ByteArray(4096)
        val acc = ArrayList<Byte>()
        while (true) {
            val n = d.read(out)
            if (n < 0) break
            assertTrue("read returned odd count $n", n > 0)
            for (i in 0 until n) acc.add(out[i])
        }
        return acc.toByteArray()
    }

    private fun shortAt(b: ByteArray, frame: Int, ch: Int, channels: Int): Int {
        val o = (frame * channels + ch) * 2
        return ((b[o].toInt() and 0xFF) or (b[o + 1].toInt() shl 8)).toShort().toInt()
    }

    @Test
    fun magicDetection() {
        assertTrue(Dsf.isDsfMagic("DSD ".toByteArray(Charsets.US_ASCII)))
        assertFalse(Dsf.isDsfMagic("RIFF".toByteArray(Charsets.US_ASCII)))
        assertFalse(Dsf.isDsfMagic(ByteArray(2)))
    }

    @Test
    fun decodesLsbSilenceAndDc() {
        val blockSize = 4096
        // Block 0: 0x69 silence (LSB-first), Block 1: 0xFF constant high, Block 2: 0x55/0xAA alternating
        val b0 = block(2, blockSize) { 0x69 }
        val b1 = block(2, blockSize) { 0xFF }
        val b2 = block(2, blockSize) { c -> if (c == 0) 0x55 else 0xAA }
        val dsf = buildDsf(1, 2, 2822400, blockSize, listOf(b0, b1, b2))

        val d = DsfDecoder.fromBytes(dsf)
        assertEquals(176400, d.sampleRate)
        assertEquals(2, d.channels)
        assertEquals(2, d.encoding)

        val pcm = decodeAll(d)
        val framesPerBlock = blockSize * 8 / 16
        val frameBytes = 2 * 2
        assertEquals(3 * framesPerBlock * frameBytes, pcm.size)
        d.close()

        // Silence block: middle of block should be near zero on both channels.
        var maxSilence = 0
        for (i in 100 until 1000) {
            for (c in 0 until 2) {
                val s = Math.abs(shortAt(pcm, i, c, 2))
                if (s > maxSilence) maxSilence = s
            }
        }
        assertTrue("silence max was $maxSilence", maxSilence < 200)

        // Constant-high block: strongly positive DC on both channels.
        for (c in 0 until 2) {
            val avg = average(pcm, framesPerBlock + 100, framesPerBlock + 1000, c, 2)
            assertTrue("ch$c constant-high avg was $avg", avg > 30000.0)
        }

        // Alternating block: high-frequency pattern averages out to near zero.
        for (c in 0 until 2) {
            val avg = average(pcm, 2 * framesPerBlock + 100, 2 * framesPerBlock + 1000, c, 2)
            assertTrue("ch$c alternating avg was $avg", Math.abs(avg) < 500.0)
        }
    }

    private fun average(pcm: ByteArray, fromFrame: Int, toFrame: Int, ch: Int, channels: Int): Double {
        var sum = 0L
        for (f in fromFrame until toFrame) sum += shortAt(pcm, f, ch, channels)
        return sum.toDouble() / (toFrame - fromFrame)
    }

    @Test
    fun decodesMsbAndSingleChannel() {
        val blockSize = 4096
        // MSB-first (bitsPerSample = 8): 0x96 = silence in MSB-first order, 0xFF = constant high
        val b0 = block(1, blockSize) { 0x96 }
        val b1 = block(1, blockSize) { 0xFF }
        val dsf = buildDsf(8, 1, 2822400, blockSize, listOf(b0, b1))

        val d = DsfDecoder.fromBytes(dsf)
        assertEquals(176400, d.sampleRate)
        assertEquals(1, d.channels)
        val pcm = decodeAll(d)
        val frames = blockSize * 8 / 16
        assertEquals(2 * frames * 2, pcm.size)
        d.close()

        var maxSilence = 0
        for (f in 100 until 1000) {
            val s = Math.abs(shortAt(pcm, f, 0, 1))
            if (s > maxSilence) maxSilence = s
        }
        assertTrue("msb silence max was $maxSilence", maxSilence < 200)
        val dc = average(pcm, frames + 100, frames + 1000, 0, 1)
        assertTrue("msb DC avg was $dc", dc > 30000.0)
    }

    @Test
    fun nonZeroOutputAndSeek() {
        val blockSize = 4096
        val b0 = block(2, blockSize) { 0x69 }
        val b1 = block(2, blockSize) { 0xFF }
        val dsf = buildDsf(1, 2, 2822400, blockSize, listOf(b0, b1))
        val d = DsfDecoder.fromBytes(dsf)
        // Seek to the start of block 1 (~11.61 ms) -> rounded to block 1 (12 ms).
        d.seekTo(12)
        val buf = ByteArray(8192)
        val n = d.read(buf)
        assertTrue(n > 0)
        var anyNonZero = false
        var sum = 0L
        val samples = n / 2
        for (i in 0 until samples / 2) {
            val s = ((buf[i * 4].toInt() and 0xFF) or (buf[i * 4 + 1].toInt() shl 8)).toShort().toInt()
            sum += s
            if (s != 0) anyNonZero = true
        }
        assertTrue(anyNonZero)
        assertTrue("after seek expected high DC, avg=${sum / (samples / 2)}", sum / (samples / 2) > 25000)
        d.close()
    }

    @Test
    fun sampleCountLimitsOutput() {
        val blockSize = 4096
        val b0 = block(2, blockSize) { 0x69 }
        // Ask for exactly 1600 bits per channel = 100 PCM frames at decimation 16.
        val dsf = buildDsf(1, 2, 2822400, blockSize, listOf(b0), sampleCount = 1600L)
        val d = DsfDecoder.fromBytes(dsf)
        val pcm = decodeAll(d)
        assertEquals(100 * 2 * 2, pcm.size)
        d.close()
    }
}
