package com.github.kr328.clash.core.util

import com.github.kr328.clash.core.model.LogMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class LogcatQueueTest {
    private fun line(text: String, time: Long = 1) = LogMessage(LogMessage.Level.Debug, text, Date(time))

    private fun LogcatQueue.take(): LogcatQueue.Line = lines.tryReceive().getOrThrow()

    @Test
    fun `lines that did not fit are counted onto the next accepted line`() {
        val queue = LogcatQueue(2)

        assertFalse(queue.offer(line("a")))
        assertFalse(queue.offer(line("b")))
        assertTrue(queue.offer(line("lost 1")))
        assertFalse(queue.offer(line("lost 2")))
        assertFalse(queue.offer(line("lost 3")))

        assertEquals(0, queue.take().dropped)
        assertEquals(0, queue.take().dropped)

        assertFalse(queue.offer(line("c", time = 7)))

        val next = queue.take()

        assertEquals("c", next.log.message)
        assertEquals(3, next.dropped)

        val notice = next.gapNotice("reason")!!

        assertEquals(LogMessage.Level.Warning, notice.level)
        assertEquals("[APP] 3 log lines dropped, reason", notice.message)
        assertEquals(Date(7), notice.time)

        // Счёт сброшен: следующая строка идёт без отметки, новая серия потерь снова отмечается
        assertFalse(queue.offer(line("d")))
        assertNull(queue.take().gapNotice("reason"))

        assertFalse(queue.offer(line("e")))
        assertFalse(queue.offer(line("f")))
        assertTrue(queue.offer(line("lost again")))
    }

    // Отметка о потерях не занимает отдельного места в очереди: каждая строка —
    // ровно один элемент, сколько бы строк ни было потеряно перед ней
    @Test
    fun `drop count does not take a slot of its own`() {
        val queue = LogcatQueue(1)

        queue.offer(line("a"))
        repeat(100) { queue.offer(line("lost")) }

        queue.take()

        queue.offer(line("b"))

        assertEquals(100, queue.take().dropped)
        assertTrue(queue.lines.tryReceive().isFailure)
    }

    // Строки после конца записи — не потери от переполнения
    @Test
    fun `closed queue rejects lines without counting them`() {
        val queue = LogcatQueue(4)

        queue.close()

        assertTrue(queue.isClosed)
        assertFalse(queue.offer(line("late")))
        assertEquals(0, queue.takeDropped())
    }

    // Читатель в службе гасит подписку отменой канала: по isClosed мост бросает
    // из received(), и только так горутина подписки в ядре выходит
    @Test
    fun `cancelled reader closes the queue for the core`() {
        val queue = LogcatQueue(4)

        queue.offer(line("a"))
        queue.lines.cancel()

        assertTrue(queue.isClosed)
    }

    @Test
    fun `losses at the very end are handed over once`() {
        val queue = LogcatQueue(1)

        queue.offer(line("a"))
        queue.offer(line("lost 1"))
        queue.offer(line("lost 2"))

        assertEquals(2, queue.takeDropped())
        assertEquals(0, queue.takeDropped())
        assertNull(LogcatQueue.gapNotice(0, "reason", Date(1)))
        assertEquals("[APP] 2 log lines dropped, reason", LogcatQueue.gapNotice(2, "reason", Date(1))!!.message)
    }

    @Test
    fun `batch takes what has piled up, no more than max, and leaves the rest queued`() = runBlocking {
        val queue = LogcatQueue(8)

        repeat(5) { queue.offer(line("$it")) }

        assertEquals(listOf("0", "1", "2"), queue.lines.receiveBatch(3, Int.MAX_VALUE) { 1 }.map { it.log.message })
        assertEquals(listOf("3", "4"), queue.lines.receiveBatch(3, Int.MAX_VALUE) { 1 }.map { it.log.message })
    }

    @Test
    fun `batch waits for the first line`() = runBlocking {
        val queue = LogcatQueue(8)

        val batch = async { queue.lines.receiveBatch(3, Int.MAX_VALUE) { 1 } }

        yield()
        assertFalse(batch.isCompleted)

        queue.offer(line("late"))

        assertEquals(listOf("late"), batch.await().map { it.log.message })
    }

    @Test
    fun `batch stops once its weight is reached, taking at most one line over`() = runBlocking {
        val queue = LogcatQueue(8)

        listOf("aaaa", "bbbb", "cc", "d").forEach { queue.offer(line(it)) }

        assertEquals(listOf("aaaa", "bbbb"), queue.lines.receiveBatch(8, 5) { it.log.message.length }.map { it.log.message })
        assertEquals(listOf("cc", "d"), queue.lines.receiveBatch(8, 5) { it.log.message.length }.map { it.log.message })
    }
}
