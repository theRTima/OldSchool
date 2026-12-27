package com.oldschool.player

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlin.math.pow

data class Accent(val name: String, val color: Long, val on: Long)

object Theme {
    const val DARK = 0
    const val AMOLED = 1
    const val LIGHT = 2

    val modeNames = listOf("Dark", "AMOLED", "Light")

    val accents = listOf(
        Accent("Orange", 0xFFF29B1D, 0xFF1B1B1B),
        Accent("Blue", 0xFF5B9DFF, 0xFF0E1B2E),
        Accent("Green", 0xFF5BCB8A, 0xFF0E2418),
        Accent("Violet", 0xFFB08BFF, 0xFF1A1230),
        Accent("Pink", 0xFFF26B9B, 0xFF2B0F1A),
        Accent("Cyan", 0xFF4FC3D9, 0xFF0E2229)
    )

    val CUSTOM = accents.size
    var mode by mutableStateOf(DARK)
    var accent by mutableStateOf(0)
    var customAccent by mutableStateOf(0xFF4FC3D9.toInt())

    fun scheme(): ColorScheme = scheme(mode, accent)

    /**
     * Builds a Material scheme from a cover's dominant colour without inventing a hue.
     *
     * Coloured covers keep the extracted hue and (roughly) saturation; only value is adapted so
     * the primary/secondary stay legible against the mode's background (targeted by relative
     * luminance, so saturated blues can still brighten while bright yellows are toned down).
     * Neutral (black-and-white / grey) covers produce a monochrome scheme: near-black grey
     * backgrounds with a light grey primary in dark modes, and a light grey background with a
     * dark grey primary in light mode, tinted only by the cover's own faint chroma.
     * onPrimary/onSecondary are whichever of white or ink has the higher contrast.
     */
    fun coverScheme(dominant: Int): ColorScheme {
        val r = android.graphics.Color.red(dominant)
        val g = android.graphics.Color.green(dominant)
        val b = android.graphics.Color.blue(dominant)
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(dominant, hsv)
        val hue = hsv[0]
        val sat = hsv[1]
        val lum = luminance(dominant)
        // A near-black with a hint of red has HSV saturation 1.0 yet reads as black; judge
        // "is this cover colourful?" by absolute chroma instead.
        val chroma = (maxOf(r, g, b) - minOf(r, g, b)) / 255f
        return if (chroma < NEUTRAL_CHROMA) neutralScheme(hue, sat, lum) else chromaticScheme(hue, sat)
    }

    private const val NEUTRAL_CHROMA = 0.12f
    private const val INK = 0xFF14161A.toInt()
    private const val PAPER = 0xFFFFFFFF.toInt()

    private fun chromaticScheme(h: Float, s: Float): ColorScheme {
        val primarySat = s.coerceIn(0.15f, 0.80f)
        val secondarySat = (s * 0.58f).coerceIn(0.10f, 0.50f)
        val surfaceSat = (s * 0.45f).coerceAtMost(0.16f)
        return when (mode) {
            LIGHT -> {
                val primary = atLuminance(h, primarySat, 0.14f, 0.22f, 0.86f)
                val secondary = atLuminance(h, secondarySat, 0.16f, 0.24f, 0.84f)
                lightColorScheme(
                    primary = Color(primary),
                    onPrimary = readableOn(primary),
                    secondary = Color(secondary),
                    onSecondary = readableOn(secondary),
                    background = Color(hsvColor(h, surfaceSat * 0.35f, 0.985f)),
                    onBackground = Color(hsvColor(h, surfaceSat * 0.8f, 0.10f)),
                    surface = Color(hsvColor(h, surfaceSat * 0.25f, 1.0f)),
                    onSurface = Color(hsvColor(h, surfaceSat * 0.8f, 0.10f)),
                    surfaceVariant = Color(hsvColor(h, surfaceSat * 0.8f, 0.93f)),
                    onSurfaceVariant = Color(hsvColor(h, surfaceSat, 0.36f))
                )
            }
            AMOLED -> {
                val (primary, onPrimary) = darkPrimary(h, primarySat)
                val secondary = atLuminance(h, secondarySat, 0.36f, 0.40f, 0.88f)
                amoledScheme(
                    primary = Color(primary),
                    onPrimary = onPrimary,
                    secondary = Color(secondary),
                    onSecondary = readableOn(secondary),
                    surface = Color(hsvColor(h, surfaceSat * 0.45f, 0.05f)),
                    surfaceVariant = Color(hsvColor(h, surfaceSat * 0.75f, 0.10f)),
                    onBackground = Color(hsvColor(h, surfaceSat * 0.45f, 0.93f)),
                    onSurface = Color(hsvColor(h, surfaceSat * 0.45f, 0.93f)),
                    onSurfaceVariant = Color(hsvColor(h, surfaceSat * 0.55f, 0.68f))
                )
            }
            else -> {
                val (primary, onPrimary) = darkPrimary(h, primarySat)
                val secondary = atLuminance(h, secondarySat, 0.38f, 0.40f, 0.88f)
                darkColorScheme(
                    primary = Color(primary),
                    onPrimary = onPrimary,
                    secondary = Color(secondary),
                    onSecondary = readableOn(secondary),
                    background = Color(hsvColor(h, surfaceSat * 0.40f, 0.065f)),
                    onBackground = Color(hsvColor(h, surfaceSat * 0.45f, 0.93f)),
                    surface = Color(hsvColor(h, surfaceSat * 0.55f, 0.095f)),
                    onSurface = Color(hsvColor(h, surfaceSat * 0.45f, 0.93f)),
                    surfaceVariant = Color(hsvColor(h, surfaceSat * 0.85f, 0.145f)),
                    onSurfaceVariant = Color(hsvColor(h, surfaceSat * 0.60f, 0.68f))
                )
            }
        }
    }

    private fun neutralScheme(h: Float, s: Float, lum: Float): ColorScheme {
        val tint = s.coerceAtMost(0.12f)
        val primarySat = tint * 0.7f
        return when (mode) {
            LIGHT -> {
                // Darker primary for lighter artwork, but never so dark it vanishes on light grey.
                val primary = hsvColor(h, primarySat, 0.36f - 0.16f * lum)
                val secondary = hsvColor(h, primarySat, 0.42f)
                lightColorScheme(
                    primary = Color(primary),
                    onPrimary = readableOn(primary),
                    secondary = Color(secondary),
                    onSecondary = readableOn(secondary),
                    background = Color(hsvColor(h, tint * 0.35f, 0.975f)),
                    onBackground = Color(hsvColor(h, tint * 0.5f, 0.10f)),
                    surface = Color(hsvColor(h, tint * 0.25f, 1.0f)),
                    onSurface = Color(hsvColor(h, tint * 0.5f, 0.10f)),
                    surfaceVariant = Color(hsvColor(h, tint * 0.7f, 0.92f)),
                    onSurfaceVariant = Color(hsvColor(h, tint * 0.8f, 0.38f))
                )
            }
            AMOLED -> {
                val primary = hsvColor(h, primarySat, 0.80f + 0.14f * lum)
                val secondary = hsvColor(h, primarySat, 0.58f + 0.10f * lum)
                amoledScheme(
                    primary = Color(primary),
                    onPrimary = readableOn(primary),
                    secondary = Color(secondary),
                    onSecondary = readableOn(secondary),
                    surface = Color(hsvColor(h, tint * 0.45f, 0.05f)),
                    surfaceVariant = Color(hsvColor(h, tint * 0.7f, 0.10f)),
                    onBackground = Color(hsvColor(h, tint * 0.4f, 0.93f)),
                    onSurface = Color(hsvColor(h, tint * 0.4f, 0.93f)),
                    onSurfaceVariant = Color(hsvColor(h, tint * 0.55f, 0.68f))
                )
            }
            else -> {
                val primary = hsvColor(h, primarySat, 0.80f + 0.14f * lum)
                val secondary = hsvColor(h, primarySat, 0.58f + 0.10f * lum)
                darkColorScheme(
                    primary = Color(primary),
                    onPrimary = readableOn(primary),
                    secondary = Color(secondary),
                    onSecondary = readableOn(secondary),
                    background = Color(hsvColor(h, tint * 0.4f, 0.065f)),
                    onBackground = Color(hsvColor(h, tint * 0.4f, 0.93f)),
                    surface = Color(hsvColor(h, tint * 0.55f, 0.095f)),
                    onSurface = Color(hsvColor(h, tint * 0.4f, 0.93f)),
                    surfaceVariant = Color(hsvColor(h, tint * 0.85f, 0.145f)),
                    onSurfaceVariant = Color(hsvColor(h, tint * 0.55f, 0.68f))
                )
            }
        }
    }

    private fun hsvColor(h: Float, s: Float, v: Float): Int =
        android.graphics.Color.HSVToColor(
            floatArrayOf(h, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
        )

    /** Relative luminance (WCAG) of an opaque ARGB colour. */
    private fun luminance(color: Int): Float {
        val r = channel(android.graphics.Color.red(color))
        val g = channel(android.graphics.Color.green(color))
        val b = channel(android.graphics.Color.blue(color))
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    private fun channel(c: Int): Float {
        val s = c / 255f
        return if (s <= 0.03928f) s / 12.92f else ((s + 0.055f) / 1.055f).pow(2.4f)
    }

    private fun contrastRatio(a: Int, b: Int): Float {
        val la = luminance(a) + 0.05f
        val lb = luminance(b) + 0.05f
        return if (la > lb) la / lb else lb / la
    }

    private fun readableOn(background: Int): Color =
        Color(if (contrastRatio(background, PAPER) >= contrastRatio(background, INK)) PAPER else INK)

    /**
     * Dark-mode primary: same hue/saturation raised to a legible luminance. If neither white nor
     * ink text clears 4.5:1 against it (e.g. a bright red), the value is nudged toward the white
     * side until it does.
     */
    private fun darkPrimary(h: Float, s: Float): Pair<Int, Color> {
        var primary = atLuminance(h, s, 0.28f, 0.40f, 0.90f)
        val best = maxOf(contrastRatio(primary, PAPER), contrastRatio(primary, INK))
        if (best < 4.5f) primary = atLuminance(h, s, 0.17f, 0.30f, 0.88f)
        return primary to readableOn(primary)
    }

    /**
     * Finds the HSV value (within [minV, maxV], same hue/saturation) whose relative luminance is
     * as close as possible to [target]; falls back to the brightest/darkest allowed value when the
     * target is unreachable for that hue/saturation.
     */
    private fun atLuminance(h: Float, s: Float, target: Float, minV: Float, maxV: Float): Int {
        if (luminance(hsvColor(h, s, maxV)) <= target) return hsvColor(h, s, maxV)
        if (luminance(hsvColor(h, s, minV)) >= target) return hsvColor(h, s, minV)
        var lo = minV
        var hi = maxV
        repeat(14) {
            val mid = (lo + hi) / 2f
            if (luminance(hsvColor(h, s, mid)) < target) lo = mid else hi = mid
        }
        return hsvColor(h, s, (lo + hi) / 2f)
    }

    fun readableOnColor(argb: Int): Color = readableOn(argb)

    private fun amoledScheme(
        primary: Color,
        onPrimary: Color,
        secondary: Color,
        onSecondary: Color,
        surface: Color,
        surfaceVariant: Color,
        onBackground: Color,
        onSurface: Color,
        onSurfaceVariant: Color
    ): ColorScheme = darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        secondary = secondary,
        onSecondary = onSecondary,
        background = Color(0xFF000000),
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = Color(0xFF000000),
        inversePrimary = primary,
        inverseSurface = Color(0xFFF2F2F2),
        inverseOnSurface = Color(0xFF14161A),
        outline = Color(0xFF3F434C),
        outlineVariant = Color(0xFF23262C),
        scrim = Color(0xFF000000),
        surfaceBright = surfaceVariant,
        surfaceDim = Color(0xFF000000),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceVariant,
        surfaceContainerHighest = surfaceVariant
    )

    fun scheme(mode: Int, accentIndex: Int): ColorScheme {
        val primary: Color
        val onPrimary: Color
        if (accentIndex == CUSTOM) {
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(customAccent, hsv)
            val s = hsv[1].coerceIn(0.15f, 0.80f)
            if (mode == LIGHT) {
                val p = atLuminance(hsv[0], s, 0.14f, 0.22f, 0.86f)
                primary = Color(p)
                onPrimary = readableOn(p)
            } else {
                val (p, o) = darkPrimary(hsv[0], s)
                primary = Color(p)
                onPrimary = o
            }
        } else {
            val a = accents.getOrElse(accentIndex) { accents[0] }
            primary = Color(a.color)
            onPrimary = Color(a.on)
        }
        return when (mode) {
            LIGHT -> lightColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                secondary = Color(0xFF5A6474),
                onSecondary = Color(0xFFFFFFFF),
                background = Color(0xFFF6F7FA),
                onBackground = Color(0xFF14161A),
                surface = Color(0xFFFFFFFF),
                onSurface = Color(0xFF14161A),
                surfaceVariant = Color(0xFFECEEF4),
                onSurfaceVariant = Color(0xFF4E5560)
            )
            AMOLED -> amoledScheme(
                primary = primary,
                onPrimary = onPrimary,
                secondary = Color(0xFFB9C4D6),
                onSecondary = Color(0xFF1B1B1B),
                surface = Color(0xFF000000),
                surfaceVariant = Color(0xFF0E0F12),
                onBackground = Color(0xFFF2F2F2),
                onSurface = Color(0xFFF2F2F2),
                onSurfaceVariant = Color(0xFFBEBEBE)
            )
            else -> darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                secondary = Color(0xFFB9C4D6),
                onSecondary = Color(0xFF1B1B1B),
                background = Color(0xFF101318),
                onBackground = Color(0xFFE7EAF0),
                surface = Color(0xFF161A21),
                onSurface = Color(0xFFE7EAF0),
                surfaceVariant = Color(0xFF222835),
                onSurfaceVariant = Color(0xFFB4BDCC)
            )
        }
    }
}
