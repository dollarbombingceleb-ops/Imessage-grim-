package com.grimsystems.ioslauncher

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

data class Palette(val bg: Color, val text: Color, val secondary: Color, val blue: Color,
                   val incoming: Color, val glass: Color, val key: Color, val keyDark: Color, val line: Color)

val Light = Palette(Color.White, Color.Black, Color(0xFF8E8E93), Color(0xFF007AFF),
    Color(0xFFE9E9EB), Color(0xE6F6F6F8), Color.White, Color(0xFFACB1BC), Color(0x333C3C43))
val Dark = Palette(Color.Black, Color.White, Color(0xFF8E8E93), Color(0xFF0A84FF),
    Color(0xFF26252A), Color(0xE61C1C1E), Color(0xFF6B6B6E), Color(0xFF464649), Color(0x66545458))

val LocalColors = staticCompositionLocalOf { Light }

/** Translucent gradient surface with a highlight edge. It does not blur what is behind it. */
@Composable
fun Modifier.glass(radius: Dp = 0.dp): Modifier {
    val c = LocalColors.current
    val shape = RoundedCornerShape(radius)
    return clip(shape)
        .background(Brush.verticalGradient(listOf(c.glass, c.glass.copy(alpha = 0.78f))))
        .border(0.5.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), c.line)), shape)
}

@Composable
fun T(text: String, size: Int = 17, color: Color = LocalColors.current.text,
      weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) =
    Text(text, modifier, maxLines = lines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        style = TextStyle(color = color, fontSize = size.sp, fontWeight = weight))

@Composable
fun Link(text: String, size: Int = 17, onClick: () -> Unit) =
    T(text, size, LocalColors.current.blue, modifier = Modifier.clickable(onClick = onClick).padding(10.dp))
