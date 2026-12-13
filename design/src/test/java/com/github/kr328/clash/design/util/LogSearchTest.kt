package com.github.kr328.clash.design.util

import com.github.kr328.clash.core.model.LogMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class LogSearchTest {
    private fun line(text: String) = LogMessage(LogMessage.Level.Info, text, Date(0))

    private val messages = listOf(
        line("[TCP] dial example.com:443 error: timeout"),
        line("Start initial configuration"),
        line("[UDP] example.org:53 --> DIRECT"),
    )

    private fun matches(lines: List<LogMessage>, query: String) = runBlocking { logMatches(lines, query).toList() }

    @Test
    fun emptyQueryKeepsEveryLine() {
        assertEquals(listOf(0, 1, 2), matches(messages, ""))
        assertEquals(listOf(0, 1, 2), matches(messages, "   "))
    }

    @Test
    fun findsLinesIgnoringCaseAndEdgeSpaces() {
        assertEquals(listOf(0, 2), matches(messages, " EXAMPLE "))
        assertEquals(listOf(1), matches(messages, "initial"))
    }

    @Test
    fun nothingFound() {
        assertEquals(emptyList<Int>(), matches(messages, "proxy"))
        assertEquals(emptyList<Int>(), matches(emptyList(), "proxy"))
    }

    @Test
    fun manyMatchesInLongLog() {
        val long = List(5000) { line(if (it % 2 == 0) "dial example.com" else "other") }

        assertEquals((0 until 5000 step 2).toList(), matches(long, "example"))
    }

    @Test
    fun outdatedSearchStops() = runBlocking {
        val owner = Job()
        var finished = false
        var read = 0

        // Запрос сменился, пока шёл поиск: строка 10 отменяет его
        val lines = object : AbstractList<LogMessage>() {
            override val size = 5000

            override fun get(index: Int): LogMessage {
                read++

                if (index == 10) owner.cancel()

                return line("dial example.com")
            }
        }

        launch(owner) {
            logMatches(lines, "example")

            finished = true
        }.join()

        assertFalse(finished)
        assertTrue(read < 2048)
    }

    @Test
    fun rangesOfEveryOccurrence() {
        assertEquals(listOf(0..1, 6..7), matchRanges("ab cd AB", "ab"))
        assertEquals(listOf(0..1, 2..3), matchRanges("aaaa", "aa"))
        assertEquals(emptyList<IntRange>(), matchRanges("text", " "))
        assertEquals(emptyList<IntRange>(), matchRanges("text", "x y"))
    }
}
