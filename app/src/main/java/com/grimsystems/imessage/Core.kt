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

private val common = ("the I I'm to you a and it is that in of me my for on so be we are not was have do but " +
    "what with can will just good how your at this if no yes okay ok call send come going know time today " +
    "tomorrow tonight morning night please thanks thank sorry hello hey love see later now where when why " +
    "who here there home work money phone message want need get got let like think really very much more " +
    "some one out up about from they he she him her them our been would could should don't can't it's " +
    "that's I'll I've you're didn't won't isn't back still right well take make give tell help wait").split(" ")

fun currentWord(before: String): String = before.takeLastWhile { it.isLetter() || it == '\'' }

/** Up to three completions for the word being typed, favouring the person's own words. */
fun suggest(before: String, own: List<String> = emptyList()): List<String> {
    val word = currentWord(before)
    if (word.isEmpty()) return listOf("I", "The", "I'm")
    val hits = (own + common).filter { it.startsWith(word, true) && !it.equals(word, true) }
        .distinctBy { it.lowercase() }.take(2)
    val cased = hits.map { if (word.first().isUpperCase()) it.replaceFirstChar(Char::uppercase) else it }
    return listOf(word) + cased
}

/** The person's most used words, most frequent first. */
fun vocabulary(sent: List<String>): List<String> =
    sent.flatMap { it.split(Regex("[^\\p{L}']+")) }.filter { it.length > 2 }
        .groupingBy { it.lowercase() }.eachCount().entries.sortedByDescending { it.value }
        .take(500).map { it.key }
