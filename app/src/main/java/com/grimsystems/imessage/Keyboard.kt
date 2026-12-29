package com.grimsystems.imessage

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

@Composable
fun IosKeyboard(capital: Boolean, haptics: Boolean, onText: (String) -> Unit, onDelete: () -> Unit) {
    val c = LocalColors.current
    var shift by remember { mutableStateOf<Boolean?>(null) }   // null = follow sentence case
    var page by remember { mutableIntStateOf(0) }               // letters, numbers, symbols, emoji
    val upper = shift ?: capital
    val rows = when (page) {
        0 -> listOf("q w e r t y u i o p", "a s d f g h j k l", "z x c v b n m")
        1 -> listOf("1 2 3 4 5 6 7 8 9 0", "- / : ; ( ) $ & @ \"", ". , ? ! '")
        2 -> listOf("[ ] { } # % ^ * + =", "_ \\ | ~ < > € £ ¥ •", ". , ? ! '")
        else -> listOf("😀 😂 🥹 😍 😘 😎 🤔 😢", "😭 😡 👍 👎 🙏 👏 💪 🔥", "❤️ 🎉 🎂 ✨ 💯 👀")
    }
    Column(Modifier.fillMaxWidth().glass().padding(3.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEachIndexed { index, row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = if (page == 0 && index == 1) 18.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (index == 2) {
                    if (page == 0) Key(if (upper) "⬆" else "⇧", 1.4f, !upper, haptics) { shift = !upper }
                    else if (page != 3) Key(if (page == 1) "#+=" else "123", 1.4f, true, haptics) { page = 3 - page }
                }
                row.split(" ").forEach { k ->
                    val label = if (page == 0 && upper) k.uppercase() else k
                    Key(label, 1f, false, haptics) { onText(label); shift = null }
                }
                if (index == 2) Key("⌫", 1.4f, true, haptics, repeat = true) { onDelete() }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Key(if (page == 0) "123" else "ABC", 1.4f, true, haptics) { page = if (page == 0) 1 else 0 }
            Key("☺", 1.2f, true, haptics) { page = 3 }
            Key("space", 5f, false, haptics) { onText(" "); shift = null }
            Key("return", 2.2f, true, haptics) { onText("\n"); shift = null }
        }
    }
}

@Composable
private fun RowScope.Key(label: String, weight: Float, dark: Boolean, haptics: Boolean,
                         repeat: Boolean = false, onPress: () -> Unit) {
    val c = LocalColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val action by rememberUpdatedState(onPress)
    var down by remember { mutableStateOf(false) }
    Box(Modifier.weight(weight).height(43.dp).scale(if (down) 1.08f else 1f)
        .shadow(1.dp, RoundedCornerShape(6.dp))
        .background(if (dark != down) c.keyDark else c.key, RoundedCornerShape(6.dp))
        .pointerInput(haptics) {
            detectTapGestures(onPress = {
                down = true
                if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                action()
                val job = if (repeat) scope.launch { delay(400); while (true) { action(); delay(60) } } else null
                try { tryAwaitRelease() } finally { job?.cancel(); down = false }
            })
        }, contentAlignment = Alignment.Center) {
        T(label, if (label.length > 2 && label.all { it.isLetter() }) 15 else 21)
    }
}
