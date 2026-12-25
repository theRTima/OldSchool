package com.oldschool.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

class RendererTest {
    private class FakeSink(override val format: StreamFormat, private val maxWrite: Int = Int.MAX_VALUE) : Sink {
        val out = ByteArrayOutputStream()
        var played = 0L
        var paused = false
        var stopped = false
        var released = false
        var vol = 1f

        override fun write(buffer: ByteArray, offset: Int, size: Int): Int {
            if (size <= 0) return 0
            val n = minOf(size, maxWrite)
            out.write(buffer, offset, n)
            played += n / maxOf(1, Pcm.bytesPerFrame(format.encoding, format.channels))
            return n
        }

        override fun framesPlayed(): Long = played

        override fun play() {
            paused = false
        }

        override fun pause() {
            paused = true
        }

        override fun flush() {
        }

        override fun stop() {
            stopped = true
        }

        override fun release() {
            released = true
        }

        override fun setVolume(v: Float) {
            vol = v
        }
    }

    private val fmt16 = StreamFormat(44100, 2, android.media.AudioFormat.ENCODING_PCM_16BIT)

    private fun drain(r: Renderer, s: Sink) {
        var spins = 0
        while (r.hasPending()) {
            val w = r.writePending(s)
            if (w <= 0) {
                spins++
                if (spins > 100000) throw IllegalStateException("sink stuck")
            }
        }
    }

    private fun pcm16(frames: Int, rate: Int = 44100): ByteArray {
        val out = ByteArray(frames * 4)
        for (f in 0 until frames) {
            val v = (sin(2.0 * PI * 440.0 * f / rate) * 12000.0).roundToInt().toShort()
            val w = (sin(2.0 * PI * 660.0 * f / rate) * 9000.0).roundToInt().toShort()
            out[f * 4] = (v.toInt() and 0xFF).toByte()
            out[f * 4 + 1] = ((v.toInt() shr 8) and 0xFF).toByte()
            out[f * 4 + 2] = (w.toInt() and 0xFF).toByte()
            out[f * 4 + 3] = ((w.toInt() shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun pcm16Dc(frames: Int, value: Int): ByteArray {
        val out = ByteArray(frames * 4)
        for (f in 0 until frames) {
            for (c in 0 until 2) {
                val p = f * 4 + c * 2
                out[p] = (value and 0xFF).toByte()
                out[p + 1] = ((value shr 8) and 0xFF).toByte()
            }
        }
        return out
    }

    @Test
    fun bypassIsByteExactInAnyChunking() {
        val input = pcm16(700)
        for (chunk in intArrayOf(1, 3, 7, 64, 1000, input.size)) {
            val r = Renderer(fmt16)
            val s = FakeSink(fmt16)
            var off = 0
            while (off < input.size) {
                val n = minOf(chunk, input.size - off)
                val piece = input.copyOfRange(off, off + n)
                r.processInput(fmt16, piece, n)
                drain(r, s)
                off += n
            }
            assertTrue("nativePath chunk=$chunk", r.nativePath)
            assertFalse(r.dspActive)
            assertArrayEquals("chunk=$chunk", input, s.out.toByteArray())
        }
    }

    @Test
    fun backpressureKeepsOrderAndContent() {
        val input = pcm16(400)
        val r = Renderer(fmt16)
        val s = FakeSink(fmt16, maxWrite = 8)
        r.processInput(fmt16, input, input.size)
        drain(r, s)
        assertArrayEquals(input, s.out.toByteArray())
    }

    @Test
    fun neutralDspStillBypasses() {
        val input = pcm16(128)
        val bands = List(10) { i -> EqBand(BandType.PEAKING, 31.0 * (i + 1), 0.0, 1.41) }
        val r = Renderer(fmt16, DspSettings(enabled = true, bands = bands, preampDb = 0.0))
        val s = FakeSink(fmt16)
        r.processInput(fmt16, input, input.size)
        drain(r, s)
        assertFalse(r.dspActive)
        assertTrue(r.nativePath)
        assertArrayEquals(input, s.out.toByteArray())
    }

    @Test
    fun activeDspProcessesAndLeavesBypass() {
        val input = pcm16Dc(256, 4000)
        val dsp = DspSettings(enabled = true, preampDb = -6.0206, bands = emptyList())
        val r = Renderer(fmt16, dsp)
        val s = FakeSink(fmt16)
        r.processInput(fmt16, input, input.size)
        drain(r, s)
        assertTrue(r.dspActive)
        assertFalse(r.nativePath)
        val outBytes = s.out.toByteArray()
        assertEquals(input.size, outBytes.size)
        val mid = 128 * 4
        val inSample = ((input[mid].toInt() and 0xFF) or (input[mid + 1].toInt() shl 8)).toShort().toInt()
        val outSample = ((outBytes[mid].toInt() and 0xFF) or (outBytes[mid + 1].toInt() shl 8)).toShort().toInt()
        assertEquals(4000, inSample)
        assertTrue("out=$outSample", abs(outSample - 2000) <= 6)
        r.dspSettings = DspSettings()
        r.beginTrack()
        val s2 = FakeSink(fmt16)
        r.processInput(fmt16, input, input.size)
        drain(r, s2)
        assertFalse(r.dspActive)
        assertTrue(r.nativePath)
        assertArrayEquals(input, s2.out.toByteArray())
    }

    @Test
    fun dspToggleMidTrackWithoutBeginTrack() {
        val r = Renderer(fmt16)
        val s = FakeSink(fmt16)
        val c1 = pcm16Dc(128, 4000)
        r.processInput(fmt16, c1, c1.size)
        drain(r, s)
        assertTrue(r.nativePath)
        assertFalse(r.dspActive)
        val c2 = pcm16Dc(128, 4000)
        r.dspSettings = DspSettings(enabled = true, preampDb = -6.0206, bands = emptyList())
        r.processInput(fmt16, c2, c2.size)
        drain(r, s)
        assertTrue(r.dspActive)
        assertFalse(r.nativePath)
        val c3 = pcm16Dc(128, 4000)
        r.dspSettings = DspSettings()
        r.processInput(fmt16, c3, c3.size)
        drain(r, s)
        assertFalse(r.dspActive)
        assertFalse(r.nativePath)
        val allOut = s.out.toByteArray()
        assertEquals(3 * 128 * 4, allOut.size)
        assertArrayEquals(c1, allOut.copyOfRange(0, c1.size))
        assertArrayEquals(c3, allOut.copyOfRange(2 * c1.size, 3 * c1.size))
        val midSample = ((allOut[c1.size].toInt() and 0xFF) or (allOut[c1.size + 1].toInt() shl 8)).toShort().toInt()
        assertTrue("mid=$midSample", abs(midSample - 2000) <= 6)
    }

    @Test
    fun monoOutputDownmixesStereoInput() {
        val outFmt = StreamFormat(44100, 1, 2)
        val r = Renderer(outFmt)
        val input = byteArrayOf(0, 0x40, 0, 0xC0.toByte(), 0, 0x20, 0, 0x60)
        val s = FakeSink(outFmt)
        r.processInput(fmt16, input, 0, 8)
        drain(r, s)
        assertFalse(r.nativePath)
        assertFalse(r.dspActive)
        val out = s.out.toByteArray()
        assertEquals(4, out.size)
        assertEquals(0, (out[0].toInt() and 0xFF) or (out[1].toInt() shl 8))
        assertEquals(16384, (out[2].toInt() and 0xFF) or (out[3].toInt() shl 8))
    }

    @Test
    fun writePendingHonorsMaxBytesAndResumes() {
        val input = pcm16(100)
        val r = Renderer(fmt16)
        val s = FakeSink(fmt16)
        r.processInput(fmt16, input, input.size)
        assertEquals(400, r.pendingBytes())
        assertEquals(0, r.writePending(s, 0))
        assertEquals(400, r.pendingBytes())
        var total = 0
        var guard = 0
        while (r.hasPending() && guard < 1000) {
            val w = r.writePending(s, 12)
            assertTrue(w in 0..12)
            total += w
            guard++
        }
        assertEquals(400, total)
        assertArrayEquals(input, s.out.toByteArray())
        assertEquals(0, r.pendingBytes())
    }

    @Test
    fun processInputWhilePendingCompactsCorrectly() {
        val a = pcm16(250)
        val b = pcm16(250)
        val r = Renderer(fmt16)
        val s = FakeSink(fmt16, maxWrite = 8)
        r.processInput(fmt16, a, a.size)
        assertEquals(8, r.writePending(s, 32))
        r.processInput(fmt16, b, b.size)
        drain(r, s)
        assertArrayEquals(a + b, s.out.toByteArray())
    }

    @Test
    fun writePendingZeroAndNegativeSinkResultsDoNotConsume() {
        val input = pcm16(10)
        val r = Renderer(fmt16)
        val results = ArrayDeque<Int>().apply { add(0); add(-3); add(input.size) }
        val written = ByteArrayOutputStream()
        val sink = object : Sink {
            override val format = fmt16
            override fun write(buffer: ByteArray, offset: Int, size: Int): Int {
                val v = results.removeFirst()
                if (v > 0) written.write(buffer, offset, minOf(size, v))
                return v
            }

            override fun framesPlayed(): Long = 0
            override fun play() {}
            override fun pause() {}
            override fun flush() {}
            override fun stop() {}
            override fun release() {}
            override fun setVolume(v: Float) {}
        }
        r.processInput(fmt16, input, input.size)
        assertEquals(0, r.writePending(sink))
        assertEquals(input.size, r.pendingBytes())
        assertEquals(-3, r.writePending(sink))
        assertEquals(input.size, r.pendingBytes())
        assertEquals(input.size, r.writePending(sink))
        assertEquals(0, r.pendingBytes())
        assertArrayEquals(input, written.toByteArray())
    }

    @Test
    fun resetDuringCarryAndPartialPendingClearsState() {
        val r = Renderer(fmt16)
        val s = FakeSink(fmt16)
        val junk = pcm16(20)
        r.processInput(fmt16, junk, 0, 3)
        r.processInput(fmt16, junk.copyOfRange(0, 40), 40)
        r.writePending(s, 16)
        r.reset()
        assertEquals(0, r.pendingBytes())
        assertEquals(0, r.writePending(s))
        val fresh = pcm16(30)
        val s2 = FakeSink(fmt16)
        r.processInput(fmt16, fresh, fresh.size)
        drain(r, s2)
        assertArrayEquals(fresh, s2.out.toByteArray())
    }

    @Test
    fun beginTrackIsolatesStateWithoutPriorEndTrack() {
        val in48 = StreamFormat(48000, 2, 2)
        val data = pcm16(1000, 48000)
        val r = Renderer(fmt16)
        val s1 = FakeSink(fmt16)
        r.processInput(in48, data, data.size)
        drain(r, s1)
        r.beginTrack()
        val s2 = FakeSink(fmt16)
        r.processInput(in48, data, data.size)
        r.endTrack()
        drain(r, s2)
        val r2 = Renderer(fmt16)
        val s3 = FakeSink(fmt16)
        r2.processInput(in48, data, data.size)
        r2.endTrack()
        drain(r2, s3)
        assertArrayEquals(s3.out.toByteArray(), s2.out.toByteArray())
        assertEquals(0, r.pendingBytes())
    }

    @Test
    fun endTrackWithoutResamplerIsNoOpAndIdempotent() {
        val input = pcm16(50)
        val r = Renderer(fmt16)
        val s = FakeSink(fmt16)
        r.processInput(fmt16, input, input.size)
        val before = r.pendingBytes()
        r.endTrack()
        r.endTrack()
        assertEquals(before, r.pendingBytes())
        drain(r, s)
        assertArrayEquals(input, s.out.toByteArray())
    }

    @Test
    fun endTrackTwiceFlushesTailOnce() {
        val in96 = StreamFormat(96000, 2, 2)
        val r = Renderer(fmt16)
        val s = FakeSink(fmt16)
        val input = pcm16(1920, 96000)
        r.processInput(in96, input, input.size)
        r.endTrack()
        r.endTrack()
        drain(r, s)
        val frames = s.out.size() / 4
        val expected = (1920.0 * 44100.0 / 96000.0).roundToInt()
        assertTrue("frames=$frames expected=$expected", abs(frames - expected) <= 1)
    }

    @Test
    fun inputEncodingsConvertThroughRenderer() {
        val out = Renderer(fmt16)
        val s = FakeSink(fmt16)
        val src8 = StreamFormat(44100, 2, android.media.AudioFormat.ENCODING_PCM_8BIT)
        val bytes8 = byteArrayOf(128.toByte(), 128.toByte(), 192.toByte(), 64)
        out.processInput(src8, bytes8, bytes8.size)
        drain(out, s)
        assertFalse(out.nativePath)
        val o8 = s.out.toByteArray()
        assertEquals(8, o8.size)
        assertEquals(0, (o8[0].toInt() and 0xFF) or (o8[1].toInt() shl 8))
        assertEquals(0, (o8[2].toInt() and 0xFF) or (o8[3].toInt() shl 8))
        assertEquals(16384, (o8[4].toInt() and 0xFF) or (o8[5].toInt() shl 8))
        assertEquals(-16384, (o8[6].toInt() and 0xFF) or (o8[7].toInt() shl 8))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroChannels() {
        Renderer(StreamFormat(44100, 0, 2))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroSampleRate() {
        Renderer(StreamFormat(0, 2, 2))
    }

    @Test
    fun resampledTrackThenNativeTrackKeepsOrder() {
        val outFmt = StreamFormat(44100, 2, android.media.AudioFormat.ENCODING_PCM_16BIT)
        val in48 = StreamFormat(48000, 2, android.media.AudioFormat.ENCODING_PCM_16BIT)
        val r = Renderer(outFmt)
        val s = FakeSink(outFmt)
        val track1 = pcm16(4410, 44100)
        r.processInput(outFmt, track1, track1.size)
        drain(r, s)
        r.endTrack()
        r.beginTrack()
        val track2 = pcm16(4800, 48000)
        r.processInput(in48, track2, track2.size)
        r.endTrack()
        drain(r, s)
        val afterTwo = s.out.size()
        val written2Frames = (afterTwo - track1.size) / 4
        val expected2 = (4800.0 * 44100.0 / 48000.0).roundToInt()
        assertTrue("frames=$written2Frames expected=$expected2", abs(written2Frames - expected2) <= 1)
        r.beginTrack()
        val track3 = pcm16(2205, 44100)
        r.processInput(outFmt, track3, track3.size)
        drain(r, s)
        assertTrue(r.nativePath)
        val all = s.out.toByteArray()
        val tail = all.copyOfRange(all.size - track3.size, all.size)
        assertArrayEquals(track3, tail)
    }

    @Test
    fun endTrackFlushesResamplerTail() {
        val outFmt = StreamFormat(44100, 2, android.media.AudioFormat.ENCODING_PCM_16BIT)
        val in96 = StreamFormat(96000, 2, android.media.AudioFormat.ENCODING_PCM_16BIT)
        val r = Renderer(outFmt)
        val s = FakeSink(outFmt)
        val input = pcm16(3840, 96000)
        r.processInput(in96, input, input.size)
        drain(r, s)
        val before = s.out.size()
        r.endTrack()
        drain(r, s)
        val totalFrames = s.out.size() / 4
        val expected = (3840.0 * 44100.0 / 96000.0).roundToInt()
        assertTrue("frames=$totalFrames expected=$expected", abs(totalFrames - expected) <= 1)
        assertTrue(s.out.size() >= before)
    }

    @Test
    fun monoSourceIsMappedToStereoOutput() {
        val inMono = StreamFormat(44100, 1, android.media.AudioFormat.ENCODING_PCM_16BIT)
        val input = ByteArray(100 * 2)
        for (f in 0 until 100) {
            val v = 1000 + f * 10
            input[f * 2] = (v and 0xFF).toByte()
            input[f * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        val r = Renderer(fmt16)
        val s = FakeSink(fmt16)
        r.processInput(inMono, input, input.size)
        drain(r, s)
        assertFalse(r.nativePath)
        val out = s.out.toByteArray()
        assertEquals(400, out.size)
        for (f in 0 until 100) {
            val v = 1000 + f * 10
            assertEquals(v, (out[f * 4].toInt() and 0xFF) or (out[f * 4 + 1].toInt() shl 8))
            assertEquals(v, (out[f * 4 + 2].toInt() and 0xFF) or (out[f * 4 + 3].toInt() shl 8))
        }
    }

    @Test
    fun resetClearsPendingAndResamplerState() {
        val in48 = StreamFormat(48000, 2, android.media.AudioFormat.ENCODING_PCM_16BIT)
        val r = Renderer(fmt16)
        val s = FakeSink(fmt16)
        val input = pcm16(2048, 48000)
        r.processInput(in48, input, input.size)
        assertTrue(r.hasPending())
        r.reset()
        assertFalse(r.hasPending())
        drain(r, s)
        assertEquals(0, s.out.size())
        r.processInput(fmt16, pcm16(100), 400)
        drain(r, s)
        assertTrue(r.nativePath)
        assertEquals(400, s.out.size())
    }

    @Test
    fun mixedRatesStayContinuousAcrossBoundaries() {
        val outFmt = StreamFormat(48000, 2, android.media.AudioFormat.ENCODING_PCM_16BIT)
        val r = Renderer(outFmt)
        val s = FakeSink(outFmt)
        val formats = listOf(
            StreamFormat(44100, 2, 2),
            StreamFormat(48000, 2, 2),
            StreamFormat(96000, 2, 2),
            StreamFormat(44100, 2, 2)
        )
        val expectedFrames = formats.sumOf { f ->
            val inFrames = (1200.0 * f.sampleRate / 48000.0).roundToInt()
            inFrames.toDouble() * 48000.0 / f.sampleRate
        }
        for (f in formats) {
            r.beginTrack()
            val inFrames = (1200.0 * f.sampleRate / 48000.0).roundToInt()
            val data = pcm16(inFrames, f.sampleRate)
            var off = 0
            while (off < data.size) {
                val n = minOf(4096, data.size - off)
                r.processInput(f, data.copyOfRange(off, off + n), n)
                drain(r, s)
                off += n
            }
            r.endTrack()
            drain(r, s)
        }
        val total = s.out.size() / 4
        assertTrue("total=$total expected=${expectedFrames.toInt()}", abs(total - expectedFrames.toInt()) <= 3)
    }
}
