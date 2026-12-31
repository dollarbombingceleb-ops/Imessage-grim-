package com.grimsystems.phone

import android.media.ToneGenerator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.grimsystems.imessage.*

private val Keys = listOf("1" to "", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO",
    "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "*" to "", "0" to "+", "#" to "")

fun toneFor(key: Char) = when (key) {
    '*' -> ToneGenerator.TONE_DTMF_S
    '#' -> ToneGenerator.TONE_DTMF_P
    else -> ToneGenerator.TONE_DTMF_0 + (key - '0')
}

/** The round iPhone keys. [onLong] handles holding 0 for + and 1 for voicemail. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Pad(onLong: (Char) -> Boolean = { false }, onKey: (Char) -> Unit) {
    val c = LocalColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                row.forEach { (digit, letters) ->
                    val key = digit[0]
                    Column(Modifier.size(72.dp).clip(CircleShape).background(c.secondary.copy(alpha = 0.18f))
                        .combinedClickable(onClick = { onKey(key) }, onLongClick = { if (!onLong(key)) onKey(key) }),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        T(digit, 32)
                        if (letters.isNotEmpty()) T(letters, 10, weight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
