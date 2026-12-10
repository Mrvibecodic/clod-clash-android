package com.github.kr328.clash.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.VpnService
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import com.github.kr328.clash.common.Global
import com.github.kr328.clash.common.compat.registerReceiverCompat
import com.github.kr328.clash.common.constants.Intents
import com.github.kr328.clash.common.constants.Permissions
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.service.clash.ModuleFailureSink
import com.github.kr328.clash.service.clash.module.CloseModule
import com.github.kr328.clash.service.clash.module.StaticNotificationModule
import com.github.kr328.clash.service.freeze.FreezeChecks
import com.github.kr328.clash.service.report.ClientReports
import com.github.kr328.clash.service.store.ServiceStore
import com.github.kr328.clash.service.subscription.reportSubscriptionAlerts
import com.github.kr328.clash.service.util.sendClashStarted
import com.github.kr328.clash.service.util.sendClashStarting
import com.github.kr328.clash.service.util.sendClashStopped
import com.github.kr328.clash.service.util.withStoredLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

enum class StartCommandOutcome {
    Rejected,
    StopSticky,
    StopStartFailed,
    StartSession,
    Remember,
    Ignore,
}

enum class AfterStopOutcome {
    Done,
    StartSession,
    Abandon,
}

fun startCommandOutcome(
    rejected: Boolean,
    stopping: Boolean,
    systemStart: Boolean,
    stickyAllowed: Boolean,
    startFailed: Boolean,
    stopped: Boolean,
): StartCommandOutcome = when {
    rejected -> StartCommandOutcome.Rejected
    stopping -> StartCommandOutcome.Remember
    systemStart && !stickyAllowed -> StartCommandOutcome.StopSticky
    startFailed -> StartCommandOutcome.StopStartFailed
    stopped -> StartCommandOutcome.StartSession
    else -> StartCommandOutcome.Ignore
}

// Постоянный VPN система запускает с этим действием, свои запуски — без него.
// Спросить isAlwaysOn при старте нельзя: система отвечает только поднятому VPN
fun isAlwaysOnStart(action: String?): Boolean = action == VpnService.SERVICE_INTERFACE

// Заголовок уведомления об остановке с причиной; null — молча (сессию
// пользователь запускал с экрана, и она не поднялась: причину покажет экран)
fun stopNoticeTitle(wasReady: Boolean, systemStarted: Boolean, unattended: Boolean): Int? = when {
    wasReady -> R.string.clod_stopped_title
    systemStarted || unattended -> R.string.clod_start_failed
    else -> null
}

enum class ModuleFailureOutcome { Ignore, Restart, Fail }

// Отказ модуля сворачивающейся или прежней сессии — следствие остановки: не
// перезапуск и не причина; живой — перезапуск, пока хватает бюджета модуля,
// иначе причина остановки
fun moduleFailureOutcome(live: Boolean, sessionAlive: Boolean, tryRestart: () -> Boolean): ModuleFailureOutcome = when {
    !live || !sessionAlive -> ModuleFailureOutcome.Ignore
    tryRestart() -> ModuleFailureOutcome.Restart
    else -> ModuleFailureOutcome.Fail
}

fun afterStopOutcome(
    restartRequested: Boolean,
    stickyAllowed: Boolean,
): AfterStopOutcome = when {
    !restartRequested -> AfterStopOutcome.Done
    !stickyAllowed -> AfterStopOutcome.Abandon
    else -> AfterStopOutcome.StartSession
}

class SessionLifecycle(
    private val service: Service,
    private val scope: CoroutineScope,
    private val launchRuntime: (ModuleFailureSink, afterModules: () -> Unit) -> Unit,
) {
    @Volatile
    var reason: String? = null

    var systemStarted = false

    @Volatile
    var unattendedStart = false

    @Volatile
    var wasReady = false

    // Номер сессии: отказ модуля прежней сессии не становится причиной новой
    @Volatile
    private var generation = 0

    // Причина и готовность сессии меняются под ним: отказ модуля прежней сессии
    // не становится причиной новой, готовность не взводится после остановки
    private val stateLock = Any()

    // Признак остановки и отложенная команда старта меняются только вместе:
    // команда, пришедшая во время остановки, не остаётся в слоте, который уже прочитан
    private val startLock = Any()

    @Volatile
    private var failureShown = false

    @Volatile
    private var systemProxyRefused = false

    @Volatile
    private var restartedBySystem = false

    var rejected = false
        private set

    private var sessionStartedAt: Long = 0

    private var startFailed = false

    private var wantedByUser = false

    private val stopNotified = AtomicBoolean(false)

    private val stopping = AtomicBoolean(false)

    private val pendingStart = AtomicReference<PendingStart?>(null)

    @Volatile
    private var destroyed = false

    @Volatile
    private var lastStartId = -1

    @Volatile
    private var stopId = -1

    private var stopRequestHolder: BroadcastReceiver? = null

    val stopped: Boolean
        get() = stopNotified.get()

    fun notifyStopped() {
        synchronized(stateLock) {
            if (!stopNotified.compareAndSet(false, true))
                return

            StatusProvider.serviceReady = false
        }

        StatusProvider.startupStage = null
        StatusProvider.currentProfileUuid = null
        StatusProvider.restartedBySystem = false
        StatusProvider.systemProxyRefused = false
        StatusProvider.serviceRunning = false

        FreezeChecks.sessionStopped()
        ClientReports.sessionStopped()

        val failure = reason
        val title = stopNoticeTitle(wasReady, systemStarted, unattendedStart)

        // До рассылки: открытый экран по ней снимает это уведомление и сам
        // показывает причину
        if (failure != null && title != null) {
            StaticNotificationModule.notifyStartFailed(service, failure, title)

            failureShown = true
        }

        service.sendClashStopped(failure)

        reportAlerts()
    }

    // Оповещения о подписке проверяет служба, хозяйка их данных, на каждой
    // остановке сессии — открыт экран или нет.
    private fun reportAlerts() {
        val uuid = ServiceStore(service).activeProfile ?: return
        val context = service.applicationContext.withStoredLocale()

        Global.launch {
            context.reportSubscriptionAlerts(uuid)
        }
    }

    // Вход системного прокси поднимается при каждом открытии туннеля, и признак
    // «недоступен» следует за последним подъёмом: у готовой сессии он публикуется
    // сразу, у запускающейся — вместе с готовностью.
    fun noteSystemProxy(refused: Boolean) {
        systemProxyRefused = refused

        if (StatusProvider.serviceReady) {
            StatusProvider.systemProxyRefused = refused
        }
    }

    // Причина остановки — первое, что случилось с живой сессией. Отмена и отказ на уже
    // сворачиваемой (отзыв VPN, уничтожение службы: туннель закрыт, а пересборка ещё
    // шла) — следствие остановки: в журнал, но причину они не переписывают.
    suspend fun recordFailure(e: Exception) {
        if (!currentCoroutineContext().isActive) {
            Log.i("Runtime stopped: ${e.message}", e)

            return
        }

        Log.e("Create clash runtime: ${e.message}", e)

        if (reason == null) {
            reason = e.message ?: e.javaClass.simpleName
        }
    }

    // Отказ модуля, гасящий рантайм, тело видит только как отмену: причину
    // сообщает сам рантайм
    private fun moduleFailed(session: Int, module: String, e: Exception, live: Boolean, tryRestart: () -> Boolean): Boolean {
        synchronized(stateLock) {
            val sessionAlive = !stopping.get() && !stopNotified.get() && session == generation

            return when (moduleFailureOutcome(live, sessionAlive, tryRestart)) {
                ModuleFailureOutcome.Ignore -> {
                    Log.i("Module $module failed on stopped session: ${e.message}", e)

                    ServiceLog.mark("module failed: $module")

                    false
                }
                ModuleFailureOutcome.Restart -> {
                    Log.w("Module $module failed, restarting: ${e.message}", e)

                    ServiceLog.mark("module restarted: $module")

                    true
                }
                ModuleFailureOutcome.Fail -> {
                    Log.e("Module $module failed: ${e.message}", e)

                    ServiceLog.mark("module failed: $module")

                    if (reason == null) {
                        reason = e.message ?: e.javaClass.simpleName
                    }

                    false
                }
            }
        }
    }

    fun notifyReady() {
        // Остановка во время подъёма туннеля (уничтожение службы, отзыв) уже
        // прошла: готовность не взводится, иначе экран показывал бы
        // «подключено» у остановленной службы
        // Публикация целиком под замком: «запущено» не уходит после «остановлено»
        // и не снимает уведомление о причине остановки
        synchronized(stateLock) {
            if (stopNotified.get()) return

            StatusProvider.startupStage = null
            StatusProvider.restartedBySystem = restartedBySystem
            StatusProvider.systemProxyRefused = systemProxyRefused
            StatusProvider.serviceReady = true

            ServiceStore(service).stickyRestarts = ""

            unattendedStart = false

            wasReady = true

            StaticNotificationModule.cancelStartFailed(service)

            service.sendClashStarted()
        }
    }

    fun notifyStage(stage: String) {
        synchronized(stateLock) {
            if (stopNotified.get()) return

            StatusProvider.startupStage = stage

            service.sendClashStarting(stage)
        }
    }

    fun claimUserIntent() {
        wantedByUser = StatusProvider.shouldStartClashOnBoot
    }

    fun rejectStart() {
        rejected = true

        StaticNotificationModule.createNotificationChannel(service)

        if (StaticNotificationModule.notifyRejectedNotification(service)) {
            ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }

        service.stopSelf()
    }

    private fun stickyRestartAllowed(): Boolean {
        if (!wantedByUser) {
            ServiceLog.mark("sticky restart refused: stopped by user")

            return false
        }

        val store = ServiceStore(service)
        val restart = store.recordStickyRestart(SystemClock.elapsedRealtime(), STICKY_RESTART_WINDOW_MS, STICKY_RESTART_LIMIT)
        val count = restart.count

        if (!restart.withinLimit) {
            store.stickyRestarts = ""

            reason = service.getString(R.string.clod_crash_loop, count)

            ServiceLog.mark("sticky restart refused: $count restarts in window")

            return false
        }

        return true
    }

    fun startSession() {
        // Отказ модуля прежней сессии не должен стать причиной этой
        val session = synchronized(stateLock) {
            reason = null

            ++generation
        }

        holdStopRequests()

        stopNotified.set(false)

        wasReady = false
        failureShown = false

        restartedBySystem = false
        systemProxyRefused = false

        StatusProvider.serviceReady = false
        StatusProvider.serviceRunning = true

        sessionStartedAt = ServiceStore(service).markSessionStarted()

        if (!StaticNotificationModule.notifyLoadingNotification(service)) {
            startFailed = true

            reason = service.getString(R.string.clod_foreground_denied)

            notifyStopped()

            service.stopSelf()

            return
        }

        launchRuntime(
            { module, e, live, tryRestart -> moduleFailed(session, module, e, live, tryRestart) },
            ::finishSession,
        )
    }

    fun onStartCommand(systemStart: Boolean, unattended: Boolean, startId: Int): StartCommandOutcome {
        val pending = synchronized(startLock) {
            val pending = !rejected && stopping.get()

            if (pending) {
                val held = pendingStart.get()

                pendingStart.set(
                    PendingStart(
                        startId = startId,
                        bySystem = systemStart && (held?.bySystem ?: true),
                        unattended = unattended || held?.unattended == true,
                    ),
                )
            } else {
                lastStartId = startId

                pendingStart.set(null)
            }

            pending
        }

        if (!rejected && !pending && systemStart) {
            systemStarted = true
        }

        val outcome = startCommandOutcome(
            rejected = rejected,
            stopping = pending,
            systemStart = systemStart,
            stickyAllowed = if (!rejected && !pending && systemStart) stickyRestartAllowed() else true,
            startFailed = startFailed,
            stopped = stopNotified.get(),
        )

        if (systemStart && outcome == StartCommandOutcome.Ignore) {
            restartedBySystem = true
        }

        when (outcome) {
            StartCommandOutcome.Rejected -> service.stopSelf()
            StartCommandOutcome.Remember -> ServiceLog.mark("start command $startId held until stop finishes")
            StartCommandOutcome.StopSticky -> {
                notifyStopped()

                service.stopSelf()
            }
            StartCommandOutcome.StopStartFailed -> {
                val failure = service.getString(R.string.clod_foreground_denied)

                reason = failure

                if ((unattended || systemStart) && !failureShown) {
                    StaticNotificationModule.notifyStartFailed(service, failure)
                }

                service.sendClashStopped(failure)

                service.stopSelf()
            }
            StartCommandOutcome.StartSession -> {
                unattendedStart = unattended

                startSession()
            }
            StartCommandOutcome.Ignore -> if (unattended && !StatusProvider.serviceReady) {
                unattendedStart = true
            }
        }

        return outcome
    }

    fun beginStop() {
        synchronized(startLock) {
            stopId = lastStartId

            stopping.set(true)
        }
    }

    private fun finishSession() {
        notifyStopped()

        // Вне замка: binder-вызов. Запомненная команда новее stopId, и с ней
        // stopSelfResult службу не остановит
        val stopSelfSucceeded = service.stopSelfResult(stopId)

        val held = synchronized(startLock) {
            val held = pendingStart.getAndSet(null)

            if (held != null) {
                lastStartId = held.startId
            }

            stopping.set(false)

            held
        }

        if (held != null && held.bySystem) {
            systemStarted = true
        }

        if (held != null) {
            unattendedStart = held.unattended
        }

        val outcome = afterStopOutcome(
            restartRequested = held != null,
            stickyAllowed = if (held != null && held.bySystem) stickyRestartAllowed() else true,
        )

        ServiceLog.mark("stop finished, self stopped = $stopSelfSucceeded, next = $outcome")

        when (outcome) {
            AfterStopOutcome.Done -> Unit
            AfterStopOutcome.Abandon -> service.stopSelf()
            AfterStopOutcome.StartSession -> scope.launch(Dispatchers.Main) {
                if (destroyed || !stopNotified.get()) return@launch

                startSession()
            }
        }
    }

    private fun holdStopRequests() {
        releaseStopRequests()

        CloseModule.forgetRequests()

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                CloseModule.rememberRequest()
            }
        }

        service.registerReceiverCompat(
            receiver,
            IntentFilter(Intents.ACTION_CLASH_REQUEST_STOP),
            Permissions.RECEIVE_SELF_BROADCASTS,
            null,
        )

        stopRequestHolder = receiver
    }

    private fun releaseStopRequests() {
        stopRequestHolder?.let { receiver ->
            runCatching { service.unregisterReceiver(receiver) }
        }

        stopRequestHolder = null
    }

    fun destroy() {
        destroyed = true

        releaseStopRequests()

        notifyStopped()

        ServiceStore(service).clearSessionStarted(sessionStartedAt)
    }

    private data class PendingStart(val startId: Int, val bySystem: Boolean, val unattended: Boolean)

    private companion object {
        private const val STICKY_RESTART_WINDOW_MS = 10 * 60 * 1000L
        private const val STICKY_RESTART_LIMIT = 3
    }
}
