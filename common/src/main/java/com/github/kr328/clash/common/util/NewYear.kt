package com.github.kr328.clash.common.util

import java.util.Calendar
import java.util.TimeZone

// Декабрь и январь по часам телефона
fun newYearSeason(nowMillis: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
    val month = Calendar.getInstance(zone).apply { timeInMillis = nowMillis }.get(Calendar.MONTH)

    return month == Calendar.DECEMBER || month == Calendar.JANUARY
}

fun newYearDecor(enabled: Boolean, nowMillis: Long, zone: TimeZone = TimeZone.getDefault()): Boolean =
    enabled && newYearSeason(nowMillis, zone)
