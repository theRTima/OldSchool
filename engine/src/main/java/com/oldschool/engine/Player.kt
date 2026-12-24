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

    fun isBitPerfect(): Boolean = bitPerfect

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
    private var seekRequest = -1

    @Volatile
    private var stopRequested = false

    @Volatile
    private var playing = false

    @Volatile
    private var startPaused = false

    @Volatile
    private var startMs = 0

    fun isPlaying(): Boolean = playing

    fun positionMs(): Int {
        val t = track ?: return basePosMs
        if (sampleRate <= 0) return basePosMs
        return try {
            basePosMs + (t.playbackHeadPosition.toLong() * 1000L / sampleRate).toInt()
        } catch (e: Exception) {
            basePosMs
        }
    }

    fun play(file: AudioFile, startMs: Int = 0, paused: Boolean = false) {
        stop()
        synchronized(lock) {
            stopRequested = false
            seekRequest = -1
            basePosMs = startMs
            this.startMs = startMs
            startPaused = paused
            val t = Thread({ runTrack(file) }, "OldSchool-player")
            worker = t
            t.start()
        }
    }

    fun pause() {
        if (!playing) return
        try {
            track?.pause()
        } catch (e: Exception) {
        }
        playing = false
    }

    fun resume() {
        val t = track ?: return
        if (playing) return
        try {
            t.play()
            playing = true
        } catch (e: Exception) {
        }
    }

    fun seekTo(ms: Int) {
        if (ms >= 0) seekRequest = ms
    }

    fun stop() {
        stopRequested = true
        cancelFades()
        val w: Thread?
        synchronized(lock) {
            w = worker
            worker = null
        }
        val t = track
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
                w.join(1000)
            } catch (e: InterruptedException) {
            }
        }
        playing = false
    }

    private fun runTrack(first: AudioFile) {
        var current = first
        var dec: Decoder? = null
        var out: AudioTrack? = null
        var errored = false
        try {
            val firstDecoder = try {
                Decoder(current.path)
            } catch (e: Exception) {
                null
            }
            if (firstDecoder == null) {
                if (!stopRequested) {
                    errored = true
                    listener?.onError(current, "Cannot open " + current.path)
                }
                return
            }
            dec = firstDecoder
            sampleRate = firstDecoder.sampleRate
            out = createTrack(firstDecoder.sampleRate, firstDecoder.channels, firstDecoder.encoding)
            track = out
            if (startMs > 0) firstDecoder.seekTo(startMs)
            listener?.onTrackStarted(current, firstDecoder.sampleRate, firstDecoder.channels)
            try {
                out.setVolume(if (startPaused) gain else 0f)
            } catch (e: Exception) {
            }
            if (!startPaused) {
                out.play()
                playing = true
                fade(out, 0f, gain, FADE_IN_STEPS, FADE_IN_STEP_MS)
            }
            bindRouting(out)
            val buf = ByteArray(CHUNK)
            while (!stopRequested) {
                val d = dec ?: break
                val s = seekRequest
                if (s >= 0) {
                    seekRequest = -1
                    basePosMs = s
                    d.seekTo(s)
                    out.pause()
                    out.flush()
                    out.play()
                }
                val n = d.read(buf)
                if (n > 0 && visualizerEnabled) {
                    try {
                        Spectrum.analyze(buf, n, d.encoding, d.channels, bands)
                    } catch (e: Exception) {
                    }
                }
                if (n < 0) {
                    val next = nextProvider?.invoke(current)
                    if (next == null || stopRequested) {
                        if (!stopRequested) fadeOutAndWait(out)
                        break
                    }
                    val nextDecoder = try {
                        Decoder(next.path)
                    } catch (e: Exception) {
                        null
                    }
                    if (nextDecoder == null) break
                    if (nextDecoder.sampleRate != d.sampleRate ||
                        nextDecoder.channels != d.channels ||
                        nextDecoder.encoding != d.encoding
                    ) {
                        nextDecoder.close()
                        break
                    }
                    d.close()
                    dec = nextDecoder
                    current = next
                    basePosMs = 0
                    listener?.onTrackStarted(current, nextDecoder.sampleRate, nextDecoder.channels)
                    continue
                }
                if (n == 0) continue
                var off = 0
                while (off < n && !stopRequested && seekRequest < 0) {
                    val w = out.write(buf, off, n - off)
                    if (w < 0) break
                    off += w
                }
            }
        } catch (e: Exception) {
            if (!stopRequested) {
                errored = true
                listener?.onError(current, e.message ?: e.toString())
            }
        } finally {
            cancelFades()
            if (track === out) track = null
            if (out != null) {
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
            playing = false
            if (!stopRequested && !errored) listener?.onTrackEnded(current)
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
            fades.add(r)
            handler.postDelayed(r, (i * stepMs).toLong())
        }
    }

    private fun cancelFades() {
        for (r in fades) handler.removeCallbacks(r)
        fades.clear()
    }

    private fun createTrack(rate: Int, channels: Int, encoding: Int): AudioTrack {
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
        val size = maxOf(min * 4, 8192)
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
        private const val FADE_IN_STEPS = 6
        private const val FADE_IN_STEP_MS = 30
        private const val FADE_OUT_STEPS = 3
        private const val FADE_OUT_STEP_MS = 40
    }
}
