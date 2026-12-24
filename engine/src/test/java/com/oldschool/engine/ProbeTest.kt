package com.oldschool.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class ProbeTest {

    private fun flac(bits: Int): ByteArray {
        val b = ByteArray(64)
        "fLaC".toByteArray().copyInto(b, 0)
        b[4] = 0x80.toByte()
        b[5] = 0
        b[6] = 0
        b[7] = 0x22
        val rate = 44100
        val bpsMinus1 = bits - 1
        b[18] = ((rate ushr 12) and 0xFF).toByte()
        b[19] = ((rate ushr 4) and 0xFF).toByte()
        b[20] = (((rate and 0x0F) shl 4) or ((bpsMinus1 ushr 4) and 0x01)).toByte()
        b[21] = (((bpsMinus1 and 0x0F) shl 4)).toByte()
        return b
    }

    private fun wav(bits: Int): ByteArray {
        val b = ByteArray(64)
        "RIFF".toByteArray().copyInto(b, 0)
        b[4] = 0x24
        "WAVE".toByteArray().copyInto(b, 8)
        "fmt ".toByteArray().copyInto(b, 12)
        b[16] = 16
        b[20] = 1
        b[22] = 2
        b[24] = 0x44
        b[25] = 0xAC.toByte()
        b[34] = (bits and 0xFF).toByte()
        b[35] = ((bits shr 8) and 0xFF).toByte()
        return b
    }

    private fun probe(bytes: ByteArray): Int {
        val f = File.createTempFile("probe", ".bin")
        try {
            f.writeBytes(bytes)
            return Probe.bits(f.absolutePath)
        } finally {
            f.delete()
        }
    }

    @Test
    fun flac16() {
        assertEquals(16, probe(flac(16)))
    }

    @Test
    fun flac24() {
        assertEquals(24, probe(flac(24)))
    }

    @Test
    fun wav16() {
        assertEquals(16, probe(wav(16)))
    }

    @Test
    fun wav24() {
        assertEquals(24, probe(wav(24)))
    }

    @Test
    fun unknownFileZero() {
        assertEquals(0, probe(ByteArray(64)))
    }

    @Test
    fun missingFileZero() {
        assertEquals(0, Probe.bits("/no/such/file.flac"))
    }
}
