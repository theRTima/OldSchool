package com.oldschool.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class DspTest {

    private fun sine(freq: Double, frames: Int, rate: Int = 48000, amp: Double = 0.5, channels: Int = 1): FloatArray {
        val buf = FloatArray(frames * channels)
        var i = 0
        while (i < frames) {
            val v = (sin(2.0 * PI * freq * i / rate) * amp).toFloat()
            var c = 0
            while (c < channels) {
                buf[i * channels + c] = v
                c++
            }
            i++
        }
        return buf
    }

    private fun rms(buf: FloatArray, from: Int, to: Int, channels: Int = 1, channel: Int = 0): Double {
        var sum = 0.0
        var count = 0
        var i = from
        while (i < to) {
            val v = buf[i * channels + channel].toDouble()
            sum += v * v
            count++
            i++
        }
        if (count == 0) return 0.0
        return sqrt(sum / count)
    }

    private fun gainDb(buf: FloatArray, from: Int, to: Int, refRms: Double, channels: Int = 1, channel: Int = 0): Double {
        val measured = rms(buf, from, to, channels, channel)
        return 20.0 * log10(measured / refRms)
    }

    private fun biquadGainDb(bq: Biquad, freq: Double, rate: Int = 48000, frames: Int = 48000, skip: Int = 4800, amp: Double = 0.5): Double {
        val buf = sine(freq, frames, rate, amp)
        var i = 0
        while (i < frames) {
            buf[i] = bq.process(buf[i])
            i++
        }
        return gainDb(buf, skip, frames, amp / sqrt(2.0))
    }

    private fun dspGainDb(settings: DspSettings, freq: Double, rate: Int = 48000, frames: Int = 48000, skip: Int = 4800, amp: Double = 0.5): Double {
        val dsp = Dsp(rate, settings)
        val buf = sine(freq, frames, rate, amp)
        dsp.process(buf, frames, 1)
        return gainDb(buf, skip, frames, amp / sqrt(2.0))
    }

    private fun assertBitsEqual(expected: FloatArray, actual: FloatArray) {
        assertEquals(expected.size, actual.size)
        var i = 0
        while (i < expected.size) {
            assertEquals("sample $i", expected[i].toRawBits(), actual[i].toRawBits())
            i++
        }
    }

    @Test
    fun bypassIsBitExact() {
        val rnd = Random(20241225L)
        val frames = 1024
        val original = FloatArray(frames * 2) { rnd.nextFloat() * 2f - 1f }

        val disabledSettings = DspSettings(
            enabled = false,
            preampDb = 6.0,
            bands = listOf(EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41)),
            balance = 0.5,
            mono = true
        )
        val d1 = Dsp(48000, disabledSettings)
        assertFalse(d1.active)
        val buf1 = original.copyOf()
        d1.process(buf1, frames, 2)
        assertBitsEqual(original, buf1)

        val neutralSettings = DspSettings(
            enabled = true,
            preampDb = 0.0,
            bands = listOf(EqBand(BandType.PEAKING, 1000.0, 0.0, 1.41), EqBand(BandType.LOW_SHELF, 200.0, 0.0, 1.41)),
            balance = 0.0,
            mono = false
        )
        val d2 = Dsp(48000, neutralSettings)
        assertFalse(d2.active)
        val buf2 = original.copyOf()
        d2.process(buf2, frames, 2)
        assertBitsEqual(original, buf2)

        val emptyNeutral = Dsp(48000, DspSettings(enabled = true))
        assertFalse(emptyNeutral.active)
        val buf3 = original.copyOf()
        emptyNeutral.process(buf3, frames, 2)
        assertBitsEqual(original, buf3)
    }

    @Test
    fun peakingBiquadMatchesTheory() {
        val bq = Biquad(BandType.PEAKING, 48000.0, 1000.0, 1.41, 6.0)
        val g1k = biquadGainDb(bq, 1000.0)
        assertEquals(6.0, g1k, 0.1)

        val g50 = biquadGainDb(Biquad(BandType.PEAKING, 48000.0, 1000.0, 1.41, 6.0), 50.0)
        assertEquals(0.0, g50, 0.2)

        val g16k = biquadGainDb(Biquad(BandType.PEAKING, 48000.0, 1000.0, 1.41, 6.0), 16000.0)
        assertEquals(0.0, g16k, 0.2)

        assertEquals(6.0, bq.responseDb(1000.0), 0.05)
        assertEquals(0.0, bq.responseDb(50.0), 0.3)
        assertEquals(0.0, bq.responseDb(16000.0), 0.3)
        assertEquals(0.0, bq.responseDb(20000.0), 0.3)
    }

    @Test
    fun shelvesMatchTheory() {
        val low = Biquad(BandType.LOW_SHELF, 48000.0, 200.0, 1.41, 6.0)
        val low30 = biquadGainDb(low, 30.0)
        assertEquals(6.0, low30, 0.3)
        val low10k = biquadGainDb(Biquad(BandType.LOW_SHELF, 48000.0, 200.0, 1.41, 6.0), 10000.0)
        assertEquals(0.0, low10k, 0.3)

        val high = Biquad(BandType.HIGH_SHELF, 48000.0, 4000.0, 1.41, -6.0)
        val high16k = biquadGainDb(high, 16000.0)
        assertEquals(-6.0, high16k, 0.3)
        val high100 = biquadGainDb(Biquad(BandType.HIGH_SHELF, 48000.0, 4000.0, 1.41, -6.0), 100.0)
        assertEquals(0.0, high100, 0.3)

        assertEquals(6.0, low.responseDb(30.0), 0.3)
        assertEquals(0.0, low.responseDb(10000.0), 0.3)
        assertEquals(-6.0, high.responseDb(16000.0), 0.3)
        assertEquals(0.0, high.responseDb(100.0), 0.3)
    }

    @Test
    fun preampScalesAmplitude() {
        val settings = DspSettings(enabled = true, preampDb = -6.0)
        val frames = 4800
        val amp = 0.5
        val dsp = Dsp(48000, settings)
        assertTrue(dsp.active)
        val buf = sine(1000.0, frames, 48000, amp)
        dsp.process(buf, frames, 1)
        val measured = rms(buf, 0, frames) * sqrt(2.0)
        val expected = amp * Math.pow(10.0, -6.0 / 20.0)
        assertEquals(expected, measured, expected * 0.005)
    }

    @Test
    fun balanceScalesSelectedChannel() {
        val frames = 16
        val leftVal = 0.5f
        val rightVal = -0.25f

        val dspRight = Dsp(48000, DspSettings(enabled = true, balance = 1.0))
        val buf1 = FloatArray(frames * 2)
        var i = 0
        while (i < frames) {
            buf1[i * 2] = leftVal
            buf1[i * 2 + 1] = rightVal
            i++
        }
        dspRight.process(buf1, frames, 2)
        i = 0
        while (i < frames) {
            assertEquals(0f, buf1[i * 2], 0f)
            assertEquals(rightVal, buf1[i * 2 + 1], 0f)
            i++
        }

        val dspLeft = Dsp(48000, DspSettings(enabled = true, balance = -0.5))
        val buf2 = FloatArray(frames * 2)
        i = 0
        while (i < frames) {
            buf2[i * 2] = leftVal
            buf2[i * 2 + 1] = rightVal
            i++
        }
        dspLeft.process(buf2, frames, 2)
        i = 0
        while (i < frames) {
            assertEquals(leftVal, buf2[i * 2], 0f)
            assertEquals(rightVal * 0.5f, buf2[i * 2 + 1], 0f)
            i++
        }

        val dspClampHigh = Dsp(48000, DspSettings(enabled = true, balance = 4.0))
        val buf3 = FloatArray(frames * 2)
        i = 0
        while (i < frames) {
            buf3[i * 2] = leftVal
            buf3[i * 2 + 1] = rightVal
            i++
        }
        dspClampHigh.process(buf3, frames, 2)
        i = 0
        while (i < frames) {
            assertEquals(0f, buf3[i * 2], 0f)
            assertEquals(rightVal, buf3[i * 2 + 1], 0f)
            i++
        }

        val dspClampLow = Dsp(48000, DspSettings(enabled = true, balance = -2.0))
        val buf4 = FloatArray(frames * 2)
        i = 0
        while (i < frames) {
            buf4[i * 2] = leftVal
            buf4[i * 2 + 1] = rightVal
            i++
        }
        dspClampLow.process(buf4, frames, 2)
        i = 0
        while (i < frames) {
            assertEquals(leftVal, buf4[i * 2], 0f)
            assertEquals(0f, buf4[i * 2 + 1], 0f)
            i++
        }
    }

    @Test
    fun monoMixesChannels() {
        val frames = 8
        val dsp = Dsp(48000, DspSettings(enabled = true, mono = true))
        val buf = FloatArray(frames * 2)
        var i = 0
        while (i < frames) {
            buf[i * 2] = 0.5f
            buf[i * 2 + 1] = 0.25f
            i++
        }
        dsp.process(buf, frames, 2)
        i = 0
        while (i < frames) {
            assertEquals(0.375f, buf[i * 2], 0f)
            assertEquals(0.375f, buf[i * 2 + 1], 0f)
            i++
        }

        val single = FloatArray(frames) { 0.125f * (it + 1) }
        val original = single.copyOf()
        val monoDsp = Dsp(48000, DspSettings(enabled = true, mono = true))
        monoDsp.process(single, frames, 1)
        assertBitsEqual(original, single)
    }

    @Test
    fun chainAppliesPreampAndPeakingOnStereo() {
        val settings = DspSettings(
            enabled = true,
            preampDb = -3.0,
            bands = listOf(EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41))
        )
        val frames = 48000
        val skip = 4800
        val amp = 0.5
        val dsp = Dsp(48000, settings)
        val buf = sine(1000.0, frames, 48000, amp, 2)
        dsp.process(buf, frames, 2)
        val ref = amp / sqrt(2.0)
        val gainL = gainDb(buf, skip, frames, ref, 2, 0)
        val gainR = gainDb(buf, skip, frames, ref, 2, 1)
        assertEquals(3.0, gainL, 0.15)
        assertEquals(3.0, gainR, 0.15)
        var i = skip
        while (i < frames) {
            assertEquals(buf[i * 2], buf[i * 2 + 1], 0f)
            i++
        }

        val frames2 = 9600
        val buf2 = sine(1000.0, frames2, 48000, amp, 2)
        i = 0
        while (i < frames2) {
            buf2[i * 2 + 1] = 0f
            i++
        }
        val dsp2 = Dsp(48000, settings)
        dsp2.process(buf2, frames2, 2)
        val ref2 = amp / sqrt(2.0)
        val leftOnlyGain = gainDb(buf2, 4800, frames2, ref2, 2, 0)
        assertEquals(3.0, leftOnlyGain, 0.15)
        i = 0
        while (i < frames2) {
            assertEquals(0f, buf2[i * 2 + 1], 0f)
            i++
        }
    }

    @Test
    fun activeFlagAndSampleRateChange() {
        assertFalse(Dsp(48000).active)
        assertFalse(Dsp(48000, DspSettings(enabled = true)).active)
        assertFalse(Dsp(48000, DspSettings(enabled = true, preampDb = 0.0, balance = 0.0, mono = false)).active)
        assertFalse(
            Dsp(48000, DspSettings(enabled = true, bands = listOf(EqBand(BandType.PEAKING, 1000.0, 0.0, 1.41)))).active
        )
        assertFalse(
            Dsp(
                48000,
                DspSettings(
                    enabled = false,
                    preampDb = 6.0,
                    bands = listOf(EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41)),
                    balance = 0.5,
                    mono = true
                )
            ).active
        )
        val settings = DspSettings(
            enabled = true,
            bands = listOf(EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41))
        )
        val dsp = Dsp(48000, settings)
        assertTrue(dsp.active)
        assertEquals(48000, dsp.sampleRate)

        dsp.sampleRate = 96000
        assertEquals(96000, dsp.sampleRate)
        assertTrue(dsp.active)
        val frames = 96000
        val skip = 9600
        val amp = 0.5
        val buf = sine(1000.0, frames, 96000, amp)
        dsp.process(buf, frames, 1)
        val gain = gainDb(buf, skip, frames, amp / sqrt(2.0))
        assertEquals(6.0, gain, 0.15)
    }

    @Test
    fun resetClearsStateAndChunkedMatchesOneShot() {
        val settings = DspSettings(
            enabled = true,
            bands = listOf(EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41))
        )
        val dsp = Dsp(48000, settings)
        val impulse = FloatArray(256)
        impulse[0] = 1f
        dsp.process(impulse, 256, 1)
        dsp.reset()
        val zeros = FloatArray(512)
        dsp.process(zeros, 512, 1)
        var i = 0
        while (i < zeros.size) {
            assertEquals(0f, zeros[i], 0f)
            i++
        }

        val bq = Biquad(BandType.PEAKING, 48000.0, 1000.0, 1.41, 6.0)
        bq.process(1f)
        bq.reset()
        assertEquals(0f, bq.process(0f), 0f)
        assertEquals(0f, bq.process(0f), 0f)

        val chain = DspSettings(
            enabled = true,
            preampDb = -3.0,
            bands = listOf(
                EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41),
                EqBand(BandType.LOW_SHELF, 200.0, 4.0, 1.41)
            ),
            balance = 0.25,
            mono = true
        )
        val frames = 4800
        val rnd = Random(777L)
        val original = FloatArray(frames * 2) { (rnd.nextFloat() * 2f - 1f) * 0.5f }
        val oneShot = original.copyOf()
        val chunked = original.copyOf()
        val dOne = Dsp(48000, chain)
        val dChunk = Dsp(48000, chain)
        dOne.process(oneShot, frames, 2)
        val sizes = intArrayOf(37, 1, 64, 511, 129, 3, 1024)
        var done = 0
        var idx = 0
        while (done < frames) {
            val n = minOf(sizes[idx % sizes.size], frames - done)
            val tmp = FloatArray(n * 2)
            System.arraycopy(chunked, done * 2, tmp, 0, n * 2)
            dChunk.process(tmp, n, 2)
            System.arraycopy(tmp, 0, chunked, done * 2, n * 2)
            done += n
            idx++
        }
        i = 0
        while (i < oneShot.size) {
            assertEquals(oneShot[i], chunked[i], 1e-5f)
            i++
        }
    }

    @Test
    fun sameSettingsReferenceKeepsFilterState() {
        val settings = DspSettings(
            enabled = true,
            bands = listOf(EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41))
        )
        val frames = 2400
        val rnd = Random(99L)
        val input = FloatArray(frames) { (rnd.nextFloat() * 2f - 1f) * 0.5f }
        val aBuf = input.copyOf()
        val bBuf = input.copyOf()
        val a = Dsp(48000, settings)
        val b = Dsp(48000, settings)
        val half = frames / 2
        a.process(aBuf, frames, 1)
        b.process(bBuf, half, 1)
        b.setSettings(settings)
        val tail = FloatArray(frames - half)
        System.arraycopy(input, half, tail, 0, tail.size)
        b.process(tail, tail.size, 1)
        var i = half
        while (i < frames) {
            assertEquals(aBuf[i], tail[i - half], 0f)
            i++
        }
    }

    @Test
    fun silenceFiniteAndZeroFramesSafe() {
        val settings = DspSettings(
            enabled = true,
            preampDb = 6.0,
            bands = listOf(
                EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41),
                EqBand(BandType.HIGH_SHELF, 4000.0, -6.0, 1.41)
            ),
            balance = -0.7,
            mono = false
        )
        val dsp = Dsp(48000, settings)
        val silent = FloatArray(2048 * 2)
        dsp.process(silent, 2048, 2)
        var i = 0
        while (i < silent.size) {
            assertEquals(0f, silent[i], 0f)
            assertTrue(silent[i].isFinite())
            i++
        }

        val rnd = Random(4242L)
        val noise = FloatArray(4096 * 2) { (rnd.nextFloat() * 2f - 1f) * 0.8f }
        noise[10] = Float.NaN
        noise[11] = Float.NaN
        noise[30] = Float.POSITIVE_INFINITY
        noise[31] = Float.NEGATIVE_INFINITY
        dsp.process(noise, 4096, 2)
        i = 0
        while (i < noise.size) {
            assertTrue("non finite at $i", noise[i].isFinite())
            i++
        }

        val sentinel = floatArrayOf(0.1f, -0.2f, 0.3f, -0.4f)
        val copy = sentinel.copyOf()
        val dsp2 = Dsp(48000, settings)
        dsp2.process(sentinel, 0, 2)
        assertBitsEqual(copy, sentinel)
    }

    @Test
    fun monoOutputIgnoresStereoOnlySettings() {
        val balanceOnly = Dsp(48000, DspSettings(enabled = true, balance = 0.5))
        assertFalse(balanceOnly.isActive(1))
        assertTrue(balanceOnly.isActive(2))
        val monoOnly = Dsp(48000, DspSettings(enabled = true, mono = true))
        assertFalse(monoOnly.isActive(1))
        assertTrue(monoOnly.isActive(2))
        val preamp = Dsp(48000, DspSettings(enabled = true, preampDb = -3.0, balance = 0.5))
        assertTrue(preamp.isActive(1))
        val buf = floatArrayOf(0.5f, 0.25f)
        monoOnly.process(buf, 1, 1)
        assertEquals(0.5f, buf[0], 0f)
        assertEquals(0.25f, buf[1], 0f)
    }

    @Test
    fun nonFiniteAndTinyGainsAreNeutral() {
        val inf = Dsp(48000, DspSettings(enabled = true, preampDb = Double.POSITIVE_INFINITY, balance = Double.NEGATIVE_INFINITY))
        assertFalse(inf.active)
        val nan = Dsp(48000, DspSettings(enabled = true, bands = listOf(EqBand(BandType.PEAKING, 1000.0, Double.NaN, 1.41))))
        assertFalse(nan.active)
        val tiny = Dsp(48000, DspSettings(enabled = true, preampDb = 1e-8))
        assertFalse(tiny.active)
        val zero = Dsp(48000, DspSettings(enabled = true, bands = listOf(EqBand(BandType.PEAKING, 1000.0, 0.0, 1.41))))
        assertFalse(zero.active)
        val buf = floatArrayOf(0.3f, -0.7f)
        val copy = buf.copyOf()
        inf.process(buf, 1, 2)
        nan.process(buf, 1, 2)
        tiny.process(buf, 1, 2)
        zero.process(buf, 1, 2)
        assertBitsEqual(copy, buf)
    }

    @Test
    fun disablingResetsFilterState() {
        val sOn = DspSettings(enabled = true, bands = listOf(EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41)))
        val dsp = Dsp(48000, sOn)
        val tone = FloatArray(2048 * 2) { i -> sin(2.0 * PI * 1000.0 * (i / 2) / 48000.0).toFloat() * 0.5f }
        dsp.process(tone, 2048, 2)
        dsp.setSettings(DspSettings(enabled = false))
        assertFalse(dsp.active)
        dsp.setSettings(sOn)
        assertTrue(dsp.active)
        val zeros = FloatArray(64 * 2)
        dsp.process(zeros, 64, 2)
        for (v in zeros) assertEquals(0f, v, 0f)
    }

    @Test
    fun mutatedBandListTriggersRebuild() {
        val list = ArrayList<EqBand>()
        list.add(EqBand(BandType.PEAKING, 1000.0, 0.0, 1.41))
        val settings = DspSettings(enabled = true, bands = list)
        val dsp = Dsp(48000, settings)
        assertFalse(dsp.active)
        list[0] = EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41)
        dsp.setSettings(settings)
        assertTrue(dsp.active)
        val frames = 4800
        val buf = FloatArray(frames * 2) { i -> sin(2.0 * PI * 1000.0 * (i / 2) / 48000.0).toFloat() * 0.25f }
        dsp.process(buf, frames, 2)
        val rmsIn = 0.25f / sqrt(2f)
        var sum = 0.0
        for (i in 1000 until frames) {
            val l = buf[i * 2].toDouble()
            val r = buf[i * 2 + 1].toDouble()
            sum += (l * l + r * r) / 2.0
        }
        val rmsOut = sqrt(sum / (frames - 1000)).toFloat()
        val gainDb = 20f * log10(rmsOut / rmsIn)
        assertEquals(6.0f, gainDb, 0.3f)
    }

    @Test
    fun tinySampleRateFiltersStayFinite() {
        val bq = Biquad(BandType.PEAKING, 16.0, 1000.0, 1.41, 6.0)
        var v = 0.5f
        for (i in 0 until 200) v = bq.process(v)
        assertTrue(v.isFinite())
        val dsp = Dsp(11, DspSettings(enabled = true, bands = listOf(EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41))))
        val buf = FloatArray(64) { 0.5f }
        dsp.process(buf, 32, 2)
        for (x in buf) assertTrue(x.isFinite())
    }

    @Test
    fun tinyBandGainIsNeutral() {
        val d = Dsp(48000, DspSettings(enabled = true, bands = listOf(EqBand(BandType.PEAKING, 1000.0, 1e-9, 1.41))))
        assertFalse(d.active)
        val buf = floatArrayOf(0.4f, -0.3f)
        val copy = buf.copyOf()
        d.process(buf, 1, 2)
        assertBitsEqual(copy, buf)
    }

    @Test
    fun disableWithSameBandsResetsState() {
        val band = EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41)
        val on = DspSettings(enabled = true, bands = listOf(band))
        val dsp = Dsp(48000, on)
        val tone = FloatArray(512 * 2) { i -> sin(2.0 * PI * 1000.0 * (i / 2) / 48000.0).toFloat() * 0.5f }
        dsp.process(tone, 512, 2)
        dsp.setSettings(DspSettings(enabled = false, bands = listOf(band)))
        assertFalse(dsp.active)
        dsp.setSettings(on)
        assertTrue(dsp.active)
        val zeros = FloatArray(64 * 2)
        dsp.process(zeros, 64, 2)
        for (v in zeros) assertEquals(0f, v, 0f)
    }

    @Test
    fun channelCountChangeResetsState() {
        val on = DspSettings(enabled = true, bands = listOf(EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41)))
        val dsp = Dsp(48000, on)
        val stereo = FloatArray(1024 * 2) { i -> sin(2.0 * PI * 1000.0 * (i / 2) / 48000.0).toFloat() * 0.5f }
        dsp.process(stereo, 1024, 2)
        val mono = FloatArray(32) { 0.5f }
        dsp.process(mono, 32, 1)
        val stereo2 = FloatArray(64 * 2)
        dsp.process(stereo2, 64, 2)
        for (v in stereo2) assertEquals(0f, v, 0f)
    }

    @Test
    fun equalSettingsInstanceKeepsState() {
        val bands = listOf(EqBand(BandType.PEAKING, 1000.0, 6.0, 1.41))
        val tone = FloatArray(2048 * 2) { i -> sin(2.0 * PI * 1000.0 * (i / 2) / 48000.0).toFloat() * 0.5f }
        val a = Dsp(48000, DspSettings(enabled = true, bands = bands))
        val whole = tone.copyOf()
        a.process(whole, 2048, 2)
        val b = Dsp(48000, DspSettings(enabled = true, bands = bands))
        val first = tone.copyOfRange(0, 1024 * 2)
        b.process(first, 1024, 2)
        b.setSettings(DspSettings(enabled = true, bands = bands))
        val second = tone.copyOfRange(1024 * 2, 2048 * 2)
        b.process(second, 1024, 2)
        assertArrayEquals(whole, first + second, 1e-6f)
    }

    @Test
    fun replayGainAppliesEvenWhenDspMasterIsOff() {
        val dsp = Dsp(44100, DspSettings(enabled = false, replayGainDb = -6.0206))
        assertTrue(dsp.isActive(2))
        assertTrue(dsp.isActive(1))
        val buf = floatArrayOf(1f, 1f, -1f, -1f)
        dsp.process(buf, 2, 2)
        assertEquals(0.5f, buf[0], 1e-3f)
        assertEquals(0.5f, buf[1], 1e-3f)
        assertEquals(-0.5f, buf[2], 1e-3f)
        assertEquals(-0.5f, buf[3], 1e-3f)
    }

    @Test
    fun playerWithoutReplayGainStaysInactive() {
        val dsp = Dsp(44100, DspSettings(enabled = false, replayGainDb = 0.0))
        assertFalse(dsp.isActive(2))
        val buf = floatArrayOf(1f, 1f)
        dsp.process(buf, 1, 2)
        assertEquals(1f, buf[0], 0f)
    }

    @Test
    fun replayGainCombinesWithEqPreamp() {
        val dsp = Dsp(44100, DspSettings(enabled = true, preampDb = -6.0206, replayGainDb = -6.0206))
        assertTrue(dsp.isActive(2))
        val buf = floatArrayOf(1f, 1f)
        dsp.process(buf, 1, 2)
        assertEquals(0.25f, buf[0], 1e-3f)
    }

    @Test
    fun crossfeedForcesStereoPathAndLeaksIntoOtherChannel() {
        val cf = CrossfeedSettings(enabled = true, preset = CrossfeedPreset.MEDIUM)
        val dsp = Dsp(44100, DspSettings(enabled = false, crossfeed = cf))
        assertTrue(dsp.isActive(2))
        assertFalse(dsp.isActive(1))
        val n = 4410
        val buf = FloatArray(n * 2) { i -> if (i % 2 == 0) 0.5f else 0f }
        dsp.process(buf, n, 2)
        val lastR = buf[(n - 1) * 2 + 1]
        assertTrue("expected positive leakage into right channel", lastR > 0.01f)
        assertTrue("leakage must stay small", lastR < 0.3f)
    }

    @Test
    fun replayGainBoostBeyondTwelveDecibels() {
        val dsp = Dsp(44100, DspSettings(replayGainDb = 15.0))
        val buf = floatArrayOf(0.1f, 0.1f)
        dsp.process(buf, 1, 2)
        assertEquals(0.5623f, buf[0], 1e-3f)
    }

    @Test
    fun balanceIgnoredWhenMono() {
        val dsp = Dsp(44100, DspSettings(enabled = true, mono = true, balance = 1.0))
        val buf = floatArrayOf(1f, 1f)
        dsp.process(buf, 1, 2)
        assertEquals(1f, buf[0], 1e-4f)
        assertEquals(1f, buf[1], 1e-4f)
    }

    @Test
    fun crossfeedReenableStartsClean() {
        val cf = CrossfeedSettings(enabled = true, preset = CrossfeedPreset.HIGH)
        val dsp = Dsp(44100, DspSettings(crossfeed = cf))
        val n = 512
        val buf = FloatArray(n * 2) { i -> if (i % 2 == 0) 0.8f else 0f }
        dsp.process(buf, n, 2)
        dsp.setSettings(DspSettings(crossfeed = CrossfeedSettings(false, CrossfeedPreset.HIGH)))
        dsp.process(FloatArray(64), 32, 2)
        dsp.setSettings(DspSettings(crossfeed = cf))
        val zero = FloatArray(64)
        dsp.process(zero, 32, 2)
        var maxAbs = 0f
        for (v in zero) if (kotlin.math.abs(v) > maxAbs) maxAbs = kotlin.math.abs(v)
        assertEquals(0f, maxAbs, 1e-6f)
    }

    @Test
    fun crossfeedToggleResetsOnReset() {
        val cf = CrossfeedSettings(enabled = true, preset = CrossfeedPreset.HIGH)
        val dsp = Dsp(48000, DspSettings(crossfeed = cf))
        val n = 512
        val buf = FloatArray(n * 2) { i -> if (i % 2 == 0) 0.8f else 0f }
        dsp.process(buf, n, 2)
        dsp.reset()
        val zero = FloatArray(64)
        dsp.process(zero, 32, 2)
        for (v in zero) assertEquals(0f, v, 0f)
    }
}
