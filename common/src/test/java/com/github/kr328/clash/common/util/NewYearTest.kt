package com.github.kr328.clash.common.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class NewYearTest {
    private val moscow = TimeZone.getTimeZone("Europe/Moscow")
    private val utc = TimeZone.getTimeZone("UTC")

    private fun at(zone: TimeZone, year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int, millis: Int = 0): Long =
        Calendar.getInstance(zone).apply {
            clear()
            set(year, month, day, hour, minute, second)
            set(Calendar.MILLISECOND, millis)
        }.timeInMillis

    @Test
    fun `season is december and january by local date`() {
        val cases = listOf(
            at(moscow, 2026, Calendar.NOVEMBER, 30, 23, 59, 59, 999) to false,
            at(moscow, 2026, Calendar.DECEMBER, 1, 0, 0, 0) to true,
            at(moscow, 2026, Calendar.DECEMBER, 31, 23, 59, 59) to true,
            at(moscow, 2027, Calendar.JANUARY, 1, 0, 0, 0) to true,
            at(moscow, 2027, Calendar.JANUARY, 31, 23, 59, 59, 999) to true,
            at(moscow, 2027, Calendar.FEBRUARY, 1, 0, 0, 0) to false,
            at(moscow, 2028, Calendar.FEBRUARY, 29, 12, 0, 0) to false,
            at(moscow, 2026, Calendar.JULY, 15, 12, 0, 0) to false,
        )

        cases.forEach { (time, expected) ->
            assertEquals(expected, newYearSeason(time, moscow))
        }
    }

    @Test
    fun `the boundary follows the phone zone`() {
        // 30 ноября 22:30 UTC — в Москве уже 1 декабря
        val instant = at(utc, 2026, Calendar.NOVEMBER, 30, 22, 30, 0)

        assertEquals(false, newYearSeason(instant, utc))
        assertEquals(true, newYearSeason(instant, moscow))
    }

    @Test
    fun `switched off setting wins over the season`() {
        val december = at(moscow, 2026, Calendar.DECEMBER, 15, 12, 0, 0)
        val march = at(moscow, 2027, Calendar.MARCH, 15, 12, 0, 0)

        assertEquals(true, newYearDecor(true, december, moscow))
        assertEquals(false, newYearDecor(false, december, moscow))
        assertEquals(false, newYearDecor(true, march, moscow))
    }
}
