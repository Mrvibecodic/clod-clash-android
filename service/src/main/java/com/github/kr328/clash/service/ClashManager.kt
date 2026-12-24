package com.github.kr328.clash.service

import android.content.Context
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.core.Clash
import com.github.kr328.clash.core.model.*
import com.github.kr328.clash.core.util.LogcatQueue
import com.github.kr328.clash.core.util.receiveBatch
import com.github.kr328.clash.service.clash.module.ConfigurationModule
import com.github.kr328.clash.service.data.ImportedDao
import com.github.kr328.clash.service.data.ModeChoice
import com.github.kr328.clash.service.data.ModeChoiceDao
import com.github.kr328.clash.service.data.Selection
import com.github.kr328.clash.service.data.SelectionDao
import com.github.kr328.clash.service.data.Selections
import com.github.kr328.clash.service.freeze.FreezeChecks
import com.github.kr328.clash.service.remote.IClashManager
import com.github.kr328.clash.service.remote.ILogObserver
import com.github.kr328.clash.service.store.ServiceStore
import com.github.kr328.clash.service.util.importedDir
import com.github.kr328.clash.service.util.ProviderReset
import com.github.kr328.clash.service.util.TUN_STACK_AUTO
import com.github.kr328.clash.service.util.providerResets
import com.github.kr328.clash.service.util.providerTunStack
import com.github.kr328.clash.service.util.sendOverrideChanged
import com.github.kr328.clash.service.util.sendTunStackChanged
import com.github.kr328.clash.service.util.sessionOverrideFor
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.ReceiveChannel
import java.util.UUID

// Строк за один вызов в процесс записи журнала: вызов на каждую строку не
// успевал за всплесками журнала ядра (пробуждение, смена сети), и очередь теряла строки
private const val LOG_BATCH = 64
private const val LOG_BATCH_CHARS = 64 * 1024

class ClashManager(private val context: Context) : IClashManager,
    CoroutineScope by CoroutineScope(Dispatchers.IO) {
    private val store = ServiceStore(context)
    private val selections = Selections.queue
    private var logReceiver: ReceiveChannel<LogcatQueue.Line>? = null
    private var markReceiver: Job? = null

    override fun queryTrafficTotal(): Long {
        return Clash.queryTrafficTotal()
    }

    override fun queryProxyGroupNames(): ProxyGroupNames {
        return Clash.queryGroupNames()
    }

    override fun queryProxyGroup(name: String): ProxyGroup {
        return Clash.queryGroup(name)
    }

    override fun queryProviders(): ProviderList {
        return ProviderList(Clash.queryProviders())
    }

    override fun queryOverride(slot: Clash.OverrideSlot): ConfigurationOverride {
        return Clash.queryOverride(slot)
    }

    // Выбор принадлежит подписке, на чьём списке его сделали. Держит её ядро —
    // выбор уходит в ядро и записывается; нет (грузится другая, туннеля нет) —
    // только записывается и применится при её загрузке. Держит ли, проверяет само
    // ядро под замком смены конфига; запись идёт под замком выборов, что и
    // возврат выбора после загрузки, — выбор не теряется и не попадает в чужую
    // подписку.
    override suspend fun select(profile: UUID, group: String, name: String): Clash.PatchResult = withContext(selections) {
        Selections.lock.withLock {
            val result = Clash.patchSelector(profile.toString(), group, name)

            try {
                when (result) {
                    // Пустое имя — закрепление снято, группа выбирает сама
                    Clash.PatchResult.Done, Clash.PatchResult.NotLoaded ->
                        if (name.isEmpty()) {
                            SelectionDao().removeSelected(profile, group)
                        } else {
                            SelectionDao().setSelected(Selection(profile, group, name))
                        }
                    Clash.PatchResult.NoSelector ->
                        SelectionDao().removeSelected(profile, group)
                    // Скрытый узел (только для мобильной сети) не выбран и не запомнен
                    Clash.PatchResult.Failed, Clash.PatchResult.Hidden -> Unit
                }
            } catch (e: Exception) {
                Log.w("Remember selection $name for $group: $e", e)
            }

            result
        }
    }

    override suspend fun querySelections(): Map<String, String> = withContext(selections) {
        val current = store.activeProfile ?: return@withContext emptyMap()

        SelectionDao().querySelections(current).associate { it.proxy to it.selected }
    }

    override fun queryFreezeMarks(uuid: UUID): Map<String, String> = FreezeChecks.marks(uuid)

    override suspend fun testProfileDelays(uuid: UUID, cellular: Boolean, node: String): String = withContext(Dispatchers.IO) {
        Clash.testProfileDelays(context.importedDir.resolve(uuid.toString()), cellular, node)
    }

    override fun queryProfileDelayProgress(): Long = Clash.queryProfileDelayProgress()

    override fun patchOverride(slot: Clash.OverrideSlot, configuration: ConfigurationOverride) {
        Clash.patchOverride(slot, configuration)

        context.sendOverrideChanged()
    }

    // Режим — свойство подписки (её файл и её выбор), а не «активной»: экран
    // спрашивает о той, что показывает, и чужой ответ получить не может.
    override suspend fun queryProfileMode(uuid: UUID): ProfileMode = withContext(Dispatchers.IO) {
        ProfileProcessor.queryMode(
            context,
            uuid,
            sessionOverrideFor(ModeChoiceDao().queryChoice(uuid)),
        )
    }

    // Выбор для неактивной подписки — только запись: перезагрузку ядра заказывает
    // лишь выбор активной, а удалённой подписке записывать нечего.
    override suspend fun setProfileMode(uuid: UUID, mode: TunnelState.Mode) = withContext(Dispatchers.IO) {
        if (ImportedDao().queryByUUID(uuid) == null) return@withContext

        if (ModeChoiceDao().queryChoice(uuid) == mode) return@withContext

        ModeChoiceDao().setChoice(ModeChoice(uuid, mode))

        if (!switchModeLive(uuid, mode) && uuid == store.activeProfile) {
            context.sendOverrideChanged()
        }
    }

    override suspend fun queryProviderValues(uuid: UUID): ProviderValues = withContext(Dispatchers.IO) {
        val core = Clash.queryProviderValues(
            context.importedDir.resolve(uuid.toString()),
            sessionOverrideFor(ModeChoiceDao().queryChoice(uuid)),
        )

        val stack = providerTunStack(store.tunStackMode, core.stack) ?: return@withContext core

        core.copy(groups = core.groups + ProviderValues.Group(ProviderValues.GROUP_TUN, listOf(stack)))
    }

    // Файл настроек ядра пишется последним, а применение уходит и после сбоя:
    // что уже записано, не остаётся без применения. Отмена вызова (экран
    // пересоздан) не обрывает возврат на полпути
    override suspend fun resetProviderValues(uuid: UUID, keys: List<String>) = withContext(Dispatchers.IO + NonCancellable) {
        val core = keys - ProviderValues.MODE_CHOICE - ProviderValues.TUN_STACK

        try {
            if (ProviderValues.TUN_STACK in keys) store.tunStackMode = TUN_STACK_AUTO

            if (ProviderValues.MODE_CHOICE in keys) ModeChoiceDao().removeChoice(uuid)

            if (core.isNotEmpty()) Clash.resetProviderValues(core)
        } finally {
            val resets = providerResets(keys)

            if (ProviderReset.Reload in resets) context.sendOverrideChanged()

            if (ProviderReset.Mode in resets &&
                !switchModeLive(uuid, ModeChoiceDao().queryChoice(uuid)) &&
                uuid == store.activeProfile
            ) {
                context.sendOverrideChanged()
            }

            if (ProviderReset.Stack in resets) context.sendTunStackChanged()
        }
    }

    // Подписка в ядре сверяется под замком загрузки: метку новой загрузка
    // ставит под ним же, и режим старой не ляжет на ядро новой
    private suspend fun switchModeLive(current: UUID, mode: TunnelState.Mode?): Boolean {
        if (!ConfigurationModule.coreLoad.tryLock()) return false

        try {
            if (StatusProvider.currentProfileUuid != current.toString()) return false

            val session = sessionOverrideFor(mode)

            Clash.patchOverride(Clash.OverrideSlot.Session, session)

            val switched = ProfileProcessor.switchMode(context, current, session)

            if (switched) {
                ServiceLog.mark("config: mode switched to $mode without reload")
            }

            return switched
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Живое переключение не удалось — выбор уже записан, его применит
            // полная перезагрузка профиля.
            Log.w("Switch mode live: $e", e)

            return false
        } finally {
            ConfigurationModule.coreLoad.unlock()
        }
    }

    override fun clearOverride(slot: Clash.OverrideSlot) {
        Clash.clearOverride(slot)

        context.sendOverrideChanged()
    }

    override fun reloadGeoData() {
        Clash.reloadGeoData()
    }

    override fun queryAlwaysOn(): Int {
        TunService.refreshAlwaysOn(store)

        return store.vpnAlwaysOn
    }

    override suspend fun healthCheck(group: String, node: String) {
        return Clash.healthCheck(group, node).await()
    }

    override suspend fun healthCheckGroups(groups: List<String>, exclude: List<String>, force: Boolean) {
        return Clash.healthCheckGroups(groups, exclude, force).await()
    }

    override suspend fun updateProvider(type: Provider.Type, name: String) {
        return Clash.updateProvider(type, name).await()
    }

    override fun queryCoreVersion(): String {
        return Clash.coreVersion()
    }

    override fun setLogObserver(observer: ILogObserver?) {
        synchronized(this) {
            // Отмена будит читателя, его finally закрывает канал и чистит память ядра
            logReceiver?.cancel()

            markReceiver?.cancel()

            markReceiver = null

            if (observer != null) {
                markReceiver = launch {
                    try {
                        while (isActive) {
                            observer.newItems(ServiceLog.events.receiveBatch(LOG_BATCH, LOG_BATCH_CHARS) { it.message.length })
                        }
                    } catch (e: CancellationException) {
                    } catch (e: Exception) {
                        Log.w("UI crashed", e)
                    }
                }

                logReceiver = Clash.subscribeLogcat().also { c ->
                    launch {
                        try {
                            while (isActive) {
                                val batch = c.receiveBatch(LOG_BATCH, LOG_BATCH_CHARS) { it.log.message.length }.flatMap { line ->
                                    listOfNotNull(line.gapNotice("core log came faster than it could be passed on"), line.log)
                                }

                                observer.newItems(batch)
                            }
                        } catch (e: CancellationException) {
                        } catch (e: Exception) {
                            Log.w("UI crashed", e)
                        } finally {
                            withContext(NonCancellable) {
                                c.cancel()

                                Clash.forceGc()
                            }
                        }
                    }
                }
            }
        }
    }
}
