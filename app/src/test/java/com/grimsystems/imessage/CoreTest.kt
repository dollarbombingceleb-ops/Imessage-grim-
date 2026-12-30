package com.grimsystems.imessage

import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    @Test fun insertReplacesSelection() = assertEquals(Edit("hXo", 2), insertText("hello", 4, 1, "X"))
    @Test fun backspaceRemovesWholeEmoji() = assertEquals(Edit("a", 1), backspace("a\uD83D\uDE00", 3, 3))
    @Test fun backspaceAtStart() = assertEquals(Edit("a", 0), backspace("a", 0, 0))
    @Test fun capitals() {
        assertTrue(shouldCapitalise(""))
        assertTrue(shouldCapitalise("Hi. "))
        assertFalse(shouldCapitalise("Hi "))
        assertFalse(shouldCapitalise("3."))
    }
    @Test fun grouping() {
        assertTrue(sameGroup(true, 0, true, 59_000))
        assertFalse(sameGroup(true, 0, false, 1))
        assertFalse(sameGroup(true, 0, true, 60_000))
    }
    @Test fun suggestions() {
        assertEquals(listOf("I", "The", "I'm"), suggest("hi "))
        assertEquals("Hel", suggest("Hel")[0])
        assertEquals("Hello", suggest("Hel")[1])
        assertEquals(listOf("abraham"), vocabulary(listOf("Abraham, abraham ok")))
    }
}
