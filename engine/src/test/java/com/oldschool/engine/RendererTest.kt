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
        val s = FakeSink(fmt16, maxWrite = 7)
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
        val input = pcm16(512)
        val dsp = DspSettings(enabled = true, preampDb = -6.0206, bands = emptyList())
        val r = Renderer(fmt16, dsp)
        val s = FakeSink(fmt16)
        r.processInput(fmt16, input, input.size)
        drain(r, s)
        assertTrue(r.dspActive)
        assertFalse(r.nativePath)
        val outBytes = s.out.toByteArray()
        assertEquals(input.size, outBytes.size)
        val firstIn = ((input[0].toInt() and 0xFF) or (input[1].toInt() shl 8)).toShort().toInt()
        val firstOut = ((outBytes[0].toInt() and 0xFF) or (outBytes[1].toInt() shl 8)).toShort().toInt()
        assertEquals(firstIn / 2.0, firstOut.toDouble(), 2.0)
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
