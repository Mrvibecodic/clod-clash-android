package com.github.kr328.clash.design.util

import org.junit.Assert.assertEquals
import org.junit.Test

class GroupLabelTest {
    private fun check(name: String, emoji: String?, text: String) {
        assertEquals(GroupLabel(emoji, text), groupLabel(name))
    }

    @Test
    fun `название без эмодзи остаётся текстом`() {
        check("Автовыбор", null, "Автовыбор")
    }

    @Test
    fun `пустое название`() {
        check("", null, "")
    }

    @Test
    fun `флаг в начале отделяется от текста`() {
        check("🇩🇪 Германия", "🇩🇪", "Германия")
    }

    @Test
    fun `разделитель после флага не остаётся в тексте`() {
        check("🇩🇪 · Германия", "🇩🇪", "Германия")
        check("🇩🇪 - Германия", "🇩🇪", "Германия")
    }

    @Test
    fun `из нескольких эмодзи подряд отделяется только первый`() {
        check("🇩🇪🔥 Германия Premium", "🇩🇪", "🔥 Германия Premium")
        check("🇩🇪🇳🇱", "🇩🇪", "🇳🇱")
    }

    @Test
    fun `название только из эмодзи`() {
        check("🎮", "🎮", "")
        check("🇫🇮", "🇫🇮", "")
    }

    @Test
    fun `эмодзи в конце или в середине не трогается`() {
        check("Резерв ⚡", null, "Резерв ⚡")
        check("Игры 🎮 и видео", null, "Игры 🎮 и видео")
    }

    @Test
    fun `одиночная буква флага не считается эмодзи`() {
        check("🇩 Группа", null, "🇩 Группа")
    }

    @Test
    fun `эмодзи с вариантом показа, оттенком кожи и составной`() {
        check("▶️ YouTube", "▶️", "YouTube")
        check("👍🏽 Хорошие", "👍🏽", "Хорошие")
        check("👨‍👩‍👧 Семья", "👨‍👩‍👧", "Семья")
        check("🏳️‍🌈 Радуга", "🏳️‍🌈", "Радуга")
    }

    @Test
    fun `флаг области из тегов`() {
        check("🏴󠁧󠁢󠁥󠁮󠁧󠁿 Англия", "🏴󠁧󠁢󠁥󠁮󠁧󠁿", "Англия")
    }

    @Test
    fun `цифра-кнопка считается эмодзи, а просто цифра — нет`() {
        check("1️⃣ Первая", "1️⃣", "Первая")
        check("1 Первая", null, "1 Первая")
        check("1️ Первая", null, "1️ Первая")
    }

    @Test
    fun `пробел в начале не даёт эмодзи`() {
        check(" 🇩🇪 Германия", null, " 🇩🇪 Германия")
    }

    @Test
    fun `символы, похожие на эмодзи, но не эмодзи, остаются текстом`() {
        check("✓ Рабочие", null, "✓ Рабочие")
        check("☆ Избранное", null, "☆ Избранное")
        check("➜ Прочее", null, "➜ Прочее")
    }

    @Test
    fun `знак с текстовым видом без FE0F остаётся текстом`() {
        check("✔ Проверенные", null, "✔ Проверенные")
        check("™ Premium", null, "™ Premium")
        check("© Студия", null, "© Студия")
        check("↔ Балансировка", null, "↔ Балансировка")
        check("▶ Видео", null, "▶ Видео")
        check("♥‍Группа", null, "♥‍Группа")
    }

    @Test
    fun `знак с текстовым видом становится эмодзи с FE0F, оттенком кожи или в составе`() {
        check("✔️ Проверенные", "✔️", "Проверенные")
        check("✈️ Telegram", "✈️", "Telegram")
        check("☝🏽 Один", "☝🏽", "Один")
        check("❤‍🔥 Горячие", "❤‍🔥", "Горячие")
    }

    @Test
    fun `FE0E после эмодзи просит текст — кружка нет`() {
        check("▶︎ Видео", null, "▶︎ Видео")
        check("🎮︎ Игры", null, "🎮︎ Игры")
    }

    @Test
    fun `решётка-кнопка считается эмодзи`() {
        check("#️⃣ Все", "#️⃣", "Все")
    }

    @Test
    fun `другие разделители после эмодзи тоже убираются`() {
        check("🇩🇪 – Германия", "🇩🇪", "Германия")
        check("🇩🇪 | Германия", "🇩🇪", "Германия")
        check("🇩🇪: Германия", "🇩🇪", "Германия")
    }

    @Test
    fun `обрывок составного эмодзи не оставляет невидимый знак в тексте`() {
        check("👨\u200DГруппа", "👨", "Группа")
    }

    @Test
    fun `одиночная половинка суррогатной пары не роняет разбор`() {
        check("\uD83C", null, "\uD83C")
        check("🇩\uD83C", null, "🇩\uD83C")
        check("👨\u200D\uD83D", "👨", "\uD83D")
    }

    private val de = groupLabel("🇩🇪 Германия")

    @Test
    fun `без кружка видно полное название`() {
        assertEquals("Германия Premium", compactChipText("Германия Premium", groupLabel("Германия Premium"), avatar = false, unique = true, expanded = false))
        assertEquals("🇩🇪 Германия", compactChipText("🇩🇪 Германия", de, avatar = false, unique = true, expanded = false))
    }

    @Test
    fun `кружок без выбора — без названия, выбранный — с названием без эмодзи`() {
        assertEquals(null, compactChipText("🇩🇪 Германия", de, avatar = true, unique = true, expanded = false))
        assertEquals("Германия", compactChipText("🇩🇪 Германия", de, avatar = true, unique = true, expanded = true))
    }

    @Test
    fun `одинаковый кружок у нескольких групп — название видно всегда`() {
        assertEquals("Германия", compactChipText("🇩🇪 Германия", de, avatar = true, unique = false, expanded = false))
    }

    @Test
    fun `название из одного эмодзи — только кружок`() {
        val game = groupLabel("🎮")

        assertEquals(null, compactChipText("🎮", game, avatar = true, unique = true, expanded = true))
        assertEquals(null, compactChipText("🎮", game, avatar = true, unique = false, expanded = false))
    }

    @Test
    fun `значок без эмодзи — у выбранной группы название целиком`() {
        assertEquals("YouTube", compactChipText("YouTube", groupLabel("YouTube"), avatar = true, unique = true, expanded = true))
    }
}
