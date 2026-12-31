package com.grimsystems.phone

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.grimsystems.imessage.*

val Green = Color(0xFF34C759)
val Red = Color(0xFFFF3B30)

/** Theme, the iPhone-style status bar and safe areas, shared by both screens. */
fun ComponentActivity.screen(dark: Boolean?, content: @Composable () -> Unit) {
    enableEdgeToEdge()
    setContent {
        val isDark = dark ?: isSystemInDarkTheme()
        val colors = if (isDark) Dark else Light
        SideEffect {
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            bars.hide(WindowInsetsCompat.Type.statusBars())
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.isAppearanceLightNavigationBars = !isDark
        }
        CompositionLocalProvider(LocalColors provides colors) {
            Column(Modifier.fillMaxSize().background(colors.bg).navigationBarsPadding().imePadding()) {
                IosStatusBar()
                content()
            }
        }
    }
}

@Composable
fun Avatar(person: Person, size: Int) {
    val context = LocalContext.current
    val image = remember(person.photo) {
        person.photo?.let { uri ->
            runCatching { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
        }
    }
    Box(Modifier.size(size.dp).clip(CircleShape)
        .background(Brush.verticalGradient(listOf(Color(0xFFA5ABB8), Color(0xFF858994)))), contentAlignment = Alignment.Center) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else T(person.name.firstOrNull { it.isLetter() }?.uppercase() ?: "#", size * 2 / 5, Color.White, FontWeight.SemiBold)
    }
}

enum class Sym { STAR, CLOCK, PERSON, KEYPAD, VOICEMAIL, MUTE, SPEAKER, ADD, PAUSE, MESSAGE, INFO, HANGUP, MERGE }

/** Line icons drawn on a 24 x 24 grid. */
@Composable
fun Pic(sym: Sym, color: Color, size: Int = 24) {
    Canvas(Modifier.size(size.dp)) {
        val u = this.size.width / 24f
        val stroke = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(vararg v: Float, close: Boolean = false) = Path().apply {
            moveTo(v[0] * u, v[1] * u)
            for (i in 2 until v.size step 2) lineTo(v[i] * u, v[i + 1] * u)
            if (close) close()
        }
        fun line(vararg v: Float) = drawPath(p(*v), color, style = stroke)
        fun dot(x: Float, y: Float, r: Float) = drawCircle(color, r * u, Offset(x * u, y * u))
        fun ring(x: Float, y: Float, r: Float) = drawCircle(color, r * u, Offset(x * u, y * u), style = stroke)
        when (sym) {
            Sym.STAR -> drawPath(p(12f, 2f, 15f, 9f, 22.5f, 9.5f, 16.7f, 14.4f, 18.6f, 21.8f, 12f, 17.7f, 5.4f, 21.8f,
                7.3f, 14.4f, 1.5f, 9.5f, 9f, 9f, close = true), color)
            Sym.CLOCK -> { dot(12f, 12f, 10.5f); drawPath(p(12f, 6f, 12f, 12f, 16.5f, 14.5f), Color.Gray.copy(alpha = 0.9f), style = stroke) }
            Sym.PERSON -> { dot(12f, 7.5f, 5f); drawArc(color, 180f, 180f, true, Offset(3f * u, 14f * u), Size(18f * u, 15f * u)) }
            Sym.KEYPAD -> for (x in 0..2) for (y in 0..3) if (y < 3 || x == 1) dot(5f + x * 7f, 3.5f + y * 5.8f, 2.2f)
            Sym.VOICEMAIL -> { ring(6f, 12f, 4.5f); ring(18f, 12f, 4.5f); line(6f, 16.5f, 18f, 16.5f) }
            Sym.MUTE -> {
                drawRoundRect(color, Offset(9f * u, 2f * u), Size(6f * u, 12f * u), CornerRadius(3f * u))
                drawArc(color, 0f, 180f, false, Offset(5.5f * u, 4.5f * u), Size(13f * u, 13f * u), style = stroke)
                line(12f, 17.5f, 12f, 21f); line(3f, 3f, 21f, 21f)
            }
            Sym.SPEAKER -> {
                drawPath(p(3f, 9f, 7f, 9f, 12f, 4f, 12f, 20f, 7f, 15f, 3f, 15f, close = true), color)
                for (r in listOf(4f, 8f)) drawArc(color, -50f, 100f, false, Offset((12f - r) * u, (12f - r) * u), Size(2 * r * u, 2 * r * u), style = stroke)
            }
            Sym.ADD -> { line(12f, 4f, 12f, 20f); line(4f, 12f, 20f, 12f) }
            Sym.PAUSE -> { line(8f, 5f, 8f, 19f); line(16f, 5f, 16f, 19f) }
            Sym.MESSAGE -> {
                drawOval(color, Offset(2f * u, 3f * u), Size(20f * u, 16f * u))
                drawPath(p(5f, 15f, 4f, 22f, 11f, 18f, close = true), color)
            }
            Sym.INFO -> { ring(12f, 12f, 10f); dot(12f, 7.5f, 1.4f); line(12f, 11f, 12f, 17f) }
            Sym.HANGUP -> rotate(135f) {
                drawPath(Path().apply {
                    moveTo(6f * u, 3f * u); lineTo(10f * u, 8f * u); lineTo(8f * u, 10f * u)
                    quadraticTo(10f * u, 14f * u, 14f * u, 16f * u); lineTo(16f * u, 14f * u); lineTo(21f * u, 18f * u)
                    quadraticTo(19f * u, 22f * u, 15f * u, 21f * u); cubicTo(9f * u, 19f * u, 5f * u, 15f * u, 3f * u, 9f * u)
                    quadraticTo(2f * u, 5f * u, 6f * u, 3f * u); close()
                }, color)
            }
            Sym.MERGE -> { line(5f, 20f, 12f, 12f, 12f, 4f); line(19f, 20f, 12f, 12f); line(8f, 8f, 12f, 4f, 16f, 8f) }
        }
    }
}

/** Round button with an accessible name, used on the keypad and the call screen. */
@Composable
fun Circle(label: String, fill: Color, size: Int = 74, onClick: () -> Unit, content: @Composable () -> Unit) =
    Box(Modifier.size(size.dp).clip(CircleShape).background(fill).clickable(onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) { content() }
