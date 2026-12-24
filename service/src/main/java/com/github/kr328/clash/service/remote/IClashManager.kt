package com.github.kr328.clash.service.remote

import com.github.kr328.clash.core.Clash
import com.github.kr328.clash.core.model.*
import com.github.kr328.kaidl.BinderInterface
import java.util.UUID

@BinderInterface
interface IClashManager {
    fun queryTrafficTotal(): Long
    fun queryProxyGroupNames(): ProxyGroupNames
    fun queryProxyGroup(name: String): ProxyGroup
    fun queryProviders(): ProviderList

    // Done и NotLoaded — выбор принят (в ядро или до загрузки подписки)
    suspend fun select(profile: UUID, group: String, name: String): Clash.PatchResult

    suspend fun querySelections(): Map<String, String>

    // node — один сервер, пусто — все
    suspend fun healthCheck(group: String, node: String)
    suspend fun healthCheckGroups(groups: List<String>, exclude: List<String>, force: Boolean)

    suspend fun testProfileDelays(uuid: UUID, cellular: Boolean, node: String): String
    fun queryProfileDelayProgress(): Long
    fun queryFreezeMarks(uuid: UUID): Map<String, String>
    suspend fun updateProvider(type: Provider.Type, name: String)

    fun queryOverride(slot: Clash.OverrideSlot): ConfigurationOverride
    fun patchOverride(slot: Clash.OverrideSlot, configuration: ConfigurationOverride)
    fun clearOverride(slot: Clash.OverrideSlot)

    suspend fun queryProfileMode(uuid: UUID): ProfileMode
    suspend fun setProfileMode(uuid: UUID, mode: TunnelState.Mode)

    suspend fun queryProviderValues(uuid: UUID): ProviderValues
    suspend fun resetProviderValues(uuid: UUID, keys: List<String>)

    fun reloadGeoData()

    // «Постоянный VPN» Android 10+: при поднятом туннеле — текущий, иначе последний
    // известный; 1 — включён, 0 — нет, -1 — подключений ещё не было
    fun queryAlwaysOn(): Int

    fun setLogObserver(observer: ILogObserver?)

    fun queryCoreVersion(): String
}
