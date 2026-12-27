package com.oldschool.engine

import android.media.AudioFormat
import kotlin.math.ceil
import kotlin.math.floor

object Pcm {

    private const val SURROUND = 0.70710677f

    class TpdfDither(seed: Long = 0x2545F4914F6CDD1DL) {
        private var s: Long = if (seed == 0L) 0x2545F4914F6CDD1DL else seed

        private fun uniform(): Double {
            s = s xor (s shl 13)
            s = s xor (s ushr 7)
            s = s xor (s shl 17)
            return (s ushr 11).toDouble() / 9007199254740992.0
        }

        fun next(): Double = uniform() - uniform()
    }

    fun bytesPerSample(encoding: Int): Int {
        return when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_32BIT -> 4
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            else -> 2
        }
    }

    fun bytesPerFrame(encoding: Int, channels: Int): Int {
        if (channels <= 0) return 0
        return bytesPerSample(encoding) * channels
    }

    fun isFloat(encoding: Int): Boolean {
        return encoding == AudioFormat.ENCODING_PCM_FLOAT
    }

    fun toFloat(src: ByteArray, srcOffset: Int, encoding: Int, out: FloatArray, outOffset: Int, samples: Int) {
        if (samples <= 0) return
        when (normalize(encoding)) {
            AudioFormat.ENCODING_PCM_8BIT -> toFloat8(src, srcOffset, out, outOffset, samples)
            AudioFormat.ENCODING_PCM_16BIT -> toFloat16(src, srcOffset, out, outOffset, samples)
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> toFloat24(src, srcOffset, out, outOffset, samples)
            AudioFormat.ENCODING_PCM_32BIT -> toFloat32(src, srcOffset, out, outOffset, samples)
            AudioFormat.ENCODING_PCM_FLOAT -> toFloatNative(src, srcOffset, out, outOffset, samples)
            else -> {}
        }
    }

    fun fromFloat(src: FloatArray, srcOffset: Int, dst: ByteArray, dstOffset: Int, encoding: Int, samples: Int) {
        fromFloat(src, srcOffset, dst, dstOffset, encoding, samples, null)
    }

    fun fromFloat(
        src: FloatArray,
        srcOffset: Int,
        dst: ByteArray,
        dstOffset: Int,
        encoding: Int,
        samples: Int,
        dither: TpdfDither?
    ) {
        if (samples <= 0) return
        when (normalize(encoding)) {
            AudioFormat.ENCODING_PCM_8BIT -> fromFloat8(src, srcOffset, dst, dstOffset, samples)
            AudioFormat.ENCODING_PCM_16BIT ->
                if (dither != null) fromFloat16D(src, srcOffset, dst, dstOffset, samples, dither)
                else fromFloat16(src, srcOffset, dst, dstOffset, samples)
            AudioFormat.ENCODING_PCM_24BIT_PACKED ->
                if (dither != null) fromFloat24D(src, srcOffset, dst, dstOffset, samples, dither)
                else fromFloat24(src, srcOffset, dst, dstOffset, samples)
            AudioFormat.ENCODING_PCM_32BIT ->
                if (dither != null) fromFloat32D(src, srcOffset, dst, dstOffset, samples, dither)
                else fromFloat32(src, srcOffset, dst, dstOffset, samples)
            AudioFormat.ENCODING_PCM_FLOAT -> fromFloatNative(src, srcOffset, dst, dstOffset, samples)
            else -> {}
        }
    }

    fun mapChannels(src: FloatArray, srcFrames: Int, fromChannels: Int, dst: FloatArray, toChannels: Int): Int {
        if (fromChannels < 1 || toChannels < 1 || srcFrames <= 0) return 0
        val capacity = minOf(srcFrames.toLong(), src.size.toLong() / fromChannels, dst.size.toLong() / toChannels)
        if (capacity <= 0) return 0
        val frames = capacity.toInt()
        if (fromChannels == toChannels) {
            val total = frames * toChannels
            var i = 0
            while (i < total) {
                dst[i] = src[i]
                i++
            }
            return frames
        }
        if (fromChannels == 1) {
            var f = 0
            while (f < frames) {
                val v = src[f]
                val base = f * toChannels
                var c = 0
                while (c < toChannels) {
                    dst[base + c] = v
                    c++
                }
                f++
            }
            return frames
        }
        if (toChannels == 1) {
            var f = 0
            while (f < frames) {
                val sb = f * fromChannels
                if (fromChannels == 2) {
                    dst[f] = (src[sb] + src[sb + 1]) * 0.5f
                } else {
                    dst[f] = (downmixLeft(src, sb, fromChannels) + downmixRight(src, sb, fromChannels)) * 0.5f
                }
                f++
            }
            return frames
        }
        var f = 0
        while (f < frames) {
            val sb = f * fromChannels
            val db = f * toChannels
            val left = if (fromChannels == 2) src[sb] else downmixLeft(src, sb, fromChannels)
            val right = if (fromChannels == 2) src[sb + 1] else downmixRight(src, sb, fromChannels)
            var c = 0
            while (c < toChannels) {
                dst[db + c] = if ((c and 1) == 0) left else right
                c++
            }
            f++
        }
        return frames
    }

    private fun downmixLeft(src: FloatArray, sb: Int, channels: Int): Float {
        return when (channels) {
            3 -> src[sb] + src[sb + 2] * SURROUND
            4 -> src[sb] + src[sb + 2] * SURROUND
            5 -> src[sb] + src[sb + 2] * SURROUND + src[sb + 3] * SURROUND
            else -> src[sb] + src[sb + 2] * SURROUND + src[sb + 4] * SURROUND
        }
    }

    private fun downmixRight(src: FloatArray, sb: Int, channels: Int): Float {
        return when (channels) {
            3 -> src[sb + 1] + src[sb + 2] * SURROUND
            4 -> src[sb + 1] + src[sb + 3] * SURROUND
            5 -> src[sb + 1] + src[sb + 2] * SURROUND + src[sb + 4] * SURROUND
            else -> src[sb + 1] + src[sb + 2] * SURROUND + src[sb + 5] * SURROUND
        }
    }

    private fun normalize(encoding: Int): Int {
        return when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT,
            AudioFormat.ENCODING_PCM_16BIT,
            AudioFormat.ENCODING_PCM_24BIT_PACKED,
            AudioFormat.ENCODING_PCM_32BIT,
            AudioFormat.ENCODING_PCM_FLOAT -> encoding
            else -> AudioFormat.ENCODING_PCM_16BIT
        }
    }

    private fun readIntLE(src: ByteArray, p: Int): Int {
        return (src[p].toInt() and 0xFF) or
            ((src[p + 1].toInt() and 0xFF) shl 8) or
            ((src[p + 2].toInt() and 0xFF) shl 16) or
            (src[p + 3].toInt() shl 24)
    }

    private fun writeIntLE(dst: ByteArray, p: Int, value: Int) {
        dst[p] = (value and 0xFF).toByte()
        dst[p + 1] = ((value shr 8) and 0xFF).toByte()
        dst[p + 2] = ((value shr 16) and 0xFF).toByte()
        dst[p + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun clampUnit(value: Float): Double {
        if (value.isNaN()) return 0.0
        if (value >= 1f) return 1.0
        if (value <= -1f) return -1.0
        return value.toDouble()
    }

    private fun roundHalfAway(value: Double): Double {
        if (value >= 0.0) return floor(value + 0.5)
        return ceil(value - 0.5)
    }

    private fun toFloat8(src: ByteArray, srcOffset: Int, out: FloatArray, outOffset: Int, samples: Int) {
        var i = 0
        while (i < samples) {
            val u = src[srcOffset + i].toInt() and 0xFF
            out[outOffset + i] = ((u - 128).toDouble() / 128.0).toFloat()
            i++
        }
    }

    private fun toFloat16(src: ByteArray, srcOffset: Int, out: FloatArray, outOffset: Int, samples: Int) {
        var i = 0
        while (i < samples) {
            val p = srcOffset + i * 2
            val v = ((src[p].toInt() and 0xFF) or (src[p + 1].toInt() shl 8)).toShort()
            out[outOffset + i] = v / 32768.0f
            i++
        }
    }

    private fun toFloat24(src: ByteArray, srcOffset: Int, out: FloatArray, outOffset: Int, samples: Int) {
        var i = 0
        while (i < samples) {
            val p = srcOffset + i * 3
            val raw = (src[p].toInt() and 0xFF) or
                ((src[p + 1].toInt() and 0xFF) shl 8) or
                (src[p + 2].toInt() shl 16)
            val v = (raw shl 8) shr 8
            out[outOffset + i] = (v / 8388608.0).toFloat()
            i++
        }
    }

    private fun toFloat32(src: ByteArray, srcOffset: Int, out: FloatArray, outOffset: Int, samples: Int) {
        var i = 0
        while (i < samples) {
            val v = readIntLE(src, srcOffset + i * 4)
            out[outOffset + i] = (v / 2147483648.0).toFloat()
            i++
        }
    }

    private fun toFloatNative(src: ByteArray, srcOffset: Int, out: FloatArray, outOffset: Int, samples: Int) {
        var i = 0
        while (i < samples) {
            out[outOffset + i] = Float.fromBits(readIntLE(src, srcOffset + i * 4))
            i++
        }
    }

    private fun fromFloat8(src: FloatArray, srcOffset: Int, dst: ByteArray, dstOffset: Int, samples: Int) {
        var i = 0
        while (i < samples) {
            val v = clampUnit(src[srcOffset + i])
            val q = roundHalfAway(v * 128.0).toInt().coerceIn(-128, 127)
            dst[dstOffset + i] = ((q + 128) and 0xFF).toByte()
            i++
        }
    }

    private fun fromFloat16(src: FloatArray, srcOffset: Int, dst: ByteArray, dstOffset: Int, samples: Int) {
        var i = 0
        while (i < samples) {
            val v = clampUnit(src[srcOffset + i])
            val q = roundHalfAway(v * 32768.0).toInt().coerceIn(-32768, 32767)
            val p = dstOffset + i * 2
            dst[p] = (q and 0xFF).toByte()
            dst[p + 1] = ((q shr 8) and 0xFF).toByte()
            i++
        }
    }

    private fun fromFloat24(src: FloatArray, srcOffset: Int, dst: ByteArray, dstOffset: Int, samples: Int) {
        var i = 0
        while (i < samples) {
            val v = clampUnit(src[srcOffset + i])
            val q = roundHalfAway(v * 8388608.0).toInt().coerceIn(-8388608, 8388607)
            val p = dstOffset + i * 3
            dst[p] = (q and 0xFF).toByte()
            dst[p + 1] = ((q shr 8) and 0xFF).toByte()
            dst[p + 2] = ((q shr 16) and 0xFF).toByte()
            i++
        }
    }

    private fun fromFloat32(src: FloatArray, srcOffset: Int, dst: ByteArray, dstOffset: Int, samples: Int) {
        var i = 0
        while (i < samples) {
            val v = clampUnit(src[srcOffset + i])
            val scaled = roundHalfAway(v * 2147483648.0)
            val q = scaled.toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
            writeIntLE(dst, dstOffset + i * 4, q)
            i++
        }
    }

    private fun fromFloat16D(src: FloatArray, srcOffset: Int, dst: ByteArray, dstOffset: Int, samples: Int, d: TpdfDither) {
        var i = 0
        while (i < samples) {
            val v = clampUnit(src[srcOffset + i])
            val q = roundHalfAway(v * 32768.0 + d.next()).toInt().coerceIn(-32768, 32767)
            val p = dstOffset + i * 2
            dst[p] = (q and 0xFF).toByte()
            dst[p + 1] = ((q shr 8) and 0xFF).toByte()
            i++
        }
    }

    private fun fromFloat24D(src: FloatArray, srcOffset: Int, dst: ByteArray, dstOffset: Int, samples: Int, d: TpdfDither) {
        var i = 0
        while (i < samples) {
            val v = clampUnit(src[srcOffset + i])
            val q = roundHalfAway(v * 8388608.0 + d.next()).toInt().coerceIn(-8388608, 8388607)
            val p = dstOffset + i * 3
            dst[p] = (q and 0xFF).toByte()
            dst[p + 1] = ((q shr 8) and 0xFF).toByte()
            dst[p + 2] = ((q shr 16) and 0xFF).toByte()
            i++
        }
    }

    private fun fromFloat32D(src: FloatArray, srcOffset: Int, dst: ByteArray, dstOffset: Int, samples: Int, d: TpdfDither) {
        var i = 0
        while (i < samples) {
            val v = clampUnit(src[srcOffset + i])
            val scaled = roundHalfAway(v * 2147483648.0 + d.next())
            val q = scaled.toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
            writeIntLE(dst, dstOffset + i * 4, q)
            i++
        }
    }

    private fun fromFloatNative(src: FloatArray, srcOffset: Int, dst: ByteArray, dstOffset: Int, samples: Int) {
        var i = 0
        while (i < samples) {
            writeIntLE(dst, dstOffset + i * 4, src[srcOffset + i].toRawBits())
            i++
        }
    }
}
