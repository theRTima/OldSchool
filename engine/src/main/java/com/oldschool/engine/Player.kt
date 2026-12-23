package com.oldschool.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

class Player {
    interface Listener {
        fun onTrackStarted(file: AudioFile, sampleRate: Int, channels: Int) {}
        fun onTrackEnded(file: AudioFile) {}
        fun onError(file: AudioFile, message: String) {}
    }

    var listener: Listener? = null

    private val lock = Any()

    @Volatile
    private var worker: Thread? = null

    @Volatile
    private var track: AudioTrack? = null

    @Volatile
    private var stopRequested = false

    @Volatile
    private var playing = false

    fun isPlaying(): Boolean = playing

    fun play(file: AudioFile) {
        stop()
        synchronized(lock) {
            stopRequested = false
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

    fun stop() {
        stopRequested = true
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
            out = createTrack(decoder.sampleRate, decoder.channels)
            track = out
            listener?.onTrackStarted(file, decoder.sampleRate, decoder.channels)
            out.play()
            playing = true
            val buf = ByteArray(CHUNK)
            while (!stopRequested) {
                val n = decoder.read(buf)
                if (n < 0) break
                if (n == 0) continue
                var off = 0
                while (off < n && !stopRequested) {
                    val w = out.write(buf, off, n - off)
                    if (w < 0) break
                    off += w
                }
            }
        } catch (e: Exception) {
            if (!stopRequested) listener?.onError(file, e.message ?: e.toString())
        } finally {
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

    private fun createTrack(sampleRate: Int, channels: Int): AudioTrack {
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(mask)
            .build()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val min = AudioTrack.getMinBufferSize(sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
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
    }
}
