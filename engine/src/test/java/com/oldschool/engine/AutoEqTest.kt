package com.oldschool.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoEqTest {
    private val indexSample = """
# Index
This is a list of all equalization profiles.

- [Sennheiser HD 650](./oratory1990/over-ear/Sennheiser%20HD%20650) by oratory1990
- [Sennheiser HD 650](./crinacle/GRAS%2043AG-7%20over-ear/Sennheiser%20HD%20650) by crinacle on GRAS 43AG-7
- [HD 650 (ANC Off)](./HypetheSonics/GRAS%20RA0045%20in-ear/HD%20650%20(ANC%20Off)) by HypetheSonics on GRAS RA0045
- [Audeze LCD-2](./crinacle/over-ear/Audeze%20LCD-2) by crinacle
not a list line
- [Broken link
- [No path]()
""".trimIndent()

    private val profileSample = """
Preamp: -6.1 dB
Filter 1: ON LSC Fc 105 Hz Gain 6.4 dB Q 0.70
Filter 2: ON PK Fc 8800 Hz Gain 5.1 dB Q 1.42
Filter 3: ON PK Fc 118 Hz Gain -3.1 dB Q 0.50
Filter 4: ON PK Fc 37 Hz Gain 0.7 dB Q 3.96
Filter 6: ON HSC Fc 10000 Hz Gain -2.1 dB Q 0.70
Filter 7: OFF PK Fc 200 Hz Gain 4.0 dB Q 1.00
""".trimIndent()

    @Test
    fun parsesIndexEntries() {
        val entries = AutoEq.parseIndex(indexSample)
        assertEquals(4, entries.size)
        assertEquals("Sennheiser HD 650", entries[0].name)
        assertEquals("oratory1990/over-ear/Sennheiser%20HD%20650", entries[0].path)
        assertEquals("oratory1990", entries[0].source)
        assertEquals("crinacle", entries[1].source)
        assertEquals("HypetheSonics", entries[2].source)
        assertEquals("HD 650 (ANC Off)", entries[2].name)
        assertEquals("Audeze LCD-2", entries[3].name)
        assertEquals("crinacle", entries[3].source)
    }

    @Test
    fun searchRanksNameMatchesFirst() {
        val entries = AutoEq.parseIndex(indexSample)
        val hits = AutoEq.search(entries, "hd 650")
        assertEquals(3, hits.size)
        assertTrue(hits.any { it.name == "Sennheiser HD 650" && it.source == "oratory1990" })
        assertTrue(hits.any { it.name == "HD 650 (ANC Off)" })
        val ancs = AutoEq.search(entries, "anc")
        assertEquals(1, ancs.size)
        assertEquals("HD 650 (ANC Off)", ancs[0].name)
        assertTrue(AutoEq.search(entries, "   ").isEmpty())
        assertTrue(AutoEq.search(entries, "no-such-headphone").isEmpty())
        assertEquals(1, AutoEq.search(entries, "lcd", limit = 1).size)
    }

    @Test
    fun buildsRawDownloadUrl() {
        val entries = AutoEq.parseIndex(indexSample)
        assertEquals(
            "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/oratory1990/over-ear/Sennheiser%20HD%20650/Sennheiser%20HD%20650%20ParametricEQ.txt",
            AutoEq.fileUrl(entries[0])
        )
        assertEquals(
            "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/HypetheSonics/GRAS%20RA0045%20in-ear/HD%20650%20(ANC%20Off)/HD%20650%20(ANC%20Off)%20ParametricEQ.txt",
            AutoEq.fileUrl(entries[2])
        )
    }

    @Test
    fun parsesParametricProfile() {
        val p = AutoEq.parseProfile("Sennheiser HD 650", profileSample)
        assertNotNull(p)
        p!!
        assertEquals("Sennheiser HD 650", p.name)
        assertEquals(-6.1, p.preampDb, 1e-9)
        assertEquals(5, p.bands.size)
        assertEquals(BandType.LOW_SHELF, p.bands[0].type)
        assertEquals(105.0, p.bands[0].freq, 1e-9)
        assertEquals(6.4, p.bands[0].gainDb, 1e-9)
        assertEquals(0.70, p.bands[0].q, 1e-9)
        assertEquals(BandType.PEAKING, p.bands[1].type)
        assertEquals(8800.0, p.bands[1].freq, 1e-9)
        assertEquals(5.1, p.bands[1].gainDb, 1e-9)
        assertEquals(1.42, p.bands[1].q, 1e-9)
        assertEquals(BandType.HIGH_SHELF, p.bands[4].type)
        assertEquals(10000.0, p.bands[4].freq, 1e-9)
        assertEquals(-2.1, p.bands[4].gainDb, 1e-9)
    }

    @Test
    fun profileBandsWorkInDspSettings() {
        val p = AutoEq.parseProfile("HD 650", profileSample)!!
        val settings = DspSettings(enabled = true, preampDb = p.preampDb, bands = p.bands)
        val dsp = Dsp(48000, settings)
        assertTrue(dsp.active)
    }

    @Test
    fun rejectsEmptyOrGarbageProfile() {
        assertNull(AutoEq.parseProfile("x", ""))
        assertNull(AutoEq.parseProfile("x", "hello world\nnothing here"))
        assertNull(AutoEq.parseProfile("x", "Filter 1: ON PK Fc abc Hz Gain 1 dB Q 1"))
        val preampOnly = AutoEq.parseProfile("x", "Preamp: -3.0 dB")
        assertNotNull(preampOnly)
        assertEquals(-3.0, preampOnly!!.preampDb, 1e-9)
        assertTrue(preampOnly.bands.isEmpty())
    }

    @Test
    fun searchResultReportsTotalBeyondLimit() {
        val entries = AutoEq.parseIndex(indexSample)
        val r = AutoEq.searchResult(entries, "hd 650", limit = 1)
        assertEquals(1, r.items.size)
        assertEquals(3, r.total)
        val none = AutoEq.searchResult(entries, "zzz")
        assertEquals(0, none.total)
        assertTrue(none.items.isEmpty())
    }

    @Test
    fun handlesCrlfAndDecimalFreq() {
        val text = "Preamp: -4.0 dB\r\nFilter 1: ON PK Fc 1234.5 Hz Gain -2.5 dB Q 1.0\r\n"
        val p = AutoEq.parseProfile("x", text)!!
        assertEquals(-4.0, p.preampDb, 1e-9)
        assertEquals(1, p.bands.size)
        assertEquals(1234.5, p.bands[0].freq, 1e-9)
        assertEquals(-2.5, p.bands[0].gainDb, 1e-9)
    }

    @Test
    fun skipsFilterWithMalformedGainAndDefaultsQ() {
        val text = "Filter 1: ON PK Fc 1000 Hz Gain nope dB Q 1.0\nFilter 2: ON PK Fc 1000 Hz Gain 1 dB\n"
        val p = AutoEq.parseProfile("x", text)!!
        assertEquals(1, p.bands.size)
        assertEquals(1.0, p.bands[0].gainDb, 1e-9)
        assertEquals(0.7071, p.bands[0].q, 1e-6)
    }

    @Test
    fun skipsDisabledAndUnknownFilters() {
        val text = "Preamp: -2 dB\nFilter 1: OFF PK Fc 100 Hz Gain 5 dB Q 1.0\nFilter 2: ON XYZ Fc 100 Hz Gain 5 dB Q 1.0\nFilter 3: ON HS Fc 8000 Hz Gain -2 dB Q 0.70\nFilter 4: ON PK Fc 0 Hz Gain 1 dB Q 1"
        val p = AutoEq.parseProfile("x", text)!!
        assertEquals(1, p.bands.size)
        assertEquals(BandType.HIGH_SHELF, p.bands[0].type)
        assertEquals(8000.0, p.bands[0].freq, 1e-9)
        assertFalse(p.bands.any { it.freq == 100.0 })
    }
}
