package com.github.kr328.clash.design

import android.content.Context
import android.os.Build
import android.provider.DocumentsContract
import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import com.github.kr328.clash.common.constants.Authorities
import androidx.core.app.NotificationManagerCompat
import androidx.core.os.LocaleListCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.github.kr328.clash.common.Global
import com.github.kr328.clash.common.compat.isTelevision
import com.github.kr328.clash.common.constants.Notifications
import com.github.kr328.clash.design.compose.screen.AppSettingsAction
import com.github.kr328.clash.design.compose.screen.AppSettingsScreen
import com.github.kr328.clash.design.compose.screen.AppSettingsState
import com.github.kr328.clash.design.compose.screen.RestoreDialog
import com.github.kr328.clash.design.model.Behavior
import com.github.kr328.clash.design.model.DarkMode
import com.github.kr328.clash.design.store.UiStore
import com.github.kr328.clash.design.ui.ToastDuration
import com.github.kr328.clash.design.util.showExceptionToast
import com.github.kr328.clash.service.store.ServiceSettings
import com.github.kr328.clash.service.util.sendNewYearDecorChanged
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppSettingsDesign(
    context: Context,
    private val uiStore: UiStore,
    prefs: AppSettingsPrefs,
    private val behavior: Behavior,
    private val onHideIconChange: (hide: Boolean) -> Unit,
    private val isRunning: () -> Boolean,
    private val onReset: suspend () -> Unit,
    autoCheckUpdate: Boolean,
) : Design<AppSettingsDesign.Request>(context) {
    sealed interface Request {
        data object ReCreateAllActivities : Request
        data object OpenSystemNotifications : Request
        data object RequestNotifications : Request
        data object ExportProfiles : Request
        data object ImportProfiles : Request
        data object ConfirmRestore : Request
        data object DismissRestore : Request
        data object Back : Request
    }

    private val darkModes = DarkMode.entries

    private val languageTags = listOf("", "en", "ru")

    // С Android 10 система вместо скрытого значка показывает свой, ведущий в
    // «О приложении», — скрыть нечего. Уже скрытый тумблер остаётся, чтобы его
    // можно было вернуть
    private val canHideAppIcon: Boolean = !context.isTelevision() &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || uiStore.hideAppIcon)

    private var state by mutableStateOf(
        isRunning().let { running ->
            AppSettingsState(
                autoRestart = behavior.autoRestart,
                darkMode = darkModes.indexOf(uiStore.darkMode).coerceAtLeast(0),
                language = currentLanguage(),
                newYearDecor = prefs.newYearDecor,
                showGroupIcons = uiStore.showGroupIcons,
                compactGroups = uiStore.compactGroups,
                currentServerCard = uiStore.currentServerCard,
                showAllGroupsOnHome = uiStore.showAllGroupsOnHome,
                hideAppIcon = uiStore.hideAppIcon,
                canHideAppIcon = canHideAppIcon,
                hideFromRecents = uiStore.hideFromRecents,
                allowExternalControl = uiStore.allowExternalControl,
                dynamicNotification = prefs.dynamicNotification,
                notificationEditable = !running,
                enableHwid = prefs.enableHwid,
                subNotifications = prefs.subNotifications,
                profileErrorNotifications = prefs.profileErrorNotifications,
                profileUpdateNotifications = prefs.profileUpdateNotifications,
                appUpdateNotifications = prefs.appUpdateNotifications,
                autoCheckUpdate = autoCheckUpdate,
                notificationsBlocked = notificationsBlocked(),
                resetEnabled = !running,
            )
        },
    )

    override val root: View = composeRoot {
        AppSettingsScreen(state = state, onAction = ::onAction)
    }

    fun refreshNotifications() {
        state = state.copy(notificationsBlocked = notificationsBlocked())
    }

    // Диалог восстановления показывает состояние, которое хранит приложение, а не экран.
    fun showRestore(dialog: RestoreDialog?) {
        state = state.copy(restore = dialog)
    }

    private var resetting = false

    // Замок следует за сессией службы, экран при этом не пересоздаётся — его
    // уведомления и открытый выбор файла остаются на месте.
    fun setLocked(locked: Boolean) {
        state = state.copy(notificationEditable = !locked, resetEnabled = !locked && !resetting)
    }

    private fun resetSettings() {
        if (isRunning()) {
            state = state.copy(resetEnabled = false)

            launch { showToast(R.string.clod_setting_needs_stop, ToastDuration.Long) }

            return
        }

        resetting = true

        state = state.copy(resetEnabled = false)

        launch {
            try {
                onReset()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                resetting = false

                state = state.copy(resetEnabled = !isRunning())

                showExceptionToast(e)

                return@launch
            }

            // Дальше сброс доводится до конца, даже если экран закрыли посередине:
            // иначе настройки интерфейса и службы остались бы сброшены наполовину.
            withContext(NonCancellable) {
                val prefs = ServiceSettings.access {
                    behavior.autoRestart = false

                    onHideIconChange(false)

                    uiStore.reset()
                    uiStore.darkMode.applyToSystem(context)

                    reset()

                    appLocale = languageTags[0]

                    AppSettingsPrefs.read(this)
                }

                withContext(Dispatchers.Main) {
                    applyLocale(languageTags[0])

                    state = state.copy(
                        autoRestart = false,
                        darkMode = darkModes.indexOf(uiStore.darkMode).coerceAtLeast(0),
                        language = 0,
                        newYearDecor = prefs.newYearDecor,
                        showGroupIcons = uiStore.showGroupIcons,
                        compactGroups = uiStore.compactGroups,
                        currentServerCard = uiStore.currentServerCard,
                        showAllGroupsOnHome = uiStore.showAllGroupsOnHome,
                        hideAppIcon = false,
                        hideFromRecents = uiStore.hideFromRecents,
                        allowExternalControl = uiStore.allowExternalControl,
                        dynamicNotification = prefs.dynamicNotification,
                        enableHwid = prefs.enableHwid,
                        subNotifications = prefs.subNotifications,
                        profileErrorNotifications = prefs.profileErrorNotifications,
                        profileUpdateNotifications = prefs.profileUpdateNotifications,
                        appUpdateNotifications = prefs.appUpdateNotifications,
                        autoCheckUpdate = true,
                        notificationsBlocked = notificationsBlocked(),
                        resetEnabled = true,
                    )

                    requests.trySend(Request.ReCreateAllActivities)
                }
            }
        }
    }

    private fun currentLanguage(): Int {
        val tag = AppCompatDelegate.getApplicationLocales()
            .toLanguageTags()
            .substringBefore(',')
            .substringBefore('-')
            .lowercase()

        val index = languageTags.indexOf(tag)

        return if (index > 0) index else 0
    }

    private fun applyLanguage(index: Int) {
        val tag = languageTags.getOrNull(index) ?: return

        launch {
            ServiceSettings.access { appLocale = tag }

            withContext(Dispatchers.Main) {
                applyLocale(tag)
            }
        }
    }

    private fun applyLocale(tag: String) {
        AppCompatDelegate.setApplicationLocales(
            if (tag.isEmpty()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(tag)
            },
        )

        // Корень в системном проводнике подписан языком приложения и закэширован системой
        context.contentResolver.notifyChange(DocumentsContract.buildRootsUri(Authorities.FILES_PROVIDER), null)
    }

    // До Android 13 разрешения нет: уведомления запрещены только в системных
    // настройках. С ним — не запрещены, пока о нём не спрашивали
    private fun notificationsBlocked(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !uiStore.notificationsRequested)
            return false

        return !NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun askNotificationsIfNeeded(enabled: Boolean) {
        if (!enabled || uiStore.notificationsRequested)
            return

        if (NotificationManagerCompat.from(context).areNotificationsEnabled())
            return

        requests.trySend(Request.RequestNotifications)
    }

    private fun onAction(action: AppSettingsAction) {
        when (action) {
            AppSettingsAction.Back -> requests.trySend(Request.Back)
            AppSettingsAction.OpenSystemNotifications ->
                requests.trySend(Request.OpenSystemNotifications)
            AppSettingsAction.ResetSettings -> resetSettings()
            is AppSettingsAction.SetAutoRestart -> {
                behavior.autoRestart = action.enabled

                state = state.copy(autoRestart = action.enabled)
            }
            AppSettingsAction.ExportProfiles -> {
                requests.trySend(Request.ExportProfiles)
            }
            AppSettingsAction.ImportProfiles -> {
                requests.trySend(Request.ImportProfiles)
            }
            AppSettingsAction.ConfirmRestore -> {
                requests.trySend(Request.ConfirmRestore)
            }
            AppSettingsAction.CancelRestore -> {
                requests.trySend(Request.DismissRestore)
            }
            is AppSettingsAction.SetLanguage -> {
                state = state.copy(language = action.index)

                applyLanguage(action.index)
            }
            is AppSettingsAction.SetNewYearDecor -> {
                ServiceSettings.write {
                    newYearDecor = action.enabled

                    Global.application.sendNewYearDecorChanged()
                }

                state = state.copy(newYearDecor = action.enabled)
            }
            is AppSettingsAction.SetShowGroupIcons -> {
                uiStore.showGroupIcons = action.enabled

                state = state.copy(showGroupIcons = action.enabled)
            }
            is AppSettingsAction.SetCompactGroups -> {
                uiStore.compactGroups = action.enabled

                state = state.copy(compactGroups = action.enabled)
            }
            is AppSettingsAction.SetCurrentServerCard -> {
                uiStore.currentServerCard = action.enabled

                state = state.copy(currentServerCard = action.enabled)
            }
            is AppSettingsAction.SetShowAllGroupsOnHome -> {
                uiStore.showAllGroupsOnHome = action.enabled

                state = state.copy(showAllGroupsOnHome = action.enabled)
            }
            is AppSettingsAction.SetDarkMode -> {
                val mode = darkModes.getOrNull(action.index) ?: return

                uiStore.darkMode = mode
                mode.applyToSystem(context)

                state = state.copy(darkMode = action.index)

                requests.trySend(Request.ReCreateAllActivities)
            }
            is AppSettingsAction.SetHideAppIcon -> {
                uiStore.hideAppIcon = action.enabled

                state = state.copy(hideAppIcon = action.enabled)

                onHideIconChange(action.enabled)
            }
            is AppSettingsAction.SetHideFromRecents -> {
                uiStore.hideFromRecents = action.enabled

                state = state.copy(hideFromRecents = action.enabled)

                requests.trySend(Request.ReCreateAllActivities)
            }
            is AppSettingsAction.SetAllowExternalControl -> {
                uiStore.allowExternalControl = action.enabled

                state = state.copy(allowExternalControl = action.enabled)
            }
            is AppSettingsAction.SetEnableHwid -> {
                ServiceSettings.write { enableHwid = action.enabled }

                state = state.copy(enableHwid = action.enabled)
            }
            is AppSettingsAction.SetSubNotifications -> {
                ServiceSettings.write { enableSubNotifications = action.enabled }

                state = state.copy(subNotifications = action.enabled)

                askNotificationsIfNeeded(action.enabled)
            }
            is AppSettingsAction.SetProfileErrorNotifications -> {
                ServiceSettings.write { notifyProfileErrors = action.enabled }

                state = state.copy(profileErrorNotifications = action.enabled)

                askNotificationsIfNeeded(action.enabled)
            }
            is AppSettingsAction.SetProfileUpdateNotifications -> {
                ServiceSettings.write { notifyProfileUpdates = action.enabled }

                state = state.copy(profileUpdateNotifications = action.enabled)

                askNotificationsIfNeeded(action.enabled)
            }
            is AppSettingsAction.SetAppUpdateNotifications -> {
                ServiceSettings.write {
                    notifyAppUpdates = action.enabled

                    if (!action.enabled) NotificationManagerCompat.from(context.applicationContext).cancel(Notifications.APP_UPDATE)
                }

                state = state.copy(appUpdateNotifications = action.enabled)

                askNotificationsIfNeeded(action.enabled)
            }
            is AppSettingsAction.SetDynamicNotification -> {
                ServiceSettings.write { dynamicNotification = action.enabled }

                state = state.copy(dynamicNotification = action.enabled)

                askNotificationsIfNeeded(action.enabled)
            }
        }
    }
}
