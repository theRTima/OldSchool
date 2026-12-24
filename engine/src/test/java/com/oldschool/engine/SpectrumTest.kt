package com.oldschool.engine

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpectrumTest {

    private fun tone(freq: Double, frames: Int, rate: Int = 48000): ByteArray {
        val buf = ByteArray(frames * 4)
        for (i in 0 until frames) {
            val v = (sin(2 * PI * freq * i / rate) * 0.5 * 32767).toInt().toShort()
            buf[i * 4] = (v.toInt() and 0xFF).toByte()
            buf[i * 4 + 1] = ((v.toInt() shr 8) and 0xFF).toByte()
            buf[i * 4 + 2] = buf[i * 4]
            buf[i * 4 + 3] = buf[i * 4 + 1]
        }
        return buf
    }

    @Test
    fun toneProducesBands() {
        val buf = tone(1000.0, 1024)
        val out = FloatArray(Spectrum.BANDS)
        Spectrum.analyze(buf, buf.size, 2, 2, out)
        println("bands: " + out.joinToString(" ") { "%.2f".format(it) })
        var max = 0f
        for (v in out) if (v > max) max = v
        assertTrue("max band was $max", max > 0.2f)
    }

    @Test
    fun sixteenBitDataClaimingFloatStillWorks() {
        val buf = tone(1000.0, 1024)
        val out = FloatArray(Spectrum.BANDS)
        Spectrum.analyze(buf, buf.size, 4, 2, out)
        var max = 0f
        for (v in out) if (v > max) max = v
        assertTrue("max band was $max", max > 0.2f)
    }

    @Test
    fun realFloatPcmWorks() {
        val frames = 1024
        val buf = ByteArray(frames * 8)
        for (i in 0 until frames) {
            val f = (sin(2 * PI * 1000.0 * i / 48000.0) * 0.5).toFloat()
            val bits = java.lang.Float.floatToRawIntBits(f)
            for (c in 0 until 2) {
                val o = i * 8 + c * 4
                buf[o] = (bits and 0xFF).toByte()
                buf[o + 1] = ((bits ushr 8) and 0xFF).toByte()
                buf[o + 2] = ((bits ushr 16) and 0xFF).toByte()
                buf[o + 3] = ((bits ushr 24) and 0xFF).toByte()
            }
        }
        val out = FloatArray(Spectrum.BANDS)
        Spectrum.analyze(buf, buf.size, 4, 2, out)
        var max = 0f
        for (v in out) if (v > max) max = v
        assertTrue("max band was $max", max > 0.2f)
    }

    @Test
    fun silenceProducesZero() {
        val buf = ByteArray(1024 * 4)
        val out = FloatArray(Spectrum.BANDS)
        Spectrum.analyze(buf, buf.size, 2, 2, out)
        var max = 0f
        for (v in out) if (v > max) max = v
        assertTrue("max band was $max", max < 0.05f)
    }
}
