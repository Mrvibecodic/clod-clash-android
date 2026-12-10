package com.github.kr328.clash.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Network
import android.net.ProxyInfo
import android.net.VpnService
import android.os.Build
import android.os.SystemClock
import com.github.kr328.clash.common.compat.pendingIntentFlags
import com.github.kr328.clash.common.constants.Components
import com.github.kr328.clash.common.constants.Intents
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.service.clash.ClashRuntime
import com.github.kr328.clash.service.clash.clashRuntime
import com.github.kr328.clash.service.clash.restartBudget
import com.github.kr328.clash.service.clash.module.*
import com.github.kr328.clash.service.model.TunPrefs
import com.github.kr328.clash.service.store.ServiceStore
import com.github.kr328.clash.service.util.cancelAndJoinBlocking
import com.github.kr328.clash.service.util.parseCIDR
import com.github.kr328.clash.service.util.readTunPrefs
import com.github.kr328.clash.service.util.resolveTunStack
import com.github.kr328.clash.service.util.TunApps
import com.github.kr328.clash.service.util.TunInputs
import com.github.kr328.clash.service.util.tunAccessFingerprint
import com.github.kr328.clash.service.util.tunApps
import com.github.kr328.clash.service.util.tunAppsChanged
import com.github.kr328.clash.service.util.onlySelfThroughTunnel
import com.github.kr328.clash.service.util.sendTunnelAppsChanged
import com.github.kr328.clash.service.util.uidLookup
import com.github.kr328.clash.service.util.sendClashStopped
import com.github.kr328.clash.service.util.VpnTakeover
import com.github.kr328.clash.service.util.withStoredLocale
import kotlinx.coroutines.*
import kotlinx.coroutines.selects.select
import java.util.UUID

class TunService : VpnService(), CoroutineScope by CoroutineScope(Dispatchers.Default) {
    private val self: TunService
        get() = this

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withStoredLocale())
    }

    private val session = SessionLifecycle(this, this) { failure, afterModules -> runtime.launch(failure, afterModules) }

    private val runtime: ClashRuntime = clashRuntime {
        val store = ServiceStore(self)

        val close = install(CloseModule(self))
        val tun = install(TunModule(self))

        // До загрузки конфига: ядро открывает сокеты уже при его применении
        tun.attachSocketCallbacks()

        val config = install(ConfigurationModule(self, session::notifyStage))
        val network = install(NetworkObserveModule(self))

        if (store.dynamicNotification)
            install(DynamicNotificationModule(self))
        else
            install(StaticNotificationModule(self))

        val apps = install(AppListCacheModule(self, notifyChanges = true))
        val watch = install(TunWatchModule(self))
        val stack = install(TunStackModule(self))
        install(TimeZoneModule(self))
        install(SuspendModule(self))

        val reopens = restartBudget()

        // Когда туннель последний раз открывали: событие сторожа, поставленное до
        // этого, устарело
        var openedAt = 0L

        var opened = false
        var profile: UUID? = null
        var underlying: Network? = null

        // До 10 establish() забывает подложенную сеть — повторить её после
        // каждого открытия туннеля.
        fun restoreUnderlying() {
            if (Build.VERSION.SDK_INT <= 28) {
                setUnderlyingNetworks(underlying?.let { arrayOf(it) })
            }
        }

        fun reopenTun(uuid: UUID, packagesChanged: Boolean = false, installed: Map<String, Int>? = null) {
            if (tun.reopenIfChanged(uuid, packagesChanged, installed)) {
                openedAt = SystemClock.elapsedRealtime()

                restoreUnderlying()
            }
        }

        try {
            while (isActive) {
                val quit = select<Boolean> {
                    close.onEvent {
                        true
                    }
                    config.onEvent {
                        when (it) {
                            is ConfigurationModule.Event.Loaded -> {
                                profile = it.uuid

                                if (opened) {
                                    reopenTun(it.uuid)
                                } else {
                                    session.notifyStage(Intents.STAGE_TUNNEL)

                                    tun.open(it.uuid)

                                    up = Live(self)

                                    refreshAlwaysOn(store)

                                    openedAt = SystemClock.elapsedRealtime()

                                    restoreUnderlying()

                                    opened = true

                                    session.notifyReady()

                                    StaticNotificationModule.cancelAlwaysOnBusy(self)
                                }

                                false
                            }
                            is ConfigurationModule.Event.LoadFailed -> {
                                session.reason = it.message

                                true
                            }
                        }
                    }
                    apps.onEvent { installed ->
                        profile?.takeIf { opened }?.let { reopenTun(it, packagesChanged = true, installed = installed) }

                        false
                    }
                    stack.onEvent {
                        profile?.takeIf { opened }?.let { reopenTun(it) }

                        false
                    }
                    watch.onEvent {
                        val current = profile

                        val loss = tunLoss(
                            opened = opened && current != null,
                            settled = SystemClock.elapsedRealtime() - openedAt >= TUN_SETTLE_MS,
                            budget = reopens::take,
                        )

                        when (loss) {
                            TunLoss.Ignore -> Unit
                            TunLoss.GiveUp -> {
                                ServiceLog.mark("tun: lost, reopen limit reached")

                                throw IllegalStateException(getString(R.string.clod_tun_lost))
                            }
                            TunLoss.Reopen -> current?.let {
                                ServiceLog.mark("tun: lost, reopening")

                                // Отказ — разрешение на VPN ушло к другому приложению
                                // или снято, а отзыв до нас не дошёл: то же, что отзыв.
                                // Спросить через VpnService.prepare нельзя: он забрал
                                // бы VPN у другого приложения
                                try {
                                    tun.open(it)
                                } catch (e: EstablishRejected) {
                                    Log.w("TunService: establish rejected, the permission is gone", e)

                                    ServiceLog.mark("tun: reopen rejected")

                                    revoked(ownGone = true)

                                    return@onEvent true
                                }

                                openedAt = SystemClock.elapsedRealtime()

                                restoreUnderlying()

                                // Пока VPN был снят, ответ мог записаться ложным
                                refreshAlwaysOn(store)
                            }
                        }

                        false
                    }
                    // Сторож шлёт сеть на каждое изменение свойств — подложка
                    // задаётся, только когда сменилась сама сеть
                    network.onEvent { n ->
                        if (n != underlying) {
                            underlying = n

                            restoreUnderlying()
                        }

                        false
                    }
                }

                if (quit) break
            }
        } catch (e: Exception) {
            session.recordFailure(e)
        } finally {
            withContext(NonCancellable) {
                session.beginStop()

                up = null

                StatusProvider.tunnelOnlySelf = null

                val startedAt = SystemClock.elapsedRealtime()

                ServiceLog.mark(watch.summary)

                TunModule.requestStop()

                Log.i("Tunnel closed in ${SystemClock.elapsedRealtime() - startedAt} ms")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        ServiceLog.mark("TunService: create, running = ${StatusProvider.serviceRunning}")

        session.claimUserIntent()

        if (StatusProvider.serviceRunning) {
            return session.rejectStart()
        }

        StaticNotificationModule.createNotificationChannel(this)

        session.startSession()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val alwaysOnStart = isAlwaysOnStart(intent?.action)

        ServiceLog.mark(
            "TunService: start command $startId, restarted by system = ${intent == null}, " +
                "always-on = $alwaysOnStart, rejected = ${session.rejected}, stopped = ${session.stopped}"
        )

        // Постоянный VPN стучится, пока работает режим «только прокси», — сказать,
        // почему отказ; своё уведомление, его не снимет подъём той службы
        if (alwaysOnStart && session.rejected) {
            StaticNotificationModule.notifyStartFailed(
                this,
                getString(R.string.clod_always_on_busy),
                R.string.clod_always_on_busy_title,
                R.id.nf_always_on_busy,
                alertOnce = true,
            )
        }

        // Старт постоянным VPN — без экрана: сбой показать уведомлением
        val unattended = alwaysOnStart || intent?.getBooleanExtra(Intents.EXTRA_UNATTENDED, false) == true

        return when (session.onStartCommand(intent == null, unattended, startId)) {
            StartCommandOutcome.StopSticky, StartCommandOutcome.StopStartFailed -> START_NOT_STICKY
            else -> super.onStartCommand(intent, flags, startId)
        }
    }

    override fun onRevoke() {
        Log.i("TunService revoked")

        ServiceLog.mark("TunService: revoked")

        revoked()

        stopSelf()
    }

    // Разрешение на VPN ушло: уведомление — только если его забрал другой VPN;
    // выключил сам — остановка как обычная
    private fun revoked(ownGone: Boolean = false) {
        session.systemStarted = false
        session.unattendedStart = false
        session.wasReady = false

        val context = applicationContext.withStoredLocale()

        VpnTakeover.watch(context, ownGone) {
            val text = context.getString(R.string.clod_tun_revoked)

            StaticNotificationModule.notifyStartFailed(context, text, R.string.clod_stopped_title)

            // Открытый экран показывает причину сам и снимает уведомление
            context.sendClashStopped(text)
        }
    }

    override fun onDestroy() {
        ServiceLog.mark("TunService: destroy, rejected = ${session.rejected}")

        if (session.rejected) {
            super.onDestroy()

            return
        }

        val startedAt = SystemClock.elapsedRealtime()

        // Туннель закрывает сам рантайм в фоне; главный поток ждёт его не
        // дольше срока ожидания. Остановку объявляет рантайм, когда модули
        // доработали; destroy — только если он не успел или не начинался
        cancelAndJoinBlocking()

        session.destroy()

        Log.i(
            "TunService destroyed in ${SystemClock.elapsedRealtime() - startedAt} ms: " +
                (session.reason ?: "successfully")
        )

        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)

        runtime.requestGc()
    }

    // Что туннель пропускает и на каком стеке. access — отпечаток настроек
    // доступа, из которых посчитан apps: экран доступа сверяет с ним свой выбор.
    private class TunPlan(val inputs: TunInputs, val apps: TunApps, val access: String, val stack: String)

    private var applied: TunPlan? = null

    private fun inputs(store: ServiceStore, prefs: TunPrefs): TunInputs =
        TunInputs(store.accessControlMode, store.accessControlPackages, prefs, store.tunStackMode)

    private fun plan(inputs: TunInputs, uidOf: (String) -> Int?): TunPlan {
        val apps = tunApps(inputs.mode, inputs.packages, inputs.prefs, packageName, uidOf)

        return TunPlan(
            inputs,
            apps,
            tunAccessFingerprint(inputs.mode, inputs.packages, inputs.prefs, uidOf),
            resolveTunStack(inputs.stackMode, inputs.prefs.stack),
        )
    }

    // Состав приложений или стек из подписки разошлись с применёнными — например,
    // поставили приложение из списка или пришла подписка с другим tun.json.
    // Android применяет их только при establish(), поэтому туннель пересобирается;
    // ядро меняет устройство на новое само (startTun). true — пересобран.
    // packagesChanged — приложения ставились или удалялись: сверка по UID нужна и
    // при тех же настройках, у переустановленного приложения UID новый; installed —
    // их карта пакет → UID, без неё UID спрашиваются у системы по одному.
    private fun TunModule.reopenIfChanged(profile: UUID, packagesChanged: Boolean, installed: Map<String, Int>?): Boolean {
        val applied = applied ?: return false
        val store = ServiceStore(self)
        val inputs = inputs(store, readTunPrefs(profile) ?: TunPrefs())

        if (!packagesChanged && inputs == applied.inputs) return false

        val uidOf: (String) -> Int? = installed?.let { map -> { name -> map[name] } } ?: packageManager.uidLookup()
        val wanted = plan(inputs, uidOf)

        if (!tunAppsChanged(applied.apps, wanted.apps, uidOf) && wanted.stack == applied.stack) {
            // Удалённое приложение пересборки не требует, но из пущенных выбывает
            publishOnlySelf(appliedAllowed.filter { uidOf(it) != null })

            // Состав тот же, а действующий режим мог смениться вместе с подпиской
            store.accessControlApplied = wanted.access

            this@TunService.applied = wanted

            return false
        }

        ServiceLog.mark("tun: reopen, apps or stack changed")

        open(wanted)

        return true
    }

    private fun TunModule.open(profile: UUID) {
        open(plan(inputs(ServiceStore(self), readTunPrefs(profile) ?: TunPrefs()), packageManager.uidLookup()))
    }

    private fun TunModule.open(plan: TunPlan) {
        val store = ServiceStore(self)

        var allowed = emptyList<String>()

        val device = with(Builder()) {
            addAddress(TUN_GATEWAY, TUN_SUBNET_PREFIX)
            if (store.allowIpv6) {
                addAddress(TUN_GATEWAY6, TUN_SUBNET_PREFIX6)
            }

            if (store.bypassPrivateNetwork) {
                resources.getStringArray(R.array.bypass_private_route).map(::parseCIDR).forEach {
                    addRoute(it.ip, it.prefix)
                }
                if (store.allowIpv6) {
                    resources.getStringArray(R.array.bypass_private_route6).map(::parseCIDR).forEach {
                        addRoute(it.ip, it.prefix)
                    }
                }

                addRoute(TUN_DNS, 32)
                if (store.allowIpv6) {
                    addRoute(TUN_DNS6, 128)
                }
            } else {
                addRoute(NET_ANY, 0)
                if (store.allowIpv6) {
                    addRoute(NET_ANY6, 0)
                }
            }

            store.accessControlApplied = plan.access

            allowed = plan.apps.allowed.keys.filter {
                runCatching { addAllowedApplication(it) }.isSuccess
            }
            plan.apps.disallowed.keys.forEach {
                runCatching { addDisallowedApplication(it) }
            }

            setBlocking(false)

            setMtu(TUN_MTU)

            setSession(getString(R.string.launch_name))

            addDnsServer(TUN_DNS)
            if (store.allowIpv6) {
                addDnsServer(TUN_DNS6)
            }

            setConfigureIntent(
                PendingIntent.getActivity(
                    self,
                    R.id.nf_vpn_status,
                    Intent().setComponent(Components.MAIN_ACTIVITY),
                    pendingIntentFlags(PendingIntent.FLAG_UPDATE_CURRENT)
                )
            )

            if (Build.VERSION.SDK_INT >= 29) {
                setMetered(false)
            }

            if (Build.VERSION.SDK_INT >= 29 && store.systemProxy) {
                val http = listenHttp()

                if (http == null) {
                    Log.w("System proxy requested but http listener is unavailable")

                    ServiceLog.mark("system proxy: local http inbound unavailable")
                }

                session.noteSystemProxy(refused = http == null)

                http?.let {
                    setHttpProxy(
                        ProxyInfo.buildDirectProxy(
                            it.address.hostAddress,
                            it.port,
                            HTTP_PROXY_LOOPBACK_LIST + if (store.bypassPrivateNetwork) HTTP_PROXY_LOCAL_LIST else emptyList()
                        )
                    )
                }
            }

            if (store.allowBypass) {
                allowBypass()
            }

            TunModule.TunDevice(
                fd = establish()?.detachFd()
                    ?: throw EstablishRejected(getString(R.string.clod_tun_establish_rejected)),
                stack = plan.stack,
                gateway = "$TUN_GATEWAY/$TUN_SUBNET_PREFIX" + if (store.allowIpv6) ",$TUN_GATEWAY6/$TUN_SUBNET_PREFIX6" else "",
                dns = if (store.dnsHijacking) NET_ANY else (TUN_DNS + if (store.allowIpv6) ",$TUN_DNS6" else ""),
            )
        }

        attach(device)

        applied = plan

        appliedAllowed = allowed

        publishOnlySelf(allowed)
    }

    // Белый список, который система приняла при последнем открытии туннеля
    private var appliedAllowed = emptyList<String>()

    private fun publishOnlySelf(allowed: List<String>) {
        val onlySelf = onlySelfThroughTunnel(allowed, packageName)
        val before = StatusProvider.tunnelOnlySelf

        StatusProvider.tunnelOnlySelf = onlySelf

        if (before != null && before != onlySelf) sendTunnelAppsChanged()
    }

    private class EstablishRejected(message: String) : IllegalStateException(message)

    companion object {
        // Про «Постоянный VPN» система отвечает только поднятому VPN, а включают и
        // выключают его, не перезапуская туннель, — спрашивать поднятый туннель
        @Volatile
        private var up: Live? = null

        // Своя на каждую сессию: ответ прошлой сессии в новую не запишется
        private class Live(val service: TunService)

        fun refreshAlwaysOn(store: ServiceStore) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return

            val live = up ?: return

            // Ради надписи туннель не гасить
            val alwaysOn = try {
                live.service.isAlwaysOn
            } catch (e: RuntimeException) {
                Log.w("Query always-on VPN: $e", e)

                return
            }

            // Ответ, пойманный посреди остановки, не годится
            if (up === live) store.vpnAlwaysOn = if (alwaysOn) 1 else 0
        }

        private const val TUN_SETTLE_MS = 30_000L
        private const val TUN_MTU = 9000
        private const val TUN_SUBNET_PREFIX = 30
        private const val TUN_GATEWAY = "172.19.0.1"
        private const val TUN_SUBNET_PREFIX6 = 126
        private const val TUN_GATEWAY6 = "fdfe:dcba:9876::1"
        private const val TUN_PORTAL = "172.19.0.2"
        private const val TUN_PORTAL6 = "fdfe:dcba:9876::2"
        private const val TUN_DNS = TUN_PORTAL
        private const val TUN_DNS6 = TUN_PORTAL6
        private const val NET_ANY = "0.0.0.0"
        private const val NET_ANY6 = "::"

        private val HTTP_PROXY_LOOPBACK_LIST: List<String> = listOf(
            "localhost",
            "*.local",
            "127.*"
        )
        private val HTTP_PROXY_LOCAL_LIST: List<String> = listOf(
            "10.*",
            "172.16.*",
            "172.17.*",
            "172.18.*",
            "172.19.*",
            "172.2*",
            "172.30.*",
            "172.31.*",
            "192.168.*"
        )
    }
}
