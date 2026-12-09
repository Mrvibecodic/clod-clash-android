package com.github.kr328.clash.design.store

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.github.kr328.clash.common.store.Store
import com.github.kr328.clash.common.store.asStoreProvider
import com.github.kr328.clash.design.model.AppInfoSort
import com.github.kr328.clash.design.model.DarkMode
import java.util.UUID

class UiStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCE_NAME, Context.MODE_PRIVATE)

    private val store = Store(preferences.asStoreProvider())

    private val appContext = context.applicationContext

    init {
        // Ключ подсказки, которой больше нет: стереть у старых установок
        if (preferences.contains(LEGACY_RELIABILITY_ASKED)) {
            preferences.edit().remove(LEGACY_RELIABILITY_ASKED).apply()
        }
    }

    // Нужно только тем, кто тумблер не трогал: у них ключа нет. Состояние значка
    // меняет лишь наш код и всегда вместе с ключом, поэтому хватает одного
    // обращения к системе на процесс, а не на каждый экран.
    private val hideAppIconDefault: Boolean
        get() = componentHidden ?: appContext.packageManager.getComponentEnabledSetting(appContext.mainActivityAlias)
            .let { state ->
                state != PackageManager.COMPONENT_ENABLED_STATE_ENABLED &&
                        state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            }
            .also { componentHidden = it }

    fun reset() {
        componentHidden = null

        val editor = preferences.edit()

        SETTING_KEYS.forEach { editor.remove(it) }

        editor.apply()
    }

    var enableVpn: Boolean by store.boolean(
        key = "enable_vpn",
        defaultValue = true
    )

    var showGroupIcons: Boolean by store.boolean(
        key = "show_group_icons",
        defaultValue = true
    )

    var showAllGroupsOnHome: Boolean by store.boolean(
        key = "show_all_groups_on_home",
        defaultValue = false
    )

    var compactGroups: Boolean by store.boolean(
        key = "compact_groups",
        defaultValue = true
    )

    var currentServerCard: Boolean by store.boolean(
        key = "current_server_card",
        defaultValue = true
    )

    var darkMode: DarkMode by store.enum(
        key = "dark_mode",
        defaultValue = DarkMode.Auto,
        values = DarkMode.values()
    )

    var hideAppIcon: Boolean
        get() = if (preferences.contains(HIDE_APP_ICON)) {
            store.provider.getBoolean(HIDE_APP_ICON, false)
        } else {
            hideAppIconDefault
        }
        set(value) = store.provider.setBoolean(HIDE_APP_ICON, value)

    var hideFromRecents: Boolean by store.boolean(
        key = "hide_from_recents",
        defaultValue = false,
    )

    // «Уже спрашивали о разрешении» — факт о системе, а не настройка: при
    // сбросе настроек не стирается, иначе прятал бы запрет уведомлений на 13+
    var notificationsRequested: Boolean by store.boolean(
        key = "notifications_asked",
        defaultValue = false,
    )

    // Какой стартовый экран последним отдан системе (-1 — неизвестно, 0 — обычный,
    // 1 — новогодний): факт о системе, а не настройка — при сбросе не стирается
    var splashThemeApplied: Int by store.int(
        key = "splash_theme_applied",
        defaultValue = -1,
    )

    var notificationsSnoozedAt: Long by store.long(
        key = "notifications_snoozed_at",
        defaultValue = 0L,
    )

    var notificationsSnoozes: Int by store.int(
        key = "notifications_snoozes",
        defaultValue = 0,
    )

    var allowExternalControl: Boolean by store.boolean(
        key = "allow_external_control",
        defaultValue = false,
    )

    fun favorites(profile: UUID): Set<String> {
        return store.provider.getStringSet(favoritesKey(profile), emptySet())
    }

    fun setFavorites(profile: UUID, favorites: Set<String>) {
        store.provider.setStringSet(favoritesKey(profile), favorites)
    }

    fun clearFavorites(profile: UUID) {
        preferences.edit().remove(favoritesKey(profile)).apply()
    }

    private fun favoritesKey(profile: UUID): String = "favorites_$profile"

    fun dismissedPromo(profile: UUID): String {
        return store.provider.getString(dismissedPromoKey(profile), "")
    }

    fun setDismissedPromo(profile: UUID, fingerprint: String) {
        store.provider.setString(dismissedPromoKey(profile), fingerprint)
    }

    fun clearDismissedPromo(profile: UUID) {
        preferences.edit().remove(dismissedPromoKey(profile)).apply()
    }

    private fun dismissedPromoKey(profile: UUID): String = "promo_dismissed_$profile"

    var accessControlSort: AppInfoSort by store.enum(
        key = "access_control_sort",
        defaultValue = AppInfoSort.Label,
        values = AppInfoSort.values(),
    )

    var accessControlReverse: Boolean by store.boolean(
        key = "access_control_reverse",
        defaultValue = false
    )

    var accessControlSystemApp: Boolean by store.boolean(
        key = "access_control_system_app",
        defaultValue = false,
    )

    companion object {
        @Volatile
        private var componentHidden: Boolean? = null

        private const val PREFERENCE_NAME = "ui"

        private const val HIDE_APP_ICON = "hide_app_icon"

        private const val LEGACY_RELIABILITY_ASKED = "reliability_asked"

        private val SETTING_KEYS = listOf(
            "enable_vpn",
            "dark_mode",
            "show_group_icons",
            "show_all_groups_on_home",
            "compact_groups",
            "current_server_card",
            HIDE_APP_ICON,
            "hide_from_recents",
            "allow_external_control",
            "access_control_sort",
            "access_control_reverse",
            "access_control_system_app",
            "notifications_snoozed_at",
            "notifications_snoozes",
        )

        val Context.mainActivityAlias: ComponentName
            get() = ComponentName(this, "com.github.kr328.clash.MainActivityAlias")
    }
}
