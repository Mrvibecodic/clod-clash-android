package com.github.kr328.clash.design.util

import com.github.kr328.clash.core.model.LogMessage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// Номера строк журнала, где встречается запрос; регистр не важен. Журнал
// бывает в сотни тысяч строк — устаревший поиск прерывается, не дойдя до конца
suspend fun logMatches(messages: List<LogMessage>, query: String): IntArray {
    val needle = query.trim()

    if (needle.isEmpty()) return IntArray(messages.size) { it }

    val found = IntArrayBuilder()

    messages.forEachIndexed { index, message ->
        if (index % CANCEL_CHECK_LINES == 0) currentCoroutineContext().ensureActive()

        if (message.message.contains(needle, ignoreCase = true)) found += index
    }

    return found.toArray()
}

private class IntArrayBuilder {
    private var items = IntArray(64)
    private var size = 0

    operator fun plusAssign(value: Int) {
        if (size == items.size) items = items.copyOf(size * 2)

        items[size++] = value
    }

    fun toArray(): IntArray = items.copyOf(size)
}

private const val CANCEL_CHECK_LINES = 1024

// Где в строке стоит запрос — для подсветки; вхождения не перекрываются
fun matchRanges(text: String, query: String): List<IntRange> {
    val needle = query.trim()

    if (needle.isEmpty()) return emptyList()

    val ranges = mutableListOf<IntRange>()
    var from = 0

    while (true) {
        val at = text.indexOf(needle, from, ignoreCase = true)

        if (at < 0) break

        ranges += at until at + needle.length
        from = at + needle.length
    }

    return ranges
}
