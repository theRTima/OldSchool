package com.oldschool.engine

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicInteger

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

    @Volatile
    private var trackNative = false

    @Volatile
    private var dspActiveFlag = false

    fun isBitPerfect(): Boolean = bitPerfect && trackNative && !dspActiveFlag

    fun isDspActive(): Boolean = dspActiveFlag

    @Volatile
    var outputType: Int = -1

    @Volatile
    var outputName: String = ""

    @Volatile
    var gain: Float = 1f
        private set

    fun setGain(g: Float) {
        val v = g.coerceIn(0f, 1f)
        gain = v
        val s = sink
        if (s != null) {
            try {
                s.setVolume(v)
            } catch (e: Exception) {
            }
        }
    }

    @Volatile
    private var dspSettings = DspSettings()

    fun setDsp(s: DspSettings) {
        dspSettings = s
    }

    @Volatile
    var visualizerEnabled = false

    private val bands = FloatArray(Spectrum.BANDS)

    fun spectrum(): FloatArray = bands

    private val lock = Any()
    private val handler = Handler(Looper.getMainLooper())
    private val fades = ArrayList<Runnable>()

    @Volatile
    private var worker: Thread? = null

    @Volatile
    private var sink: AudioTrackSink? = null

    @Volatile
    private var sampleRate = 44100

    @Volatile
    private var basePosMs = 0

    @Volatile
    private var headBase = 0L

    private val seekRequest = AtomicInteger(-1)

    private val generation = AtomicInteger(0)

    @Volatile
    private var playing = false

    @Volatile
    private var startPaused = false

    @Volatile
    private var startMs = 0

    fun isPlaying(): Boolean = playing

    private fun bindRouting(s: AudioTrackSink) {
        try {
            s.track.addOnRoutingChangedListener({ updateRouting(s.track) }, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
        }
        updateRouting(s.track)
    }

    private fun updateRouting(t: AudioTrack) {
        try {
            val dev = t.routedDevice ?: return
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

    fun positionMs(): Int {
        val s = sink ?: return basePosMs
        if (sampleRate <= 0) return basePosMs
        return try {
            var delta = s.framesPlayed() - headBase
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
            sink?.pause()
        } catch (e: Exception) {
        }
        playing = false
    }

    fun resume() {
        startPaused = false
        val s = sink ?: return
        if (playing) return
        try {
            s.play()
            playing = true
        } catch (e: Exception) {
        }
    }

    fun seekTo(ms: Int) {
        if (ms >= 0) seekRequest.set(ms)
    }

    fun stop() {
        val w: Thread?
        val s: AudioTrackSink?
        synchronized(lock) {
            generation.incrementAndGet()
            w = worker
            worker = null
            s = sink
            sink = null
        }
        bitPerfect = false
        trackNative = false
        dspActiveFlag = false
        playing = false
        cancelFades()
        if (s != null) {
            try {
                s.pause()
            } catch (e: Exception) {
            }
            try {
                s.flush()
            } catch (e: Exception) {
            }
            try {
                s.stop()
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
        var s: AudioTrackSink? = null
        var errored = false
        val raw = ByteArray(CHUNK)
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
            val outChannels = if (firstDecoder.channels == 1) 1 else 2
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
            val outFormat = StreamFormat(firstDecoder.sampleRate, outChannels, AudioFormat.ENCODING_PCM_16BIT)
            val rend = Renderer(outFormat, dspSettings)
            val sliceMax = maxOf(rend.frameBytes, (WRITE_SLICE / rend.frameBytes) * rend.frameBytes)
            val created = AudioTrackSink.create(outFormat.sampleRate, outFormat.channels, outFormat.encoding, audioManager)
            s = created
            val paused0 = startPaused
            synchronized(lock) {
                if (cancelled()) return
                sink = created
                playing = false
                bitPerfect = created.bitPerfectPreferred
            }
            if (!cancelled()) listener?.onTrackStarted(current, firstDecoder.sampleRate, firstDecoder.channels)
            if (cancelled()) return
            try {
                created.setVolume(if (paused0) gain else 0f)
            } catch (e: Exception) {
            }
            headBase = 0L
            var bytesWritten = 0L
            if (!paused0) {
                if (cancelled()) return
                playing = true
                created.play()
                fade(created, 0f, gain, FADE_IN_STEPS, FADE_IN_STEP_MS)
            }
            bindRouting(created)
            fun flushPending() {
                while (rend.hasPending() && !cancelled() && seekRequest.get() < 0) {
                    val w = rend.writePending(created, sliceMax)
                    if (w < 0) throw IllegalStateException("Audio write failed " + w)
                    if (w > 0) {
                        bytesWritten += w
                    } else {
                        Thread.sleep(if (playing) 4L else 20L)
                    }
                }
                if (!cancelled() && seekRequest.get() < 0) {
                    trackNative = rend.nativePath
                    dspActiveFlag = rend.dspActive
                }
            }
            var pending = primed
            while (!cancelled()) {
                val d = dec ?: break
                if (cancelled()) break
                val sk = seekRequest.getAndSet(-1)
                if (sk >= 0) {
                    basePosMs = sk
                    pending = CONSUMED
                    d.seekTo(sk)
                    rend.reset()
                    trackNative = false
                    dspActiveFlag = false
                    if (sink === created) {
                        try {
                            created.pause()
                            created.flush()
                            if (playing) created.play()
                            headBase = created.framesPlayed()
                            bytesWritten = headBase * rend.frameBytes
                        } catch (e: Exception) {
                        }
                    }
                }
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
                    rend.dspSettings = dspSettings
                    rend.refreshActive()
                    rend.endTrack()
                    flushPending()
                    if (cancelled()) break
                    if (seekRequest.get() >= 0) continue
                    val next = nextProvider?.invoke(current)
                    if (next == null) {
                        if (!cancelled()) fadeOutAndWait(created)
                        break
                    }
                    if (cancelled()) break
                    val nextDecoder = try {
                        Decoder(next.path)
                    } catch (e: Exception) {
                        null
                    }
                    if (nextDecoder == null) {
                        errored = true
                        listener?.onError(next, "Cannot open " + next.path)
                        if (!cancelled()) fadeOutAndWait(created)
                        break
                    }
                    if (cancelled()) {
                        nextDecoder.close()
                        break
                    }
                    if (seekRequest.get() >= 0) {
                        nextDecoder.close()
                        continue
                    }
                    if (cancelled()) {
                        nextDecoder.close()
                        break
                    }
                    d.close()
                    dec = nextDecoder
                    current = next
                    basePosMs = 0
                    rend.beginTrack()
                    trackNative = false
                    dspActiveFlag = false
                    headBase = bytesWritten / rend.frameBytes
                    if (!cancelled()) listener?.onTrackStarted(current, nextDecoder.sampleRate, nextDecoder.channels)
                    continue
                }
                if (n == 0) continue
                if (d.channels <= 0) continue
                val srcFormat = StreamFormat(d.sampleRate, d.channels, d.encoding)
                var off = 0
                while (off < n && !cancelled() && seekRequest.get() < 0) {
                    val step = minOf(n - off, INPUT_SLICE)
                    rend.dspSettings = dspSettings
                    rend.refreshActive()
                    dspActiveFlag = rend.dspActive
                    rend.processInput(srcFormat, raw, off, step)
                    flushPending()
                    off += step
                }
                if (cancelled()) break
            }
        } catch (e: Exception) {
            if (!cancelled()) {
                errored = true
                listener?.onError(current, e.message ?: e.toString())
            }
        } finally {
            var owner = false
            synchronized(lock) {
                if (s != null && sink === s) {
                    sink = null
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
            if (s != null) {
                try {
                    s.pause()
                } catch (e: Exception) {
                }
                try {
                    s.flush()
                } catch (e: Exception) {
                }
                try {
                    s.stop()
                } catch (e: Exception) {
                }
                try {
                    s.release()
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

    private fun fadeOutAndWait(s: Sink) {
        fade(s, gain, 0f, FADE_OUT_STEPS, FADE_OUT_STEP_MS)
        try {
            Thread.sleep((FADE_OUT_STEPS * FADE_OUT_STEP_MS + 40).toLong())
        } catch (e: InterruptedException) {
        }
    }

    private fun fade(s: Sink, from: Float, to: Float, steps: Int, stepMs: Int) {
        for (i in 1..steps) {
            val v = from + (to - from) * i / steps
            val r = Runnable {
                if (sink === s) {
                    try {
                        s.setVolume(v)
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

    companion object {
        private const val CHUNK = 256 * 1024
        private const val INPUT_SLICE = 32 * 1024
        private const val WRITE_SLICE = 32 * 1024
        private const val CONSUMED = Int.MIN_VALUE
        private const val FADE_IN_STEPS = 6
        private const val FADE_IN_STEP_MS = 30
        private const val FADE_OUT_STEPS = 3
        private const val FADE_OUT_STEP_MS = 40
    }
}
