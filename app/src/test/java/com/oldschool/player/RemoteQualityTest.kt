package com.oldschool.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteQualityTest {
    private val client = Subsonic(Server("Home", "http://box:4533", "user", "secret"))

    @Test
    fun streamUrlNativeIsRaw() {
        val url = client.streamUrl("s1", QUALITY_NATIVE)
        assertTrue(url.contains("/rest/stream.view"))
        assertTrue(url.contains("id=s1"))
        assertTrue(url.contains("format=raw"))
        assertTrue(!url.contains("maxBitRate="))
    }

    @Test
    fun streamUrlMidIs192() {
        val url = client.streamUrl("s1", QUALITY_MID)
        assertTrue(url.contains("format=mp3"))
        assertTrue(url.contains("maxBitRate=192"))
    }

    @Test
    fun streamUrlFastIs96() {
        val url = client.streamUrl("s1", QUALITY_FAST)
        assertTrue(url.contains("format=mp3"))
        assertTrue(url.contains("maxBitRate=96"))
    }

    @Test
    fun withStreamQualityRewritesSubsonicUrl() {
        val raw = client.streamUrl("s7", QUALITY_NATIVE)
        val mid = withStreamQuality(raw, QUALITY_MID)
        assertTrue(mid.contains("format=mp3"))
        assertTrue(mid.contains("maxBitRate=192"))
        assertTrue(!mid.contains("format=raw"))
        assertTrue(mid.contains("id=s7"))
        assertEquals(raw, withStreamQuality(mid, QUALITY_NATIVE))
        val fast = withStreamQuality(mid, QUALITY_FAST)
        assertTrue(fast.contains("maxBitRate=96"))
        assertTrue(!fast.contains("maxBitRate=192"))
    }

    @Test
    fun withStreamQualityLeavesOtherUrlsAlone() {
        val mpd = "http://box:6600/stream/song.flac"
        assertEquals(mpd, withStreamQuality(mpd, QUALITY_MID))
        val local = "/sdcard/Music/a.flac"
        assertEquals(local, withStreamQuality(local, QUALITY_FAST))
    }

    @Test
    fun downloadExtFollowsQuality() {
        assertEquals("flac", downloadExt("FLAC", QUALITY_NATIVE))
        assertEquals("mp3", downloadExt("mp3", QUALITY_NATIVE))
        assertEquals("flac", downloadExt("", QUALITY_NATIVE))
        assertEquals("mp3", downloadExt("flac", QUALITY_MID))
        assertEquals("mp3", downloadExt("ogg", QUALITY_FAST))
    }
}
