package com.oldschool.engine

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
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
        releasePref(this)
        track.release()
    }

    override fun setVolume(v: Float) {
        track.setVolume(v)
    }

    companion object {
        private val prefLock = Any()
        private var prefManager: AudioManager? = null
        private var prefAttrs: AudioAttributes? = null
        private var prefDevice: AudioDeviceInfo? = null
        private var prefOwner: AudioTrackSink? = null

        private fun clearPreferredLocked() {
            val am = prefManager
            val a = prefAttrs
            val d = prefDevice
            prefManager = null
            prefAttrs = null
            prefDevice = null
            prefOwner = null
            if (am != null && a != null && d != null) {
                try {
                    am.clearPreferredMixerAttributes(a, d)
                } catch (e: Exception) {
                }
            }
        }

        private fun releasePref(s: AudioTrackSink) {
            synchronized(prefLock) {
                if (prefOwner === s) clearPreferredLocked()
            }
        }

        fun create(rate: Int, channels: Int, encoding: Int, audioManager: AudioManager?): AudioTrackSink {
            synchronized(prefLock) {
                clearPreferredLocked()
            }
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
            val pref = if (Build.VERSION.SDK_INT >= 34) tryBitPerfect(audioManager, attrs, rate, mask, encoding) else null
            val track = builder.build()
            var bitPerfect = false
            if (pref != null && audioManager != null) {
                val routed = try {
                    track.routedDevice
                } catch (e: Exception) {
                    null
                }
                if (routed != null && routed.id == pref.id) {
                    synchronized(prefLock) {
                        prefManager = audioManager
                        prefAttrs = attrs
                        prefDevice = pref
                    }
                    bitPerfect = true
                } else {
                    try {
                        audioManager.clearPreferredMixerAttributes(attrs, pref)
                    } catch (e: Exception) {
                    }
                }
            }
            val sink = AudioTrackSink(format, bitPerfect, track)
            if (bitPerfect) {
                synchronized(prefLock) {
                    prefOwner = sink
                }
            }
            return sink
        }

        private fun tryBitPerfect(am: AudioManager?, attrs: AudioAttributes, rate: Int, mask: Int, encoding: Int): AudioDeviceInfo? {
            if (am == null) return null
            try {
                for (dev in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                    val list = am.getSupportedMixerAttributes(dev) ?: continue
                    for (ma in list) {
                        if (ma.mixerBehavior != AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT) continue
                        val f = ma.format
                        if (f.sampleRate == rate && f.channelMask == mask && f.encoding == encoding) {
                            if (am.setPreferredMixerAttributes(attrs, dev, ma)) return dev
                        }
                    }
                }
            } catch (e: Exception) {
            }
            return null
        }
    }
}
