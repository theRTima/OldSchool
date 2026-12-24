package com.oldschool.player

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

data class Accent(val name: String, val color: Long, val on: Long)

object Theme {
    const val DARK = 0
    const val BLACK = 1
    const val LIGHT = 2

    val modeNames = listOf("Dark", "Black", "Light")

    val accents = listOf(
        Accent("Orange", 0xFFF29B1D, 0xFF1B1B1B),
        Accent("Blue", 0xFF5B9DFF, 0xFF0E1B2E),
        Accent("Green", 0xFF5BCB8A, 0xFF0E2418),
        Accent("Violet", 0xFFB08BFF, 0xFF1A1230),
        Accent("Pink", 0xFFF26B9B, 0xFF2B0F1A),
        Accent("Cyan", 0xFF4FC3D9, 0xFF0E2229)
    )

    var mode by mutableStateOf(DARK)
    var accent by mutableStateOf(0)

    fun scheme(): ColorScheme = scheme(mode, accent)

    fun coverScheme(dominant: Int): ColorScheme {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(dominant, hsv)
        val h = hsv[0]
        fun c(s: Float, v: Float): Color = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
        val primary = c(0.72f, 0.95f)
        val onPrimary = Color(0xFF14161A)
        return when (mode) {
            LIGHT -> lightColorScheme(
                primary = primary,
                onPrimary = Color(0xFFFFFFFF),
                secondary = c(0.3f, 0.55f),
                onSecondary = Color(0xFFFFFFFF),
                background = c(0.25f, 0.97f),
                onBackground = c(0.35f, 0.12f),
                surface = c(0.22f, 0.99f),
                onSurface = c(0.35f, 0.12f),
                surfaceVariant = c(0.22f, 0.92f),
                onSurfaceVariant = c(0.3f, 0.38f)
            )
            BLACK -> darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                secondary = c(0.35f, 0.8f),
                onSecondary = Color(0xFF14161A),
                background = Color(0xFF000000),
                onBackground = Color(0xFFE7EAF0),
                surface = c(0.4f, 0.05f),
                onSurface = Color(0xFFE7EAF0),
                surfaceVariant = c(0.35f, 0.14f),
                onSurfaceVariant = c(0.2f, 0.78f)
            )
            else -> darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                secondary = c(0.35f, 0.8f),
                onSecondary = Color(0xFF14161A),
                background = c(0.4f, 0.08f),
                onBackground = Color(0xFFE7EAF0),
                surface = c(0.35f, 0.12f),
                onSurface = Color(0xFFE7EAF0),
                surfaceVariant = c(0.3f, 0.18f),
                onSurfaceVariant = c(0.2f, 0.78f)
            )
        }
    }

    fun scheme(mode: Int, accentIndex: Int): ColorScheme {
        val a = accents.getOrElse(accentIndex) { accents[0] }
        val primary = Color(a.color)
        val onPrimary = Color(a.on)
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
            BLACK -> darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                secondary = Color(0xFFB9C4D6),
                onSecondary = Color(0xFF1B1B1B),
                background = Color(0xFF000000),
                onBackground = Color(0xFFE7EAF0),
                surface = Color(0xFF0B0B0D),
                onSurface = Color(0xFFE7EAF0),
                surfaceVariant = Color(0xFF17181C),
                onSurfaceVariant = Color(0xFFB4BDCC)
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
