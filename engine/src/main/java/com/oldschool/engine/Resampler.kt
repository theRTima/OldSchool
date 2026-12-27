package com.oldschool.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sin
import kotlin.math.sqrt

class Resampler(val inRate: Int, val outRate: Int, val channels: Int) {
    init {
        require(inRate > 0)
        require(outRate > 0)
        require(channels > 0)
    }

    val ratio: Double = outRate.toDouble() / inRate.toDouble()
    private val taps: Int = if (inRate == outRate) 0 else chooseTaps()
    private val half: Int = taps / 2
    private val phaseScale: Double = PHASES.toDouble() / outRate.toDouble()
    private val coefficients: FloatArray =
        if (inRate == outRate) FloatArray(0) else TABLE_CACHE.getOrPut(tableKey(inRate, outRate, taps)) { buildCoefficients() }
    private var pending: FloatArray = FloatArray(channels * (maxOf(taps, 16) + 16))
    private var pendingFrames = 0
    private var bufferStart = 0L
    private var totalInput = 0L
    private var produced = 0L
    private var flushed = false

    fun maxOutFrames(inFrames: Int): Int {
        val frames = maxOf(inFrames, 0)
        if (inRate == outRate) return frames
        val processBound = ceil(frames.toDouble() * ratio)
        val flushBound = ceil(half.toDouble() * maxOf(1.0, ratio)) + 8.0
        val total = processBound + flushBound
        if (!total.isFinite() || total >= Int.MAX_VALUE.toDouble()) return Int.MAX_VALUE
        return total.toInt()
    }

    fun process(input: FloatArray, inFrames: Int, output: FloatArray): Int {
        if (inFrames <= 0) return 0
        if (inRate == outRate) {
            System.arraycopy(input, 0, output, 0, inFrames * channels)
            return inFrames
        }
        if (flushed) reset()
        appendInput(input, inFrames)
        var written = 0
        while (canEmit(produced)) {
            renderFrame(produced, output, written * channels)
            produced++
            written++
        }
        compact()
        return written
    }

    fun flush(output: FloatArray): Int {
        if (inRate == outRate) return 0
        if (flushed) return 0
        flushed = true
        val numerator = totalInput * outRate.toLong()
        val target = (numerator + inRate.toLong() / 2L) / inRate.toLong()
        val maxFrames = (output.size / channels).toLong()
        val capped = if (target - produced > maxFrames) produced + maxFrames else target
        var written = 0
        while (produced < capped) {
            renderFrame(produced, output, written * channels)
            produced++
            written++
        }
        pendingFrames = 0
        return written
    }

    fun reset() {
        pendingFrames = 0
        bufferStart = 0L
        totalInput = 0L
        produced = 0L
        flushed = false
    }

    private fun chooseTaps(): Int {
        if (ratio >= 1.0) return BASE_TAPS
        val raw = ceil(BASE_TAPS.toDouble() / ratio).toInt()
        val bounded = minOf(raw, MAX_TAPS)
        return if (bounded % 2 == 0) bounded else minOf(bounded + 1, MAX_TAPS)
    }

    private fun buildCoefficients(): FloatArray {
        if (inRate == outRate) return FloatArray(0)
        val cutoff = minOf(1.0, ratio) * CUTOFF_SCALE
        val rows = PHASES + 1
        val table = FloatArray(rows * taps)
        val row = DoubleArray(taps)
        val i0Beta = besselI0(KAISER_BETA)
        for (phase in 0 until rows) {
            val frac = phase.toDouble() / PHASES.toDouble()
            var sum = 0.0
            for (tap in 0 until taps) {
                val offset = tap - half + 1
                val value = kernel(frac - offset, cutoff, i0Beta)
                row[tap] = value
                sum += value
            }
            val scale = if (sum != 0.0) 1.0 / sum else 1.0
            val base = phase * taps
            for (tap in 0 until taps) {
                table[base + tap] = (row[tap] * scale).toFloat()
            }
        }
        return table
    }

    private fun kernel(u: Double, cutoff: Double, i0Beta: Double): Double {
        val distance = abs(u)
        if (distance >= half) return 0.0
        val x = distance / half.toDouble()
        val window = besselI0(KAISER_BETA * sqrt(maxOf(0.0, 1.0 - x * x))) / i0Beta
        val scaled = PI * cutoff * u
        val sinc = if (abs(scaled) < 1e-12) 1.0 else sin(scaled) / scaled
        return cutoff * sinc * window
    }

    private fun appendInput(input: FloatArray, inFrames: Int) {
        ensureCapacity(pendingFrames + inFrames)
        System.arraycopy(input, 0, pending, pendingFrames * channels, inFrames * channels)
        pendingFrames += inFrames
        totalInput += inFrames.toLong()
    }

    private fun ensureCapacity(frames: Int) {
        val current = pending.size / channels
        if (frames <= current) return
        var capacity = maxOf(current * 2, taps * 2)
        if (capacity < frames) capacity = frames
        val next = FloatArray(capacity * channels)
        System.arraycopy(pending, 0, next, 0, pendingFrames * channels)
        pending = next
    }

    private fun canEmit(frame: Long): Boolean {
        val base = frame * inRate.toLong() / outRate.toLong()
        return base + half.toLong() < totalInput
    }

    private fun renderFrame(frame: Long, output: FloatArray, offset: Int) {
        val numerator = frame * inRate.toLong()
        val base = numerator / outRate.toLong()
        val remainder = numerator - base * outRate.toLong()
        val phasePosition = remainder * phaseScale
        var phase = phasePosition.toInt()
        if (phase >= PHASES) phase = PHASES - 1
        if (phase < 0) phase = 0
        val alpha = (phasePosition - phase).toFloat()
        val phaseBase = phase * taps
        val firstTap = base - half.toLong() + 1L
        val bufferEnd = bufferStart + pendingFrames.toLong()
        var lo = firstTap
        if (lo < bufferStart) lo = bufferStart
        var hi = firstTap + taps.toLong()
        if (hi > bufferEnd) hi = bufferEnd
        if (hi <= lo) {
            if (channels == 2) {
                output[offset] = 0f
                output[offset + 1] = 0f
            } else {
                output[offset] = 0f
            }
            return
        }
        val startTap = (lo - firstTap).toInt()
        val stopTap = (hi - firstTap).toInt()
        val coeff = coefficients
        val pend = pending
        var s = (lo - bufferStart).toInt() * channels
        var ci = phaseBase + startTap
        if (channels == 2) {
            var l = 0f
            var r = 0f
            var tap = startTap
            while (tap < stopTap) {
                val c = coeff[ci] + (coeff[ci + taps] - coeff[ci]) * alpha
                l += pend[s] * c
                r += pend[s + 1] * c
                s += 2
                ci++
                tap++
            }
            output[offset] = l
            output[offset + 1] = r
        } else {
            var m = 0f
            var tap = startTap
            while (tap < stopTap) {
                val c = coeff[ci] + (coeff[ci + taps] - coeff[ci]) * alpha
                m += pend[s] * c
                s += 1
                ci++
                tap++
            }
            output[offset] = m
        }
    }

    private fun compact() {
        val numerator = produced * inRate.toLong()
        val base = numerator / outRate.toLong()
        val neededStart = base - half.toLong() + 1L
        val keepFrom = if (neededStart < totalInput) neededStart else totalInput
        var drop = keepFrom - bufferStart
        if (drop <= 0L) return
        if (drop > pendingFrames.toLong()) drop = pendingFrames.toLong()
        val dropFrames = drop.toInt()
        val keepFrames = pendingFrames - dropFrames
        val dropSamples = dropFrames * channels
        if (keepFrames > 0) {
            System.arraycopy(pending, dropSamples, pending, 0, keepFrames * channels)
        }
        pendingFrames = keepFrames
        bufferStart += dropFrames.toLong()
    }

    companion object {
        private const val BASE_TAPS = 128
        private const val MAX_TAPS = 1024
        private const val PHASES = 512
        private const val KAISER_BETA = 8.0
        private const val CUTOFF_SCALE = 0.94
        private val TABLE_CACHE = java.util.concurrent.ConcurrentHashMap<Long, FloatArray>()

        private fun tableKey(inRate: Int, outRate: Int, taps: Int): Long =
            (inRate.toLong() shl 42) xor (outRate.toLong() shl 22) xor taps.toLong()

        private fun besselI0(x: Double): Double {
            val half = x * 0.5
            val square = half * half
            var sum = 1.0
            var term = 1.0
            var k = 1
            while (true) {
                val kd = k.toDouble()
                term *= square / (kd * kd)
                sum += term
                if (term <= sum * 1e-16) break
                k++
            }
            return sum
        }
    }
}
