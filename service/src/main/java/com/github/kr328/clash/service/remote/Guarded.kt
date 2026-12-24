package com.github.kr328.clash.service.remote

import android.os.BadParcelableException
import android.os.NetworkOnMainThreadException
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.core.Clash
import com.github.kr328.clash.core.model.ConfigurationOverride
import com.github.kr328.clash.core.model.ProfileMode
import com.github.kr328.clash.core.model.ProviderValues
import com.github.kr328.clash.core.model.Provider
import com.github.kr328.clash.core.model.ProviderList
import com.github.kr328.clash.core.model.ProxyGroup
import com.github.kr328.clash.core.model.ProxyGroupNames
import com.github.kr328.clash.core.model.TunnelState
import com.github.kr328.clash.service.model.Profile
import java.util.UUID

private inline fun <T> guard(block: () -> T): T {
    try {
        return block()
    } catch (e: Throwable) {
        if (e is Exception) throw e

        throw RuntimeException(e.toString(), e)
    }
}

internal fun rethrownAsIs(e: Throwable): Boolean = when (e) {
    is SecurityException,
    is BadParcelableException,
    is IllegalArgumentException,
    is NullPointerException,
    is IllegalStateException,
    is NetworkOnMainThreadException,
    is UnsupportedOperationException,
    -> true

    else -> false
}

private inline fun <T> guardSync(name: String, block: () -> T): T {
    try {
        return block()
    } catch (e: Throwable) {
        if (rethrownAsIs(e)) throw e

        Log.w("Remote call $name failed: $e", e)

        throw IllegalStateException("$name: $e")
    }
}

class GuardedRemoteService(private val delegate: IRemoteService) : IRemoteService {
    override fun clash(): IClashManager = guardSync("clash") { delegate.clash() }

    override fun profile(): IProfileManager = guardSync("profile") { delegate.profile() }
}

class GuardedClashManager(private val delegate: IClashManager) : IClashManager {
    override fun queryTrafficTotal(): Long =
        guardSync("queryTrafficTotal") { delegate.queryTrafficTotal() }

    override fun queryProxyGroupNames(): ProxyGroupNames =
        guardSync("queryProxyGroupNames") { delegate.queryProxyGroupNames() }

    override fun queryProxyGroup(name: String): ProxyGroup =
        guardSync("queryProxyGroup") { delegate.queryProxyGroup(name) }

    override fun queryProviders(): ProviderList =
        guardSync("queryProviders") { delegate.queryProviders() }

    override suspend fun select(profile: UUID, group: String, name: String): Clash.PatchResult =
        guard { delegate.select(profile, group, name) }

    override fun queryOverride(slot: Clash.OverrideSlot): ConfigurationOverride =
        guardSync("queryOverride") { delegate.queryOverride(slot) }

    override fun patchOverride(slot: Clash.OverrideSlot, configuration: ConfigurationOverride) =
        guardSync("patchOverride") { delegate.patchOverride(slot, configuration) }

    override fun clearOverride(slot: Clash.OverrideSlot) =
        guardSync("clearOverride") { delegate.clearOverride(slot) }

    override fun reloadGeoData() =
        guardSync("reloadGeoData") { delegate.reloadGeoData() }

    override fun queryAlwaysOn(): Int =
        guardSync("queryAlwaysOn") { delegate.queryAlwaysOn() }

    override fun setLogObserver(observer: ILogObserver?) =
        guardSync("setLogObserver") { delegate.setLogObserver(observer) }

    override fun queryCoreVersion(): String =
        guardSync("queryCoreVersion") { delegate.queryCoreVersion() }

    override suspend fun querySelections(): Map<String, String> =
        guard { delegate.querySelections() }

    override suspend fun queryProfileMode(uuid: UUID): ProfileMode =
        guard { delegate.queryProfileMode(uuid) }

    override suspend fun setProfileMode(uuid: UUID, mode: TunnelState.Mode) =
        guard { delegate.setProfileMode(uuid, mode) }

    override suspend fun queryProviderValues(uuid: UUID): ProviderValues =
        guard { delegate.queryProviderValues(uuid) }

    override suspend fun resetProviderValues(uuid: UUID, keys: List<String>) =
        guard { delegate.resetProviderValues(uuid, keys) }

    override suspend fun healthCheck(group: String, node: String) =
        guard { delegate.healthCheck(group, node) }

    override suspend fun healthCheckGroups(groups: List<String>, exclude: List<String>, force: Boolean) =
        guard { delegate.healthCheckGroups(groups, exclude, force) }

    override suspend fun testProfileDelays(uuid: UUID, cellular: Boolean, node: String): String =
        guard { delegate.testProfileDelays(uuid, cellular, node) }

    override fun queryProfileDelayProgress(): Long =
        guardSync("queryProfileDelayProgress") { delegate.queryProfileDelayProgress() }

    override fun queryFreezeMarks(uuid: UUID): Map<String, String> =
        guardSync("queryFreezeMarks") { delegate.queryFreezeMarks(uuid) }

    override suspend fun updateProvider(type: Provider.Type, name: String) =
        guard { delegate.updateProvider(type, name) }
}

class GuardedProfileManager(private val delegate: IProfileManager) : IProfileManager {
    override suspend fun create(
        type: Profile.Type,
        name: String,
        source: String,
        secure: Boolean,
        interval: Long,
        intervalManual: Boolean,
        nameManual: Boolean,
    ): UUID = guard { delegate.create(type, name, source, secure, interval, intervalManual, nameManual) }

    override suspend fun commit(uuid: UUID, callback: IFetchObserver?): UUID =
        guard { delegate.commit(uuid, callback) }

    override suspend fun release(uuid: UUID) =
        guard { delegate.release(uuid) }

    override suspend fun delete(uuid: UUID) =
        guard { delegate.delete(uuid) }

    override suspend fun patch(
        uuid: UUID,
        name: String,
        nameManual: Boolean,
        source: String,
        interval: Long,
        intervalManual: Boolean,
        secure: Boolean,
    ) = guard { delegate.patch(uuid, name, nameManual, source, interval, intervalManual, secure) }

    override suspend fun update(uuid: UUID) =
        guard { delegate.update(uuid) }

    override suspend fun queryByUUID(uuid: UUID): Profile? =
        guard { delegate.queryByUUID(uuid) }

    override suspend fun queryAll(): List<Profile> =
        guard { delegate.queryAll() }

    override suspend fun queryActive(): Profile? =
        guard { delegate.queryActive() }

    override suspend fun setActive(profile: Profile) =
        guard { delegate.setActive(profile) }
}
