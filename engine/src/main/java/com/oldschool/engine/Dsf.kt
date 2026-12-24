package com.oldschool.engine

import java.io.Closeable
import java.io.RandomAccessFile

/** Random-access byte source for DSF decoding (local file or HTTP). */
internal interface DsfSource : Closeable {
    /** Reads up to [size] bytes at absolute [position] into [buffer] at [offset]. Returns bytes read, < 0 at EOF. */
    fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int
}

internal class ByteArrayDsfSource(private val data: ByteArray) : DsfSource {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0 || position >= data.size) return -1
        val n = minOf(size.toLong(), data.size - position).toInt()
        if (n <= 0) return 0
        System.arraycopy(data, position.toInt(), buffer, offset, n)
        return n
    }

    override fun close() {}
}

private class FileDsfSource(private val file: RandomAccessFile) : DsfSource {
    private val length = file.length()

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size <= 0) return 0
        if (position < 0 || position >= length) return -1
        val want = minOf(size.toLong(), length - position).toInt()
        file.seek(position)
        var total = 0
        while (total < want) {
            val n = file.read(buffer, offset + total, want - total)
            if (n <= 0) break
            total += n
        }
        return if (total == 0) -1 else total
    }

    override fun close() = file.close()
}

private class HttpDsfSource(private val inner: HttpSource) : DsfSource {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int =
        inner.readAt(position, buffer, offset, size)

    override fun close() = inner.close()
}

internal object Dsf {
    fun isDsfMagic(buf: ByteArray, offset: Int = 0): Boolean {
        if (offset < 0 || offset + 4 > buf.size) return false
        return buf[offset] == 0x44.toByte() && buf[offset + 1] == 0x53.toByte() &&
            buf[offset + 2] == 0x44.toByte() && buf[offset + 3] == 0x20.toByte()
    }

    /** Opens a local path as DSF if its magic bytes match; returns null (file closed) otherwise. */
    fun openLocal(path: String): DsfDecoder? {
        val raf = try {
            RandomAccessFile(path, "r")
        } catch (e: Exception) {
            return null
        }
        try {
            if (raf.length() < 28) {
                raf.close()
                return null
            }
            val hdr = ByteArray(4)
            raf.seek(0)
            if (raf.read(hdr) != 4 || !isDsfMagic(hdr, 0)) {
                raf.close()
                return null
            }
            return DsfDecoder(FileDsfSource(raf), true)
        } catch (e: Exception) {
            try {
                raf.close()
            } catch (e2: Exception) {
            }
            throw e
        }
    }

    /** Checks [source] for DSF magic; if not DSF returns null and leaves the source open for the caller. */
    fun openHttp(source: HttpSource): DsfDecoder? {
        val hdr = ByteArray(4)
        val n = try {
            source.readAt(0, hdr, 0, 4)
        } catch (e: Exception) {
            -1
        }
        if (n != 4 || !isDsfMagic(hdr, 0)) return null
        return DsfDecoder(HttpDsfSource(source), true)
    }
}

/**
 * Raw DSF (DSD Stream File) decoder: 1-bit DSD at e.g. 2.8224 MHz -> 16-bit signed
 * little-endian PCM interleaved by channel, decimated with a 4th-order CIC
 * (cascade of four boxcar moving averages) to roughly 176.4 kHz.
 */
internal class DsfDecoder internal constructor(
    private val source: DsfSource,
    private val ownsSource: Boolean
) : Closeable {

    val sampleRate: Int
    val channels: Int
    val encoding: Int = ENCODING_PCM_16BIT

    private val samplingFrequency: Int
    private val bitsPerSample: Int
    private val lsbFirst: Boolean
    private val blockSize: Int
    private val dataStart: Long
    private val totalBytesPerChannel: Long
    private val totalGroups: Long
    private val totalBits: Long
    private val shift: Int
    private val decimation: Int
    private val ringMask: Int
    private val shift1: Int
    private val roundConst: Int

    private val groupMaxBytes: Int
    private val bufA: ByteArray
    private val bufB: ByteArray
    private val pcmOut: ByteArray
    private val ring1: Array<IntArray>
    private val ring2: Array<IntArray>
    private val ring3: Array<IntArray>
    private val ring4: Array<IntArray>
    private val sum1: IntArray
    private val sum2: IntArray
    private val sum3: IntArray
    private val sum4: IntArray
    private val lastSample: IntArray
    private val bitBytes: IntArray

    private var cur: ByteArray
    private var spare: ByteArray
    private var ringPos = 0
    private var emitCount = 0
    private var bitsDone = 0L
    private var nextGroup = 0L
    private var loadedGroup = -1L
    private var loadedBytes = 0
    private var spareGroup = -1L
    private var spareBytes = 0
    private var pcmPos = 0
    private var pcmLen = 0
    private var eof = false
    private var closed = false

    init {
        val h = parseHeader()

        channels = h.channels
        samplingFrequency = h.rate
        bitsPerSample = h.bits
        lsbFirst = h.bits == 1
        blockSize = h.blockSize
        dataStart = h.dataStart
        totalBytesPerChannel = h.dataSize / h.channels
        val bitsAvailable = totalBytesPerChannel * 8L
        totalBits = if (h.sampleCount in 1..bitsAvailable) h.sampleCount else bitsAvailable
        totalGroups = (totalBytesPerChannel + h.blockSize - 1) / h.blockSize

        // Pick a power-of-two decimation so the PCM output lands near 176400 Hz.
        var sh = 0
        while (sh < 8 && (h.rate shr (sh + 1)) >= TARGET_RATE) sh++
        if (sh < 1) sh = 1
        shift = sh
        decimation = 1 shl sh
        ringMask = decimation - 1
        shift1 = 16 - sh
        roundConst = 1 shl (sh - 1)
        sampleRate = h.rate shr sh

        groupMaxBytes = blockSize * channels
        bufA = ByteArray(groupMaxBytes)
        bufB = ByteArray(groupMaxBytes)
        val maxFrames = (blockSize * 8 + decimation - 1) / decimation + 1
        pcmOut = ByteArray(maxFrames * channels * 2)
        ring1 = Array(channels) { IntArray(decimation) }
        ring2 = Array(channels) { IntArray(decimation) }
        ring3 = Array(channels) { IntArray(decimation) }
        ring4 = Array(channels) { IntArray(decimation) }
        sum1 = IntArray(channels)
        sum2 = IntArray(channels)
        sum3 = IntArray(channels)
        sum4 = IntArray(channels)
        lastSample = IntArray(channels)
        bitBytes = IntArray(channels)
        cur = bufA
        spare = bufB
    }

    private class Header(
        val channels: Int,
        val rate: Int,
        val bits: Int,
        val sampleCount: Long,
        val blockSize: Int,
        val dataStart: Long,
        val dataSize: Long
    )

    private fun parseHeader(): Header {
        val head = ByteArray(28)
        val n = readExact(0, head, 0, 28)
        if (n < 28 || !Dsf.isDsfMagic(head, 0)) {
            throw IllegalStateException("Not a DSF file")
        }
        var dsdChunkSize = le64(head, 4)
        if (dsdChunkSize < 28) dsdChunkSize = 28
        var pos = dsdChunkSize

        var channels = 0
        var rate = 0
        var bits = 0
        var sampleCount = 0L
        var blockSize = 0
        var dataStart = -1L
        var dataSize = -1L
        var fmtFound = false

        val chunkHdr = ByteArray(12)
        var guard = 0
        while (guard++ < 64 && dataStart < 0) {
            if (readExact(pos, chunkHdr, 0, 12) < 12) break
            val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
            val size = le64(chunkHdr, 4)
            if (size < 12) break
            if (id == "fmt ") {
                val payloadLen = minOf(size - 12, 64L).toInt()
                val p = ByteArray(payloadLen)
                readExact(pos + 12, p, 0, payloadLen)
                if (payloadLen >= 36) {
                    val formatId = le32(p, 4)
                    if (formatId != 0) {
                        throw IllegalStateException("Unsupported DSF format id $formatId")
                    }
                    channels = le32(p, 12)
                    rate = le32(p, 16)
                    bits = le32(p, 20)
                    sampleCount = le64(p, 24)
                    blockSize = le32(p, 32)
                    fmtFound = true
                }
            } else if (id == "data") {
                dataStart = pos + 12
                dataSize = size - 12
            }
            pos += size
        }

        if (!fmtFound || dataStart < 0 || dataSize <= 0) {
            throw IllegalStateException("Incomplete DSF header")
        }
        if (channels !in 1..8) throw IllegalStateException("Unsupported DSF channels: $channels")
        if (rate <= 0) throw IllegalStateException("Invalid DSF sample rate: $rate")
        if (bits != 1 && bits != 8) throw IllegalStateException("Unsupported DSF bits per sample: $bits")
        if (blockSize <= 0) blockSize = 4096
        if (blockSize > (1 shl 20)) throw IllegalStateException("Unsupported DSF block size: $blockSize")
        return Header(channels, rate, bits, sampleCount, blockSize, dataStart, dataSize)
    }

    private fun readExact(position: Long, buf: ByteArray, offset: Int, size: Int): Int {
        var total = 0
        while (total < size) {
            val n = try {
                source.readAt(position + total, buf, offset + total, size - total)
            } catch (e: Exception) {
                -1
            }
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun readGroupInto(g: Long, buf: ByteArray): Int {
        val chanOffset = g * blockSize
        if (chanOffset >= totalBytesPerChannel) return 0
        val perChan = minOf(blockSize.toLong(), totalBytesPerChannel - chanOffset).toInt()
        val base = dataStart + g * groupMaxBytes
        if (perChan == blockSize) {
            val n = readExact(base, buf, 0, groupMaxBytes)
            if (n >= groupMaxBytes) return blockSize
        }
        var avail = perChan
        for (c in 0 until channels) {
            val n = readExact(base + c.toLong() * blockSize, buf, c * blockSize, perChan)
            if (n < avail) avail = n
        }
        return avail
    }

    fun read(out: ByteArray): Int {
        if (closed) return -1
        if (out.isEmpty()) return 0
        val frame = channels * 2
        val maxBytes = out.size - (out.size % frame)
        if (maxBytes <= 0) return 0
        var written = 0
        while (written < maxBytes) {
            if (pcmPos >= pcmLen) {
                if (!decodeNextPcm()) break
            }
            val n = minOf(pcmLen - pcmPos, maxBytes - written)
            System.arraycopy(pcmOut, pcmPos, out, written, n)
            pcmPos += n
            written += n
        }
        return if (written > 0) written else -1
    }

    private fun decodeNextPcm(): Boolean {
        if (eof || closed) return false
        if (bitsDone >= totalBits || nextGroup >= totalGroups) {
            eof = true
            return false
        }
        val g = nextGroup
        if (loadedGroup != g) {
            loadedBytes = readGroupInto(g, cur)
            loadedGroup = g
        }
        val ng = g + 1
        if (ng < totalGroups) {
            if (spareGroup != ng) {
                spareBytes = readGroupInto(ng, spare)
                spareGroup = ng
            }
        } else {
            spareGroup = -1
            spareBytes = 0
        }
        if (loadedBytes <= 0) {
            eof = true
            return false
        }
        decodeGroup(cur, loadedBytes)
        nextGroup = ng
        val tBuf = cur
        cur = spare
        spare = tBuf
        val tBytes = loadedBytes
        loadedBytes = spareBytes
        spareBytes = tBytes
        val tGroup = loadedGroup
        loadedGroup = spareGroup
        spareGroup = tGroup
        return pcmLen > 0
    }

    private fun decodeGroup(buf: ByteArray, bytesPerChannel: Int) {
        val availBits = bytesPerChannel.toLong() * 8L
        val bits = minOf(availBits, totalBits - bitsDone).toInt()
        if (bits <= 0) {
            bitsDone = totalBits
            pcmPos = 0
            pcmLen = 0
            return
        }
        val stride = blockSize
        val ch = channels
        val rMask = ringMask
        val sh = shift
        val sh1 = shift1
        val rnd = roundConst
        val lsb = lsbFirst
        val dec = decimation
        var outPos = 0
        var bitIndex = 0
        var byteIdx = 0
        while (bitIndex < bits) {
            val bitsThisByte = if (bits - bitIndex >= 8) 8 else bits - bitIndex
            var c = 0
            while (c < ch) {
                bitBytes[c] = buf[c * stride + byteIdx].toInt() and 0xFF
                c++
            }
            var k = 0
            while (k < bitsThisByte) {
                val bitPos = if (lsb) k else 7 - k
                val idx = ringPos
                c = 0
                while (c < ch) {
                    val raw = (bitBytes[c] ushr bitPos) and 1
                    val x = if (raw != 0) 1 else -1
                    val r1 = ring1[c]
                    val old1 = r1[idx]
                    r1[idx] = x
                    val s1 = sum1[c] + x - old1
                    sum1[c] = s1
                    val v1 = s1 shl sh1
                    val r2 = ring2[c]
                    val old2 = r2[idx]
                    r2[idx] = v1
                    val s2 = sum2[c] + v1 - old2
                    sum2[c] = s2
                    val v2 = (s2 + rnd) shr sh
                    val r3 = ring3[c]
                    val old3 = r3[idx]
                    r3[idx] = v2
                    val s3 = sum3[c] + v2 - old3
                    sum3[c] = s3
                    val v3 = (s3 + rnd) shr sh
                    val r4 = ring4[c]
                    val old4 = r4[idx]
                    r4[idx] = v3
                    val s4 = sum4[c] + v3 - old4
                    sum4[c] = s4
                    val v4 = (s4 + rnd) shr sh
                    var p = v4 shr 1
                    if (p > 32767) p = 32767
                    else if (p < -32768) p = -32768
                    lastSample[c] = p
                    c++
                }
                ringPos = (idx + 1) and rMask
                emitCount++
                if (emitCount == dec) {
                    emitCount = 0
                    c = 0
                    while (c < ch) {
                        val p = lastSample[c]
                        pcmOut[outPos] = (p and 0xFF).toByte()
                        pcmOut[outPos + 1] = ((p shr 8) and 0xFF).toByte()
                        outPos += 2
                        c++
                    }
                }
                k++
            }
            bitIndex += bitsThisByte
            byteIdx++
        }
        bitsDone += bits
        pcmPos = 0
        pcmLen = outPos
    }

    fun seekTo(ms: Int) {
        if (closed) return
        val targetMs = if (ms < 0) 0L else ms.toLong()
        val targetBit = targetMs * samplingFrequency / 1000L
        val bitsPerBlock = blockSize.toLong() * 8L
        var g = targetBit / bitsPerBlock
        if (g > totalGroups) g = totalGroups
        for (c in 0 until channels) {
            sum1[c] = 0
            sum2[c] = 0
            sum3[c] = 0
            sum4[c] = 0
            lastSample[c] = 0
            ring1[c].fill(0)
            ring2[c].fill(0)
            ring3[c].fill(0)
            ring4[c].fill(0)
        }
        ringPos = 0
        emitCount = 0
        nextGroup = g
        bitsDone = g * bitsPerBlock
        loadedGroup = -1
        loadedBytes = 0
        spareGroup = -1
        spareBytes = 0
        cur = bufA
        spare = bufB
        pcmPos = 0
        pcmLen = 0
        eof = g >= totalGroups
    }

    override fun close() {
        if (closed) return
        closed = true
        if (ownsSource) {
            try {
                source.close()
            } catch (e: Exception) {
            }
        }
    }

    companion object {
        private const val ENCODING_PCM_16BIT = 2 // AudioFormat.ENCODING_PCM_16BIT
        private const val TARGET_RATE = 176400

        internal fun fromBytes(bytes: ByteArray): DsfDecoder =
            DsfDecoder(ByteArrayDsfSource(bytes), true)

        private fun le32(b: ByteArray, o: Int): Int =
            (b[o].toInt() and 0xFF) or
                ((b[o + 1].toInt() and 0xFF) shl 8) or
                ((b[o + 2].toInt() and 0xFF) shl 16) or
                ((b[o + 3].toInt() and 0xFF) shl 24)

        private fun le64(b: ByteArray, o: Int): Long =
            (le32(b, o).toLong() and 0xFFFFFFFFL) or (le32(b, o + 4).toLong() shl 32)
    }
}
