package com.ejl191.weather.ui

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ejl191.weather.R
import com.ejl191.weather.core.Condition

/** Current colors by role. [DecoTheme] sets them, and anything that read them redraws. */
object Deco {
    var palette by mutableStateOf(Palette.MIDNIGHT)
        internal set
    val Ground get() = palette.ground
    val Panel get() = palette.panel
    val Accent get() = palette.accent
    val Line get() = palette.line
    val Ink get() = palette.ink
    val Muted get() = palette.muted
    val Warning get() = palette.warning
    val Glow get() = palette.glow

    val Marquee = FontFamily(Font(R.font.limelight))
    val Numerals = FontFamily(Font(R.font.poiret_one))
    val Body = FontFamily(
        Font(R.font.josefin_sans_400, FontWeight.Normal),
        Font(R.font.josefin_sans_600, FontWeight.SemiBold),
    )
}

@Composable
fun DecoTheme(palette: Palette = Palette.MIDNIGHT, content: @Composable () -> Unit) {
    Deco.palette = palette
    fun body(size: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = Deco.Body, fontSize = size.sp, lineHeight = (size * 1.4).sp, fontWeight = weight)
    MaterialTheme(
        colorScheme = (if (palette.light) lightColorScheme() else darkColorScheme()).copy(
            primary = Deco.Accent, onPrimary = Deco.Ground,
            secondary = Deco.Accent, onSecondary = Deco.Ground,
            secondaryContainer = Deco.Line, onSecondaryContainer = Deco.Ink,
            background = Deco.Ground, onBackground = Deco.Ink,
            surface = Deco.Ground, onSurface = Deco.Ink,
            surfaceVariant = Deco.Panel, onSurfaceVariant = Deco.Muted,
            surfaceContainer = Deco.Panel, surfaceContainerLow = Deco.Panel, surfaceContainerHigh = Deco.Panel,
            surfaceContainerHighest = Deco.Panel,
            outline = Deco.Line, outlineVariant = Deco.Line, error = Deco.Warning,
        ),
        typography = Typography(
            displayLarge = TextStyle(fontFamily = Deco.Numerals, fontSize = 112.sp, lineHeight = 116.sp),
            headlineMedium = TextStyle(fontFamily = Deco.Marquee, fontSize = 28.sp, lineHeight = 34.sp),
            titleMedium = TextStyle(fontFamily = Deco.Marquee, fontSize = 18.sp, lineHeight = 24.sp),
            titleSmall = body(15, FontWeight.SemiBold),
            bodyLarge = body(17), bodyMedium = body(15), bodySmall = body(13),
            labelLarge = body(15, FontWeight.SemiBold), labelMedium = body(13, FontWeight.SemiBold),
            labelSmall = body(12, FontWeight.SemiBold),
        ),
        content = { Surface(color = Deco.Ground, contentColor = Deco.Ink, content = content) },
    )
}

/** Section in a stepped brass frame. */
@Composable
fun Panel(title: String, modifier: Modifier = Modifier, accent: Color = Deco.Line, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().drawBehind {
            val path = Glyphs.steppedFrame(RectF(1f, 1f, size.width - 1f, size.height - 1f), 5.dp.toPx()).asComposePath()
            drawPath(path, Deco.Panel)
            drawPath(path, accent, style = Stroke(1.dp.toPx()))
        }.padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(
            title, Modifier.fillMaxWidth().semantics { heading() },
            style = MaterialTheme.typography.titleMedium, color = Deco.Accent, textAlign = TextAlign.Center,
        )
        Ornament(Modifier.padding(top = 6.dp, bottom = 12.dp).align(Alignment.CenterHorizontally))
        content()
    }
}

@Composable
fun Ornament(modifier: Modifier = Modifier) = Canvas(modifier.size(120.dp, 8.dp)) {
    val y = size.height / 2
    val gap = 10.dp.toPx()
    drawLine(Deco.Line, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(center.x - gap, y), 1.dp.toPx())
    drawLine(Deco.Line, androidx.compose.ui.geometry.Offset(center.x + gap, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx())
    drawIntoCanvas {
        val p = Glyphs.stroke(Deco.Accent.toArgb(), 1f).apply { style = android.graphics.Paint.Style.FILL }
        Glyphs.diamond(it.nativeCanvas, center.x, y, 4.dp.toPx(), p)
    }
}

/** Decorative: always pair with the condition in words. */
@Composable
fun SkyGlyph(code: Int, day: Boolean, modifier: Modifier = Modifier) = Canvas(modifier) {
    drawIntoCanvas {
        Glyphs.draw(it.nativeCanvas, Condition.of(code).sky, day, center.x, center.y, size.minDimension / 2 * 0.95f, Deco.Accent.toArgb())
    }
}
