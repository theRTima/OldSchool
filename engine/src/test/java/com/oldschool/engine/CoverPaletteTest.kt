package com.oldschool.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * JVM tests for the pure colour math behind Covers.dominantOf. android.graphics is deliberately
 * absent from CoverPalette so these run without a device.
 */
class CoverPaletteTest {

    private fun argb(r: Int, g: Int, b: Int, a: Int = 0xFF): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun red(c: Int): Int = (c ushr 16) and 0xFF
    private fun green(c: Int): Int = (c ushr 8) and 0xFF
    private fun blue(c: Int): Int = c and 0xFF
    private fun alpha(c: Int): Int = (c ushr 24) and 0xFF
    private fun maxCh(c: Int): Int = maxOf(red(c), green(c), blue(c))
    private fun minCh(c: Int): Int = minOf(red(c), green(c), blue(c))
    private fun saturation(c: Int): Float = if (maxCh(c) == 0) 0f else (maxCh(c) - minCh(c)).toFloat() / maxCh(c)
    private fun value(c: Int): Float = maxCh(c) / 255f
    private fun hue(c: Int): Float {
        val r = red(c).toFloat()
        val g = green(c).toFloat()
        val b = blue(c).toFloat()
        val mx = maxOf(r, g, b)
        val mn = minOf(r, g, b)
        val d = mx - mn
        if (d == 0f) return 0f
        val h = when (mx) {
            r -> ((g - b) / d) % 6f
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        }
        return (h * 60f + 360f) % 360f
    }
    private fun luminance(c: Int): Float {
        fun lin(v: Int): Float {
            val s = v / 255f
            return if (s <= 0.03928f) s / 12.92f else ((s + 0.055f) / 1.055f).pow(2.4f)
        }
        return 0.2126f * lin(red(c)) + 0.7152f * lin(green(c)) + 0.0722f * lin(blue(c))
    }
    private fun assertChannelClose(expected: Int, actual: Int, tolerance: Int = 2) {
        assertTrue("expected $expected +/- $tolerance but was $actual", kotlin.math.abs(expected - actual) <= tolerance)
    }

    /** 48x48 cover where each (x, y) pixel is produced by [paint]. */
    private fun cover(paint: (x: Int, y: Int) -> Int): IntArray {
        val w = 48
        val h = 48
        return IntArray(w * h) { i -> paint(i % w, i / w) }
    }

    @Test
    fun saturatedPrimaryColourIsReturnedUnchanged() {
        val px = cover { _, _ -> argb(220, 40, 40) }
        val c = CoverPalette.dominantOf(px)
        assertNotNull(c)
        c!!
        assertEquals(0xFF, alpha(c))
        assertChannelClose(220, red(c))
        assertChannelClose(40, green(c))
        assertChannelClose(40, blue(c))
        // hue/saturation must not be fabricated or amplified
        assertChannelClose(0, kotlin.math.round(hue(c)).toInt(), 3)
        assertTrue("sat was ${saturation(c)}", saturation(c) in 0.75f..0.90f)
        assertTrue("value was ${value(c)}", value(c) in 0.80f..0.92f)
    }

    @Test
    fun pastelColourStaysPastel() {
        // 70% pastel pink, 30% white: the colour should win over the white margin but must not
        // be turned neon (old code forced saturation >= 0.45 and value 0.85).
        val px = cover { x, _ -> if (x < 34) argb(240, 180, 200) else argb(255, 255, 255) }
        val c = CoverPalette.dominantOf(px)
        assertNotNull(c)
        c!!
        assertChannelClose(240, red(c), 3)
        assertChannelClose(180, green(c), 3)
        assertChannelClose(200, blue(c), 3)
        assertTrue("saturation amplified to ${saturation(c)}", saturation(c) in 0.20f..0.32f)
        assertTrue("value distorted to ${value(c)}", value(c) >= 0.88f)
        assertChannelClose(340, kotlin.math.round(hue(c)).toInt(), 6)
    }

    @Test
    fun blackAndWhiteStripedCoverReturnsNeutralTone() {
        val px = cover { x, _ -> if ((x / 4) % 2 == 0) argb(0, 0, 0) else argb(255, 255, 255) }
        val c = CoverPalette.dominantOf(px)
        assertNotNull("black-and-white cover must still produce a tint", c)
        c!!
        assertEquals(0xFF, alpha(c))
        // Neutral: r ~ g ~ b, low saturation, mid value (the mean of black and white).
        val spread = maxCh(c) - minCh(c)
        assertTrue("channels not neutral: r=${red(c)} g=${green(c)} b=${blue(c)}", spread <= 6)
        assertTrue("saturation too high: ${saturation(c)}", saturation(c) <= 0.05f)
        assertTrue("expected mid grey, value=${value(c)}", value(c) in 0.40f..0.60f)
        // No red artefact from a forced hue 0.
        assertTrue("looks reddish: r=${red(c)} g=${green(c)} b=${blue(c)}", red(c) <= green(c) + 2 && red(c) <= blue(c) + 2)
    }

    @Test
    fun mostlyWhiteBlackAndWhiteCoverReturnsLightNeutral() {
        val px = cover { x, _ -> if (x < 38) argb(250, 250, 250) else argb(15, 15, 15) }
        val c = CoverPalette.dominantOf(px)
        assertNotNull(c)
        c!!
        assertTrue("channels not neutral: ${red(c)},${green(c)},${blue(c)}", maxCh(c) - minCh(c) <= 6)
        assertTrue("expected light tone, value=${value(c)}", value(c) in 0.70f..0.95f)
    }

    @Test
    fun mostlyBlackWithSmallRedAccentStaysDark() {
        val px = cover { x, y -> if (x >= 43 && y >= 43) argb(230, 30, 30) else argb(8, 8, 8) }
        val c = CoverPalette.dominantOf(px)
        assertNotNull(c)
        c!!
        // The accent must not hijack the tint, but a hint of it survives in the mean.
        assertTrue("too bright: r=${red(c)} g=${green(c)} b=${blue(c)}", maxCh(c) < 60)
        assertTrue("luminance too high: ${luminance(c)}", luminance(c) < 0.06f)
        assertTrue("accent trace lost: r=${red(c)} g=${green(c)} b=${blue(c)}", red(c) > green(c) && red(c) > blue(c))
        assertTrue("accent took over: r=${red(c)}", red(c) < 100)
    }

    @Test
    fun allTransparentPixelsReturnNull() {
        val px = IntArray(48 * 48) { i -> if (i % 2 == 0) 0x00000000 else argb(200, 40, 120, a = 0x40) }
        assertNull(CoverPalette.dominantOf(px))
    }

    @Test
    fun transparentPixelsDoNotDiluteTheColour() {
        val px = cover { x, _ -> if (x < 14) argb(30, 90, 220) else argb(0, 0, 0, a = 0) }
        val c = CoverPalette.dominantOf(px)
        assertNotNull(c)
        c!!
        assertChannelClose(30, red(c), 2)
        assertChannelClose(90, green(c), 2)
        assertChannelClose(220, blue(c), 2)
    }

    @Test
    fun darkNavyIsNotBrightenedByTheExtractor() {
        // Dark colours are returned as they are; only Theme adapts value for legibility.
        val px = cover { x, y ->
            if ((x + y) % 7 == 0) argb(20, 32, 84) else argb(14, 24, 68)
        }
        val c = CoverPalette.dominantOf(px)
        assertNotNull(c)
        c!!
        assertTrue("value was ${value(c)}", value(c) < 0.35f)
        assertChannelClose(14, red(c), 4)
        assertChannelClose(24, green(c), 4)
        assertChannelClose(68, blue(c), 4)
        assertTrue("hue drifted: ${hue(c)}", hue(c) in 215f..240f)
    }

    @Test
    fun midGreyCoverStaysMidGrey() {
        val px = cover { _, _ -> argb(128, 128, 128) }
        val c = CoverPalette.dominantOf(px)
        assertNotNull(c)
        c!!
        assertEquals(128, red(c))
        assertEquals(128, green(c))
        assertEquals(128, blue(c))
        assertChannelClose(0, kotlin.math.round(hue(c)).toInt(), 1)
    }

    @Test
    fun colourIsNotLostToALargeWhiteMarginOnAnEvenSplit() {
        // 50% white, 50% saturated blue: the mild saturation boost keeps the cover's colour.
        val px = cover { x, _ -> if (x < 24) argb(255, 255, 255) else argb(30, 90, 220) }
        val c = CoverPalette.dominantOf(px)
        assertNotNull(c)
        c!!
        assertTrue("white won over colour: r=${red(c)} g=${green(c)} b=${blue(c)}", blue(c) > red(c) + 80)
        assertChannelClose(30, red(c), 4)
        assertChannelClose(90, green(c), 4)
        assertChannelClose(220, blue(c), 4)
    }
}
