package com.grimsystems.imessage

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

private data class Skin(val panel: Color, val key: Color, val special: Color, val edge: Color)

@Composable
fun IosKeyboard(capital: Boolean, haptics: Boolean, suggestions: List<String>, onSuggestion: (String) -> Unit,
                onText: (String) -> Unit, onDelete: () -> Unit, onGlobe: () -> Unit, onMic: (() -> Unit)?) {
    val c = LocalColors.current
    val skin = if (c == Dark) Skin(Color(0xFF2B2B2D), Color(0xFF6A6A6C), Color(0xFF464648), Color.Transparent)
    else Skin(Color(0xFFE9EAEF), Color.White, Color.White, Color(0xFFD6D7DC))
    var shift by remember { mutableStateOf<Boolean?>(null) }   // null = follow sentence case
    var page by remember { mutableIntStateOf(0) }               // letters, numbers, symbols, emoji
    val upper = shift ?: capital
    val rows = when (page) {
        0 -> listOf("q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m")
        1 -> listOf("1 2 3 4 5 6 7 8 9 0", "- / : ; ( ) $ & @ \"", ". , ? ! '")
        2 -> listOf("[ ] { } # % ^ * + =", "_ \\ | ~ < > € £ ¥ •", ". , ? ! '")
        else -> listOf("😀 😂 🤣 🥹 😍 😘 😎 🤔", "😢 😭 😡 👍 👎 🙏 👏 💪", "❤️ 🔥 🎉 🎂 ✨ 💯 👀")
    }
    fun type(s: String) { onText(s); shift = null }

    Column(Modifier.fillMaxWidth().background(skin.panel, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
        .padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically) {
            suggestions.forEachIndexed { i, s ->
                if (i > 0) Box(Modifier.width(1.dp).height(24.dp).background(c.line))
                Box(Modifier.weight(1f).fillMaxHeight().clickable { onSuggestion(s); shift = null },
                    contentAlignment = Alignment.Center) { T(s, 17, lines = 1) }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEachIndexed { index, row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = if (page == 0 && index == 1) 18.dp else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (index == 2) {
                        if (page == 0) Key(skin, 1.35f, true, haptics, onPress = { shift = !upper }) {
                            Icon(if (upper) Glyph.SHIFT_ON else Glyph.SHIFT, c.text, 22)
                        } else if (page != 3) Key(skin, 1.35f, true, haptics, onPress = { page = 3 - page }) {
                            T(if (page == 1) "#+=" else "123", 16)
                        }
                        Spacer(Modifier.width(3.dp))
                    }
                    row.split(" ").forEach { k ->
                        val label = if (page == 0 && upper) k.uppercase() else k
                        Key(skin, 1f, false, haptics, preview = if (page == 3) null else label, onPress = { type(label) }) {
                            T(label, if (page == 3) 24 else 22, weight = FontWeight.Medium)
                        }
                    }
                    if (index == 2) {
                        Spacer(Modifier.width(3.dp))
                        Key(skin, 1.35f, true, haptics, repeat = true, onPress = onDelete) { Icon(Glyph.DELETE, c.text, 24) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Key(skin, 1.25f, true, haptics, onPress = { page = if (page == 0) 1 else 0 }) { T(if (page == 0) "123" else "ABC", 18) }
                Key(skin, 1.25f, true, haptics, onPress = { page = if (page == 3) 0 else 3 }) { Icon(Glyph.EMOJI, c.text, 24) }
                Key(skin, 5f, false, haptics, onPress = { type(" ") }) {
                    Box(Modifier.fillMaxSize().padding(8.dp, 3.dp), contentAlignment = Alignment.BottomEnd) { T("EN", 12, c.secondary) }
                }
                Key(skin, 2.6f, true, haptics, onPress = { type("\n") }) { Icon(Glyph.RETURN, c.text, 24) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(26.dp, 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Icon(Glyph.GLOBE, c.text, 28, Modifier.clickable(onClick = onGlobe))
            if (onMic != null) Icon(Glyph.MIC, c.text, 28, Modifier.clickable(onClick = onMic))
        }
    }
}

@Composable
private fun RowScope.Key(skin: Skin, weight: Float, special: Boolean, haptics: Boolean, repeat: Boolean = false,
                         preview: String? = null, onPress: () -> Unit, content: @Composable () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val action by rememberUpdatedState(onPress)
    var down by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(9.dp)
    Box(Modifier.weight(weight).height(44.dp)
        .pointerInput(haptics) {
            detectTapGestures(onPress = {
                down = true
                if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                action()
                val job = if (repeat) scope.launch { delay(400); while (true) { action(); delay(60) } } else null
                try { tryAwaitRelease() } finally { job?.cancel(); down = false }
            })
        }) {
        Box(Modifier.fillMaxSize().shadow(1.dp, shape, clip = false)
            .background(if (down && preview == null) skin.special.copy(alpha = 0.6f) else if (special) skin.special else skin.key, shape)
            .border(1.dp, skin.edge, shape), contentAlignment = Alignment.Center) { content() }
        if (down && preview != null) Box(Modifier.fillMaxWidth().offset(y = (-48).dp).height(50.dp)
            .shadow(5.dp, shape, clip = false).background(skin.key, shape), contentAlignment = Alignment.Center) {
            T(preview, 30)
        }
    }
}
