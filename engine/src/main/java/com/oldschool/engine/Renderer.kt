package com.oldschool.engine

class Renderer(val format: StreamFormat, initialDsp: DspSettings = DspSettings()) {
    val frameBytes: Int = maxOf(1, Pcm.bytesPerFrame(format.encoding, format.channels))

    @Volatile
    var dspSettings: DspSettings = initialDsp

    @Volatile
    var dspActive: Boolean = false
        private set

    @Volatile
    var nativePath: Boolean = false
        private set

    @Volatile
    var ditherEnabled: Boolean = false

    private val dither = Pcm.TpdfDither()

    init {
        require(format.sampleRate > 0) { "sample rate must be positive" }
        require(format.channels == 1 || format.channels == 2) { "channels must be 1 or 2" }
    }

    private val chain = Dsp(format.sampleRate, initialDsp)
    private val resCache = HashMap<Int, Resampler>()
    private var resampler: Resampler? = null
    private var carry = ByteArray(0)
    private var carryLen = 0
    private var joinBuf = ByteArray(0)
    private var floatIn = FloatArray(0)
    private var floatMapped = FloatArray(0)
    private var resBuf = FloatArray(0)
    private var byteOut = ByteArray(0)
    private var processedAny = false
    private var outBuf = ByteArray(0)
    private var outOff = 0
    private var outLen = 0

    fun hasPending(): Boolean = outLen > 0

    fun pendingBytes(): Int = outLen

    fun writePending(sink: Sink, maxBytes: Int = Int.MAX_VALUE): Int {
        if (outLen <= 0 || maxBytes <= 0) return 0
        var n = minOf(outLen, maxBytes)
        n -= n % frameBytes
        if (n <= 0) return 0
        val w = sink.write(outBuf, outOff, n)
        if (w > 0) {
            outOff += w
            outLen -= w
            if (outLen == 0) outOff = 0
        }
        return w
    }

    fun clearPending() {
        outOff = 0
        outLen = 0
    }

    fun beginTrack() {
        clearPending()
        carryLen = 0
        resampler?.reset()
        resampler = null
        processedAny = false
        nativePath = false
        dspActive = false
        chain.reset()
    }

    fun endTrack() {
        drainResampler()
    }

    fun reset() {
        beginTrack()
    }

    fun refreshActive() {
        chain.setSettings(dspSettings)
        dspActive = chain.isActive(format.channels)
    }

    fun processInput(src: StreamFormat, data: ByteArray, off: Int, len: Int) {
        if (len <= 0 || off < 0 || off > data.size - len) return
        val srcChannels = src.channels
        if (srcChannels <= 0 || src.sampleRate <= 0) return
        val inFrame = Pcm.bytesPerFrame(src.encoding, srcChannels)
        if (inFrame <= 0) return
        refreshActive()
        var srcBuf = data
        var srcOff = off
        var total = len
        if (carryLen > 0) {
            val joined = carryLen + len
            if (joinBuf.size < joined) joinBuf = ByteArray(joined)
            System.arraycopy(carry, 0, joinBuf, 0, carryLen)
            System.arraycopy(data, off, joinBuf, carryLen, len)
            srcBuf = joinBuf
            srcOff = 0
            total = joined
            carryLen = 0
        }
        val aligned = total - (total % inFrame)
        val rem = total - aligned
        if (rem > 0) {
            if (carry.size < inFrame) carry = ByteArray(inFrame)
            System.arraycopy(srcBuf, srcOff + aligned, carry, 0, rem)
            carryLen = rem
        }
        if (aligned <= 0) return
        val sameRate = src.sampleRate == format.sampleRate
        val sameChannels = srcChannels == format.channels
        val sameEncoding = src.encoding == format.encoding
        if (!dspActive && sameRate && sameChannels && sameEncoding && !processedAny) {
            append(srcBuf, srcOff, aligned)
            nativePath = true
            return
        }
        nativePath = false
        processedAny = true
        emitConverted(src, srcBuf, srcOff, aligned / inFrame)
    }

    fun processInput(src: StreamFormat, data: ByteArray, len: Int) {
        processInput(src, data, 0, len)
    }

    private fun emitConverted(src: StreamFormat, srcBuf: ByteArray, srcOff: Int, srcFrames: Int) {
        val srcChannels = src.channels
        val samples = srcFrames * srcChannels
        if (floatIn.size < samples) floatIn = FloatArray(samples)
        Pcm.toFloat(srcBuf, srcOff, src.encoding, floatIn, 0, samples)
        var buf = floatIn
        var frames = srcFrames
        if (srcChannels != format.channels) {
            val need = srcFrames * format.channels
            if (floatMapped.size < need) floatMapped = FloatArray(need)
            frames = Pcm.mapChannels(floatIn, srcFrames, srcChannels, floatMapped, format.channels)
            buf = floatMapped
        }
        if (src.sampleRate != format.sampleRate) {
            var rs = resampler
            if (rs == null || rs.inRate != src.sampleRate || rs.outRate != format.sampleRate || rs.channels != format.channels) {
                var cached = resCache[src.sampleRate]
                if (cached == null) {
                    cached = Resampler(src.sampleRate, format.sampleRate, format.channels)
                    resCache[src.sampleRate] = cached
                    if (resCache.size > 4) resCache.clear()
                } else {
                    cached.reset()
                }
                resampler = cached
                rs = cached
            }
            val cap = rs.maxOutFrames(frames)
            val need = cap.toLong() * format.channels
            if (need > Int.MAX_VALUE) return
            if (resBuf.size < need.toInt()) resBuf = FloatArray(need.toInt())
            frames = rs.process(buf, frames, resBuf)
            buf = resBuf
        }
        emit(buf, frames)
    }

    private fun emit(data: FloatArray, frames: Int) {
        val total = frames * format.channels
        if (total <= 0) return
        chain.setSettings(dspSettings)
        val active = chain.isActive(format.channels)
        dspActive = active
        if (active) chain.process(data, frames, format.channels)
        val bytes = total * Pcm.bytesPerSample(format.encoding)
        if (byteOut.size < bytes) byteOut = ByteArray(bytes)
        Pcm.fromFloat(data, 0, byteOut, 0, format.encoding, total, if (ditherEnabled) dither else null)
        append(byteOut, 0, bytes)
    }

    private fun drainResampler() {
        val rs = resampler ?: return
        val cap = rs.maxOutFrames(0)
        val need = cap.toLong() * format.channels
        if (need <= Int.MAX_VALUE) {
            if (resBuf.size < need.toInt()) resBuf = FloatArray(need.toInt())
            val fr = rs.flush(resBuf)
            if (fr > 0) emit(resBuf, fr)
        }
        rs.reset()
        resampler = null
    }

    private fun append(src: ByteArray, srcOff: Int, len: Int) {
        if (len <= 0) return
        if (outBuf.size - (outOff + outLen) < len) {
            if (outOff > 0) {
                System.arraycopy(outBuf, outOff, outBuf, 0, outLen)
                outOff = 0
            }
            if (outBuf.size - outLen < len) {
                var cap = maxOf(outBuf.size * 2, outLen + len)
                if (cap < 16384) cap = 16384
                val nb = ByteArray(cap)
                System.arraycopy(outBuf, 0, nb, 0, outLen)
                outBuf = nb
            }
        }
        System.arraycopy(src, srcOff, outBuf, outOff + outLen, len)
        outLen += len
    }
}
