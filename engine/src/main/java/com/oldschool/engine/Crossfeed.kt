package com.oldschool.engine

import kotlin.math.exp

enum class CrossfeedPreset { LOW, MEDIUM, HIGH }

data class CrossfeedSettings(
    val enabled: Boolean = false,
    val preset: CrossfeedPreset = CrossfeedPreset.MEDIUM
)

class Crossfeed {
    private var configured = false
    private var preset: CrossfeedPreset? = null
    private var sampleRate = 0

    private var a0lo = 0.0
    private var b1lo = 0.0
    private var a0hi = 0.0
    private var a1hi = 0.0
    private var b1hi = 0.0

    private var zLlo = 0.0
    private var zLhi = 0.0
    private var zRlo = 0.0
    private var zRhi = 0.0

    fun configure(preset: CrossfeedPreset, sampleRate: Int) {
        if (sampleRate <= 0) return
        if (configured && this.preset == preset && this.sampleRate == sampleRate) return

        val fcLo: Double
        val fcHi: Double
        val gLo: Double
        val gHi: Double
        when (preset) {
            CrossfeedPreset.LOW -> {
                fcLo = 360.0; fcHi = 494.0
                gLo = 0.316227766016838; gHi = 0.168236228897329
            }
            CrossfeedPreset.MEDIUM -> {
                fcLo = 500.0; fcHi = 689.0
                gLo = 0.354813389233575; gHi = 0.187169483835901
            }
            CrossfeedPreset.HIGH -> {
                fcLo = 700.0; fcHi = 975.0
                gLo = 0.398107170553497; gHi = 0.205671765275719
            }
        }

        val fs = sampleRate.toDouble()
        val g = 1.0 / (1.0 - gHi + gLo)
        val xLo = exp(-2.0 * Math.PI * fcLo / fs)
        val xHi = exp(-2.0 * Math.PI * fcHi / fs)

        b1lo = xLo
        a0lo = gLo * (1.0 - xLo) * g
        b1hi = xHi
        a0hi = (1.0 - gHi * (1.0 - xHi)) * g
        a1hi = -xHi * g

        this.preset = preset
        this.sampleRate = sampleRate
        configured = true
        reset()
    }

    fun process(buf: FloatArray, frames: Int, channels: Int) {
        if (channels != 2 || frames <= 0 || !configured) return
        val n = minOf(frames, buf.size / 2)
        var i = 0
        while (i < n) {
            val idx = i * 2
            val xl = buf[idx].toDouble()
            val xr = buf[idx + 1].toDouble()

            var hl = a0hi * xl + zLhi
            zLhi = a1hi * xl + b1hi * hl
            var ll = a0lo * xl + zLlo
            zLlo = b1lo * ll

            var hr = a0hi * xr + zRhi
            zRhi = a1hi * xr + b1hi * hr
            var lr = a0lo * xr + zRlo
            zRlo = b1lo * lr

            var outL = hl + lr
            var outR = hr + ll

            if (!outL.isFinite()) {
                outL = 0.0
                hl = 0.0; zLhi = 0.0; lr = 0.0; zRlo = 0.0
            }
            if (!outR.isFinite()) {
                outR = 0.0
                hr = 0.0; zRhi = 0.0; ll = 0.0; zLlo = 0.0
            }
            if (!zLhi.isFinite()) zLhi = 0.0
            if (!zLlo.isFinite()) zLlo = 0.0
            if (!zRhi.isFinite()) zRhi = 0.0
            if (!zRlo.isFinite()) zRlo = 0.0

            buf[idx] = outL.toFloat()
            buf[idx + 1] = outR.toFloat()
            i++
        }
    }

    fun reset() {
        zLlo = 0.0
        zLhi = 0.0
        zRlo = 0.0
        zRhi = 0.0
    }

    fun isConfigured(): Boolean = configured
}
