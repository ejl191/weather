package com.ejl191.weather.ui

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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

object Deco {
    val Midnight = Color(0xFF0A0F1C)
    val Panel = Color(0xFF111A2E)
    val Brass = Color(0xFFD4AF61)
    val BrassDim = Color(0xFF7D6A42)
    val Ivory = Color(0xFFF3EAD3)
    val Muted = Color(0xFFB3AD9C)
    val Warning = Color(0xFFFF8F70)

    val Marquee = FontFamily(Font(R.font.limelight))
    val Numerals = FontFamily(Font(R.font.poiret_one))
    val Body = FontFamily(
        Font(R.font.josefin_sans_400, FontWeight.Normal),
        Font(R.font.josefin_sans_600, FontWeight.SemiBold),
    )
}

@Composable
fun DecoTheme(content: @Composable () -> Unit) {
    fun body(size: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = Deco.Body, fontSize = size.sp, lineHeight = (size * 1.4).sp, fontWeight = weight)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Deco.Brass, onPrimary = Deco.Midnight,
            secondary = Deco.Brass, onSecondary = Deco.Midnight,
            secondaryContainer = Deco.BrassDim, onSecondaryContainer = Deco.Ivory,
            background = Deco.Midnight, onBackground = Deco.Ivory,
            surface = Deco.Midnight, onSurface = Deco.Ivory,
            surfaceVariant = Deco.Panel, onSurfaceVariant = Deco.Muted,
            surfaceContainer = Deco.Panel, surfaceContainerLow = Deco.Panel, surfaceContainerHigh = Deco.Panel,
            surfaceContainerHighest = Deco.Panel,
            outline = Deco.BrassDim, outlineVariant = Deco.BrassDim, error = Deco.Warning,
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
        content = { Surface(color = Deco.Midnight, contentColor = Deco.Ivory, content = content) },
    )
}

/** Section in a stepped brass frame. */
@Composable
fun Panel(title: String, modifier: Modifier = Modifier, accent: Color = Deco.BrassDim, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().drawBehind {
            val path = Glyphs.steppedFrame(RectF(1f, 1f, size.width - 1f, size.height - 1f), 5.dp.toPx()).asComposePath()
            drawPath(path, Deco.Panel)
            drawPath(path, accent, style = Stroke(1.dp.toPx()))
        }.padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(
            title, Modifier.fillMaxWidth().semantics { heading() },
            style = MaterialTheme.typography.titleMedium, color = Deco.Brass, textAlign = TextAlign.Center,
        )
        Ornament(Modifier.padding(top = 6.dp, bottom = 12.dp).align(Alignment.CenterHorizontally))
        content()
    }
}

@Composable
fun Ornament(modifier: Modifier = Modifier) = Canvas(modifier.size(120.dp, 8.dp)) {
    val y = size.height / 2
    val gap = 10.dp.toPx()
    drawLine(Deco.BrassDim, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(center.x - gap, y), 1.dp.toPx())
    drawLine(Deco.BrassDim, androidx.compose.ui.geometry.Offset(center.x + gap, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx())
    drawIntoCanvas {
        val p = Glyphs.stroke(Deco.Brass.toArgb(), 1f).apply { style = android.graphics.Paint.Style.FILL }
        Glyphs.diamond(it.nativeCanvas, center.x, y, 4.dp.toPx(), p)
    }
}

/** Decorative: always pair with the condition in words. */
@Composable
fun SkyGlyph(code: Int, day: Boolean, modifier: Modifier = Modifier) = Canvas(modifier) {
    drawIntoCanvas {
        Glyphs.draw(it.nativeCanvas, Condition.of(code).sky, day, center.x, center.y, size.minDimension / 2 * 0.95f, Deco.Brass.toArgb())
    }
}
