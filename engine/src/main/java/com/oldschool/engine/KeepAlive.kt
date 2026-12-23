package com.oldschool.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

object KeepAlive {
    @Volatile
    private var running = false
    private var thread: Thread? = null

    @Synchronized
    fun start() {
        if (running) return
        running = true
        val t = Thread({
            var track: AudioTrack? = null
            try {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val rate = 44100
                val mask = AudioFormat.CHANNEL_OUT_STEREO
                val fmt = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(mask)
                    .build()
                val min = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
                track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(maxOf(min, 4096) * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                val silence = ByteArray(1024)
                track.play()
                while (running) track.write(silence, 0, silence.size)
            } catch (e: Exception) {
            } finally {
                try {
                    track?.stop()
                } catch (e: Exception) {
                }
                try {
                    track?.release()
                } catch (e: Exception) {
                }
                running = false
            }
        }, "OldSchool-keepalive")
        thread = t
        t.start()
    }

    @Synchronized
    fun stop() {
        running = false
        val t = thread
        if (t != null && t !== Thread.currentThread()) {
            try {
                t.join(200)
            } catch (e: InterruptedException) {
            }
        }
    }
}
