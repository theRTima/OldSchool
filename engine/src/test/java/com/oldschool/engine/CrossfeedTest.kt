package com.oldschool.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class CrossfeedTest {

    @Test
    fun monoInputBypassIsUnchanged() {
        val cf = Crossfeed()
        cf.configure(CrossfeedPreset.MEDIUM, 48000)
        val buf = FloatArray(16) { i -> (i + 1) * 0.05f - 0.4f }
        val copy = buf.copyOf()
        cf.process(buf, 16, 1)
        var i = 0
        while (i < buf.size) {
            assertEquals(copy[i].toRawBits(), buf[i].toRawBits())
            i++
        }
    }

    @Test
    fun identicalChannelsDcGainIsNearUnity() {
        val cf = Crossfeed()
        cf.configure(CrossfeedPreset.MEDIUM, 48000)
        val frames = 4800
        val buf = FloatArray(frames * 2)
        var i = 0
        while (i < frames) {
            buf[i * 2] = 1f
            buf[i * 2 + 1] = 1f
            i++
        }
        cf.process(buf, frames, 2)
        i = 2400
        while (i < frames) {
            assertEquals(1f, buf[i * 2], 1e-3f)
            assertEquals(1f, buf[i * 2 + 1], 1e-3f)
            i++
        }
    }

    @Test
    fun leftOnlyProducesSmallPositiveRightLeakage() {
        val cf = Crossfeed()
        cf.configure(CrossfeedPreset.MEDIUM, 48000)
        val frames = 9600
        val buf = FloatArray(frames * 2)
        var i = 0
        while (i < frames) {
            buf[i * 2] = 0.5f
            buf[i * 2 + 1] = 0f
            i++
        }
        cf.process(buf, frames, 2)
        val leak = buf[(frames - 1) * 2 + 1]
        assertTrue("leakage should be positive: $leak", leak > 0f)
        assertTrue("leakage should be small: $leak", leak < 0.25f)
        var maxAbs = 0.0
        i = 0
        while (i < buf.size) {
            val v = buf[i].toDouble()
            assertTrue("finite", v.isFinite())
            if (kotlin.math.abs(v) > maxAbs) maxAbs = kotlin.math.abs(v)
            i++
        }
        assertTrue("bounded: $maxAbs", maxAbs < 1.0)
    }

    @Test
    fun reconfigureKeepsStateOnSameArgsAndResetsOnChange() {
        val cf = Crossfeed()
        assertFalse(cf.isConfigured())
        cf.configure(CrossfeedPreset.MEDIUM, 48000)
        assertTrue(cf.isConfigured())

        // Build up state.
        val frames = 1024
        val input = FloatArray(frames * 2)
        var i = 0
        while (i < frames) {
            input[i * 2] = 0.5f
            input[i * 2 + 1] = 0f
            i++
        }
        val a = Crossfeed()
        a.configure(CrossfeedPreset.MEDIUM, 48000)
        val oneShot = input.copyOf()
        a.process(oneShot, frames, 2)

        val b = Crossfeed()
        b.configure(CrossfeedPreset.MEDIUM, 48000)
        val half = frames / 2
        val first = input.copyOfRange(0, half * 2)
        b.process(first, half, 2)
        // Same preset and rate: must not reset state.
        b.configure(CrossfeedPreset.MEDIUM, 48000)
        val second = input.copyOfRange(half * 2, frames * 2)
        b.process(second, half, 2)
        i = 0
        while (i < second.size) {
            assertEquals(oneShot[half * 2 + i], second[i], 1e-6f)
            i++
        }

        // Changing rate resets state: zero input yields zero output.
        b.configure(CrossfeedPreset.MEDIUM, 44100)
        val zeros = FloatArray(64 * 2)
        b.process(zeros, 64, 2)
        for (v in zeros) assertEquals(0f, v, 0f)

        // Build state again, then changing preset resets it.
        b.process(FloatArray(frames * 2) { 0.5f }, frames, 2)
        b.configure(CrossfeedPreset.HIGH, 44100)
        val zeros2 = FloatArray(64 * 2)
        b.process(zeros2, 64, 2)
        for (v in zeros2) assertEquals(0f, v, 0f)
    }

    @Test
    fun resetClearsState() {
        val cf = Crossfeed()
        cf.configure(CrossfeedPreset.LOW, 48000)
        val loud = FloatArray(512 * 2) { 0.7f }
        cf.process(loud, 512, 2)
        cf.reset()
        val zeros = FloatArray(128 * 2)
        cf.process(zeros, 128, 2)
        for (v in zeros) assertEquals(0f, v, 0f)
    }

    @Test
    fun randomSignalStaysFiniteAndBounded() {
        val cf = Crossfeed()
        cf.configure(CrossfeedPreset.HIGH, 48000)
        val rnd = Random(12345L)
        val frames = 48000
        val buf = FloatArray(frames * 2) { (rnd.nextFloat() * 2f - 1f) * 0.5f }
        cf.process(buf, frames, 2)
        var i = 0
        while (i < buf.size) {
            val v = buf[i]
            assertTrue("non-finite at $i", v.isFinite())
            assertTrue("exploded at $i: $v", kotlin.math.abs(v) < 2f)
            i++
        }
    }

    @Test
    fun invalidArgsAndRatesAreSafe() {
        val cf = Crossfeed()
        cf.configure(CrossfeedPreset.MEDIUM, 0)
        cf.configure(CrossfeedPreset.MEDIUM, -48000)
        assertFalse(cf.isConfigured())

        cf.configure(CrossfeedPreset.MEDIUM, 48000)
        val sentinel = floatArrayOf(0.1f, -0.2f, 0.3f, -0.4f)
        val copy = sentinel.copyOf()
        cf.process(sentinel, 0, 2)
        assertEquals(copy[0], sentinel[0], 0f)
        cf.process(sentinel, 2, 3)
        assertEquals(copy[2], sentinel[2], 0f)
        cf.process(sentinel, -5, 2)
        assertEquals(copy[1], sentinel[1], 0f)
    }
}
