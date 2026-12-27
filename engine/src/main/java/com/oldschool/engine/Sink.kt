package com.oldschool.engine

data class StreamFormat(val sampleRate: Int, val channels: Int, val encoding: Int)

interface Sink {
    val format: StreamFormat

    fun write(buffer: ByteArray, offset: Int, size: Int): Int

    fun framesPlayed(): Long

    fun play()

    fun pause()

    fun flush()

    fun stop()

    fun release()

    fun setVolume(v: Float)

    fun underruns(): Int = 0

    fun bufferFrames(): Int = 0
}
