package com.github.kr328.clash.design.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardTest {
    @Test
    fun takesFirstNonEmptyLineTrimmed() {
        assertEquals(
            "https://example.com/sub/abc",
            firstLineOf("\n   \n  https://example.com/sub/abc  \nвторая строка"),
        )
    }

    @Test
    fun handlesWindowsLineBreaks() {
        assertEquals("https://example.com/a", firstLineOf("https://example.com/a\r\nhttps://example.com/b"))
    }

    @Test
    fun nothingToPaste() {
        assertNull(firstLineOf(null))
        assertNull(firstLineOf(""))
        assertNull(firstLineOf(" \n\t\n "))
    }
}
