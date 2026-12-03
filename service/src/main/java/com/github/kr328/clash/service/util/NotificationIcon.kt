package com.github.kr328.clash.service.util

import android.content.Context
import com.github.kr328.clash.common.util.newYearDecor
import com.github.kr328.clash.service.R
import com.github.kr328.clash.service.store.ServiceStore

fun notificationIcon(newYear: Boolean): Int =
    if (newYear) R.drawable.ic_logo_service_newyear else R.drawable.ic_logo_service

// Из главного процесса чтение хранилища — вызов в :background: не с главного потока
fun Context.newYearIconNow(): Boolean =
    newYearDecor(ServiceStore(this).newYearDecor, System.currentTimeMillis())

fun Context.notificationIconNow(): Int = notificationIcon(newYearIconNow())
