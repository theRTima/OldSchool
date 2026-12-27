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
    private var trackNative = false

    @Volatile
    private var dspActiveFlag = false

    @Volatile
    private var dspDirty = false

    fun isBitPerfect(): Boolean = trackNative && !dspActiveFlag && !dspDirty

    fun isDspActive(): Boolean = dspActiveFlag || dspDirty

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
        if (dspSettings != s) dspDirty = true
        dspSettings = s
    }

    @Volatile
    var visualizerEnabled = false

    @Volatile
    var diagnostics = false

    @Volatile
    private var replayGainConfig = ReplayGainConfig()

    fun setReplayGain(cfg: ReplayGainConfig) {
        if (replayGainConfig != cfg) dspDirty = true
        replayGainConfig = cfg
    }

    @Volatile
    private var outputBits = 1

    @Volatile
    private var ditherEnabled = true

    fun setOutputFormat(bits: Int, ditherOn: Boolean) {
        outputBits = bits
        ditherEnabled = ditherOn
    }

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
            val t = Thread({
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
                runTrack(file, myId)
            }, "OldSchool-player")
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
                w.join(500)
            } catch (e: InterruptedException) {
            }
        }
    }

    private fun chooseEncoding(bits: Int): Int {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            if (bits == 2) return AudioFormat.ENCODING_PCM_24BIT_PACKED
            if (bits == 3) return AudioFormat.ENCODING_PCM_32BIT
        }
        return AudioFormat.ENCODING_PCM_16BIT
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
            if (startMs > 0) firstDecoder.seekTo(startMs)
            var primed = firstDecoder.read(raw)
            while (primed == 0 && !cancelled()) primed = firstDecoder.read(raw)
            if (cancelled()) return
            if (primed < 0) {
                errored = true
                listener?.onError(current, "Empty track")
                return
            }
            val outChannels = if (firstDecoder.channels == 1) 1 else 2
            sampleRate = firstDecoder.sampleRate
            val outEncoding = chooseEncoding(outputBits)
            val outFormat = StreamFormat(firstDecoder.sampleRate, outChannels, outEncoding)
            var tags: RgTags? = if (current.isRemote) null else ReplayGain.read(current.path)
            var dspBase = dspSettings
            var rgCfg = replayGainConfig
            var trackDsp = dspBase.copy(replayGainDb = ReplayGain.gainDb(tags, rgCfg))
            val rend = Renderer(outFormat, trackDsp)
            rend.ditherEnabled = ditherEnabled
            fun refreshTrackDsp() {
                val base = dspSettings
                val cfg = replayGainConfig
                if (base != dspBase || cfg != rgCfg) {
                    dspBase = base
                    rgCfg = cfg
                    trackDsp = base.copy(replayGainDb = ReplayGain.gainDb(tags, cfg))
                }
            }
            val sliceMax = maxOf(rend.frameBytes, (WRITE_SLICE / rend.frameBytes) * rend.frameBytes)
            val created = AudioTrackSink.create(outFormat.sampleRate, outFormat.channels, outFormat.encoding)
            s = created
            val paused0 = startPaused
            synchronized(lock) {
                if (cancelled()) return
                sink = created
                playing = false
            }
            if (!cancelled()) listener?.onTrackStarted(current, firstDecoder.sampleRate, firstDecoder.channels)
            if (cancelled()) return
            try {
                created.setVolume(if (paused0) gain else 0f)
            } catch (e: Exception) {
            }
            headBase = 0L
            var bytesWritten = 0L
            var lastLogNs = 0L
            var lastUnderruns = -1
            var decodeNs = 0L
            var renderNs = 0L
            var writeNs = 0L
            var maxGapNs = 0L
            var lastWriteNs = 0L
            var polls = 0
            var maxSliceNs = 0L
            var minLeadMs = Double.MAX_VALUE
            fun audioSec(): Double = bytesWritten / (rend.frameBytes.toDouble() * outFormat.sampleRate)
            fun diagNow(force: Boolean = false) {
                if (!diagnostics) return
                val nowNs = System.nanoTime()
                if (!force && nowNs - lastLogNs < 5_000_000_000L) return
                val window = if (lastLogNs == 0L) 1.0 else (nowNs - lastLogNs) / 1e9
                lastLogNs = nowNs
                val ur = created.underruns()
                val first = lastUnderruns < 0
                val lead = if (minLeadMs == Double.MAX_VALUE) 0.0 else minLeadMs
                android.util.Log.i(
                    "OSAudio",
                    "t=" + "%.0f".format(audioSec()) + "s rate=" + outFormat.sampleRate + " ch=" + outFormat.channels +
                        " enc=" + outFormat.encoding +
                        " path=" + (if (rend.nativePath) "raw" else "conv") + " dsp=" + rend.dspActive +
                        " underruns=" + ur + "(+" + (if (first) 0 else ur - lastUnderruns) + ")" +
                        " buf=" + created.bufferFrames() + "(" + "%.0f".format(created.bufferFrames() * 1000.0 / outFormat.sampleRate) + "ms)" +
                        " perf=" + created.performanceMode() +
                        " nice=" + android.os.Process.getThreadPriority(android.os.Process.myTid()) +
                        " decode=" + "%.0f".format(decodeNs / 1e6 / window) + "ms/s" +
                        " render=" + "%.0f".format(renderNs / 1e6 / window) + "ms/s" +
                        " write=" + "%.0f".format(writeNs / 1e6 / window) + "ms/s" +
                        " maxSlice=" + "%.1f".format(maxSliceNs / 1e6) + "ms" +
                        " maxGap=" + "%.0f".format(maxGapNs / 1e6) + "ms polls=" + polls +
                        " leadMin=" + "%.0f".format(lead) + "ms"
                )
                if (!first && ur > lastUnderruns) {
                    android.util.Log.w(
                        "OSAudio",
                        "UNDERRUN at t=" + "%.1f".format(audioSec()) + "s delta=" + (ur - lastUnderruns) +
                            " path=" + (if (rend.nativePath) "raw" else "conv") +
                            " render=" + "%.0f".format(renderNs / 1e6 / window) + "ms/s"
                    )
                }
                lastUnderruns = ur
                decodeNs = 0
                renderNs = 0
                writeNs = 0
                maxGapNs = 0
                polls = 0
                maxSliceNs = 0
                minLeadMs = Double.MAX_VALUE
            }
            if (diagnostics) {
                android.util.Log.i(
                    "OSAudio",
                    "start rate=" + outFormat.sampleRate + " ch=" + outFormat.channels +
                        " enc=" + outFormat.encoding +
                        " buf=" + created.bufferFrames() + "(" + "%.0f".format(created.bufferFrames() * 1000.0 / outFormat.sampleRate) + "ms)" +
                        " perf=" + created.performanceMode() + " nice=" + android.os.Process.getThreadPriority(android.os.Process.myTid())
                )
            }
            if (!paused0) {
                if (cancelled()) return
                playing = true
                created.play()
                fade(created, 0f, gain, FADE_IN_STEPS, FADE_IN_STEP_MS)
                diagNow(true)
            }
            bindRouting(created)
            fun flushPending() {
                while (rend.hasPending() && !cancelled() && seekRequest.get() < 0) {
                    val tw = System.nanoTime()
                    val w = rend.writePending(created, sliceMax)
                    if (diagnostics) {
                        writeNs += System.nanoTime() - tw
                        val leadMs = ((bytesWritten / rend.frameBytes) - created.framesPlayed()) * 1000.0 / outFormat.sampleRate
                        if (leadMs < minLeadMs) minLeadMs = leadMs
                    }
                    if (w < 0) throw IllegalStateException("Audio write failed " + w)
                    if (w > 0) {
                        bytesWritten += w
                        if (diagnostics) {
                            val nowNs = System.nanoTime()
                            if (lastWriteNs != 0L && nowNs - lastWriteNs > maxGapNs) maxGapNs = nowNs - lastWriteNs
                            lastWriteNs = nowNs
                        }
                    } else {
                        if (diagnostics) polls++
                        Thread.sleep(if (playing) 10L else 20L)
                    }
                }
                if (!cancelled() && seekRequest.get() < 0) {
                    trackNative = rend.nativePath
                    dspActiveFlag = rend.dspActive
                    dspDirty = false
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
                    val td = System.nanoTime()
                    val v = d.read(raw)
                    if (diagnostics) decodeNs += System.nanoTime() - td
                    v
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
                    refreshTrackDsp()
                    rend.dspSettings = trackDsp
                    rend.ditherEnabled = ditherEnabled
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
                    val nextChannels = if (nextDecoder.channels == 1) 1 else 2
                    if (nextChannels != outFormat.channels || chooseEncoding(outputBits) != outFormat.encoding) {
                        nextDecoder.close()
                        if (!cancelled()) fadeOutAndWait(created)
                        break
                    }
                    d.close()
                    dec = nextDecoder
                    current = next
                    basePosMs = 0
                    tags = if (next.isRemote) null else ReplayGain.read(next.path)
                    dspBase = dspSettings
                    rgCfg = replayGainConfig
                    trackDsp = dspBase.copy(replayGainDb = ReplayGain.gainDb(tags, rgCfg))
                    rend.dspSettings = trackDsp
                    rend.ditherEnabled = ditherEnabled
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
                    refreshTrackDsp()
                    rend.dspSettings = trackDsp
                    rend.ditherEnabled = ditherEnabled
                    rend.refreshActive()
                    dspActiveFlag = rend.dspActive
                    val tr = System.nanoTime()
                    rend.processInput(srcFormat, raw, off, step)
                    if (diagnostics) {
                        val trd = System.nanoTime() - tr
                        renderNs += trd
                        if (trd > maxSliceNs) maxSliceNs = trd
                    }
                    flushPending()
                    if (diagnostics) diagNow()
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
                trackNative = false
                dspActiveFlag = false
                dspDirty = false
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
