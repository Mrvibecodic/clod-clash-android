package com.github.kr328.clash.core

import com.github.kr328.clash.core.bridge.*
import com.github.kr328.clash.core.model.*
import com.github.kr328.clash.core.util.LogcatQueue
import com.github.kr328.clash.core.util.parseInetSocketAddress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import java.io.File
import java.net.InetSocketAddress

private val boundaryFailure = ClashException("out of memory at the core boundary")

internal fun CompletableDeferred<Unit>.completeFetchResult(error: String?) {
    val closed = runCatching {
        if (error != null)
            completeExceptionally(ClashException(error))
        else
            complete(Unit)
    }.isSuccess

    if (!closed) {
        runCatching { completeExceptionally(boundaryFailure) }
    }
}

object Clash {
    enum class OverrideSlot {
        Persist, Session
    }

    // Порядок — числа исхода из ядра. Failed — нулевое значение: его же мост
    // отдаёт, когда вызов в ядре упал; запомненный выбор при нём не трогают.
    enum class PatchResult {
        Failed, Done, NoSelector,

        // Ядро держит конфиг другой подписки (или никакой): выбор не применён
        NotLoaded,

        // Узел только для мобильной сети, а сеть не мобильная: его не видно
        Hidden,
    }

    internal val CoreJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun reset() {
        Bridge.nativeReset()
    }

    fun coreVersion(): String {
        return Bridge.nativeCoreVersion().substringBefore('_').removePrefix("v")
    }

    fun forceGc() {
        Bridge.nativeForceGc()
    }

    fun queryTrafficNow(): Traffic {
        return Bridge.nativeQueryTrafficNow()
    }

    fun queryTrafficTotal(): Traffic {
        return Bridge.nativeQueryTrafficTotal()
    }

    fun notifyDnsChanged(dns: List<String>) {
        Bridge.nativeNotifyDnsChanged(dns.toSet().joinToString(separator = ","))
    }

    fun notifyTimeZoneChanged(name: String, offset: Int) {
        Bridge.nativeNotifyTimeZoneChanged(name, offset)
    }

    fun notifyInstalledAppsChanged(uids: List<Pair<Int, String>>) {
        val uidList = uids.joinToString(separator = ",") { "${it.first}:${it.second}" }

        Bridge.nativeNotifyInstalledAppChanged(uidList)
    }

    fun attachSocketCallbacks(
        markSocket: (Int) -> Boolean,
        querySocketUid: (protocol: Int, source: InetSocketAddress, target: InetSocketAddress) -> Int
    ) {
        Bridge.nativeAttachSocketCallbacks(object : TunInterface {
            override fun markSocket(fd: Int) {
                markSocket(fd)
            }

            override fun querySocketUid(protocol: Int, source: String, target: String): Int {
                // A nil net.Addr on the Go side arrives as "<nil>"; an exception
                // here would stay pending across the JNI boundary, so report unknown
                if (source.isEmpty() || source == "<nil>" || target.isEmpty() || target == "<nil>") {
                    return -1
                }

                val src = runCatching { parseInetSocketAddress(source) }.getOrNull() ?: return -1
                val dst = runCatching { parseInetSocketAddress(target) }.getOrNull() ?: return -1

                return querySocketUid(protocol, src, dst)
            }
        })
    }

    fun startTun(
        fd: Int,
        stack: String,
        gateway: String,
        dns: String,
    ) {
        val code = Bridge.nativeStartTun(fd, stack, gateway, dns)

        if (code != 0) {
            throw ClashException("start tun failed")
        }
    }

    fun stopTun() {
        Bridge.nativeStopTun()
    }

    fun startHttp(listenAt: String): String? {
        return Bridge.nativeStartHttp(listenAt)
    }

    fun stopHttp() {
        Bridge.nativeStopHttp()
    }

    // Нет ответа — ошибка, а не «групп нет»: пустой ответ при живом ядре уводит
    // экран в офлайн-список, где выбор узла к ядру не применяется.
    fun queryGroupNames(): ProxyGroupNames {
        val json = Bridge.nativeQueryGroupNames()
            ?: throw IllegalStateException("the core returned no group list")

        return decodeGroupNames(json)
    }

    internal fun decodeGroupNames(json: String): ProxyGroupNames {
        return CoreJson.decodeFromString(ProxyGroupNames.serializer(), json)
    }

    fun queryGroup(name: String): ProxyGroup {
        return Bridge.nativeQueryGroup(name)
            ?.let { CoreJson.decodeFromString(ProxyGroup.serializer(), it) }
            ?: ProxyGroup("Unknown", emptyList(), "")
    }

    // node — один сервер группы, пусто — вся группа
    fun healthCheck(name: String, node: String): CompletableDeferred<Unit> {
        return CompletableDeferred<Unit>().apply {
            Bridge.nativeHealthCheck(this, name, node)
        }
    }

    @Serializable
    private class HealthCheckRequest(val groups: List<String>, val exclude: List<String>, val force: Boolean)

    fun healthCheckGroups(groups: List<String>, exclude: List<String>, force: Boolean): CompletableDeferred<Unit> {
        val request = CoreJson.encodeToString(HealthCheckRequest.serializer(), HealthCheckRequest(groups, exclude, force))

        return CompletableDeferred<Unit>().apply {
            Bridge.nativeHealthCheckGroups(this, request)
        }
    }

    fun notifyNetworkChanged(closeConnections: Boolean, holdProbes: Boolean) {
        Bridge.nativeNotifyNetworkChanged(closeConnections, holdProbes)
    }

    fun probeCurrentNodes() {
        Bridge.nativeProbeCurrentNodes()
    }

    fun recoverDeadNodes(force: Boolean) {
        Bridge.nativeRecoverDeadNodes(force)
    }

    fun notifyNetworkReady() {
        Bridge.nativeNotifyNetworkReady()
    }

    // Блокирует поток до конца удержания после сна или смены сети; потолок — в ядре
    fun awaitNetworkSettled() {
        Bridge.nativeAwaitNetworkSettled()
    }

    // Сеть устройства мобильная (SIM): серверы «только для мобильной сети» видны.
    // true — набор скрытых серверов сменился (группы ядра теперь другие)
    fun setCellular(cellular: Boolean): Boolean {
        return Bridge.nativeSetCellular(cellular)
    }

    fun setDeviceInfo(hwid: String, os: String, osVersion: String, model: String) {
        Bridge.nativeSetDeviceInfo(hwid, os, osVersion, model)
    }

    // cellular — сеть мобильная: без неё серверы только для мобильной сети не проверяются
    // Не измерено ничего, хотя было что мерить (замер прерван, профиль не
    // разобран, сбой в ядре), — ошибка, а не пустой итог
    fun testProfileDelays(path: File, cellular: Boolean, node: String): String {
        return Bridge.nativeTestProfileDelays(path.absolutePath, cellular, node)
            ?: throw ClashException("profile delay test: no node was measured")
    }

    // Ход замера без туннеля: старшие 32 бита — готово, младшие — всего; 0 — замера нет
    fun queryProfileDelayProgress(): Long {
        return Bridge.nativeQueryProfileDelayProgress()
    }

    // clod:freeze — имя узла → отпечаток; null — узлы работающего туннеля
    fun queryNodeFingerprints(path: File?): String {
        return Bridge.nativeQueryNodeFingerprints(path?.absolutePath.orEmpty()) ?: "{}"
    }

    // clod:freeze — проверка загрузкой перечисленных узлов, имя → ok / frozen / dead / unknown
    fun downloadChecks(request: String): String {
        return Bridge.nativeDownloadChecks(request) ?: "{}"
    }

    // Отчёт прослойке: запрос JSON с операцией target | network | freeze | send
    fun clientReport(request: String) {
        Bridge.nativeClientReport(request)
    }

    // Выбор применяется, только если ядро держит конфиг подписки profile (UUID).
    // restore — выбор, сохранённый раньше: скрытый сейчас узел (только для
    // мобильной сети) ставится как есть и заработает, когда его покажут; выбор
    // пользователя такой узел не берёт (Hidden)
    fun patchSelector(profile: String, selector: String, name: String, restore: Boolean = false): PatchResult {
        return PatchResult.entries.getOrElse(Bridge.nativePatchSelector(profile, selector, name, restore)) {
            PatchResult.Failed
        }
    }

    fun fetchAndValid(
        path: File,
        url: String,
        force: Boolean,
        probe: Boolean,
        secure: Boolean,
        reportStatus: (FetchStatus) -> Unit
    ): CompletableDeferred<Unit> {
        return CompletableDeferred<Unit>().apply {
            Bridge.nativeFetchAndValid(
                object : FetchCallback {
                    override fun report(statusJson: String) {
                        reportStatus(
                            CoreJson.decodeFromString(
                                FetchStatus.serializer(),
                                statusJson
                            )
                        )
                    }

                    override fun complete(error: String?) {
                        this@apply.completeFetchResult(error)
                    }
                },
                path.absolutePath,
                url,
                force,
                probe,
                secure,
            )
        }
    }

    fun load(path: File): CompletableDeferred<Unit> {
        return CompletableDeferred<Unit>().apply {
            Bridge.nativeLoad(this, path.absolutePath)
        }
    }

    fun queryProviders(): List<Provider> {
        val json = Bridge.nativeQueryProviders() ?: return emptyList()

        val providers = CoreJson.decodeFromString(JsonArray.serializer(), json)

        return List(providers.size) {
            CoreJson.decodeFromJsonElement(Provider.serializer(), providers[it])
        }
    }

    fun updateProvider(type: Provider.Type, name: String): CompletableDeferred<Unit> {
        return CompletableDeferred<Unit>().apply {
            Bridge.nativeUpdateProvider(this, type.toString(), name)
        }
    }

    fun isLoaded(): Boolean {
        return Bridge.nativeQueryLoaded()
    }

    // Нечитаемые настройки — ошибка, а не заводские: пустые экран настроек
    // записал бы поверх настоящих.
    fun queryOverride(slot: OverrideSlot): ConfigurationOverride {
        val json = Bridge.nativeReadOverride(slot.ordinal)
            ?: throw IllegalStateException("override.json could not be read")

        return try {
            CoreJson.decodeFromString(ConfigurationOverride.serializer(), json)
        } catch (e: SerializationException) {
            // Без хвоста «JSON input: …» — там кусок файла, а в нём бывают пароли.
            throw IllegalStateException("override.json is not valid: ${e.message?.substringBefore("\nJSON input:")}", e)
        }
    }

    fun patchOverride(slot: OverrideSlot, configuration: ConfigurationOverride) {
        val written = Bridge.nativeWriteOverride(
            slot.ordinal,
            CoreJson.encodeToString(
                ConfigurationOverride.serializer(),
                configuration
            )
        )

        if (!written) throw IllegalStateException("${slot.name} override could not be written")
    }

    // Нет ответа — ошибка, а не «режим из шаблона без замка».
    fun queryModeOf(path: File, session: ConfigurationOverride): ProfileMode {
        val json = Bridge.nativeQueryModeOf(
            path.absolutePath,
            CoreJson.encodeToString(ConfigurationOverride.serializer(), session),
        ) ?: throw IllegalStateException("the core returned no profile mode")

        return decodeProfileMode(json)
    }

    fun switchMode(path: File, session: ConfigurationOverride): Boolean {
        return Bridge.nativeSwitchMode(
            path.absolutePath,
            CoreJson.encodeToString(ConfigurationOverride.serializer(), session),
        )
    }

    fun queryProviderValues(path: File, session: ConfigurationOverride): ProviderValues {
        val json = Bridge.nativeQueryProviderValues(
            path.absolutePath,
            CoreJson.encodeToString(ConfigurationOverride.serializer(), session),
        ) ?: throw IllegalStateException("the core returned no provider values")

        return CoreJson.decodeFromString(ProviderValues.serializer(), json)
    }

    fun resetProviderValues(keys: List<String>) {
        val written = Bridge.nativeResetProviderValues(
            CoreJson.encodeToString(ListSerializer(String.serializer()), keys),
        )

        if (!written) throw IllegalStateException("provider values could not be returned")
    }

    fun markProfileUpdated(path: File, interval: Long) {
        Bridge.nativeMarkProfileUpdated(path.absolutePath, interval)
    }

    internal fun decodeProfileMode(json: String): ProfileMode {
        return CoreJson.decodeFromString(ProfileMode.serializer(), json)
    }

    fun clearOverride(slot: OverrideSlot) {
        if (!Bridge.nativeClearOverride(slot.ordinal)) {
            throw IllegalStateException("${slot.name} override could not be removed")
        }
    }

    fun reloadGeoData() {
        Bridge.nativeReloadGeoData()
    }

    fun subscribeLogcat(): ReceiveChannel<LogcatQueue.Line> {
        val queue = LogcatQueue(256)

        Bridge.nativeSubscribeLogcat(object : LogcatInterface {
            // Исключение отсюда — единственный выход горутины подписки в
            // ядре: по нему она снимает подписку и отпускает этот объект
            override fun received(jsonPayload: String) {
                check(!queue.isClosed) { "logcat channel closed" }

                queue.offer(CoreJson.decodeFromString(LogMessage.serializer(), jsonPayload))
            }
        })

        return queue.lines
    }
}
