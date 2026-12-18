package com.github.kr328.clash.core.util

import com.github.kr328.clash.core.model.LogMessage
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import java.util.Date

// Очередь строк журнала, которая не ждёт читателя: ждать нельзя ни ядру (встанет
// весь его журнал), ни записи. Не вместившиеся строки считаются, и их число едет
// со следующей принятой строкой, а не отдельным элементом — иначе отметка
// занимала бы место строки
class LogcatQueue(capacity: Int) {
    class Line(val log: LogMessage, val dropped: Int) {
        fun gapNotice(reason: String): LogMessage? = gapNotice(dropped, reason, log.time)
    }

    private val channel = Channel<Line>(capacity)

    private var dropped = 0

    val lines: ReceiveChannel<Line> get() = channel

    @OptIn(DelicateCoroutinesApi::class)
    val isClosed: Boolean get() = channel.isClosedForSend

    // Возвращает, началась ли этой строкой новая серия потерь
    @Synchronized
    fun offer(log: LogMessage): Boolean {
        val result = channel.trySend(Line(log, dropped))

        if (result.isSuccess) {
            dropped = 0

            return false
        }

        if (result.isClosed) return false

        return dropped++ == 0
    }

    // Потери в самом хвосте: следующей строки, с которой уехало бы их число, уже не будет
    @Synchronized
    fun takeDropped(): Int = dropped.also { dropped = 0 }

    fun close() {
        channel.close()
    }

    companion object {
        fun gapNotice(dropped: Int, reason: String, time: Date): LogMessage? =
            if (dropped > 0) LogMessage(LogMessage.Level.Warning, "[APP] $dropped log lines dropped, $reason", time) else null
    }
}

// Пачка кончается и по весу (длине строк), с перебором не больше одного элемента:
// одна пачка — одна транзакция binder, а у неё общий на процесс предел ~1 МБ
suspend fun <T : Any> ReceiveChannel<T>.receiveBatch(max: Int, budget: Int, weight: (T) -> Int): List<T> {
    val first = receive()
    val batch = mutableListOf(first)
    var used = weight(first)

    while (batch.size < max && used < budget) {
        val next = tryReceive().getOrNull() ?: break

        batch += next
        used += weight(next)
    }

    return batch
}
