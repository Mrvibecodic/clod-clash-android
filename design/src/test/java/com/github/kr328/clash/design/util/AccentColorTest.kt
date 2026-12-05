package com.github.kr328.clash.design.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class AccentColorTest {
    private val transparent = 0x00000000
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val red = 0xFFE53935.toInt()
    private val blue = 0xFF1E63E9.toInt()
    private val gray = 0xFF808080.toInt()
    private val yellow = 0xFFFACC15.toInt()

    private fun hue(color: Int): Float {
        val r = color shr 16 and 0xFF
        val g = color shr 8 and 0xFF
        val b = color and 0xFF
        val hi = max(r, max(g, b))
        val lo = min(r, min(g, b))
        val c = (hi - lo).toFloat()
        val h = when (hi) {
            r -> ((g - b) / c).mod(6f)
            g -> (b - r) / c + 2
            else -> (r - g) / c + 4
        }

        return h * 60
    }

    private fun near(expected: Float, actual: Float, tolerance: Float) {
        val d = abs(expected - actual) % 360
        assertTrue("hue $actual is not near $expected", min(d, 360 - d) <= tolerance)
    }

    @Test
    fun `цвет логотипа — его насыщенный цвет`() {
        val accent = accentOf(IntArray(100) { red })

        assertNotNull(accent)
        near(hue(red), hue(accent!!.main), 2f)
    }

    @Test
    fun `фон, белое и чёрное цвет не задают`() {
        val pixels = IntArray(100) { i ->
            when {
                i < 40 -> transparent
                i < 60 -> white
                i < 80 -> black
                else -> blue
            }
        }

        near(hue(blue), hue(accentOf(pixels)!!.main), 2f)
    }

    @Test
    fun `серый логотип своего цвета не имеет`() {
        assertNull(accentOf(IntArray(100) { gray }))
        assertNull(accentOf(IntArray(100) { if (it % 2 == 0) white else black }))
    }

    @Test
    fun `прозрачная картинка цвета не имеет`() {
        assertNull(accentOf(IntArray(100) { transparent }))
        assertNull(accentOf(IntArray(0)))
    }

    @Test
    fun `одна цветная точка на сером логотипе — не цвет бренда`() {
        assertNull(accentOf(IntArray(1000) { if (it == 0) red else gray }))
    }

    @Test
    fun `второй цвет — другой оттенок логотипа`() {
        val accent = accentOf(IntArray(100) { if (it < 70) red else blue })!!

        near(hue(red), hue(accent.main), 2f)
        near(hue(blue), hue(accent.second), 2f)
    }

    @Test
    fun `одноцветному логотипу второй цвет достраивается поворотом оттенка`() {
        val accent = accentOf(IntArray(100) { red })!!

        near(hue(red) + 40f, hue(accent.second), 4f)
    }

    @Test
    fun `цвет монограммы один и тот же для одного названия`() {
        assertEquals(monogramAccent("Работа"), monogramAccent("Работа"))
        assertTrue(monogramAccent("Работа") != monogramAccent("Дом"))
    }

    @Test
    fun `монограмма — первая буква или цифра`() {
        assertEquals("Р", monogramOf("работа"))
        assertEquals("N", monogramOf("🇳🇱 Nebula"))
        assertEquals("3", monogramOf("«3 сервера»"))
        assertEquals("𝔸", monogramOf("𝔸lpha"))
        assertNull(monogramOf("🚀 —"))
        assertNull(monogramOf(""))
    }

    @Test
    fun `жёлтый на светлом фоне темнеет до различимого, оттенок прежний`() {
        val background = 0xFFF6F2FA.toInt()
        val fixed = ensureContrast(yellow, background)

        assertTrue(contrast(fixed, background) >= 3.0)
        near(hue(yellow), hue(fixed), 6f)
    }

    @Test
    fun `тёмно-синий на тёмном фоне светлеет до различимого`() {
        val background = 0xFF131318.toInt()
        val navy = 0xFF1E1B4B.toInt()
        val fixed = ensureContrast(navy, background)

        assertTrue(contrast(fixed, background) >= 3.0)
        assertTrue(luminance(fixed) > luminance(navy))
    }

    @Test
    fun `различимый цвет не меняется`() {
        assertEquals(blue, ensureContrast(blue, white))
    }

    @Test
    fun `на жёлтом — тёмный текст, на синем — белый`() {
        assertTrue(luminance(contentOn(yellow)) < 0.05)
        assertEquals(white, contentOn(blue))
    }

    @Test
    fun `логотип-плашка с непрозрачными углами`() {
        assertTrue(hasOpaqueCorners(IntArray(16) { red }, 4, 4))
        assertFalse(hasOpaqueCorners(IntArray(16) { if (it == 0) transparent else red }, 4, 4))
        assertFalse(hasOpaqueCorners(IntArray(3), 4, 4))
    }

    @Test
    fun `размытие растекается от центра и не трогает пустые края`() {
        val size = 9
        val pixels = IntArray(size * size)
        pixels[4 * size + 4] = red

        val result = blurred(pixels, size, 1)

        assertEquals(size * size, result.size)
        assertTrue(result[4 * size + 4] ushr 24 in 1..254)
        assertTrue(result[4 * size + 5] ushr 24 > 0)
        assertEquals(0, result[0] ushr 24)
        // Прозрачные соседи не затемняют цвет: он остаётся красным
        near(hue(red), hue(result[4 * size + 5] or (0xFF shl 24)), 2f)
    }
}
