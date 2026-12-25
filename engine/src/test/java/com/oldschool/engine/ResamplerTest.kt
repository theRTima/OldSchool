package com.oldschool.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class ResamplerTest {
    private fun sine(rate: Int, frequency: Double, frames: Int, amplitude: Double = 1.0): FloatArray =
        FloatArray(frames) { frame -> (amplitude * sin(2.0 * PI * frequency * frame / rate)).toFloat() }

    private fun runStream(resampler: Resampler, input: FloatArray, channels: Int, chunkSize: Int): FloatArray {
        val totalFrames = input.size / channels
        val result = FloatArray(maxOf(1, resampler.maxOutFrames(totalFrames)) * channels)
        var outputFrames = 0
        var position = 0
        while (position < totalFrames) {
            val count = minOf(chunkSize, totalFrames - position)
            val chunk = input.copyOfRange(position * channels, (position + count) * channels)
            val capacity = maxOf(1, resampler.maxOutFrames(count)) * channels
            val temp = FloatArray(capacity)
            val written = resampler.process(chunk, count, temp)
            assertTrue(written <= capacity / channels)
            System.arraycopy(temp, 0, result, outputFrames * channels, written * channels)
            outputFrames += written
            position += count
        }
        val flushCapacity = maxOf(1, resampler.maxOutFrames(0)) * channels
        while (true) {
            val temp = FloatArray(flushCapacity)
            val written = resampler.flush(temp)
            if (written == 0) break
            assertTrue(written <= flushCapacity / channels)
            System.arraycopy(temp, 0, result, outputFrames * channels, written * channels)
            outputFrames += written
        }
        return result.copyOf(outputFrames * channels)
    }

    private fun toneAmplitude(
        data: FloatArray,
        channels: Int,
        channel: Int,
        rate: Int,
        frequency: Double,
        start: Int,
        length: Int
    ): Double {
        var sinSum = 0.0
        var cosSum = 0.0
        for (i in 0 until length) {
            val frame = start + i
            val phase = 2.0 * PI * frequency * frame / rate
            val value = data[frame * channels + channel].toDouble()
            sinSum += value * sin(phase)
            cosSum += value * cos(phase)
        }
        return 2.0 * hypot(sinSum, cosSum) / length.toDouble()
    }

    private fun rms(data: FloatArray, start: Int, length: Int): Double {
        var sum = 0.0
        for (i in 0 until length) {
            val value = data[start + i].toDouble()
            sum += value * value
        }
        return sqrt(sum / length.toDouble())
    }

    @Test
    fun identityRatePassesSamplesExactly() {
        val frames = 4096
        val random = Random(12345L)
        val input = FloatArray(frames * 2) { random.nextFloat() * 2f - 1f }
        val resampler = Resampler(48000, 48000, 2)
        val output = FloatArray(frames * 2)
        val written = resampler.process(input, frames, output)
        assertEquals(frames, written)
        for (i in input.indices) {
            assertTrue("sample $i", input[i] == output[i])
        }
        assertEquals(0, resampler.flush(FloatArray(16)))
        val chunked = runStream(Resampler(48000, 48000, 2), input, 2, 137)
        assertEquals(input.size, chunked.size)
        for (i in input.indices) {
            assertTrue("chunked sample $i", input[i] == chunked[i])
        }
    }

    @Test
    fun upsampleOneKhzMatchesIdealTone() {
        val frames = 44100
        val input = sine(44100, 1000.0, frames)
        val output = runStream(Resampler(44100, 48000, 1), input, 1, frames)
        assertTrue("length ${output.size}", abs(output.size - 48000) <= 2)
        val skip = 1000
        val length = (output.size - 2 * skip) / 48 * 48
        var sinSum = 0.0
        var cosSum = 0.0
        for (i in 0 until length) {
            val frame = skip + i
            val phase = 2.0 * PI * 1000.0 * frame / 48000.0
            val value = output[frame].toDouble()
            sinSum += value * sin(phase)
            cosSum += value * cos(phase)
        }
        val a = 2.0 * sinSum / length.toDouble()
        val b = 2.0 * cosSum / length.toDouble()
        val amplitude = hypot(a, b)
        val amplitudeDb = 20.0 * log10(amplitude)
        assertTrue("amplitude $amplitudeDb dB", abs(amplitudeDb) < 0.15)
        var errorPower = 0.0
        var signalPower = 0.0
        for (i in 0 until length) {
            val frame = skip + i
            val phase = 2.0 * PI * 1000.0 * frame / 48000.0
            val ideal = a * sin(phase) + b * cos(phase)
            val value = output[frame].toDouble()
            val error = value - ideal
            errorPower += error * error
            signalPower += value * value
        }
        val relativeDb = 10.0 * log10(errorPower / signalPower)
        assertTrue("relative RMS $relativeDb dB", relativeDb < -50.0)
    }

    @Test
    fun upsampleHighPassbandStaysFlat() {
        val frames = 44100
        val input = sine(44100, 16000.0, frames)
        val output = runStream(Resampler(44100, 48000, 1), input, 1, 1024)
        val skip = 1000
        val length = (output.size - 2 * skip) / 3 * 3
        val amplitude = toneAmplitude(output, 1, 0, 48000, 16000.0, skip, length)
        val amplitudeDb = 20.0 * log10(amplitude)
        assertTrue("16 kHz amplitude $amplitudeDb dB", abs(amplitudeDb) < 0.5)
    }

    @Test
    fun downsamplePassesLowToneAndRejectsAliasingTone() {
        val frames = 96000
        val lowOutput = runStream(Resampler(96000, 44100, 1), sine(96000, 1000.0, frames), 1, 1024)
        assertTrue("length ${lowOutput.size}", abs(lowOutput.size - 44100) <= 2)
        val lowAmplitude = toneAmplitude(lowOutput, 1, 0, 44100, 1000.0, 2000, lowOutput.size - 4000)
        val lowDb = 20.0 * log10(lowAmplitude)
        assertTrue("1 kHz amplitude $lowDb dB", abs(lowDb) < 0.3)
        val highOutput = runStream(Resampler(96000, 44100, 1), sine(96000, 30000.0, frames), 1, 1024)
        val outputRms = rms(highOutput, 2000, highOutput.size - 4000)
        val inputRms = 1.0 / sqrt(2.0)
        val attenuationDb = 20.0 * log10((outputRms + 1e-20) / inputRms)
        assertTrue("30 kHz attenuation $attenuationDb dB", attenuationDb < -70.0)
    }

    @Test
    fun chunkedProcessingMatchesWholeSignal() {
        val frames = 12000
        val random = Random(20261225L)
        val input = FloatArray(frames * 2) { (random.nextFloat() * 2f - 1f) * 0.4f }
        val whole = runStream(Resampler(44100, 48000, 2), input, 2, frames)
        for (chunk in intArrayOf(64, 313, 1024)) {
            val chunked = runStream(Resampler(44100, 48000, 2), input, 2, chunk)
            assertEquals(whole.size, chunked.size)
            var difference = 0.0
            var reference = 0.0
            for (i in whole.indices) {
                val a = whole[i].toDouble()
                val b = chunked[i].toDouble()
                val delta = a - b
                difference += delta * delta
                reference += a * a
            }
            val relativeRms = sqrt(difference / maxOf(reference, 1e-30))
            assertTrue("chunk $chunk relative RMS $relativeRms", relativeRms < 1e-5)
        }
    }

    @Test
    fun outputLengthMatchesRoundedRatio() {
        val frames44 = 44100
        val out44 = runStream(Resampler(44100, 48000, 1), sine(44100, 440.0, frames44, 0.5), 1, 1024)
        val expected44 = Math.round(frames44.toDouble() * 48000.0 / 44100.0).toInt()
        assertEquals(48000, expected44)
        assertTrue("44.1k length ${out44.size}", abs(out44.size - expected44) <= 2)
        val frames96 = 96000
        val out96 = runStream(Resampler(96000, 48000, 1), sine(96000, 440.0, frames96, 0.5), 1, 4096)
        val expected96 = Math.round(frames96.toDouble() * 48000.0 / 96000.0).toInt()
        assertEquals(48000, expected96)
        assertTrue("96k length ${out96.size}", abs(out96.size - expected96) <= 2)
    }

    @Test
    fun stereoChannelsRemainIndependent() {
        val channels = 2
        val frames = 24000
        val input = FloatArray(frames * channels)
        for (frame in 0 until frames) {
            input[frame * channels] = (0.6 * sin(2.0 * PI * 1000.0 * frame / 44100.0)).toFloat()
            input[frame * channels + 1] = (0.6 * sin(2.0 * PI * 2000.0 * frame / 44100.0)).toFloat()
        }
        val output = runStream(Resampler(44100, 48000, channels), input, channels, 777)
        val start = 2000
        val length = 19200
        val leftOne = toneAmplitude(output, channels, 0, 48000, 1000.0, start, length)
        val leftTwo = toneAmplitude(output, channels, 0, 48000, 2000.0, start, length)
        val rightTwo = toneAmplitude(output, channels, 1, 48000, 2000.0, start, length)
        val rightOne = toneAmplitude(output, channels, 1, 48000, 1000.0, start, length)
        assertTrue("left 1 kHz amplitude $leftOne", leftOne > 0.5)
        assertTrue("right 2 kHz amplitude $rightTwo", rightTwo > 0.5)
        val leftLeak = 20.0 * log10((leftTwo + 1e-30) / (leftOne + 1e-30))
        val rightLeak = 20.0 * log10((rightOne + 1e-30) / (rightTwo + 1e-30))
        assertTrue("left leakage $leftLeak dB", leftLeak < -80.0)
        assertTrue("right leakage $rightLeak dB", rightLeak < -80.0)
    }

    @Test
    fun resetMatchesFreshInstance() {
        val channels = 2
        val resampler = Resampler(44100, 48000, channels)
        val dirty = FloatArray(700 * channels) { i -> (0.7 * sin(i * 0.13)).toFloat() }
        val processBuffer = FloatArray(maxOf(1, resampler.maxOutFrames(700)) * channels)
        resampler.process(dirty, 700, processBuffer)
        val flushBuffer = FloatArray(maxOf(1, resampler.maxOutFrames(0)) * channels)
        resampler.flush(flushBuffer)
        val frames = 3000
        val random = Random(77L)
        val input = FloatArray(frames * channels) { random.nextFloat() * 1.2f - 0.6f }
        resampler.reset()
        val afterReset = runStream(resampler, input, channels, 137)
        val fresh = runStream(Resampler(44100, 48000, channels), input, channels, 137)
        assertEquals(fresh.size, afterReset.size)
        for (i in fresh.indices) {
            assertTrue("sample $i after=${afterReset[i]} fresh=${fresh[i]}", abs(afterReset[i] - fresh[i]) <= 1e-7f)
        }
    }

    @Test
    fun silenceStaysSilentAndFullScaleRemainsFinite() {
        val channels = 2
        val frames = 4800
        val silent = FloatArray(frames * channels)
        val silentOutput = runStream(Resampler(48000, 44100, channels), silent, channels, 513)
        for (value in silentOutput) {
            assertTrue("silence sample $value", value.isFinite() && abs(value) <= 1e-12f)
        }
        val fullScale = FloatArray(frames * channels)
        for (frame in 0 until frames) {
            fullScale[frame * channels] = if (frame % 2 == 0) 1f else -1f
            fullScale[frame * channels + 1] = if (sin(2.0 * PI * 997.0 * frame / 48000.0) >= 0.0) 1f else -1f
        }
        val fullOutput = runStream(Resampler(48000, 44100, channels), fullScale, channels, 777)
        for (value in fullOutput) {
            assertTrue("non finite sample $value", value.isFinite())
            assertTrue("out of range sample $value", abs(value) <= 1.3f)
        }
    }

    @Test
    fun maxOutFramesHandlesHugeRequestsWithoutOverflow() {
        val up = Resampler(44100, 48000, 2)
        assertTrue(up.maxOutFrames(Int.MAX_VALUE) > 0)
        assertTrue(up.maxOutFrames(50_000_000) > 0)
        val down = Resampler(192000, 8000, 2)
        assertTrue(down.maxOutFrames(2_000_000) > 0)
        assertTrue(up.maxOutFrames(123) >= 123)
        assertTrue(up.maxOutFrames(1024) >= 1024)
        assertTrue(up.maxOutFrames(0) >= 0)
        assertTrue(up.maxOutFrames(-5) >= 0)
    }

    @Test
    fun totalLengthMatchesRatioExactly() {
        val inputs = intArrayOf(1, 10, 511, 512, 513, 4096, 44100, 100001)
        val pairs = arrayOf(
            intArrayOf(44100, 48000),
            intArrayOf(48000, 44100),
            intArrayOf(96000, 48000),
            intArrayOf(44100, 96000),
            intArrayOf(22050, 44100)
        )
        val channels = 2
        for (pair in pairs) {
            for (frames in inputs) {
                val rs = Resampler(pair[0], pair[1], channels)
                val input = FloatArray(frames * channels)
                val cap = rs.maxOutFrames(frames)
                val out = FloatArray(channels * (cap + maxOf(0, rs.maxOutFrames(0))))
                var written = rs.process(input, frames, out)
                written += rs.flush(out)
                val expected = (frames.toDouble() * pair[1] / pair[0]).let { Math.round(it).toInt() }
                assertTrue(pair[0].toString() + "->" + pair[1] + " frames=" + frames + " got " + written + " expected " + expected, abs(written - expected) <= 1)
            }
        }
    }

    @Test
    fun flushRespectsOutputCapacity() {
        val rs = Resampler(44100, 48000, 2)
        val input = FloatArray(1000 * 2) { i -> sin(2.0 * PI * 440.0 * (i / 2) / 44100.0).toFloat() * 0.5f }
        rs.process(input, 1000, FloatArray(2 * rs.maxOutFrames(1000)))
        val small = FloatArray(2 * 4)
        val n = rs.flush(small)
        assertTrue("flushed $n", n in 0..4)
        for (v in small) assertTrue(v.isFinite())
        assertEquals(0, rs.flush(FloatArray(16)))
    }
}
