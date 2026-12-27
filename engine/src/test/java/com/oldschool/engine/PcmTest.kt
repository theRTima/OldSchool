package com.oldschool.engine

import android.media.AudioFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class PcmTest {

    private val e8 = AudioFormat.ENCODING_PCM_8BIT
    private val e16 = AudioFormat.ENCODING_PCM_16BIT
    private val e24 = AudioFormat.ENCODING_PCM_24BIT_PACKED
    private val e32 = AudioFormat.ENCODING_PCM_32BIT
    private val ef = AudioFormat.ENCODING_PCM_FLOAT

    private fun data(vararg values: Int): ByteArray {
        val out = ByteArray(values.size)
        for (i in values.indices) out[i] = (values[i] and 0xFF).toByte()
        return out
    }

    private fun write16(value: Int): ByteArray {
        return byteArrayOf((value and 0xFF).toByte(), ((value shr 8) and 0xFF).toByte())
    }

    private fun write24(value: Int): ByteArray {
        return byteArrayOf(
            (value and 0xFF).toByte(),
            ((value shr 8) and 0xFF).toByte(),
            ((value shr 16) and 0xFF).toByte()
        )
    }

    private fun write32(value: Int): ByteArray {
        return byteArrayOf(
            (value and 0xFF).toByte(),
            ((value shr 8) and 0xFF).toByte(),
            ((value shr 16) and 0xFF).toByte(),
            ((value shr 24) and 0xFF).toByte()
        )
    }

    private fun read16(b: ByteArray, p: Int): Int {
        return ((b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8)).toShort().toInt()
    }

    private fun read24(b: ByteArray, p: Int): Int {
        val raw = (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8) or ((b[p + 2].toInt() and 0xFF) shl 16)
        return (raw shl 8) shr 8
    }

    private fun read32(b: ByteArray, p: Int): Int {
        return (b[p].toInt() and 0xFF) or
            ((b[p + 1].toInt() and 0xFF) shl 8) or
            ((b[p + 2].toInt() and 0xFF) shl 16) or
            ((b[p + 3].toInt() and 0xFF) shl 24)
    }

    private fun toF(encoding: Int, bytes: ByteArray): Float {
        val out = FloatArray(1)
        Pcm.toFloat(bytes, 0, encoding, out, 0, 1)
        return out[0]
    }

    private fun fromF(encoding: Int, value: Float): ByteArray {
        val dst = ByteArray(Pcm.bytesPerSample(encoding))
        Pcm.fromFloat(floatArrayOf(value), 0, dst, 0, encoding, 1)
        return dst
    }

    private fun u8(encoding: Int, value: Float): Int {
        return fromF(encoding, value)[0].toInt() and 0xFF
    }

    @Test
    fun bytesPerSampleForKnownAndUnknownEncodings() {
        assertEquals(1, Pcm.bytesPerSample(e8))
        assertEquals(2, Pcm.bytesPerSample(e16))
        assertEquals(3, Pcm.bytesPerSample(e24))
        assertEquals(4, Pcm.bytesPerSample(e32))
        assertEquals(4, Pcm.bytesPerSample(ef))
        assertEquals(2, Pcm.bytesPerSample(-1))
        assertEquals(2, Pcm.bytesPerSample(0))
        assertEquals(2, Pcm.bytesPerSample(AudioFormat.ENCODING_INVALID))
        assertEquals(2, Pcm.bytesPerSample(777))
        assertEquals(2, Pcm.bytesPerSample(AudioFormat.ENCODING_PCM_32BIT + 1000))
    }

    @Test
    fun bytesPerFrameScalesByChannels() {
        assertEquals(1, Pcm.bytesPerFrame(e8, 1))
        assertEquals(2, Pcm.bytesPerFrame(e8, 2))
        assertEquals(2, Pcm.bytesPerFrame(e16, 1))
        assertEquals(4, Pcm.bytesPerFrame(e16, 2))
        assertEquals(6, Pcm.bytesPerFrame(e16, 3))
        assertEquals(6, Pcm.bytesPerFrame(e24, 2))
        assertEquals(16, Pcm.bytesPerFrame(e32, 4))
        assertEquals(8, Pcm.bytesPerFrame(ef, 2))
        assertEquals(4, Pcm.bytesPerFrame(9999, 2))
        assertEquals(0, Pcm.bytesPerFrame(e16, 0))
        assertEquals(0, Pcm.bytesPerFrame(e16, -2))
    }

    @Test
    fun isFloatOnlyForFloatEncoding() {
        assertFalse(Pcm.isFloat(e8))
        assertFalse(Pcm.isFloat(e16))
        assertFalse(Pcm.isFloat(e24))
        assertFalse(Pcm.isFloat(e32))
        assertTrue(Pcm.isFloat(ef))
        assertFalse(Pcm.isFloat(9999))
        assertFalse(Pcm.isFloat(AudioFormat.ENCODING_INVALID))
    }

    @Test
    fun eightBitRoundTripCoversFullRange() {
        val floats = FloatArray(1)
        val out = ByteArray(1)
        for (u in 0 until 256) {
            Pcm.toFloat(byteArrayOf(u.toByte()), 0, e8, floats, 0, 1)
            Pcm.fromFloat(floats, 0, out, 0, e8, 1)
            assertEquals("u=$u", u, out[0].toInt() and 0xFF)
        }
    }

    @Test
    fun sixteenBitRoundTripIsExact() {
        val floats = FloatArray(1)
        val out = ByteArray(2)
        val values = intArrayOf(-32768, -32767, -1, 0, 1, 32767)
        for (v in values) {
            Pcm.toFloat(write16(v), 0, e16, floats, 0, 1)
            Pcm.fromFloat(floats, 0, out, 0, e16, 1)
            assertEquals("v=$v", v, read16(out, 0))
        }
        val rnd = Random(123456789L)
        for (n in 0 until 5000) {
            val v = rnd.nextInt(65536) - 32768
            Pcm.toFloat(write16(v), 0, e16, floats, 0, 1)
            Pcm.fromFloat(floats, 0, out, 0, e16, 1)
            assertEquals("v=$v", v, read16(out, 0))
        }
    }

    @Test
    fun twentyFourBitRoundTripIsExact() {
        val floats = FloatArray(1)
        val out = ByteArray(3)
        val values = intArrayOf(-8388608, -8388607, -4194304, -1, 0, 1, 4194304, 8388606, 8388607)
        for (v in values) {
            Pcm.toFloat(write24(v), 0, e24, floats, 0, 1)
            Pcm.fromFloat(floats, 0, out, 0, e24, 1)
            assertEquals("v=$v", v, read24(out, 0))
        }
        val rnd = Random(987654321L)
        for (n in 0 until 5000) {
            val v = rnd.nextInt(16777216) - 8388608
            Pcm.toFloat(write24(v), 0, e24, floats, 0, 1)
            Pcm.fromFloat(floats, 0, out, 0, e24, 1)
            assertEquals("v=$v", v, read24(out, 0))
        }
    }

    @Test
    fun thirtyTwoBitExtremesRoundTrip() {
        val floats = FloatArray(1)
        val out = ByteArray(4)
        val values = intArrayOf(
            Int.MIN_VALUE,
            Int.MIN_VALUE + 256,
            -1073741824,
            -1,
            0,
            1,
            1073741824,
            Int.MAX_VALUE - 255,
            Int.MAX_VALUE
        )
        for (v in values) {
            Pcm.toFloat(write32(v), 0, e32, floats, 0, 1)
            Pcm.fromFloat(floats, 0, out, 0, e32, 1)
            assertEquals("v=$v", v, read32(out, 0))
        }
    }

    @Test
    fun floatEncodingPassesValuesUnchanged() {
        val values = floatArrayOf(
            0f,
            -0f,
            0.5f,
            -0.5f,
            0.1f,
            -0.7f,
            1.0f,
            -1.0f,
            1.5f,
            -2.75f,
            1234.5f,
            -0.0009765625f,
            Float.MAX_VALUE,
            -Float.MAX_VALUE,
            Float.MIN_VALUE,
            Float.NaN
        )
        val bytes = ByteArray(values.size * 4)
        Pcm.fromFloat(values, 0, bytes, 0, ef, values.size)
        val back = FloatArray(values.size)
        Pcm.toFloat(bytes, 0, ef, back, 0, values.size)
        for (i in values.indices) {
            assertEquals("bits $i", values[i].toRawBits(), back[i].toRawBits())
        }
    }

    @Test
    fun notableAmplitudeValues() {
        assertEquals(-1f, toF(e16, write16(-32768)), 0f)
        assertEquals(0.99997f, toF(e16, write16(32767)), 1e-4f)
        assertEquals(0f, toF(e16, write16(0)), 0f)
        assertEquals(0.5f, toF(e16, write16(16384)), 0f)
        assertEquals(-0.5f, toF(e16, write16(-16384)), 0f)
        assertEquals(-1f / 32768f, toF(e16, write16(-1)), 0f)
        assertEquals(-1f, toF(e8, data(0)), 0f)
        assertEquals(0f, toF(e8, data(128)), 0f)
        assertEquals(127f / 128f, toF(e8, data(255)), 0f)
        assertEquals(-0.5f, toF(e8, data(64)), 0f)
        assertEquals(-1f, toF(e32, write32(Int.MIN_VALUE)), 0f)
        assertEquals(0.5f, toF(e32, write32(1073741824)), 0f)
        assertEquals(0f, toF(e32, write32(0)), 0f)
        assertEquals(-1f, toF(e24, data(0x00, 0x00, 0x80)), 0f)
        assertEquals(8388607f / 8388608f, toF(e24, data(0xFF, 0xFF, 0x7F)), 0f)
    }

    @Test
    fun twentyFourBitSignExtension() {
        assertEquals(-1f / 8388608f, toF(e24, data(0xFF, 0xFF, 0xFF)), 0f)
        assertEquals(-2f / 8388608f, toF(e24, data(0xFE, 0xFF, 0xFF)), 0f)
        assertEquals(1f / 8388608f, toF(e24, data(0x01, 0x00, 0x00)), 0f)
        assertEquals(-8388608f / 8388608f, toF(e24, data(0x00, 0x00, 0x80)), 0f)
        assertEquals(-1f, toF(e24, data(0x00, 0x00, 0x80)), 0f)
        assertEquals(-8388607f / 8388608f, toF(e24, data(0x01, 0x00, 0x80)), 0f)
    }

    @Test
    fun fromFloatClampsOutOfRangeValues() {
        assertEquals(32767, read16(fromF(e16, 2f), 0))
        assertEquals(-32768, read16(fromF(e16, -2f), 0))
        assertEquals(32767, read16(fromF(e16, 1f), 0))
        assertEquals(-32768, read16(fromF(e16, -1f), 0))
        assertEquals(32767, read16(fromF(e16, 1.25f), 0))
        assertEquals(-32768, read16(fromF(e16, -1.25f), 0))
        assertEquals(255, u8(e8, 2f))
        assertEquals(0, u8(e8, -2f))
        assertEquals(255, u8(e8, 1f))
        assertEquals(0, u8(e8, -1f))
        assertEquals(8388607, read24(fromF(e24, 2f), 0))
        assertEquals(-8388608, read24(fromF(e24, -2f), 0))
        assertEquals(8388607, read24(fromF(e24, 1f), 0))
        assertEquals(-8388608, read24(fromF(e24, -1f), 0))
        assertEquals(Int.MAX_VALUE, read32(fromF(e32, 2f), 0))
        assertEquals(Int.MIN_VALUE, read32(fromF(e32, -2f), 0))
        assertEquals(Int.MAX_VALUE, read32(fromF(e32, 1f), 0))
        assertEquals(Int.MIN_VALUE, read32(fromF(e32, -1f), 0))
    }

    @Test
    fun fromFloatScalesInRangeValues() {
        assertEquals(0, read16(fromF(e16, 0f), 0))
        assertEquals(16384, read16(fromF(e16, 0.5f), 0))
        assertEquals(-16384, read16(fromF(e16, -0.5f), 0))
        assertEquals(32768 / 2, read16(fromF(e16, 0.5f), 0))
        assertEquals(128, u8(e8, 0f))
        assertEquals(192, u8(e8, 0.5f))
        assertEquals(64, u8(e8, -0.5f))
        assertEquals(4194304, read24(fromF(e24, 0.5f), 0))
        assertEquals(-4194304, read24(fromF(e24, -0.5f), 0))
        assertEquals(1073741824, read32(fromF(e32, 0.5f), 0))
        assertEquals(-1073741824, read32(fromF(e32, -0.5f), 0))
    }

    @Test
    fun fromFloatRoundsHalfAwayFromZero() {
        assertEquals(1, read16(fromF(e16, 1f / 65536f), 0))
        assertEquals(-1, read16(fromF(e16, -1f / 65536f), 0))
        assertEquals(3, read16(fromF(e16, 2.5f / 32768f), 0))
        assertEquals(-3, read16(fromF(e16, -2.5f / 32768f), 0))
        assertEquals(1, read24(fromF(e24, 1f / 16777216f), 0))
        assertEquals(-1, read24(fromF(e24, -1f / 16777216f), 0))
        assertEquals(1, read32(fromF(e32, 1f / 4294967296f), 0))
        assertEquals(-1, read32(fromF(e32, -1f / 4294967296f), 0))
        assertEquals(129, u8(e8, 1f / 256f))
        assertEquals(127, u8(e8, -1f / 256f))
    }

    @Test
    fun toFloatRespectsByteAndFloatOffsets() {
        val src = ByteArray(10) { 0x55.toByte() }
        src[2] = 0x00
        src[3] = 0x40
        src[4] = 0x00
        src[5] = 0xC0.toByte()
        val out = FloatArray(6) { -9f }
        Pcm.toFloat(src, 2, e16, out, 2, 2)
        assertEquals(-9f, out[0], 0f)
        assertEquals(-9f, out[1], 0f)
        assertEquals(0.5f, out[2], 0f)
        assertEquals(-0.5f, out[3], 0f)
        assertEquals(-9f, out[4], 0f)
        assertEquals(-9f, out[5], 0f)
        assertEquals(0x55.toByte(), src[0])
        assertEquals(0x55.toByte(), src[1])
        assertEquals(0x55.toByte(), src[6])
        assertEquals(0x55.toByte(), src[9])

        val src8 = data(0x55, 0x00, 0x80, 0xFF, 0x55)
        val out8 = FloatArray(5) { -7f }
        Pcm.toFloat(src8, 1, e8, out8, 2, 3)
        assertEquals(-7f, out8[0], 0f)
        assertEquals(-7f, out8[1], 0f)
        assertEquals(-1f, out8[2], 0f)
        assertEquals(0f, out8[3], 0f)
        assertEquals(127f / 128f, out8[4], 0f)

        val src24 = data(0x55, 0x00, 0x00, 0x80, 0x00, 0x00, 0x40, 0x55)
        val out24 = FloatArray(4) { -3f }
        Pcm.toFloat(src24, 1, e24, out24, 1, 2)
        assertEquals(-3f, out24[0], 0f)
        assertEquals(-1f, out24[1], 0f)
        assertEquals(0.5f, out24[2], 0f)
        assertEquals(-3f, out24[3], 0f)

        val src32 = ByteArray(14) { 0x55.toByte() }
        src32[2] = 0x00
        src32[3] = 0x00
        src32[4] = 0x00
        src32[5] = 0x40
        src32[6] = 0x00
        src32[7] = 0x00
        src32[8] = 0x00
        src32[9] = 0xE0.toByte()
        val out32 = FloatArray(5) { -5f }
        Pcm.toFloat(src32, 2, e32, out32, 1, 2)
        assertEquals(-5f, out32[0], 0f)
        assertEquals(0.5f, out32[1], 0f)
        assertEquals(-0.25f, out32[2], 0f)
        assertEquals(-5f, out32[3], 0f)
        assertEquals(-5f, out32[4], 0f)

        val srcNative = ByteArray(11) { 0x77.toByte() }
        srcNative[1] = 0x00
        srcNative[2] = 0x00
        srcNative[3] = 0xC0.toByte()
        srcNative[4] = 0x3F
        srcNative[5] = 0x00
        srcNative[6] = 0x00
        srcNative[7] = 0x20
        srcNative[8] = 0xC0.toByte()
        val outNative = FloatArray(5) { -5f }
        Pcm.toFloat(srcNative, 1, ef, outNative, 2, 2)
        assertEquals(-5f, outNative[0], 0f)
        assertEquals(-5f, outNative[1], 0f)
        assertEquals(1.5f, outNative[2], 0f)
        assertEquals(-2.5f, outNative[3], 0f)
        assertEquals(-5f, outNative[4], 0f)
    }

    @Test
    fun fromFloatRespectsFloatAndByteOffsets() {
        val floats16 = floatArrayOf(8f, 0.5f, -0.5f, 8f, 8f)
        val dst16 = ByteArray(10) { 0x55.toByte() }
        Pcm.fromFloat(floats16, 1, dst16, 2, e16, 2)
        assertEquals(0x55.toByte(), dst16[0])
        assertEquals(0x55.toByte(), dst16[1])
        assertEquals(0x00.toByte(), dst16[2])
        assertEquals(0x40.toByte(), dst16[3])
        assertEquals(0x00.toByte(), dst16[4])
        assertEquals(0xC0.toByte(), dst16[5])
        for (i in 6 until 10) assertEquals(0x55.toByte(), dst16[i])
        assertEquals(8f, floats16[0], 0f)
        assertEquals(8f, floats16[4], 0f)

        val floats8 = floatArrayOf(9f, 0f, 0.5f, 9f)
        val dst8 = ByteArray(6) { 0x55.toByte() }
        Pcm.fromFloat(floats8, 1, dst8, 2, e8, 2)
        assertEquals(0x55.toByte(), dst8[0])
        assertEquals(0x55.toByte(), dst8[1])
        assertEquals(128.toByte(), dst8[2])
        assertEquals(192.toByte(), dst8[3])
        assertEquals(0x55.toByte(), dst8[4])
        assertEquals(0x55.toByte(), dst8[5])

        val floats24 = floatArrayOf(9f, 0.5f, -1f, 9f)
        val dst24 = ByteArray(9) { 0x55.toByte() }
        Pcm.fromFloat(floats24, 1, dst24, 2, e24, 2)
        assertEquals(0x55.toByte(), dst24[0])
        assertEquals(0x55.toByte(), dst24[1])
        assertEquals(0x00.toByte(), dst24[2])
        assertEquals(0x00.toByte(), dst24[3])
        assertEquals(0x40.toByte(), dst24[4])
        assertEquals(0x00.toByte(), dst24[5])
        assertEquals(0x00.toByte(), dst24[6])
        assertEquals(0x80.toByte(), dst24[7])
        assertEquals(0x55.toByte(), dst24[8])

        val floats32 = floatArrayOf(9f, 0.5f, -1f, 9f)
        val dst32 = ByteArray(13) { 0x55.toByte() }
        Pcm.fromFloat(floats32, 1, dst32, 3, e32, 2)
        assertEquals(0x55.toByte(), dst32[0])
        assertEquals(0x55.toByte(), dst32[1])
        assertEquals(0x55.toByte(), dst32[2])
        assertEquals(0x00.toByte(), dst32[3])
        assertEquals(0x00.toByte(), dst32[4])
        assertEquals(0x00.toByte(), dst32[5])
        assertEquals(0x40.toByte(), dst32[6])
        assertEquals(0x00.toByte(), dst32[7])
        assertEquals(0x00.toByte(), dst32[8])
        assertEquals(0x00.toByte(), dst32[9])
        assertEquals(0x80.toByte(), dst32[10])
        assertEquals(0x55.toByte(), dst32[11])
        assertEquals(0x55.toByte(), dst32[12])

        val floatsNative = floatArrayOf(9f, 1.5f, -0.25f, 9f)
        val dstNative = ByteArray(13) { 0x55.toByte() }
        Pcm.fromFloat(floatsNative, 1, dstNative, 3, ef, 2)
        assertEquals(0x55.toByte(), dstNative[0])
        assertEquals(0x55.toByte(), dstNative[1])
        assertEquals(0x55.toByte(), dstNative[2])
        assertEquals(0x00.toByte(), dstNative[3])
        assertEquals(0x00.toByte(), dstNative[4])
        assertEquals(0xC0.toByte(), dstNative[5])
        assertEquals(0x3F.toByte(), dstNative[6])
        assertEquals(0x00.toByte(), dstNative[7])
        assertEquals(0x00.toByte(), dstNative[8])
        assertEquals(0x80.toByte(), dstNative[9])
        assertEquals(0xBE.toByte(), dstNative[10])
        assertEquals(0x55.toByte(), dstNative[11])
        assertEquals(0x55.toByte(), dstNative[12])
    }

    @Test
    fun zeroSamplesLeavesBuffersUntouched() {
        val bytes = ByteArray(4) { 0x33.toByte() }
        val floats = FloatArray(2) { 4f }
        Pcm.toFloat(bytes, 0, e16, floats, 0, 0)
        Pcm.fromFloat(floats, 0, bytes, 0, e16, 0)
        Pcm.toFloat(bytes, 0, e8, floats, 0, -2)
        assertEquals(0x33.toByte(), bytes[0])
        assertEquals(0x33.toByte(), bytes[3])
        assertEquals(4f, floats[0], 0f)
        assertEquals(4f, floats[1], 0f)
    }

    @Test
    fun unknownEncodingBehavesAsSixteenBit() {
        val src = data(0x00, 0x40, 0x00, 0xC0)
        val out = FloatArray(2)
        Pcm.toFloat(src, 0, 777, out, 0, 2)
        assertEquals(0.5f, out[0], 1e-6f)
        assertEquals(-0.5f, out[1], 1e-6f)
        val dst = ByteArray(4)
        Pcm.fromFloat(floatArrayOf(0.5f, -0.5f), 0, dst, 0, 777, 2)
        assertArrayEquals(src, dst)
    }

    @Test
    fun byteOrderIsLittleEndian() {
        assertArrayEquals(data(0x00, 0x40), fromF(e16, 0.5f))
        assertArrayEquals(data(0x02, 0x01), fromF(e16, 258f / 32768f))
        assertArrayEquals(data(0x00, 0x80), fromF(e16, -1f))
        assertEquals(0.5f, toF(e16, data(0x00, 0x40)), 0f)
        assertEquals(258f / 32768f, toF(e16, data(0x02, 0x01)), 0f)
        assertArrayEquals(data(0x56, 0x34, 0x12), fromF(e24, 1193046f / 8388608f))
        assertArrayEquals(data(0xAA, 0xCB, 0xED), fromF(e24, -1193046f / 8388608f))
        assertEquals(1193046f / 8388608f, toF(e24, data(0x56, 0x34, 0x12)), 0f)
        assertArrayEquals(data(0x00, 0x00, 0x00, 0x40), fromF(e32, 0.5f))
        assertArrayEquals(data(0x00, 0x00, 0x00, 0x80), fromF(e32, -1f))
        assertEquals(0.5f, toF(e32, data(0x00, 0x00, 0x00, 0x40)), 0f)
        assertEquals(-1f, toF(e32, data(0x00, 0x00, 0x00, 0x80)), 0f)
        assertEquals((0x12345678 / 2147483648.0).toFloat(), toF(e32, data(0x78, 0x56, 0x34, 0x12)), 0f)
        assertArrayEquals(data(0x00, 0x00, 0xC0, 0x3F), fromF(ef, 1.5f))
        assertArrayEquals(data(0x00, 0x00, 0x80, 0x3E), fromF(ef, 0.25f))
        assertArrayEquals(data(0x00, 0x00, 0x00, 0x80), fromF(ef, -0.0f))
        assertEquals(1.5f, toF(ef, data(0x00, 0x00, 0xC0, 0x3F)), 0f)
        assertEquals(-0.0f, toF(ef, data(0x00, 0x00, 0x00, 0x80)), 0f)
    }

    @Test
    fun mapChannelsSameChannelCountCopies() {
        val src = floatArrayOf(1f, -1f, 0.25f, 0.75f, -0.5f, 0.125f)
        val dst = FloatArray(src.size)
        val frames = Pcm.mapChannels(src, 3, 2, dst, 2)
        assertEquals(3, frames)
        assertArrayEquals(src, dst, 0f)
        val mono = floatArrayOf(0.5f, -0.25f, 0f)
        val monoOut = FloatArray(5) { 7f }
        assertEquals(3, Pcm.mapChannels(mono, 3, 1, monoOut, 1))
        assertArrayEquals(floatArrayOf(0.5f, -0.25f, 0f, 7f, 7f), monoOut, 0f)
        assertEquals(2, Pcm.mapChannels(src, 2, 3, FloatArray(6), 3))
    }

    @Test
    fun mapChannelsMonoToStereoDuplicates() {
        val src = floatArrayOf(0.1f, -0.5f, 0.75f)
        val dst = FloatArray(6)
        assertEquals(3, Pcm.mapChannels(src, 3, 1, dst, 2))
        assertArrayEquals(floatArrayOf(0.1f, 0.1f, -0.5f, -0.5f, 0.75f, 0.75f), dst, 0f)
        val dst4 = FloatArray(12)
        assertEquals(3, Pcm.mapChannels(src, 3, 1, dst4, 4))
        assertArrayEquals(
            floatArrayOf(
                0.1f, 0.1f, 0.1f, 0.1f,
                -0.5f, -0.5f, -0.5f, -0.5f,
                0.75f, 0.75f, 0.75f, 0.75f
            ),
            dst4,
            0f
        )
    }

    @Test
    fun mapChannelsStereoToMonoAverages() {
        val src = floatArrayOf(1f, 0f, 0.5f, 0.5f, -1f, 0f, 0.25f, -0.75f)
        val dst = FloatArray(4)
        assertEquals(4, Pcm.mapChannels(src, 4, 2, dst, 1))
        assertArrayEquals(floatArrayOf(0.5f, 0.5f, -0.5f, -0.25f), dst, 1e-6f)
    }

    @Test
    fun mapChannelsKeepsLeftRightIndependent() {
        val src = floatArrayOf(0.25f, -0.75f, 0.5f, 0.125f, -0.5f, 0.875f)
        val stereo = FloatArray(6)
        assertEquals(3, Pcm.mapChannels(src, 3, 2, stereo, 2))
        assertEquals(0.25f, stereo[0], 0f)
        assertEquals(-0.75f, stereo[1], 0f)
        assertEquals(0.5f, stereo[2], 0f)
        assertEquals(0.125f, stereo[3], 0f)
        assertEquals(-0.5f, stereo[4], 0f)
        assertEquals(0.875f, stereo[5], 0f)
        val mono = FloatArray(3)
        assertEquals(3, Pcm.mapChannels(src, 3, 2, mono, 1))
        assertEquals(-0.25f, mono[0], 0f)
        assertEquals(0.3125f, mono[1], 0f)
        assertEquals(0.1875f, mono[2], 0f)
    }

    @Test
    fun mapChannelsGenericMappings() {
        val s = 0.70710677f
        val four = floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f)
        val out2 = FloatArray(4)
        assertEquals(2, Pcm.mapChannels(four, 2, 4, out2, 2))
        assertArrayEquals(floatArrayOf(1f + 3f * s, 2f + 4f * s, 5f + 7f * s, 6f + 8f * s), out2, 1e-4f)
        val outMono = FloatArray(2)
        assertEquals(2, Pcm.mapChannels(four, 2, 4, outMono, 1))
        assertArrayEquals(floatArrayOf((1f + 3f * s + 2f + 4f * s) / 2f, (5f + 7f * s + 6f + 8f * s) / 2f), outMono, 1e-4f)
        val src3 = floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f)
        val out4 = FloatArray(8)
        assertEquals(2, Pcm.mapChannels(src3, 2, 3, out4, 4))
        val l1 = 1f + 3f * s
        val r1 = 2f + 3f * s
        val l2 = 4f + 6f * s
        val r2 = 5f + 6f * s
        assertArrayEquals(floatArrayOf(l1, r1, l1, r1, l2, r2, l2, r2), out4, 1e-4f)
        val out3Mono = FloatArray(2)
        assertEquals(2, Pcm.mapChannels(src3, 2, 3, out3Mono, 1))
        assertArrayEquals(floatArrayOf((l1 + r1) / 2f, (l2 + r2) / 2f), out3Mono, 1e-4f)
        val six = floatArrayOf(0.5f, -0.5f, 0.25f, 0.75f, 0.125f, -0.125f)
        val sl = 0.5f + 0.25f * s + 0.125f * s
        val sr = -0.5f + 0.25f * s - 0.125f * s
        val outStereo = FloatArray(2)
        assertEquals(1, Pcm.mapChannels(six, 1, 6, outStereo, 2))
        assertArrayEquals(floatArrayOf(sl, sr), outStereo, 1e-4f)
        val outPair = FloatArray(3)
        assertEquals(1, Pcm.mapChannels(six, 1, 6, outPair, 3))
        assertArrayEquals(floatArrayOf(sl, sr, sl), outPair, 1e-4f)
        val outMono6 = FloatArray(1)
        assertEquals(1, Pcm.mapChannels(six, 1, 6, outMono6, 1))
        assertEquals((sl + sr) / 2f, outMono6[0], 1e-4f)
    }

    @Test
    fun mapChannelsFiveChannelDownmixesCenterAndSurround() {
        val s = 0.70710677f
        val five = floatArrayOf(1f, 2f, 3f, 4f, 5f)
        val stereo = FloatArray(2)
        assertEquals(1, Pcm.mapChannels(five, 1, 5, stereo, 2))
        assertArrayEquals(floatArrayOf(1f + 3f * s + 4f * s, 2f + 3f * s + 5f * s), stereo, 1e-4f)
        val mono = FloatArray(1)
        assertEquals(1, Pcm.mapChannels(five, 1, 5, mono, 1))
        assertEquals((1f + 2f + 6f * s + 9f * s) / 2f, mono[0], 1e-4f)
    }

    @Test
    fun mapChannelsClampsToBufferCapacity() {
        val src = FloatArray(6) { it + 1f }
        val dst = FloatArray(2)
        assertEquals(1, Pcm.mapChannels(src, 3, 2, dst, 2))
        assertArrayEquals(floatArrayOf(1f, 2f), dst, 0f)
        assertEquals(0, Pcm.mapChannels(src, 3, 2, FloatArray(0), 2))
        assertEquals(0, Pcm.mapChannels(FloatArray(1), 3, 2, FloatArray(4), 2))
    }

    @Test
    fun mapChannelsRejectsInvalidChannelCounts() {
        val src = floatArrayOf(0.5f, -0.5f)
        val dst = FloatArray(4) { 42f }
        assertEquals(0, Pcm.mapChannels(src, 1, 0, dst, 2))
        assertEquals(0, Pcm.mapChannels(src, 1, -1, dst, 2))
        assertEquals(0, Pcm.mapChannels(src, 1, 2, dst, 0))
        assertEquals(0, Pcm.mapChannels(src, 1, 2, dst, -2))
        assertEquals(0, Pcm.mapChannels(src, 1, 0, dst, 0))
        assertEquals(0, Pcm.mapChannels(src, 0, 2, dst, 2))
        assertEquals(0, Pcm.mapChannels(src, -3, 2, dst, 2))
        assertEquals(0, Pcm.mapChannels(src, 5, 0, dst, 2))
        for (v in dst) assertEquals(42f, v, 0f)
    }

    @Test
    fun dither24ChangesLowBitsButStaysClose() {
        val n = 512
        val src = FloatArray(n) { i -> if (i % 2 == 0) 0.1234567f else -0.7654321f }
        val plain = ByteArray(n * 3)
        val dithered = ByteArray(n * 3)
        Pcm.fromFloat(src, 0, plain, 0, android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED, n)
        Pcm.fromFloat(src, 0, dithered, 0, android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED, n, Pcm.TpdfDither())
        var diff = 0
        var maxDelta = 0
        var i = 0
        while (i < n) {
            val p = i * 3
            val a = (plain[p].toInt() and 0xFF) or ((plain[p + 1].toInt() and 0xFF) shl 8) or (plain[p + 2].toInt() shl 16)
            val b = (dithered[p].toInt() and 0xFF) or ((dithered[p + 1].toInt() and 0xFF) shl 8) or (dithered[p + 2].toInt() shl 16)
            val d = kotlin.math.abs(a - b)
            if (d != 0) diff++
            if (d > maxDelta) maxDelta = d
            i++
        }
        assertTrue("dither should alter some samples", diff > 10)
        assertTrue("dither must stay within 2 LSB, got $maxDelta", maxDelta <= 2)
    }

    @Test
    fun dither32ProducesBoundedValues() {
        val n = 64
        val src = FloatArray(n) { i -> ((i % 7) - 3) / 3.5f }
        val out = ByteArray(n * 4)
        val d = Pcm.TpdfDither()
        Pcm.fromFloat(src, 0, out, 0, android.media.AudioFormat.ENCODING_PCM_32BIT, n, d)
        var i = 0
        while (i < n) {
            val p = i * 4
            val v = (out[p].toInt() and 0xFF) or ((out[p + 1].toInt() and 0xFF) shl 8) or
                ((out[p + 2].toInt() and 0xFF) shl 16) or (out[p + 3].toInt() shl 24)
            val expect = (src[i] * 2147483648.0).toLong()
            assertTrue(kotlin.math.abs(v.toLong() - expect) <= 2L)
            i++
        }
    }

    @Test
    fun tpdfDitherStaysInUnitRange() {
        val d = Pcm.TpdfDither()
        var i = 0
        while (i < 10000) {
            val v = d.next()
            assertTrue(v > -1.0 && v < 1.0)
            i++
        }
    }
}
