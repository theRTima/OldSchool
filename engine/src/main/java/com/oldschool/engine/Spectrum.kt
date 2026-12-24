package com.oldschool.engine

import android.media.AudioFormat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object Spectrum {
    const val BANDS = 64
    private const val N = 1024

    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2.0 * PI * it / (N - 1))).toFloat() }
    private val re = FloatArray(N)
    private val im = FloatArray(N)

    fun analyze(pcm: ByteArray, len: Int, encoding: Int, channels: Int, out: FloatArray) {
        val float = encoding == AudioFormat.ENCODING_PCM_FLOAT && floatUsable(pcm, len, channels)
        val bytesPerSample = if (float) 4 else 2
        val frameBytes = bytesPerSample * channels
        val frames = minOf(N, len / frameBytes)
        if (frames < 64) {
            for (i in out.indices) out[i] = 0f
            return
        }
        for (i in 0 until N) {
            re[i] = 0f
            im[i] = 0f
        }
        for (i in 0 until frames) {
            val off = i * frameBytes
            var v = 0f
            for (c in 0 until channels) {
                val o = off + c * bytesPerSample
                v += if (float) {
                    Float.fromBits(
                        (pcm[o].toInt() and 0xFF) or
                            ((pcm[o + 1].toInt() and 0xFF) shl 8) or
                            ((pcm[o + 2].toInt() and 0xFF) shl 16) or
                            ((pcm[o + 3].toInt() and 0xFF) shl 24)
                    )
                } else {
                    ((pcm[o].toInt() and 0xFF) or (pcm[o + 1].toInt() shl 8)).toShort() / 32768f
                }
            }
            re[i] = (v / channels) * window[i]
        }
        fft(re, im)
        val bins = N / 2
        val lnBins = ln(bins.toDouble())
        for (b in 0 until BANDS) {
            val lo = (bins.toDouble().pow(b.toDouble() / BANDS)).toInt().coerceIn(1, bins - 1)
            val hi = (bins.toDouble().pow((b + 1).toDouble() / BANDS)).toInt().coerceIn(lo + 1, bins)
            var sum = 0f
            for (k in lo until hi) sum += sqrt(re[k] * re[k] + im[k] * im[k])
            val mag = sum / (hi - lo) / N
            val db = 20f * kotlin.math.log10(mag + 1e-9f)
            val norm = ((db + 60f) / 60f).coerceIn(0f, 1f)
            val prev = out[b] * 0.78f
            val value = if (norm.isFinite()) norm else 0f
            val tail = if (prev.isFinite()) prev else 0f
            out[b] = maxOf(value, tail)
        }
        if (lnBins < 0) return
    }

    private fun floatUsable(pcm: ByteArray, len: Int, channels: Int): Boolean {
        val stride = 4 * channels
        val frames = minOf(N, len / stride)
        if (frames < 64) return false
        var energy = 0.0
        for (i in 0 until frames) {
            val o = i * stride
            val f = Float.fromBits(
                (pcm[o].toInt() and 0xFF) or
                    ((pcm[o + 1].toInt() and 0xFF) shl 8) or
                    ((pcm[o + 2].toInt() and 0xFF) shl 16) or
                    ((pcm[o + 3].toInt() and 0xFF) shl 24)
            )
            if (!f.isFinite() || f > 1.5f || f < -1.5f) return false
            energy += (f * f).toDouble()
        }
        val rms = sqrt(energy / frames)
        return rms > 0.001 && rms < 1.2
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wRe = cos(ang).toFloat()
            val wIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var curRe = 1f
                var curIm = 0f
                for (k in 0 until len / 2) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + len / 2] * curRe - im[i + k + len / 2] * curIm
                    val vIm = re[i + k + len / 2] * curIm + im[i + k + len / 2] * curRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + len / 2] = uRe - vRe
                    im[i + k + len / 2] = uIm - vIm
                    val nRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe
                    curRe = nRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
