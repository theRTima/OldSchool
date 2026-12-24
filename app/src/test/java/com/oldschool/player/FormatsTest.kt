package com.oldschool.player

import com.oldschool.engine.AudioFile
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatsTest {

    private fun af(path: String, mime: String) =
        AudioFile(1L, path, "t", "a", "al", 1L, 1000L, mime = mime)

    @Test
    fun duration() {
        assertEquals("0:08", formatDuration(8000))
        assertEquals("1:05", formatDuration(65000))
        assertEquals("10:00", formatDuration(600000))
    }

    @Test
    fun size() {
        assertEquals("512 KB", formatSize(512 * 1024))
        assertEquals("1.0 MB", formatSize(1024 * 1024))
        assertEquals("10.2 MB", formatSize((10.2 * 1048576).toLong()))
    }

    @Test
    fun rate() {
        assertEquals("44.1 kHz", formatRate(44100))
        assertEquals("48 kHz", formatRate(48000))
        assertEquals("96 kHz", formatRate(96000))
        assertEquals("88.2 kHz", formatRate(88200))
        assertEquals("192 kHz", formatRate(192000))
    }

    @Test
    fun outputLabels() {
        assertEquals("Speaker", outputLabel(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, ""))
        assertEquals("USB DAC", outputLabel(android.media.AudioDeviceInfo.TYPE_USB_DEVICE, ""))
        assertEquals("USB DAC · Xiaomi USB-C", outputLabel(android.media.AudioDeviceInfo.TYPE_USB_HEADSET, "Xiaomi USB-C"))
        assertEquals("Headphones · WH-1000", outputLabel(android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, "WH-1000"))
        assertEquals("Bluetooth · Buds", outputLabel(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Buds"))
        assertEquals("", outputLabel(-1, ""))
        assertEquals("Unknown thing", outputLabel(-1, "Unknown thing"))
    }

    @Test
    fun names() {
        assertEquals("FLAC", formatName(af("/m/a.flac", "audio/flac")))
        assertEquals("MP3", formatName(af("/m/a.mp3", "audio/mpeg")))
        assertEquals("M4A", formatName(af("/m/a.m4a", "audio/mp4")))
        assertEquals("OGG", formatName(af("/m/a.ogg", "audio/ogg")))
        assertEquals("WAV", formatName(af("/m/a.wav", "audio/wav")))
        assertEquals("OPUS", formatName(af("/m/a.opus", "")))
        assertEquals("AIFF", formatName(af("/m/a.aiff", "")))
    }
}
