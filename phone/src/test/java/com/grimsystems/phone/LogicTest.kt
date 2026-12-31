package com.grimsystems.phone

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    private fun e(id: Long, n: String, type: Int) = Entry(id, n, type, 0, 0)

    @Test fun backToBackCallsFoldButMissedStayApart() {
        val g = group(listOf(e(1, "1", 2), e(2, "1", 1), e(3, "1", MISSED), e(4, "2", 2)))
        assertEquals(listOf(2, 1, 1), g.map { it.entries.size })
        assertTrue(g[1].missed)
    }

    @Test fun durations() {
        assertEquals("00:05", clock(5))
        assertEquals("1:01:01", clock(3661))
    }

    @Test fun search() {
        assertTrue(matches("Ama Mensah", listOf("+233 24 000 1111"), "ama"))
        assertTrue(matches("Ama", listOf("+233 24 000 1111"), "240001"))
        assertFalse(matches("Ama", listOf("024"), "kofi"))
    }
}
