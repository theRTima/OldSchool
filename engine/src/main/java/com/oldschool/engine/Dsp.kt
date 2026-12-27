package com.oldschool.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class BandType { PEAKING, LOW_SHELF, HIGH_SHELF }

data class EqBand(
    val type: BandType = BandType.PEAKING,
    val freq: Double = 1000.0,
    val gainDb: Double = 0.0,
    val q: Double = 1.41
)

data class DspSettings(
    val enabled: Boolean = false,
    val preampDb: Double = 0.0,
    val bands: List<EqBand> = emptyList(),
    val balance: Double = 0.0,
    val mono: Boolean = false,
    val replayGainDb: Double = 0.0,
    val crossfeed: CrossfeedSettings = CrossfeedSettings()
)

class Biquad(val type: BandType, sampleRate: Double, val freq: Double, val q: Double, val gainDb: Double) {
    private val rate: Double
    private var b0: Double = 1.0
    private var b1: Double = 0.0
    private var b2: Double = 0.0
    private var a1: Double = 0.0
    private var a2: Double = 0.0
    private var z1: Double = 0.0
    private var z2: Double = 0.0

    init {
        rate = if (sampleRate.isFinite() && sampleRate > 0.0) sampleRate else 48000.0
        design()
    }

    fun process(x: Float): Float {
        val xd = if (x.isFinite()) x.toDouble() else 0.0
        val y = b0 * xd + z1
        val nz1 = b1 * xd - a1 * y + z2
        val nz2 = b2 * xd - a2 * y
        if (!y.isFinite() || !nz1.isFinite() || !nz2.isFinite()) {
            z1 = 0.0
            z2 = 0.0
            return 0f
        }
        z1 = nz1
        z2 = nz2
        val out = y.toFloat()
        if (!out.isFinite()) {
            z1 = 0.0
            z2 = 0.0
            return 0f
        }
        return out
    }

    fun responseDb(atHz: Double): Double {
        if (!atHz.isFinite()) return -240.0
        val w = 2.0 * PI * atHz / rate
        val c1 = cos(w)
        val s1 = sin(w)
        val c2 = cos(2.0 * w)
        val s2 = sin(2.0 * w)
        val nr = b0 + b1 * c1 + b2 * c2
        val ni = -(b1 * s1 + b2 * s2)
        val dr = 1.0 + a1 * c1 + a2 * c2
        val di = -(a1 * s1 + a2 * s2)
        val num = nr * nr + ni * ni
        val den = dr * dr + di * di
        if (!num.isFinite() || !den.isFinite() || den <= 1e-30) return -240.0
        val mag = sqrt(num / den)
        if (mag.isNaN() || mag == 0.0) return -240.0
        val db = 20.0 * log10(mag)
        return if (db.isFinite()) db else -240.0
    }

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }

    private fun design() {
        val sr = rate
        val maxFreq = sr * 0.45
        val minFreq = minOf(10.0, maxFreq * 0.5)
        val f = if (freq.isFinite()) freq.coerceIn(minFreq, maxFreq) else 1000.0.coerceIn(minFreq, maxFreq)
        val qq = if (q.isFinite()) q.coerceIn(0.1, 30.0) else 1.41
        val g = if (gainDb.isFinite()) gainDb.coerceIn(-30.0, 30.0) else 0.0
        val a = 10.0.pow(g / 40.0)
        val w0 = 2.0 * PI * f / sr
        val cw = cos(w0)
        val sw = sin(w0)
        val alpha = if (type == BandType.PEAKING) sw / (2.0 * qq) else sw * 0.5 * sqrt(2.0)
        val sa = sqrt(a)
        var nb0 = 1.0
        var nb1 = 0.0
        var nb2 = 0.0
        var na0 = 1.0
        var na1 = 0.0
        var na2 = 0.0
        when (type) {
            BandType.PEAKING -> {
                nb0 = 1.0 + alpha * a
                nb1 = -2.0 * cw
                nb2 = 1.0 - alpha * a
                na0 = 1.0 + alpha / a
                na1 = -2.0 * cw
                na2 = 1.0 - alpha / a
            }
            BandType.LOW_SHELF -> {
                nb0 = a * ((a + 1.0) - (a - 1.0) * cw + 2.0 * sa * alpha)
                nb1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cw)
                nb2 = a * ((a + 1.0) - (a - 1.0) * cw - 2.0 * sa * alpha)
                na0 = (a + 1.0) + (a - 1.0) * cw + 2.0 * sa * alpha
                na1 = -2.0 * ((a - 1.0) + (a + 1.0) * cw)
                na2 = (a + 1.0) + (a - 1.0) * cw - 2.0 * sa * alpha
            }
            BandType.HIGH_SHELF -> {
                nb0 = a * ((a + 1.0) + (a - 1.0) * cw + 2.0 * sa * alpha)
                nb1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cw)
                nb2 = a * ((a + 1.0) + (a - 1.0) * cw - 2.0 * sa * alpha)
                na0 = (a + 1.0) - (a - 1.0) * cw + 2.0 * sa * alpha
                na1 = 2.0 * ((a - 1.0) - (a + 1.0) * cw)
                na2 = (a + 1.0) - (a - 1.0) * cw - 2.0 * sa * alpha
            }
        }
        if (!na0.isFinite() || na0 == 0.0) {
            b0 = 1.0
            b1 = 0.0
            b2 = 0.0
            a1 = 0.0
            a2 = 0.0
            return
        }
        val gb0 = nb0 / na0
        val gb1 = nb1 / na0
        val gb2 = nb2 / na0
        val ga1 = na1 / na0
        val ga2 = na2 / na0
        if (!gb0.isFinite() || !gb1.isFinite() || !gb2.isFinite() || !ga1.isFinite() || !ga2.isFinite()) {
            b0 = 1.0
            b1 = 0.0
            b2 = 0.0
            a1 = 0.0
            a2 = 0.0
            return
        }
        b0 = gb0
        b1 = gb1
        b2 = gb2
        a1 = ga1
        a2 = ga2
    }
}

class Dsp(sampleRate: Int, settings: DspSettings = DspSettings()) {
    private class Snap(
        val left: Array<Biquad>,
        val right: Array<Biquad>,
        val preamp: Float,
        val gain: Float,
        val leftGain: Float,
        val rightGain: Float,
        val mono: Boolean,
        val cfOn: Boolean,
        val stereoOn: Boolean,
        val monoOn: Boolean
    )

    private val crossfeed = Crossfeed()

    var sampleRate: Int = sampleRate
        set(value) {
            if (value != field) {
                field = value
                rebuild()
            }
        }

    val active: Boolean
        get() = snap.stereoOn

    fun isActive(channels: Int): Boolean = if (channels > 1) snap.stereoOn else snap.monoOn

    @Volatile
    private var snap = Snap(emptyArray<Biquad>(), emptyArray<Biquad>(), 1f, 1f, 1f, 1f, false, false, false, false)

    private var current: DspSettings? = null
    private var bandSpec: List<EqBand> = emptyList()
    private var chainsLeft: Array<Biquad> = emptyArray()
    private var chainsRight: Array<Biquad> = emptyArray()
    private var lastChannels: Int = 0
    private var cfOnPrev: Boolean = false

    init {
        setSettings(settings)
    }

    fun setSettings(s: DspSettings) {
        if (s !== current && s == current) return
        val bands = s.bands.toList()
        if (s === current && bands == bandSpec) return
        current = s
        val prev = snap
        val preamp = computePreamp(s.preampDb)
        val bal = if (s.balance.isFinite()) s.balance.coerceIn(-1.0, 1.0) else 0.0
        val lg = if (bal > 0.0) (1.0 - bal).toFloat() else 1f
        val rg = if (bal < 0.0) (1.0 + bal).toFloat() else 1f
        val mono = s.mono
        if (bands != bandSpec) {
            bandSpec = bands
            chainsLeft = buildChain(bands)
            chainsRight = buildChain(bands)
        }
        val left = chainsLeft
        val right = chainsRight
        var bandsOn = false
        for (band in bandSpec) {
            if (band.gainDb.isFinite()) {
                val g = band.gainDb.coerceIn(-30.0, 30.0)
                if (g != 0.0) {
                    val e = 10.0.pow(g / 40.0).toFloat()
                    if (e != 1f) {
                        bandsOn = true
                        break
                    }
                }
            }
        }
        val eqPreamp = if (s.enabled) preamp else 1f
        val eqLg = if (s.enabled) lg else 1f
        val eqRg = if (s.enabled) rg else 1f
        val eqMono = s.enabled && mono
        val core = s.enabled && (preamp != 1f || bandsOn)
        val stereoBal = s.enabled && (lg != 1f || rg != 1f || mono)
        val eqActive = core || stereoBal
        val gain = computeGain(s.replayGainDb)
        val rgOn = gain != 1f
        val cfOn = s.crossfeed.enabled
        val stereoOn = eqActive || rgOn || cfOn
        val monoOn = core || rgOn
        if (cfOn && !cfOnPrev) crossfeed.reset()
        cfOnPrev = cfOn
        crossfeed.configure(s.crossfeed.preset, sampleRate)
        if (!s.enabled || !eqActive) {
            resetArrays(chainsLeft)
            resetArrays(chainsRight)
            lastChannels = 0
            snap = Snap(emptyArray<Biquad>(), emptyArray<Biquad>(), 1f, gain, 1f, 1f, false, cfOn, stereoOn, monoOn)
            return
        }
        snap = Snap(left, right, eqPreamp, gain, eqLg, eqRg, eqMono, cfOn, stereoOn, monoOn)
    }

    private fun computeGain(db: Double): Float {
        if (!db.isFinite()) return 1f
        val d = db.coerceIn(-24.0, 20.0)
        if (d == 0.0) return 1f
        val g = 10.0.pow(d / 20.0)
        if (!g.isFinite()) return 1f
        return g.coerceIn(0.001, 10.0).toFloat()
    }

    fun process(buf: FloatArray, frames: Int, channels: Int) {
        if (frames <= 0 || channels <= 0 || channels > 2) return
        val sn = snap
        if (!(if (channels > 1) sn.stereoOn else sn.monoOn)) return
        if (lastChannels != channels) {
            resetArrays(sn.left)
            resetArrays(sn.right)
            resetArrays(chainsLeft)
            resetArrays(chainsRight)
            crossfeed.reset()
            lastChannels = channels
        }
        val stride = channels
        val limit = minOf(frames, buf.size / stride)
        if (limit <= 0) return
        val useRight = channels > 1
        val doBalance = useRight && (sn.leftGain != 1f || sn.rightGain != 1f)
        val useMono = useRight && sn.mono
        val pg = sn.preamp * sn.gain
        val lg = sn.leftGain
        val rg = sn.rightGain
        val el = sn.left
        val er = sn.right
        val n = el.size
        var i = 0
        while (i < limit) {
            val base = i * stride
            var l = buf[base] * pg
            var k = 0
            while (k < n) {
                l = el[k].process(l)
                k++
            }
            if (useRight) {
                var r = buf[base + 1] * pg
                k = 0
                while (k < n) {
                    r = er[k].process(r)
                    k++
                }
                if (useMono) {
                    val m = (l + r) * 0.5f
                    l = m
                    r = m
                } else if (doBalance) {
                    l *= lg
                    r *= rg
                }
                if (!l.isFinite()) l = 0f
                if (!r.isFinite()) r = 0f
                buf[base] = l
                buf[base + 1] = r
            } else {
                if (!l.isFinite()) l = 0f
                buf[base] = l
            }
            i++
        }
        if (useRight && sn.cfOn) {
            crossfeed.process(buf, limit, 2)
        }
    }

    fun reset() {
        val sn = snap
        resetArrays(sn.left)
        resetArrays(sn.right)
        resetArrays(chainsLeft)
        resetArrays(chainsRight)
        crossfeed.reset()
        lastChannels = 0
    }

    private fun resetArrays(a: Array<Biquad>) {
        var k = 0
        while (k < a.size) {
            a[k].reset()
            k++
        }
    }

    private fun rebuild() {
        val cur = current ?: return
        chainsLeft = buildChain(bandSpec)
        chainsRight = buildChain(bandSpec)
        current = null
        setSettings(cur)
        lastChannels = 0
    }

    private fun buildChain(bands: List<EqBand>): Array<Biquad> {
        val sr = if (sampleRate > 0) sampleRate.toDouble() else 48000.0
        return Array(bands.size) { i ->
            val bd = bands[i]
            Biquad(bd.type, sr, bd.freq, bd.q, bd.gainDb)
        }
    }

    private fun computePreamp(db: Double): Float {
        val d = if (db.isFinite()) db.coerceIn(-30.0, 30.0) else 0.0
        val g = 10.0.pow(d / 20.0)
        return if (g.isFinite()) g.toFloat() else 1f
    }
}
