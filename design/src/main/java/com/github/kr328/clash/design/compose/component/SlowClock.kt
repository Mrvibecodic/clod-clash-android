package com.github.kr328.clash.design.compose.component

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay

// Секунды для медленных украшений (мерцание, свечение): около 30 шагов в секунду
// вместо частоты экрана. NaN — украшения горят ровно: энергосбережение или
// анимации отключены в системе. Спрятанное (running = false) замирает как есть
@Composable
internal fun rememberSlowClock(running: Boolean): State<Float> {
    val context = LocalContext.current
    var still by remember(context) { mutableStateOf(context.wantsNoMotion()) }
    val seconds = remember { mutableFloatStateOf(if (still) Float.NaN else 0f) }

    LifecycleResumeEffect(context) {
        still = context.wantsNoMotion()

        onPauseOrDispose { }
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                still = context.wantsNoMotion()
            }
        }

        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        onDispose { context.unregisterReceiver(receiver) }
    }

    // Кадры Compose стоят, пока экран не на переднем плане, — цикл стоит вместе с ними
    LaunchedEffect(running, still) {
        if (still) {
            seconds.floatValue = Float.NaN

            return@LaunchedEffect
        }

        if (!running) return@LaunchedEffect

        val from = seconds.floatValue.takeUnless { it.isNaN() }?.let { (it * 1000).toLong() } ?: 0L
        var start = -1L

        while (true) {
            val now = withFrameMillis { now ->
                if (start < 0) start = now

                seconds.floatValue = (from + now - start) % WRAP_MS / 1000f

                now
            }

            // Шаги — по общей сетке времени: все часы экрана ждут одного и того же кадра
            delay(STEP_MS - now % STEP_MS)
        }
    }

    return seconds
}

private fun Context.wantsNoMotion(): Boolean =
    ContextCompat.getSystemService(this, PowerManager::class.java)?.isPowerSaveMode == true ||
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

private const val STEP_MS = 33L

// Кратно периоду свечения кнопки: на переходе через ноль оно не прыгает
private const val WRAP_MS = GLOW_PERIOD_MS * 1286
