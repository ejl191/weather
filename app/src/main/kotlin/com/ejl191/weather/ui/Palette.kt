package com.ejl191.weather.ui

import android.view.Window
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import com.ejl191.weather.core.Astronomy
import com.ejl191.weather.core.Place
import kotlinx.serialization.Serializable
import java.time.Instant

/** Every text color reads clearly on both [ground] and [panel]. PaletteTest checks. */
enum class Palette(
    val ground: Color, val panel: Color, val accent: Color, val line: Color, val ink: Color,
    val muted: Color, val warning: Color, val glow: Color, val light: Boolean = false,
) {
    MIDNIGHT(
        Color(0xFF0A0F1C), Color(0xFF111A2E), Color(0xFFD4AF61), Color(0xFF79663F), Color(0xFFF3EAD3),
        Color(0xFFB3AD9C), Color(0xFFFF8F70), Color(0xFFE8895B),
    ),
    COPPER(
        Color(0xFF1D0E14), Color(0xFF2B151C), Color(0xFFEBA06B), Color(0xFF85523A), Color(0xFFFBE9DA),
        Color(0xFFC9AC9E), Color(0xFFFF8585), Color(0xFFFFD28C),
    ),
    IVORY(
        Color(0xFFF4ECD8), Color(0xFFFCF7EA), Color(0xFF7A5510), Color(0xFFC6A766), Color(0xFF1A2236),
        Color(0xFF5C5647), Color(0xFFA6301A), Color(0xFFC05A26), light = true,
    ),
}

/** The user's choice of colors. */
@Serializable
enum class Look(val label: String) {
    SKY("Follow the sky"), IVORY("Ivory"), COPPER("Copper"), MIDNIGHT("Midnight");

    /** Following the sky means ivory by day, copper around sunrise and sunset, and midnight after dark. */
    fun palette(place: Place?, now: Instant): Palette = when (this) {
        IVORY -> Palette.IVORY
        COPPER -> Palette.COPPER
        MIDNIGHT -> Palette.MIDNIGHT
        SKY -> {
            val altitude = place?.let { Astronomy.sunAltitude(it, now.epochSecond) }
            when {
                altitude == null || altitude < -6 -> Palette.MIDNIGHT
                altitude <= 6 -> Palette.COPPER
                else -> Palette.IVORY
            }
        }
    }
}

/** Dark clock and battery icons over a light palette, and light ones over a dark palette. */
fun Window.matchBars(palette: Palette) = WindowCompat.getInsetsController(this, decorView).run {
    isAppearanceLightStatusBars = palette.light
    isAppearanceLightNavigationBars = palette.light
}
