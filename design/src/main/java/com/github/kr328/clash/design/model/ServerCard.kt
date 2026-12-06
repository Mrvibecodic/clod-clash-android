package com.github.kr328.clash.design.model

// Насколько видна строка списка: offset — её начало, как у строки ленивого
// списка, null — строка не разложена (далеко за краем); видно от start до end
enum class RowSight { Full, Partial, None }

fun rowSight(offset: Int?, size: Int, start: Int, end: Int): RowSight = when {
    offset == null || offset + size <= start || offset >= end -> RowSight.None
    offset >= start && offset + size <= end -> RowSight.Full
    else -> RowSight.Partial
}

// Карточка выбранного сервера над списком появляется, когда его строки не видно
// совсем, и прячется, когда строка видна целиком; у видной наполовину остаётся
// как была. Карточка сдвигает список на свою высоту — без этого запаса она бы
// мигала, пока строка на краю экрана
fun serverCardShown(shown: Boolean, sight: RowSight): Boolean = when (sight) {
    RowSight.Full -> false
    RowSight.None -> true
    RowSight.Partial -> shown
}
