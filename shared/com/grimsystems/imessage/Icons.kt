package com.grimsystems.imessage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

enum class Glyph { SHIFT, SHIFT_ON, DELETE, RETURN, EMOJI, GLOBE, MIC, PHONE, COMPOSE, BACK, SEND }

/** Original line icons, drawn on a 24 x 24 grid. */
@Composable
fun Icon(glyph: Glyph, color: Color, size: Int = 24, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size.dp)) {
        val u = this.size.width / 24f
        val stroke = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun path(vararg points: Float, close: Boolean = false) = Path().apply {
            moveTo(points[0] * u, points[1] * u)
            for (i in 2 until points.size step 2) lineTo(points[i] * u, points[i + 1] * u)
            if (close) close()
        }
        fun line(vararg points: Float) = drawPath(path(*points), color, style = stroke)
        fun circle(x: Float, y: Float, r: Float, fill: Boolean = false) =
            if (fill) drawCircle(color, r * u, Offset(x * u, y * u)) else drawCircle(color, r * u, Offset(x * u, y * u), style = stroke)
        when (glyph) {
            Glyph.SHIFT, Glyph.SHIFT_ON -> {
                val p = path(12f, 3f, 21f, 12.5f, 16.5f, 12.5f, 16.5f, 20f, 7.5f, 20f, 7.5f, 12.5f, 3f, 12.5f, close = true)
                if (glyph == Glyph.SHIFT_ON) drawPath(p, color)
                drawPath(p, color, style = stroke)
            }
            Glyph.DELETE -> {
                drawPath(path(8f, 5f, 22f, 5f, 22f, 19f, 8f, 19f, 2f, 12f, close = true), color, style = stroke)
                line(11f, 9f, 17f, 15f); line(17f, 9f, 11f, 15f)
            }
            Glyph.RETURN -> { line(20f, 5f, 20f, 13f, 5f, 13f); line(9f, 9f, 5f, 13f, 9f, 17f) }
            Glyph.EMOJI -> {
                circle(12f, 12f, 9.5f); circle(8.8f, 9.5f, 1.3f, true); circle(15.2f, 9.5f, 1.3f, true)
                drawArc(color, 20f, 140f, false, Offset(6.5f * u, 6.5f * u), Size(11f * u, 11f * u), style = stroke)
            }
            Glyph.GLOBE -> {
                circle(12f, 12f, 10f); line(2f, 12f, 22f, 12f)
                drawOval(color, Offset(7.5f * u, 2f * u), Size(9f * u, 20f * u), style = stroke)
            }
            Glyph.MIC -> {
                drawRoundRect(color, Offset(9f * u, 2f * u), Size(6f * u, 12f * u), CornerRadius(3f * u), style = stroke)
                drawArc(color, 0f, 180f, false, Offset(5.5f * u, 4.5f * u), Size(13f * u, 13f * u), style = stroke)
                line(12f, 17.5f, 12f, 21f); line(8.5f, 21f, 15.5f, 21f)
            }
            Glyph.PHONE -> drawPath(Path().apply {
                moveTo(6f * u, 3f * u); lineTo(10f * u, 8f * u); lineTo(8f * u, 10f * u)
                quadraticTo(10f * u, 14f * u, 14f * u, 16f * u); lineTo(16f * u, 14f * u); lineTo(21f * u, 18f * u)
                quadraticTo(19f * u, 22f * u, 15f * u, 21f * u)
                cubicTo(9f * u, 19f * u, 5f * u, 15f * u, 3f * u, 9f * u)
                quadraticTo(2f * u, 5f * u, 6f * u, 3f * u); close()
            }, color, style = stroke)
            Glyph.COMPOSE -> {
                line(12f, 4f, 4f, 4f, 4f, 20f, 20f, 20f, 20f, 12f)
                line(9f, 15f, 10f, 11.5f, 19f, 2.5f, 21.5f, 5f, 12.5f, 14f, 9f, 15f)
            }
            Glyph.BACK -> drawPath(path(15f, 3f, 7f, 12f, 15f, 21f), color, style = Stroke(2.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            Glyph.SEND -> { line(12f, 19f, 12f, 5f); line(6f, 11f, 12f, 5f, 18f, 11f) }
        }
    }
}
