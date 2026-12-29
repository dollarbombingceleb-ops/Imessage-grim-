package com.grimsystems.imessage

import java.text.BreakIterator

/** Pure logic with no Android dependencies, so it can be unit tested on any JVM. */
data class Edit(val text: String, val cursor: Int)

fun insertText(text: String, start: Int, end: Int, add: String): Edit {
    val a = minOf(start, end).coerceIn(0, text.length)
    val b = maxOf(start, end).coerceIn(0, text.length)
    return Edit(text.substring(0, a) + add + text.substring(b), a + add.length)
}

/** Deletes the selection, or one whole character (including emoji) before the cursor. */
fun backspace(text: String, start: Int, end: Int): Edit {
    if (start != end) return insertText(text, start, end, "")
    val at = start.coerceIn(0, text.length)
    if (at == 0) return Edit(text, 0)
    val it = BreakIterator.getCharacterInstance()
    it.setText(text)
    val prev = it.preceding(at).coerceAtLeast(0)
    return Edit(text.removeRange(prev, at), prev)
}

/** Capitalise at the start of a message or sentence. */
fun shouldCapitalise(before: String): Boolean {
    if (before.isEmpty() || before.endsWith("\n")) return true
    val t = before.trimEnd(' ')
    return t.length < before.length && (t.isEmpty() || t.last() in ".!?")
}

/** Bubbles from one side within a minute of each other form a group. */
fun sameGroup(outA: Boolean, timeA: Long, outB: Boolean, timeB: Long): Boolean =
    outA == outB && kotlin.math.abs(timeB - timeA) < 60_000
