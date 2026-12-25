package com.oldschool.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.os.Build

class AudioTrackSink(
    override val format: StreamFormat,
    val bitPerfectPreferred: Boolean,
    val track: AudioTrack
) : Sink {

    override fun write(buffer: ByteArray, offset: Int, size: Int): Int = track.write(buffer, offset, size, AudioTrack.WRITE_NON_BLOCKING)

    override fun framesPlayed(): Long {
        return try {
            track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
        } catch (e: Exception) {
            0L
        }
    }

    override fun play() {
        track.play()
    }

    override fun pause() {
        track.pause()
    }

    override fun flush() {
        track.flush()
    }

    override fun stop() {
        track.stop()
    }

    override fun release() {
        track.release()
    }

    override fun setVolume(v: Float) {
        track.setVolume(v)
    }

    companion object {
        fun create(rate: Int, channels: Int, encoding: Int, audioManager: AudioManager?): AudioTrackSink {
            val format = StreamFormat(rate, channels, encoding)
            val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
            val af = AudioFormat.Builder()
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
                .setAudioFormat(af)
                .setBufferSizeInBytes(size)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            val bitPerfect = if (Build.VERSION.SDK_INT >= 34) tryBitPerfect(audioManager, builder, attrs, rate, mask, encoding) else false
            return AudioTrackSink(format, bitPerfect, builder.build())
        }

        private fun tryBitPerfect(am: AudioManager?, builder: AudioTrack.Builder, attrs: AudioAttributes, rate: Int, mask: Int, encoding: Int): Boolean {
            if (am == null) return false
            try {
                for (dev in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                    val list = am.getSupportedMixerAttributes(dev) ?: continue
                    for (ma in list) {
                        if (ma.mixerBehavior != AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT) continue
                        val f = ma.format
                        if (f.sampleRate == rate && f.channelMask == mask && f.encoding == encoding) {
                            if (am.setPreferredMixerAttributes(attrs, dev, ma)) return true
                        }
                    }
                }
            } catch (e: Exception) {
            }
            return false
        }
    }
}
