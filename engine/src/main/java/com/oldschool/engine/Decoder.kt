package com.oldschool.engine

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.Closeable

class Decoder(path: String) : Closeable {
    private var extractor: MediaExtractor? = null
    private var codec: MediaCodec? = null
    private val dsf: DsfDecoder?
    private val info = MediaCodec.BufferInfo()

    @Volatile
    var sampleRate: Int = 0
        private set

    @Volatile
    var channels: Int = 0
        private set

    @Volatile
    var encoding: Int = AudioFormat.ENCODING_PCM_16BIT
        private set

    private var inputDone = false
    private var outputDone = false
    private var closed = false
    private var floatChecked = false

    init {
        val http = path.startsWith("http://") || path.startsWith("https://")
        val dsfDecoder: DsfDecoder?
        var ex: MediaExtractor? = null
        if (http) {
            val source = HttpSource(path)
            dsfDecoder = Dsf.openHttp(source)
            if (dsfDecoder == null) {
                ex = MediaExtractor()
                extractor = ex
                ex.setDataSource(source)
            }
        } else {
            dsfDecoder = Dsf.openLocal(path)
            if (dsfDecoder == null) {
                ex = MediaExtractor()
                extractor = ex
                ex.setDataSource(path)
            }
        }
        dsf = dsfDecoder
        if (dsfDecoder != null) {
            sampleRate = dsfDecoder.sampleRate
            channels = dsfDecoder.channels
            encoding = AudioFormat.ENCODING_PCM_16BIT
        } else {
            val ext = ex!!
            var index = -1
            var format: MediaFormat? = null
            for (i in 0 until ext.trackCount) {
                val f = ext.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("audio/")) {
                    index = i
                    format = f
                    break
                }
            }
            if (index < 0 || format == null) {
                ext.release()
                throw IllegalStateException("No audio track in $path")
            }
            ext.selectTrack(index)
            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val c = MediaCodec.createDecoderByType(mime)
            c.configure(format, null, null, 0)
            c.start()
            codec = c
        }
    }

    fun read(out: ByteArray): Int {
        val d = dsf
        if (d != null) return d.read(out)
        val c = codec ?: return -1
        val ext = extractor ?: return -1
        while (!outputDone) {
            if (!inputDone) {
                val inIndex = c.dequeueInputBuffer(TIMEOUT_US)
                if (inIndex >= 0) {
                    val buf = c.getInputBuffer(inIndex)!!
                    val size = ext.readSampleData(buf, 0)
                    if (size < 0) {
                        c.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        c.queueInputBuffer(inIndex, 0, size, ext.sampleTime, 0)
                        ext.advance()
                    }
                }
            }
            val outIndex = c.dequeueOutputBuffer(info, TIMEOUT_US)
            if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                try {
                    val outFormat = c.outputFormat
                    if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        encoding = outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        val sr = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (sr > 0) sampleRate = sr
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        val ch = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (ch > 0) channels = ch
                    }
                } catch (e: Exception) {
                }
            }
            if (outIndex >= 0) {
                val buf = c.getOutputBuffer(outIndex)!!
                buf.position(info.offset)
                buf.limit(info.offset + info.size)
                val n = info.size
                if (n > out.size) throw IllegalStateException("Decoder chunk is too big")
                if (n > 0) buf.get(out, 0, n)
                c.releaseOutputBuffer(outIndex, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                if (n > 0) {
                    if (encoding == AudioFormat.ENCODING_PCM_FLOAT && !floatChecked) {
                        val look = floatLook(out, n)
                        if (look == 0) {
                            encoding = AudioFormat.ENCODING_PCM_16BIT
                            floatChecked = true
                        } else if (look == 1) {
                            floatChecked = true
                        }
                    }
                    return n
                }
            }
        }
        return -1
    }

    private fun floatLook(buf: ByteArray, n: Int): Int {
        var nonzero = false
        var i = 0
        val limit = minOf(n, 8192) and -4
        while (i < limit) {
            val bits = (buf[i].toInt() and 0xFF) or ((buf[i + 1].toInt() and 0xFF) shl 8) or
                ((buf[i + 2].toInt() and 0xFF) shl 16) or (buf[i + 3].toInt() shl 24)
            if (bits != 0) {
                nonzero = true
                val f = java.lang.Float.intBitsToFloat(bits)
                if (f.isNaN() || f.isInfinite() || f > 4f || f < -4f) return 0
            }
            i += 4
        }
        if (!nonzero) return -1
        return 1
    }

    fun seekTo(ms: Int) {
        val d = dsf
        if (d != null) {
            d.seekTo(ms)
            return
        }
        try {
            extractor?.seekTo(ms.toLong() * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            codec?.flush()
            inputDone = false
            outputDone = false
        } catch (e: Exception) {
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        val d = dsf
        if (d != null) {
            try {
                d.close()
            } catch (e: Exception) {
            }
            return
        }
        try {
            codec?.stop()
        } catch (e: Exception) {
        }
        try {
            codec?.release()
        } catch (e: Exception) {
        }
        try {
            extractor?.release()
        } catch (e: Exception) {
        }
    }

    companion object {
        private const val TIMEOUT_US = 10_000L
    }
}
