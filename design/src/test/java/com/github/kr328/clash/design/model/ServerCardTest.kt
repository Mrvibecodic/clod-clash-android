package com.github.kr328.clash.design.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerCardTest {
    // Список с отступом сверху 20: видно от -20 до 1000, строка высотой 100
    private fun sight(offset: Int?) = rowSight(offset, 100, start = -20, end = 1000)

    @Test
    fun `строка не разложена или за краем — её не видно`() {
        assertEquals(RowSight.None, sight(null))
        assertEquals(RowSight.None, sight(-120))
        assertEquals(RowSight.None, sight(1000))
        assertEquals(RowSight.None, sight(1500))
    }

    @Test
    fun `строка целиком в окне видна полностью, и на самой границе тоже`() {
        assertEquals(RowSight.Full, sight(0))
        assertEquals(RowSight.Full, sight(-20))
        assertEquals(RowSight.Full, sight(900))
    }

    @Test
    fun `строка, задетая краем, видна наполовину`() {
        assertEquals(RowSight.Partial, sight(-21))
        assertEquals(RowSight.Partial, sight(-119))
        assertEquals(RowSight.Partial, sight(901))
        assertEquals(RowSight.Partial, sight(999))
    }

    @Test
    fun `карточка есть, пока строки не видно, и пропадает, когда видна целиком`() {
        assertTrue(serverCardShown(shown = false, RowSight.None))
        assertTrue(serverCardShown(shown = true, RowSight.None))
        assertFalse(serverCardShown(shown = true, RowSight.Full))
        assertFalse(serverCardShown(shown = false, RowSight.Full))
    }

    @Test
    fun `наполовину видная строка карточку не трогает`() {
        assertTrue(serverCardShown(shown = true, RowSight.Partial))
        assertFalse(serverCardShown(shown = false, RowSight.Partial))
    }

    @Test
    fun `строка у нижнего края не заставляет карточку мигать`() {
        // Строка уходит вниз: сначала край, потом за экран — карточка появилась
        // и сократила окно на свою высоту (150), строка всё так же за краем
        var shown = false
        shown = serverCardShown(shown, sight(950))
        assertFalse(shown)
        shown = serverCardShown(shown, sight(1010))
        assertTrue(shown)
        shown = serverCardShown(shown, rowSight(1010, 100, start = -20, end = 850))
        assertTrue(shown)

        // Обратно: строка входит снизу наполовину — карточка остаётся, целиком —
        // уходит, окно растёт, и строка остаётся видна целиком
        shown = serverCardShown(shown, rowSight(800, 100, start = -20, end = 850))
        assertTrue(shown)
        shown = serverCardShown(shown, rowSight(700, 100, start = -20, end = 850))
        assertFalse(shown)
        shown = serverCardShown(shown, sight(700))
        assertFalse(shown)
    }
}
