package com.oldschool.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper

class Player {
    interface Listener {
        fun onTrackStarted(file: AudioFile, sampleRate: Int, channels: Int) {}
        fun onTrackEnded(file: AudioFile) {}
        fun onError(file: AudioFile, message: String) {}
    }

    var listener: Listener? = null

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

    private fun runTrack(file: AudioFile) {
        var decoder: Decoder? = null
        var out: AudioTrack? = null
        try {
            decoder = Decoder(file.path)
            sampleRate = decoder.sampleRate
            out = createTrack(decoder.sampleRate, decoder.channels)
            track = out
            if (startMs > 0) decoder.seekTo(startMs)
            listener?.onTrackStarted(file, decoder.sampleRate, decoder.channels)
            try {
                out.setVolume(if (startPaused) 1f else 0f)
            } catch (e: Exception) {
            }
            if (!startPaused) {
                out.play()
                playing = true
                fade(out, 0f, 1f, FADE_IN_STEPS, FADE_IN_STEP_MS)
                scheduleFadeOut(out, file.duration)
            }
            val buf = ByteArray(CHUNK)
            while (!stopRequested) {
                val s = seekRequest
                if (s >= 0) {
                    seekRequest = -1
                    basePosMs = s
                    decoder.seekTo(s)
                    out.pause()
                    out.flush()
                    out.play()
                }
                val n = decoder.read(buf)
                if (n < 0) break
                if (n == 0) continue
                var off = 0
                while (off < n && !stopRequested && seekRequest < 0) {
                    val w = out.write(buf, off, n - off)
                    if (w < 0) break
                    off += w
                }
            }
        } catch (e: Exception) {
            if (!stopRequested) listener?.onError(file, e.message ?: e.toString())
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
            decoder?.close()
            playing = false
            if (!stopRequested) listener?.onTrackEnded(file)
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

    private fun scheduleFadeOut(out: AudioTrack, durationMs: Long) {
        if (durationMs < MIN_FADE_DURATION_MS) return
        val r = Runnable {
            if (playing) fade(out, 1f, 0f, FADE_OUT_STEPS, FADE_OUT_STEP_MS)
        }
        fades.add(r)
        handler.postDelayed(r, durationMs - FADE_OUT_LEAD_MS)
    }

    private fun cancelFades() {
        for (r in fades) handler.removeCallbacks(r)
        fades.clear()
    }

    private fun createTrack(rate: Int, channels: Int): AudioTrack {
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate)
            .setChannelMask(mask)
            .build()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val min = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        val size = maxOf(min * 4, 8192)
        return AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(size)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
    }

    companion object {
        private const val CHUNK = 256 * 1024
        private const val FADE_IN_STEPS = 6
        private const val FADE_IN_STEP_MS = 30
        private const val FADE_OUT_STEPS = 5
        private const val FADE_OUT_STEP_MS = 60
        private const val FADE_OUT_LEAD_MS = 300
        private const val MIN_FADE_DURATION_MS = 1200L
    }
}
