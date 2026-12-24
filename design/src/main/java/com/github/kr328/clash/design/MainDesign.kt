package com.github.kr328.clash.design

import android.content.Context
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.github.kr328.clash.core.model.ProfileMode
import com.github.kr328.clash.core.model.ProviderValues
import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.core.model.Traffic
import com.github.kr328.clash.core.model.TunnelState
import com.github.kr328.clash.core.util.bytesDownload
import com.github.kr328.clash.core.util.bytesUpload
import com.github.kr328.clash.core.util.toBytesString
import com.github.kr328.clash.design.compose.component.ConnectionStatus
import com.github.kr328.clash.design.compose.screen.GeoFileState
import com.github.kr328.clash.design.compose.screen.ProviderFileState
import com.github.kr328.clash.design.compose.screen.MainAction
import com.github.kr328.clash.design.compose.screen.MainScreen
import com.github.kr328.clash.design.compose.screen.MainScreenState
import com.github.kr328.clash.design.compose.screen.ProxyGroupState
import com.github.kr328.clash.design.compose.screen.SessionStats
import com.github.kr328.clash.design.compose.screen.SubScreen
import com.github.kr328.clash.design.compose.screen.SubscriptionItem
import com.github.kr328.clash.design.compose.screen.UpdateState
import com.github.kr328.clash.design.compose.screen.ProviderValuesPrompt
import com.github.kr328.clash.design.compose.screen.MainTab
import com.github.kr328.clash.design.model.RoutingDataMerge
import com.github.kr328.clash.design.model.appsPromptAfter
import com.github.kr328.clash.design.model.groupIndexOf
import com.github.kr328.clash.design.model.promoFingerprint
import com.github.kr328.clash.design.ui.ToastDuration
import com.github.kr328.clash.service.model.Profile
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainDesign(
    context: Context,
    initial: MainScreenState = MainScreenState(),
    private var restoredGroup: String? = null,
) : Design<MainDesign.Request>(context) {
    sealed interface Request {
        data object ToggleStatus : Request
        data object OpenAccessControl : Request
        data object OpenLogs : Request

        data object OpenAppSettings : Request
        data object OpenNetworkSettings : Request
        data object OpenMetaSettings : Request
        data object OpenHelp : Request

        data object LoadAbout : Request
        data class SetAutoCheckUpdate(val enabled: Boolean) : Request
        data class SetPrerelease(val enabled: Boolean) : Request

        data object LoadRoutingData : Request
        data object UpdateRoutingData : Request
        data class UpdateRoutingDataProvider(val key: String) : Request

        data object ReloadProxies : Request
        data object ReturnHome : Request
        data class ReloadGroup(val group: String) : Request
        data class SelectProxy(val group: String, val name: String) : Request
        data class ToggleFavorite(val name: String) : Request
        data class DismissPromo(val profile: UUID, val fingerprint: String) : Request
        data object UrlTest : Request
        data class TestProxy(val group: String, val name: String) : Request
        data class PatchMode(val mode: TunnelState.Mode) : Request

        data class OpenUrl(val url: String) : Request
        data class CheckProviderValues(val profile: UUID) : Request
        data class ResetProviderValues(val profile: UUID, val keys: List<String>) : Request
        data object CheckUpdate : Request
        data object UpdateNow : Request
        data object UpdateSkip : Request
        data object UpdateLater : Request
        data object UpdateCancel : Request
        data object NewProfile : Request
        data object UpdateAllProfiles : Request
        data class ActivateProfile(val profile: Profile) : Request
        data class UpdateProfile(val profile: Profile) : Request
        data class EditProfile(val profile: Profile) : Request
        data class DeleteProfile(val profile: Profile) : Request
        data class SetSubscriptionGroup(val profile: Profile, val group: String?) : Request
        data object AllowNotifications : Request
        data object SkipNotifications : Request
        data object DismissNotifications : Request
        data object ReliabilityAllowBattery : Request
        data object ReliabilityOpenVpnSettings : Request
    }

    private var state by mutableStateOf(initial)

    private var session by mutableStateOf(SessionStats())

    private val readSession: () -> SessionStats = { session }

    private val dismissedPromos = mutableMapOf<UUID, String>()

    override val root: View = composeRoot(hostNotices = false) {
        MainScreen(state = state, onAction = ::onAction, session = readSession, notices = notices)
    }

    private fun onAction(action: MainAction) {
        when (action) {
            MainAction.ToggleStatus -> request(Request.ToggleStatus)
            MainAction.AllowNotifications -> request(Request.AllowNotifications)
            MainAction.SkipNotifications -> request(Request.SkipNotifications)
            MainAction.DismissNotifications -> request(Request.DismissNotifications)
            MainAction.ReliabilityAllowBattery -> request(Request.ReliabilityAllowBattery)
            MainAction.ReliabilityOpenVpnSettings -> request(Request.ReliabilityOpenVpnSettings)
            MainAction.AppsBypassLater -> state = state.copy(appsPrompt = false)
            MainAction.AppsBypassChoose -> {
                state = state.copy(appsPrompt = false)

                request(Request.OpenAccessControl)
            }
            MainAction.OpenAccessControl -> request(Request.OpenAccessControl)
            MainAction.OpenLogs -> request(Request.OpenLogs)
            MainAction.OpenAppSettings -> request(Request.OpenAppSettings)
            MainAction.OpenNetworkSettings -> request(Request.OpenNetworkSettings)
            MainAction.OpenMetaSettings -> request(Request.OpenMetaSettings)
            MainAction.OpenHelp -> request(Request.OpenHelp)
            is MainAction.OpenSubScreen -> {
                state = state.copy(subScreen = action.screen)

                when (action.screen) {
                    SubScreen.About ->
                        if (state.about.coreVersion.isBlank()) request(Request.LoadAbout)
                    SubScreen.RoutingData -> request(Request.LoadRoutingData)
                }
            }
            MainAction.CloseSubScreen -> state = state.copy(subScreen = null)
            is MainAction.SetAutoCheckUpdate -> {
                state = state.copy(about = state.about.copy(autoCheckUpdate = action.enabled))

                request(Request.SetAutoCheckUpdate(action.enabled))
            }
            is MainAction.SetPrerelease -> {
                state = state.copy(about = state.about.copy(prerelease = action.enabled))

                request(Request.SetPrerelease(action.enabled))
            }
            MainAction.UpdateRoutingData -> request(Request.UpdateRoutingData)
            is MainAction.UpdateRoutingDataProvider -> request(Request.UpdateRoutingDataProvider(action.key))
            MainAction.TestDelays -> request(Request.UrlTest)
            is MainAction.TestDelay -> request(Request.TestProxy(action.group, action.name))
            is MainAction.ToggleFavorite -> request(Request.ToggleFavorite(action.name))
            is MainAction.DismissPromo -> {
                val fingerprint = promoFingerprint(action.promo)

                dismissedPromos[action.profile.uuid] = fingerprint

                state = state.copy(dismissedPromo = fingerprint)

                request(Request.DismissPromo(action.profile.uuid, fingerprint))
            }
            is MainAction.SetMode -> request(Request.PatchMode(action.mode))
            MainAction.ShowFreeze -> state = state.copy(freezeSheet = true)
            MainAction.HideFreeze -> state = state.copy(freezeSheet = false)
            is MainAction.OpenUrl -> request(Request.OpenUrl(action.url))
            MainAction.OpenProviderValues ->
                state.active?.profile?.uuid?.let { request(Request.CheckProviderValues(it)) }
            MainAction.CloseProviderValues -> state = state.copy(providerValues = null)
            is MainAction.ResetProviderValues -> {
                state = state.copy(providerValues = null)

                request(Request.ResetProviderValues(action.profile, action.keys))
            }
            MainAction.CheckUpdate -> request(Request.CheckUpdate)
            MainAction.UpdateNow -> request(Request.UpdateNow)
            MainAction.UpdateSkip -> request(Request.UpdateSkip)
            MainAction.UpdateLater -> request(Request.UpdateLater)
            MainAction.UpdateCancel -> request(Request.UpdateCancel)
            is MainAction.SelectSubscriptionGroup ->
                state = state.copy(
                    subscriptions = state.subscriptions.copy(selectedGroup = action.group),
                )

            is MainAction.SetSubscriptionGroup ->
                request(Request.SetSubscriptionGroup(action.profile, action.group))
            MainAction.NewProfile -> request(Request.NewProfile)
            MainAction.UpdateAllProfiles -> request(Request.UpdateAllProfiles)
            is MainAction.ActivateProfile -> request(Request.ActivateProfile(action.profile))
            is MainAction.UpdateProfile -> request(Request.UpdateProfile(action.profile))
            is MainAction.EditProfile -> request(Request.EditProfile(action.profile))
            is MainAction.DeleteProfile -> request(Request.DeleteProfile(action.profile))
            is MainAction.SelectGroup -> {
                state = state.copy(servers = state.servers.copy(selected = action.index))
                state.servers.groups.getOrNull(action.index)?.let { request(Request.ReloadGroup(it.name)) }
            }
            is MainAction.OpenGroup -> {
                state = state.copy(servers = state.servers.copy(selected = action.index))
                onAction(MainAction.SelectTab(MainTab.Servers))
            }
            is MainAction.SelectProxy -> {
                val group = state.servers.groups.getOrNull(state.servers.selected)

                when {
                    state.servers.readOnly -> toast(R.string.clod_servers_direct)
                    group?.selectable != true -> toast(R.string.clod_select_not_selectable)
                    else -> {
                        request(Request.SelectProxy(group.name, action.name))

                        if (state.servers.offline) {
                            toast(if (state.servers.loading) R.string.clod_select_loading else R.string.clod_select_offline)
                        }
                    }
                }
            }

            is MainAction.SelectTab -> when (action.tab) {
                MainTab.Servers -> {
                    state = state.copy(selectedTab = MainTab.Servers, subScreen = null)
                    request(Request.ReloadProxies)
                }
                MainTab.Home, MainTab.More, MainTab.Subscriptions -> {
                    val returned = action.tab == MainTab.Home && state.selectedTab != MainTab.Home

                    state = state.copy(selectedTab = action.tab, subScreen = null)

                    // Путь на Главной мог смениться, пока её не было видно
                    if (returned) request(Request.ReturnHome)
                }
            }
        }
    }

    private fun toast(resId: Int) {
        launch { showToast(resId, ToastDuration.Long) }
    }

    suspend fun setNotificationPrompt(show: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(notificationPrompt = show)
        }
    }

    suspend fun setAppsBypass(bypass: Boolean, running: Boolean, opportunity: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(
                appsBypass = bypass,
                appsPrompt = appsPromptAfter(state.appsPrompt, state.appsBypass, bypass, running, opportunity),
            )
        }
    }

    suspend fun showFreezeSheet() {
        withContext(Dispatchers.Main) {
            state = state.copy(freezeSheet = true)
        }
    }

    suspend fun setBatteryIgnored(ignored: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(reliability = state.reliability.copy(batteryIgnored = ignored))
        }
    }

    suspend fun setAlwaysOn(alwaysOn: Boolean?) {
        withContext(Dispatchers.Main) {
            state = state.copy(reliability = state.reliability.copy(alwaysOn = alwaysOn))
        }
    }

    suspend fun setActiveProfile(active: SubscriptionItem?) {
        withContext(Dispatchers.Main) {
            state = state.copy(
                active = active,
                providerValues = state.providerValues?.takeIf { it.profile == active?.profile?.uuid },
            )
        }
    }

    suspend fun setClashRunning(running: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(
                status = if (running) ConnectionStatus.Connected else ConnectionStatus.Disconnected,
                startupStage = null,
            )
        }
    }

    suspend fun setSessionNotes(restartedBySystem: Boolean, systemProxyRefused: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(
                restartedBySystem = restartedBySystem,
                systemProxyRefused = systemProxyRefused,
            )
        }
    }

    suspend fun setDisconnecting() {
        withContext(Dispatchers.Main) {
            if (state.status == ConnectionStatus.Connected ||
                state.status == ConnectionStatus.Connecting
            ) {
                state = state.copy(status = ConnectionStatus.Disconnecting)
            }
        }
    }

    suspend fun setConnecting(stage: String? = null) {
        withContext(Dispatchers.Main) {
            if (state.status != ConnectionStatus.Disconnecting) {
                state = state.copy(status = ConnectionStatus.Connecting, startupStage = stage)
            }
        }
    }

    suspend fun setUpdate(update: UpdateState?) {
        withContext(Dispatchers.Main) {
            state = state.copy(update = update)
        }
    }

    suspend fun setSessionSeconds(seconds: Long) {
        withContext(Dispatchers.Main) {
            session = session.copy(seconds = seconds)
        }
    }

    suspend fun setTraffic(value: Traffic) {
        withContext(Dispatchers.Main) {
            session = session.copy(
                downloaded = value.bytesDownload().toBytesString(),
                uploaded = value.bytesUpload().toBytesString(),
            )
        }
    }

    suspend fun showProviderValues(profile: UUID, values: ProviderValues) {
        withContext(Dispatchers.Main) {
            if (state.active?.profile?.uuid != profile) return@withContext

            val groups = values.groups.sortedBy { PROVIDER_GROUP_ORDER.indexOf(it.id) }

            state = state.copy(providerValues = ProviderValuesPrompt(profile, groups))
        }
    }

    suspend fun setMode(mode: ProfileMode) {
        withContext(Dispatchers.Main) {
            state = state.copy(profileMode = mode)
        }
    }

    val selectedGroup: Int
        get() = state.servers.selected

    val selectedGroupName: String?
        get() = state.servers.groups.getOrNull(state.servers.selected)?.name ?: restoredGroup

    val status: ConnectionStatus
        get() = state.status

    val selectedTab: MainTab
        get() = state.selectedTab

    val subScreen: SubScreen?
        get() = state.subScreen

    val selectedSubscriptionGroup: String?
        get() = state.subscriptions.selectedGroup

    // Открытые листы переживают пересоздание экрана
    val providerValuesProfile: UUID?
        get() = state.providerValues?.profile

    val freezeSheetOpen: Boolean
        get() = state.freezeSheet

    val appsPromptOpen: Boolean
        get() = state.appsPrompt

    val alwaysOn: Boolean?
        get() = state.reliability.alwaysOn

    suspend fun setProxyGroupNames(
        names: List<String>,
        offline: Boolean = false,
        loading: Boolean = false,
        readOnly: Boolean = false,
        main: String? = null,
    ) {
        withContext(Dispatchers.Main) {
            val selectedName = selectedGroupName
            val previous = state.servers.groups.associateBy { it.name }
            val groups = names.map { name ->
                previous[name] ?: ProxyGroupState(
                    name = name,
                    now = "",
                    selectable = false,
                    proxies = emptyList(),
                    read = false,
                )
            }
            state = state.copy(
                servers = state.servers.copy(
                    groups = groups,
                    selected = groupIndexOf(names, selectedName, state.servers.selected),
                    main = main,
                    offline = offline,
                    loading = loading,
                    readOnly = readOnly,
                    failed = false,
                ),
            )

            if (names.isNotEmpty()) restoredGroup = null
        }
    }

    suspend fun markServersFailed() {
        withContext(Dispatchers.Main) {
            state = state.copy(servers = state.servers.copy(failed = true))
        }
    }

    suspend fun setAllGroupsOnHome(enabled: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(servers = state.servers.copy(allOnHome = enabled))
        }
    }

    suspend fun setCompactGroups(enabled: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(servers = state.servers.copy(compactGroups = enabled))
        }
    }

    suspend fun setCurrentServerCard(enabled: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(servers = state.servers.copy(currentCard = enabled))
        }
    }

    suspend fun setNewYearDecor(enabled: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(newYearDecor = enabled)
        }
    }

    suspend fun setGroupIcons(icons: Map<String, String>) {
        withContext(Dispatchers.Main) {
            state = state.copy(servers = state.servers.copy(icons = icons))
        }
    }

    suspend fun setProxyGroup(
        index: Int,
        now: String,
        selectable: Boolean,
        proxies: List<Proxy>,
        pinned: String? = null,
        allHidden: Boolean = false,
    ) {
        withContext(Dispatchers.Main) {
            val groups = state.servers.groups
            if (index !in groups.indices) return@withContext
            state = state.copy(
                servers = state.servers.copy(
                    groups = groups.toMutableList().also {
                        it[index] = it[index].copy(
                            now = now,
                            selectable = selectable,
                            pinned = pinned,
                            proxies = proxies.filterNot { state.active?.panel?.hides(it.name) == true },
                            allHidden = allHidden,
                            read = true,
                        )
                    },
                ),
            )
        }
    }

    // Группа не прочиталась: прежний список (если был) остаётся, но «Серверы»
    // не ждут её без конца
    suspend fun markProxyGroupRead(name: String) {
        withContext(Dispatchers.Main) {
            state = state.copy(
                servers = state.servers.copy(
                    groups = state.servers.groups.map { if (it.name == name) it.copy(read = true) else it },
                ),
            )
        }
    }

    // Отметка выбора до ответа ядра: иначе нажатие не видно, пока ядро занято.
    suspend fun markProxySelected(group: String, name: String) {
        withContext(Dispatchers.Main) {
            state = state.copy(
                servers = state.servers.copy(
                    groups = state.servers.groups.map {
                        when {
                            it.name != group -> it
                            // Снятие закрепления: какой узел выберет группа, скажет ядро
                            name.isEmpty() -> it.copy(pinned = "")
                            else -> it.copy(now = name, pinned = it.pinned?.let { name })
                        }
                    },
                ),
            )
        }
    }

    suspend fun setFavorites(favorites: Set<String>) {
        withContext(Dispatchers.Main) {
            state = state.copy(servers = state.servers.copy(favorites = favorites))
        }
    }

    // clod:freeze — пометки «режется» текущей подписки в текущей сети
    suspend fun setFreezeMarks(marks: Map<String, String>) {
        withContext(Dispatchers.Main) {
            if (state.servers.freeze != marks) {
                state = state.copy(servers = state.servers.copy(freeze = marks))
            }
        }
    }

    // Часы карточек подписок: сдвигаются с каждым чтением подписок и раз в
    // минуту, пока экран виден. Не раньше данных: вчерашняя подписка при
    // сегодняшних часах показала бы ложное «Не обновилась»
    suspend fun tickClock() {
        withContext(Dispatchers.Main) {
            state = state.copy(clock = System.currentTimeMillis())
        }
    }

    suspend fun setDismissedPromo(profile: UUID?, stored: String) {
        withContext(Dispatchers.Main) {
            state = state.copy(dismissedPromo = profile?.let { dismissedPromos[it] } ?: stored)
        }
    }

    suspend fun setProxyTesting(testing: Boolean, measuring: Int = 0, measured: Int = 0) {
        withContext(Dispatchers.Main) {
            state = state.copy(
                servers = state.servers.copy(testing = testing, measuring = measuring, measured = measured),
            )
        }
    }

    suspend fun setProxyChecking(group: String, name: String, checking: Boolean) {
        withContext(Dispatchers.Main) {
            val node = group to name
            val servers = state.servers

            state = state.copy(
                servers = servers.copy(checking = if (checking) servers.checking + node else servers.checking - node),
            )
        }
    }

    suspend fun selectTab(tab: MainTab) {
        withContext(Dispatchers.Main) {
            state = state.copy(selectedTab = tab)
        }
    }

    suspend fun setProfiles(profiles: List<SubscriptionItem>) {
        withContext(Dispatchers.Main) {
            val group = state.subscriptions.selectedGroup
                ?.takeIf { selected -> profiles.any { it.group == selected } }

            state = state.copy(
                subscriptions = state.subscriptions.copy(
                    profiles = profiles,
                    selectedGroup = group,
                ),
                clock = System.currentTimeMillis(),
            )
        }
    }

    // Первое чтение закончилось (удачно или нет): дальше «Серверы» показывают,
    // что есть, а не ожидание
    suspend fun markLoaded() {
        withContext(Dispatchers.Main) {
            state = state.copy(loaded = true)
        }
    }

    val hasProfiles: Boolean
        get() = state.subscriptions.profiles.isNotEmpty()

    suspend fun setUpdatingProfiles(uuids: Set<UUID>) {
        withContext(Dispatchers.Main) {
            state = state.copy(subscriptions = state.subscriptions.copy(updatingUuids = uuids))
        }
    }

    suspend fun setAppVersion(versionName: String) {
        withContext(Dispatchers.Main) {
            state = state.copy(about = state.about.copy(versionName = versionName))
        }
    }

    suspend fun setCoreVersion(coreVersion: String) {
        withContext(Dispatchers.Main) {
            state = state.copy(about = state.about.copy(coreVersion = coreVersion))
        }
    }

    suspend fun setUpdateChecking(checking: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(about = state.about.copy(checking = checking))
        }
    }

    suspend fun setRoutingData(files: List<GeoFileState>, providers: List<ProviderFileState>) {
        withContext(Dispatchers.Main) {
            state = state.copy(
                routingData = state.routingData.copy(
                    files = files,
                    providers = RoutingDataMerge.merge(providers, state.routingData.providers),
                ),
            )
        }
    }

    suspend fun setRoutingDataProvider(key: String, updating: Boolean, error: String?, updatedAt: Long? = null) {
        withContext(Dispatchers.Main) {
            state = state.copy(
                routingData = state.routingData.copy(
                    providers = state.routingData.providers.map {
                        if (it.key != key) {
                            it
                        } else {
                            it.copy(
                                updating = updating,
                                error = error,
                                updatedAt = updatedAt ?: it.updatedAt,
                            )
                        }
                    },
                ),
            )
        }
    }

    suspend fun setRoutingDataUpdating(updating: Boolean) {
        withContext(Dispatchers.Main) {
            state = state.copy(routingData = state.routingData.copy(updating = updating))
        }
    }

    fun request(request: Request) {
        requests.trySend(request)
    }
}

private val PROVIDER_GROUP_ORDER = listOf(
    ProviderValues.GROUP_MODE,
    ProviderValues.GROUP_LOG,
    ProviderValues.GROUP_PORTS,
    ProviderValues.GROUP_TUN,
    ProviderValues.GROUP_DNS,
    ProviderValues.GROUP_FEATURES,
)
