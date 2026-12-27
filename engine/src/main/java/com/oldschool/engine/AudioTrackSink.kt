package com.oldschool.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

class AudioTrackSink(
    override val format: StreamFormat,
    val track: AudioTrack
) : Sink {

    override fun write(buffer: ByteArray, offset: Int, size: Int): Int = track.write(buffer, offset, size, AudioTrack.WRITE_BLOCKING)

    override fun underruns(): Int {
        return try {
            track.underrunCount
        } catch (e: Exception) {
            0
        }
    }

    override fun bufferFrames(): Int {
        return try {
            track.bufferSizeInFrames
        } catch (e: Exception) {
            0
        }
    }

    fun performanceMode(): Int {
        return try {
            track.performanceMode
        } catch (e: Exception) {
            -1
        }
    }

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
        fun create(rate: Int, channels: Int, encoding: Int): AudioTrackSink {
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
            val halfSecond = (rate / 2) * Pcm.bytesPerFrame(encoding, channels)
            val size = maxOf(if (min > 0) min * 4 else 32768, halfSecond, 8192)
            val builder = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(af)
                .setBufferSizeInBytes(size)
                .setTransferMode(AudioTrack.MODE_STREAM)
            return AudioTrackSink(format, builder.build())
        }
    }
}
