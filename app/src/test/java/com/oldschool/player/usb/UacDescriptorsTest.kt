package com.oldschool.player.usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UacDescriptorsTest {

    private fun bytes(vararg parts: IntArray): ByteArray {
        var size = 0
        for (p in parts) size += p.size
        val out = ByteArray(size)
        var o = 0
        for (p in parts) {
            for (v in p) {
                out[o++] = v.toByte()
            }
        }
        return out
    }

    private fun uac1(): ByteArray = bytes(
        // AC interface alt 0
        intArrayOf(0x09, 0x04, 0x00, 0x00, 0x00, 0x01, 0x01, 0x00, 0x00),
        // AC header
        intArrayOf(0x09, 0x24, 0x01, 0x00, 0x01, 0x2D, 0x00, 0x01, 0x01),
        // Input terminal: streaming, 2 channels
        intArrayOf(0x0C, 0x24, 0x02, 0x01, 0x01, 0x01, 0x00, 0x02, 0x00, 0x00, 0x00, 0x00),
        // Feature unit id 5, source 1, ctlSize 1, master mute+volume
        intArrayOf(0x09, 0x24, 0x06, 0x05, 0x01, 0x01, 0x03, 0x00, 0x00),
        // Output terminal
        intArrayOf(0x09, 0x24, 0x03, 0x02, 0x01, 0x01, 0x00, 0x00, 0x00),
        // AS interface alt 0
        intArrayOf(0x09, 0x04, 0x01, 0x00, 0x00, 0x01, 0x02, 0x00, 0x00),
        // AS interface alt 1
        intArrayOf(0x09, 0x04, 0x01, 0x01, 0x01, 0x01, 0x02, 0x00, 0x00),
        // AS general
        intArrayOf(0x07, 0x24, 0x01, 0x01, 0x00, 0x01, 0x00),
        // Format type I: 2 ch, 2 byte subslot, 16 bit, one rate 48000
        intArrayOf(0x0B, 0x24, 0x02, 0x01, 0x02, 0x02, 0x10, 0x01, 0x80, 0xBB, 0x00),
        // OUT iso async endpoint 1, 512 bytes
        intArrayOf(0x09, 0x05, 0x01, 0x09, 0x00, 0x02, 0x01, 0x00, 0x00),
        // CS endpoint with sampling frequency control
        intArrayOf(0x07, 0x25, 0x01, 0x01, 0x00, 0x01, 0x00)
    )

    private fun uac2(): ByteArray = bytes(
        // AC interface alt 0, protocol 0x20
        intArrayOf(0x09, 0x04, 0x00, 0x00, 0x00, 0x01, 0x01, 0x20, 0x00),
        // AC header bcdADC 0x0200
        intArrayOf(0x09, 0x24, 0x01, 0x00, 0x02, 0x08, 0x00, 0x00, 0x00),
        // Clock source id 3, writable frequency
        intArrayOf(0x08, 0x24, 0x0A, 0x03, 0x03, 0x07, 0x00, 0x00),
        // Input terminal id 1, USB streaming, clock 3, 2 channels
        intArrayOf(0x11, 0x24, 0x02, 0x01, 0x01, 0x01, 0x00, 0x03, 0x02, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00),
        // Feature unit id 2, source 1, master mute+volume, ch1, ch2, iFeature (bLength 18)
        intArrayOf(
            0x12, 0x24, 0x06, 0x02, 0x01,
            0x03, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
            0x00
        ),
        // AS interface alt 0
        intArrayOf(0x09, 0x04, 0x01, 0x00, 0x00, 0x01, 0x02, 0x20, 0x00),
        // AS interface alt 1
        intArrayOf(0x09, 0x04, 0x01, 0x01, 0x02, 0x01, 0x02, 0x20, 0x00),
        // AS general: terminal link 1, format type I, PCM
        intArrayOf(0x10, 0x24, 0x01, 0x01, 0x00, 0x01, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00),
        // Format type I: 4 byte subslot, 24 bit, one rate 44100
        intArrayOf(0x0B, 0x24, 0x02, 0x01, 0x04, 0x18, 0x01, 0x44, 0xAC, 0x00, 0x00),
        // OUT iso async endpoint 1, 512 bytes
        intArrayOf(0x07, 0x05, 0x01, 0x05, 0x00, 0x02, 0x01),
        // IN feedback endpoint 0x82
        intArrayOf(0x07, 0x05, 0x82, 0x11, 0x03, 0x00, 0x04)
    )

    @Test
    fun parsesUac1Speaker() {
        val c = UacDescriptors.parse(uac1())
        assertNotNull(c)
        c!!
        assertEquals(1, c.version)
        assertEquals(0, c.acInterface)
        assertEquals(1, c.asInterface)
        assertEquals(1, c.formats.size)
        val f = c.formats[0]
        assertEquals(1, f.altSetting)
        assertEquals(2, f.channels)
        assertEquals(16, f.bitDepth)
        assertEquals(2, f.subslotBytes)
        assertEquals(listOf(48000), f.rates)
        assertEquals(1, f.endpointAddress)
        assertEquals(512, f.maxPacketSize)
        assertEquals(2, f.syncType)
        assertEquals(-1, f.feedbackAddress)
        assertTrue(f.samplingFreqControl)
        val fu = c.featureUnit
        assertNotNull(fu)
        assertEquals(5, fu!!.id)
        assertEquals(2, fu.channels)
        assertTrue(fu.volume)
        assertTrue(fu.mute)
        assertNotNull(c.supports(48000, 16, 2))
        assertNull(c.supports(96000, 16, 2))
        assertNull(c.supports(48000, 16, 1))
    }

    @Test
    fun parsesUac2Headset24Bit() {
        val c = UacDescriptors.parse(uac2())
        assertNotNull(c)
        c!!
        assertEquals(2, c.version)
        assertEquals(0, c.acInterface)
        assertEquals(1, c.asInterface)
        assertEquals(1, c.formats.size)
        val f = c.formats[0]
        assertEquals(1, f.altSetting)
        assertEquals(2, f.channels)
        assertEquals(24, f.bitDepth)
        assertEquals(4, f.subslotBytes)
        assertEquals(listOf(44100), f.rates)
        assertEquals(1, f.endpointAddress)
        assertEquals(512, f.maxPacketSize)
        assertEquals(1, f.syncType)
        assertEquals(0x82, f.feedbackAddress)
        assertEquals(3, c.clockSourceId)
        assertTrue(c.clockSourceWritable)
        val fu = c.featureUnit
        assertNotNull(fu)
        assertEquals(2, fu!!.id)
        assertEquals(2, fu.channels)
        assertTrue(fu.volume)
        assertTrue(fu.mute)
        assertNotNull(c.supports(44100, 24, 2))
        assertNotNull(c.supports(44100, 16, 2))
        assertNull(c.supports(48000, 24, 2))
    }

    @Test
    fun rejectsEmptyOrGarbage() {
        assertNull(UacDescriptors.parse(ByteArray(0)))
        assertNull(UacDescriptors.parse(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9)))
        assertNull(UacDescriptors.parse(ByteArray(64) { 0x55 }))
        val truncated = uac1().copyOfRange(0, 20)
        val c = UacDescriptors.parse(truncated)
        assertTrue(c == null || c.formats.isEmpty())
    }

    @Test
    fun featureUnitWithoutVolume() {
        val raw = bytes(
            intArrayOf(0x09, 0x04, 0x00, 0x00, 0x00, 0x01, 0x01, 0x00, 0x00),
            intArrayOf(0x09, 0x24, 0x01, 0x00, 0x01, 0x2D, 0x00, 0x01, 0x01),
            intArrayOf(0x09, 0x24, 0x06, 0x05, 0x01, 0x01, 0x01, 0x00, 0x00)
        )
        val c = UacDescriptors.parse(raw)
        assertNotNull(c)
        val fu = c!!.featureUnit
        assertNotNull(fu)
        assertTrue(fu!!.mute)
        assertFalse(fu.volume)
    }
}
