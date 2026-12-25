package com.oldschool.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper

class Player {
    interface Listener {
        fun onTrackStarted(file: AudioFile, sampleRate: Int, channels: Int) {}
        fun onTrackEnded(file: AudioFile) {}
        fun onError(file: AudioFile, message: String) {}
    }

    var listener: Listener? = null

    var nextProvider: ((AudioFile) -> AudioFile?)? = null

    @Volatile
    var audioManager: AudioManager? = null

    @Volatile
    private var bitPerfect = false

    fun isBitPerfect(): Boolean = bitPerfect && trackNative && !dspActiveFlag

    @Volatile
    var outputType: Int = -1

    @Volatile
    var gain: Float = 1f
        private set

    fun setGain(g: Float) {
        val v = g.coerceIn(0f, 1f)
        gain = v
        val t = track
        if (t != null) {
            try {
                t.setVolume(v)
            } catch (e: Exception) {
            }
        }
    }

    @Volatile
    private var dspSettings = DspSettings()

    @Volatile
    private var dspActiveFlag = false

    @Volatile
    private var trackEncoding = AudioFormat.ENCODING_PCM_16BIT

    @Volatile
    private var trackNative = false

    fun setDsp(s: DspSettings) {
        dspSettings = s
    }

    fun isDspActive(): Boolean = dspActiveFlag

    @Volatile
    var visualizerEnabled = false

    private val bands = FloatArray(Spectrum.BANDS)

    fun spectrum(): FloatArray = bands

    @Volatile
    var outputName: String = ""

    private fun bindRouting(out: AudioTrack) {
        try {
            out.addOnRoutingChangedListener({ updateRouting(out) }, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
        }
        updateRouting(out)
    }

    private fun updateRouting(out: AudioTrack) {
        try {
            val dev = out.routedDevice ?: return
            outputType = dev.type
            var n = dev.productName?.toString() ?: ""
            if (n.isBlank()) {
                try {
                    val am = audioManager
                    if (am != null) {
                        for (d in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                            if (d.type == dev.type && !d.productName.isNullOrBlank()) {
                                n = d.productName.toString()
                                break
                            }
                        }
                    }
                } catch (e: Exception) {
                }
            }
            outputName = n
        } catch (e: Exception) {
        }
    }

    private val lock = Any()
    private val handler = Handler(Looper.getMainLooper())
    private val fades = ArrayList<Runnable>()

    @Volatile
    private var worker: Thread? = null

    @Volatile
    private var track: AudioTrack? = null

    @Volatile
    private var sampleRate = 44100

    @Volatile
    private var basePosMs = 0

    @Volatile
    private var headBase = 0L

    private val seekRequest = java.util.concurrent.atomic.AtomicInteger(-1)

    private val generation = java.util.concurrent.atomic.AtomicInteger(0)

    @Volatile
    private var playing = false

    @Volatile
    private var startPaused = false

    @Volatile
    private var startMs = 0

    fun isPlaying(): Boolean = playing

    private fun headPos(t: AudioTrack): Long {
        return try {
            t.playbackHeadPosition.toLong() and 0xFFFFFFFFL
        } catch (e: Exception) {
            0L
        }
    }

    fun positionMs(): Int {
        val t = track ?: return basePosMs
        if (sampleRate <= 0) return basePosMs
        return try {
            var delta = headPos(t) - headBase
            if (delta < -0x80000000L) delta += 0x100000000L
            basePosMs + (delta.coerceAtLeast(0L) * 1000L / sampleRate).toInt()
        } catch (e: Exception) {
            basePosMs
        }
    }

    fun play(file: AudioFile, startMs: Int = 0, paused: Boolean = false) {
        stop()
        synchronized(lock) {
            seekRequest.set(-1)
            basePosMs = startMs
            this.startMs = startMs
            startPaused = paused
            val myId = generation.incrementAndGet()
            val t = Thread({ runTrack(file, myId) }, "OldSchool-player")
            worker = t
            t.start()
        }
    }

    fun pause() {
        if (!playing) {
            startPaused = true
            return
        }
        try {
            track?.pause()
        } catch (e: Exception) {
        }
        playing = false
    }

    fun resume() {
        startPaused = false
        val t = track ?: return
        if (playing) return
        try {
            t.play()
            playing = true
        } catch (e: Exception) {
        }
    }

    fun seekTo(ms: Int) {
        if (ms >= 0) seekRequest.set(ms)
    }

    fun stop() {
        val w: Thread?
        val t: AudioTrack?
        synchronized(lock) {
            generation.incrementAndGet()
            w = worker
            worker = null
            t = track
            track = null
        }
        bitPerfect = false
        trackNative = false
        dspActiveFlag = false
        playing = false
        cancelFades()
        if (t != null) {
            try {
                t.pause()
            } catch (e: Exception) {
            }
            try {
                t.flush()
            } catch (e: Exception) {
            }
            try {
                t.stop()
            } catch (e: Exception) {
            }
        }
        if (w != null && w !== Thread.currentThread()) {
            try {
                w.join(40)
            } catch (e: InterruptedException) {
            }
        }
    }

    private fun runTrack(first: AudioFile, myId: Int) {
        var current = first
        var dec: Decoder? = null
        var out: AudioTrack? = null
        var errored = false
        var resampler: Resampler? = null
        var chain: Dsp? = null
        val raw = ByteArray(CHUNK)
        var floatIn = FloatArray(0)
        var floatMapped = FloatArray(0)
        var resBuf = FloatArray(0)
        var byteOut = ByteArray(0)
        var joinBuf = ByteArray(0)
        var carry = ByteArray(0)
        var carryLen = 0
        val resCache = HashMap<Int, Resampler>()
        var outChannels = 2
        var outEncoding = AudioFormat.ENCODING_PCM_16BIT
        var outFrameBytes = 4
        var bytesQueued = 0L
        var processedAny = false
        fun cancelled(): Boolean = generation.get() != myId
        try {
            val firstDecoder = try {
                Decoder(current.path)
            } catch (e: Exception) {
                null
            }
            if (firstDecoder == null) {
                if (!cancelled()) {
                    errored = true
                    listener?.onError(current, "Cannot open " + current.path)
                }
                return
            }
            dec = firstDecoder
            outChannels = if (firstDecoder.channels == 1) 1 else 2
            if (startMs > 0) firstDecoder.seekTo(startMs)
            var primed = firstDecoder.read(raw)
            while (primed == 0 && !cancelled()) primed = firstDecoder.read(raw)
            if (cancelled()) return
            if (primed < 0) {
                errored = true
                listener?.onError(current, "Empty track")
                return
            }
            sampleRate = firstDecoder.sampleRate
            outEncoding = firstDecoder.encoding
            out = createTrack(firstDecoder.sampleRate, outChannels, AudioFormat.ENCODING_PCM_16BIT)
            outEncoding = trackEncoding
            outFrameBytes = maxOf(1, Pcm.bytesPerFrame(outEncoding, outChannels))
            val sliceMax = maxOf(outFrameBytes, (WRITE_SLICE / outFrameBytes) * outFrameBytes)
            val paused0 = startPaused
            synchronized(lock) {
                if (cancelled()) return
                track = out
                playing = false
            }
            chain = Dsp(firstDecoder.sampleRate, dspSettings)
            listener?.onTrackStarted(current, firstDecoder.sampleRate, firstDecoder.channels)
            if (cancelled()) return
            try {
                out.setVolume(if (paused0) gain else 0f)
            } catch (e: Exception) {
            }
            headBase = 0L
            bytesQueued = 0L
            if (!paused0) {
                if (cancelled()) return
                playing = true
                out.play()
                fade(out, 0f, gain, FADE_IN_STEPS, FADE_IN_STEP_MS)
            }
            bindRouting(out)
            fun writeSome(data: ByteArray, off: Int, size: Int): Int {
                val o = out ?: return -1
                val w = o.write(data, off, size, AudioTrack.WRITE_NON_BLOCKING)
                if (w < 0) throw IllegalStateException("Audio write failed " + w)
                if (w == 0) Thread.sleep(if (playing) 4L else 20L)
                return w
            }
            fun emitFrames(data: FloatArray, frames: Int) {
                val total = frames * outChannels
                if (total <= 0) return
                val ch = chain
                if (ch != null) {
                    ch.setSettings(dspSettings)
                    val on = ch.isActive(outChannels)
                    dspActiveFlag = on
                    if (on) ch.process(data, frames, outChannels)
                }
                processedAny = true
                trackNative = false
                val bytes = total * Pcm.bytesPerSample(outEncoding)
                if (byteOut.size < bytes) byteOut = ByteArray(bytes)
                Pcm.fromFloat(data, 0, byteOut, 0, outEncoding, total)
                var off = 0
                while (off < bytes && !cancelled() && seekRequest.get() < 0) {
                    val slice = minOf(bytes - off, sliceMax)
                    val w = writeSome(byteOut, off, slice)
                    if (w <= 0) continue
                    off += w
                    bytesQueued += w
                }
            }
            fun convertAndWrite(d: Decoder, srcBytes: ByteArray, srcOff: Int, srcLen: Int) {
                val srcChannels = d.channels
                if (srcChannels <= 0) return
                val frameBytes = Pcm.bytesPerFrame(d.encoding, srcChannels)
                if (frameBytes <= 0) return
                val srcFrames = srcLen / frameBytes
                if (srcFrames <= 0) return
                val samples = srcFrames * srcChannels
                if (floatIn.size < samples) floatIn = FloatArray(samples)
                Pcm.toFloat(srcBytes, srcOff, d.encoding, floatIn, 0, samples)
                var data = floatIn
                var frames = srcFrames
                if (srcChannels != outChannels) {
                    val need = srcFrames * outChannels
                    if (floatMapped.size < need) floatMapped = FloatArray(need)
                    frames = Pcm.mapChannels(floatIn, srcFrames, srcChannels, floatMapped, outChannels)
                    data = floatMapped
                }
                if (d.sampleRate != sampleRate) {
                    var rs = resampler
                    if (rs == null || rs.inRate != d.sampleRate || rs.outRate != sampleRate || rs.channels != outChannels) {
                        var cached = resCache[d.sampleRate]
                        if (cached == null) {
                            cached = Resampler(d.sampleRate, sampleRate, outChannels)
                            resCache[d.sampleRate] = cached
                            if (resCache.size > 4) resCache.clear()
                        } else {
                            cached.reset()
                        }
                        resampler = cached
                        rs = cached
                    }
                    val cap = rs.maxOutFrames(frames)
                    val need = cap.toLong() * outChannels
                    if (need > Int.MAX_VALUE) return
                    if (resBuf.size < need.toInt()) resBuf = FloatArray(need.toInt())
                    frames = rs.process(data, frames, resBuf)
                    data = resBuf
                }
                emitFrames(data, frames)
            }
            fun drainResampler() {
                val rs = resampler ?: return
                val cap = rs.maxOutFrames(0)
                val need = cap.toLong() * outChannels
                if (need <= Int.MAX_VALUE) {
                    if (resBuf.size < need.toInt()) resBuf = FloatArray(need.toInt())
                    val fr = rs.flush(resBuf)
                    if (fr > 0) emitFrames(resBuf, fr)
                }
                rs.reset()
                resampler = null
            }
            var pending = primed
            while (!cancelled()) {
                val d = dec ?: break
                if (cancelled()) break
                val s = seekRequest.getAndSet(-1)
                if (s >= 0) {
                    basePosMs = s
                    pending = CONSUMED
                    carryLen = 0
                    d.seekTo(s)
                    resampler?.reset()
                    resampler = null
                    processedAny = false
                    trackNative = false
                    dspActiveFlag = false
                    chain?.reset()
                    if (track === out) {
                        try {
                            out.pause()
                            out.flush()
                            if (playing) out.play()
                            headBase = headPos(out)
                            bytesQueued = headBase * outFrameBytes
                        } catch (e: Exception) {
                        }
                    }
                }
                val settings = dspSettings
                chain?.setSettings(settings)
                val active = chain?.isActive(outChannels) ?: false
                dspActiveFlag = active
                val n = if (pending != CONSUMED) {
                    val v = pending
                    pending = CONSUMED
                    v
                } else {
                    d.read(raw)
                }
                if (n > 0 && visualizerEnabled) {
                    try {
                        Spectrum.analyze(raw, n, d.encoding, d.channels, bands)
                    } catch (e: Exception) {
                    }
                }
                if (n < 0) {
                    while (!playing && !cancelled() && seekRequest.get() < 0) Thread.sleep(20)
                    if (cancelled()) break
                    if (seekRequest.get() >= 0) continue
                    val next = nextProvider?.invoke(current)
                    if (next == null || cancelled()) {
                        drainResampler()
                        if (!cancelled()) fadeOutAndWait(out)
                        break
                    }
                    drainResampler()
                    val nextDecoder = try {
                        Decoder(next.path)
                    } catch (e: Exception) {
                        null
                    }
                    if (nextDecoder == null) {
                        errored = true
                        listener?.onError(next, "Cannot open " + next.path)
                        if (!cancelled()) fadeOutAndWait(out)
                        break
                    }
                    if (cancelled()) {
                        nextDecoder.close()
                        break
                    }
                    d.close()
                    dec = nextDecoder
                    current = next
                    basePosMs = 0
                    processedAny = false
                    trackNative = false
                    carryLen = 0
                    chain?.reset()
                    headBase = bytesQueued / outFrameBytes
                    listener?.onTrackStarted(current, nextDecoder.sampleRate, nextDecoder.channels)
                    continue
                }
                if (n == 0) continue
                val srcChannels = d.channels
                if (srcChannels <= 0) continue
                val frameBytes = Pcm.bytesPerFrame(d.encoding, srcChannels)
                if (frameBytes <= 0) continue
                var srcBuf = raw
                var total = n
                if (carryLen > 0) {
                    val joined = carryLen + n
                    if (joinBuf.size < joined) joinBuf = ByteArray(joined)
                    System.arraycopy(carry, 0, joinBuf, 0, carryLen)
                    System.arraycopy(raw, 0, joinBuf, carryLen, n)
                    srcBuf = joinBuf
                    total = joined
                    carryLen = 0
                }
                val aligned = total - (total % frameBytes)
                val rem = total - aligned
                if (rem > 0) {
                    if (carry.size < frameBytes) carry = ByteArray(frameBytes)
                    System.arraycopy(srcBuf, aligned, carry, 0, rem)
                    carryLen = rem
                }
                if (aligned <= 0) continue
                val needRate = d.sampleRate != sampleRate
                val needCh = srcChannels != outChannels
                val needEnc = d.encoding != outEncoding
                val rawOk = !active && !needRate && !needCh && !needEnc && !processedAny
                trackNative = rawOk
                if (rawOk) {
                    var off = 0
                    while (off < aligned && !cancelled() && seekRequest.get() < 0) {
                        if (dspSettings != settings) break
                        val slice = minOf(aligned - off, sliceMax)
                        val w = writeSome(srcBuf, off, slice)
                        if (w <= 0) continue
                        off += w
                        bytesQueued += w
                    }
                    val left = aligned - off
                    if (left > 0 && !cancelled() && seekRequest.get() < 0) convertAndWrite(d, srcBuf, off, left)
                    continue
                }
                convertAndWrite(d, srcBuf, 0, aligned)
            }
        } catch (e: Exception) {
            if (!cancelled()) {
                errored = true
                listener?.onError(current, e.message ?: e.toString())
            }
        } finally {
            var owner = false
            synchronized(lock) {
                if (out != null && track === out) {
                    track = null
                    owner = true
                }
            }
            if (owner) {
                cancelFades()
                bitPerfect = false
                trackNative = false
                dspActiveFlag = false
                playing = false
            }
            if (out != null) {
                try {
                    out.pause()
                } catch (e: Exception) {
                }
                try {
                    out.flush()
                } catch (e: Exception) {
                }
                try {
                    out.stop()
                } catch (e: Exception) {
                }
                try {
                    out.release()
                } catch (e: Exception) {
                }
            }
            try {
                dec?.close()
            } catch (e: Exception) {
            }
            if (owner && !cancelled() && !errored) listener?.onTrackEnded(current)
        }
    }

    private fun fadeOutAndWait(out: AudioTrack) {
        fade(out, gain, 0f, FADE_OUT_STEPS, FADE_OUT_STEP_MS)
        try {
            Thread.sleep((FADE_OUT_STEPS * FADE_OUT_STEP_MS + 40).toLong())
        } catch (e: InterruptedException) {
        }
    }

    private fun fade(out: AudioTrack, from: Float, to: Float, steps: Int, stepMs: Int) {
        for (i in 1..steps) {
            val v = from + (to - from) * i / steps
            val r = Runnable {
                if (track === out) {
                    try {
                        out.setVolume(v)
                    } catch (e: Exception) {
                    }
                }
            }
            synchronized(fades) {
                fades.add(r)
            }
            handler.postDelayed(r, (i * stepMs).toLong())
        }
    }

    private fun cancelFades() {
        synchronized(fades) {
            for (r in fades) handler.removeCallbacks(r)
            fades.clear()
        }
    }

    private fun createTrack(rate: Int, channels: Int, encoding: Int): AudioTrack {
        var t = buildTrack(rate, channels, encoding)
        var enc = encoding
        if (t.state != AudioTrack.STATE_INITIALIZED && encoding == AudioFormat.ENCODING_PCM_FLOAT) {
            try {
                t.release()
            } catch (e: Exception) {
            }
            t = buildTrack(rate, channels, AudioFormat.ENCODING_PCM_16BIT)
            enc = AudioFormat.ENCODING_PCM_16BIT
        }
        trackEncoding = enc
        return t
    }

    private fun buildTrack(rate: Int, channels: Int, encoding: Int): AudioTrack {
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val format = AudioFormat.Builder()
            .setEncoding(encoding)
            .setSampleRate(rate)
            .setChannelMask(mask)
            .build()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val min = AudioTrack.getMinBufferSize(rate, mask, encoding)
        val size = maxOf(if (min > 0) min * 4 else 32768, 8192)
        val builder = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(size)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        bitPerfect = false
        if (Build.VERSION.SDK_INT >= 34) tryBitPerfect(builder, attrs, rate, mask, encoding)
        return builder.build()
    }

    private fun tryBitPerfect(builder: AudioTrack.Builder, attrs: AudioAttributes, rate: Int, mask: Int, encoding: Int) {
        val am = audioManager ?: return
        try {
            for (dev in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                val list = am.getSupportedMixerAttributes(dev) ?: continue
                for (ma in list) {
                    if (ma.mixerBehavior != AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT) continue
                    val f = ma.format
                    if (f.sampleRate == rate && f.channelMask == mask && f.encoding == encoding) {
                        if (am.setPreferredMixerAttributes(attrs, dev, ma)) {
                            bitPerfect = true
                            return
                        }
                    }
                }
            }
        } catch (e: Exception) {
        }
    }

    companion object {
        private const val CHUNK = 256 * 1024
        private const val WRITE_SLICE = 32 * 1024
        private const val CONSUMED = Int.MIN_VALUE
        private const val FADE_IN_STEPS = 6
        private const val FADE_IN_STEP_MS = 30
        private const val FADE_OUT_STEPS = 3
        private const val FADE_OUT_STEP_MS = 40
    }
}
