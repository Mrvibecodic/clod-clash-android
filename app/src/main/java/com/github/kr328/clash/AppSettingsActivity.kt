package com.github.kr328.clash

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.common.util.componentName
import com.github.kr328.clash.design.AppSettingsDesign
import com.github.kr328.clash.design.AppSettingsPrefs
import com.github.kr328.clash.design.R as DesignR
import com.github.kr328.clash.design.compose.component.NoticeKind
import com.github.kr328.clash.design.compose.screen.RestoreDialog
import com.github.kr328.clash.design.model.Behavior
import com.github.kr328.clash.design.ui.ToastDuration
import com.github.kr328.clash.design.util.showExceptionToast
import com.github.kr328.clash.service.model.Profile
import com.github.kr328.clash.util.withProfile
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.github.kr328.clash.design.compose.screen.MIN_INTERVAL_MINUTES
import com.github.kr328.clash.design.store.UiStore.Companion.mainActivityAlias
import com.github.kr328.clash.design.util.ValidatorHttpUrl
import com.github.kr328.clash.service.store.ServiceSettings
import com.github.kr328.clash.store.AppStore
import com.github.kr328.clash.update.UpdateNotice
import com.github.kr328.clash.update.UpdateTask
import com.github.kr328.clash.util.ApplicationObserver
import com.github.kr328.clash.util.ProfileImports
import com.github.kr328.clash.util.applyHideFromRecents
import com.github.kr328.clash.util.planRestore
import com.github.kr328.clash.util.refreshDynamicShortcuts
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

class AppSettingsActivity : BaseActivity<AppSettingsDesign>(), Behavior {
    private val backupJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun main() {
        val prefs = ServiceSettings.access { AppSettingsPrefs.read(this) }
        var locked = clashActive

        val design = AppSettingsDesign(
            this,
            uiStore,
            prefs,
            this,
            ::onHideIconChange,
            { clashActive },
            ::onReset,
            AppStore(this).autoCheckUpdate,
        )

        setContentDesign(design)

        fun syncLock() {
            if (clashActive != locked) {
                locked = clashActive

                design.setLocked(locked)
            }
        }

        launch {
            ProfileImports.batch.collect { state ->
                design.showRestore(
                    when (state) {
                        is ProfileImports.BatchState.Confirm ->
                            RestoreDialog.Confirm(state.entries, state.activeName)
                        is ProfileImports.BatchState.Running ->
                            RestoreDialog.Running(state.processed, state.total).takeIf { state.shown }
                        else -> null
                    },
                )

                if (state is ProfileImports.BatchState.Done) {
                    ProfileImports.resetBatch()

                    design.showRestoreResult(state)
                }
            }
        }

        while (isActive) {
            reportFailures("App settings") {
            select<Unit> {
                events.onReceive {
                    when (it) {
                        // Экран зависит от сессии только замком — он переключается на
                        // месте, в том числе если сессия началась, пока экран был свёрнут.
                        Event.ClashStarting, Event.ClashStart, Event.ClashStop -> syncLock()
                        Event.ServiceRecreated -> recreate()
                        Event.ActivityStart -> {
                            syncLock()

                            design.refreshNotifications()
                        }
                        else -> Unit
                    }
                }
                design.requests.onReceive {
                    when (it) {
                        AppSettingsDesign.Request.ReCreateAllActivities -> {
                            // Пересозданный экран флаг не повторяет: он живёт в задаче у системы.
                            applyHideFromRecents(uiStore.hideFromRecents)

                            ApplicationObserver.createdActivities.forEach { activity ->
                                activity.recreate()
                            }
                        }

                        AppSettingsDesign.Request.OpenSystemNotifications ->
                            openNotificationSettings()

                        AppSettingsDesign.Request.RequestNotifications ->
                            requestNotifications()

                        AppSettingsDesign.Request.ExportProfiles ->
                            exportProfiles(design)

                        AppSettingsDesign.Request.ImportProfiles ->
                            importProfiles(design)

                        AppSettingsDesign.Request.ConfirmRestore ->
                            ProfileImports.confirmBatch()

                        AppSettingsDesign.Request.DismissRestore ->
                            ProfileImports.dismissBatch()

                        AppSettingsDesign.Request.Back -> finish()
                    }
                }
            }
            }
        }
    }

    @Serializable
    private data class BackupProfile(
        val name: String,
        val source: String,
        val interval: Long = 0,
        val secure: Boolean = false,
        val active: Boolean = false,
        val intervalManual: Boolean? = null,
        val nameManual: Boolean = false,
    )

    @Serializable
    private data class Backup(
        val version: Int = 0,
        val profiles: List<BackupProfile> = emptyList(),
    )

    private suspend fun exportProfiles(design: AppSettingsDesign) {
        val profiles = withProfile { queryAll() }
            .filter { it.type == Profile.Type.Url && it.source.isNotBlank() }

        if (profiles.isEmpty()) {
            design.showToast(DesignR.string.clod_backup_empty, ToastDuration.Long)

            return
        }

        val backup = Backup(
            version = BACKUP_VERSION,
            profiles = profiles.map {
                BackupProfile(
                    name = it.name,
                    source = it.source,
                    interval = it.interval,
                    secure = it.secure,
                    active = it.active,
                    intervalManual = it.intervalManual,
                    nameManual = it.nameManual,
                )
            },
        )

        val output = startActivityForResult(
            ActivityResultContracts.CreateDocument("application/json"),
            BACKUP_FILE_NAME,
        ) ?: return

        try {
            withContext(Dispatchers.IO) {
                val stream = contentResolver.openOutputStream(output, "wt")
                    ?: throw IllegalStateException(output.toString())

                stream.use {
                    it.write(backupJson.encodeToString(Backup.serializer(), backup).toByteArray())
                }
            }

            design.showToast(DesignR.string.clod_backup_saved, ToastDuration.Long)
        } catch (e: Exception) {
            design.showExceptionToast(e, DesignR.string.clod_export_failed)
        }
    }

    private suspend fun importProfiles(design: AppSettingsDesign) {
        if (ProfileImports.batch.value !is ProfileImports.BatchState.Idle) {
            design.showToast(DesignR.string.clod_backup_restore_busy, ToastDuration.Long)

            return
        }

        val input = startActivityForResult(
            ActivityResultContracts.GetContent(),
            "application/json",
        ) ?: return

        val backup = try {
            withContext(Dispatchers.IO) {
                val content = contentResolver.openInputStream(input)?.use { stream ->
                    val bytes = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)

                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break

                        if (bytes.size() + read > BACKUP_MAX_BYTES) {
                            throw IllegalArgumentException("backup exceeds $BACKUP_MAX_BYTES bytes")
                        }

                        bytes.write(buffer, 0, read)
                    }

                    bytes.toByteArray().decodeToString()
                } ?: return@withContext null

                backupJson.decodeFromString(Backup.serializer(), content)
            } ?: return
        } catch (e: Exception) {
            Log.w("Read subscriptions backup: $e", e)

            design.showToast(DesignR.string.clod_backup_invalid, ToastDuration.Long)

            return
        }

        val wanted = backup.profiles.filter { it.source.isNotBlank() }

        if (backup.version !in 1..BACKUP_VERSION || wanted.isEmpty()) {
            design.showToast(DesignR.string.clod_backup_invalid, ToastDuration.Long)

            return
        }

        val known = withProfile { queryAll() }.filter { it.imported }.map { it.source }

        val candidates = wanted.map { item ->
            ProfileImports.Item(
                name = item.name,
                nameManual = item.nameManual,
                source = item.source.trim(),
                interval = if (item.interval > 0) {
                    maxOf(item.interval, TimeUnit.MINUTES.toMillis(MIN_INTERVAL_MINUTES))
                } else {
                    0L
                },
                intervalManual = item.intervalManual ?: (item.interval > 0),
                secure = item.secure,
                active = item.active,
            )
        }

        val plan = planRestore(candidates, known, ValidatorHttpUrl)

        val items = plan.load
        val rejected = plan.rejected.map { "${it.name.ifBlank { "?" }}: ${getString(DesignR.string.accept_http_content)}" }

        if (items.isEmpty()) {
            design.showRestoreResult(ProfileImports.BatchState.Done(0, rejected.size, plan.present, rejected))

            return
        }

        val activeName = items.firstOrNull { it.active }?.name
            ?.takeIf { withProfile { queryActive() } == null }

        val entries = items.map { "${it.name} · ${Uri.parse(it.source).host ?: "?"}" }

        ProfileImports.offerBatch(items, entries, activeName, plan.present, rejected)
    }

    // Итог восстановления: сколько записей встало из тех, что шли на загрузку или
    // были негодны, сколько подписок уже было, и по каждой невставшей — «запись: причина».
    private suspend fun AppSettingsDesign.showRestoreResult(done: ProfileImports.BatchState.Done) {
        val message = when {
            done.total == 0 -> getString(DesignR.string.clod_backup_all_present)
            done.present > 0 -> getString(DesignR.string.clod_backup_restored_present, done.restored, done.total, done.present)
            else -> getString(DesignR.string.clod_backup_restored, done.restored, done.total)
        }

        // Одна плашка: вторая заменила бы её раньше, чем её успели прочитать
        val providers = done.failedProviders.takeIf { it.isNotEmpty() }?.let {
            getString(DesignR.string.clod_providers_failed_plural) + ": " + it.joinToString(", ")
        }
        val failed = done.failures.isNotEmpty() || providers != null

        showToast(
            message,
            ToastDuration.Long,
            detail = (done.failures + listOfNotNull(providers)).joinToString("\n").ifEmpty { null },
            kind = if (failed) NoticeKind.Error else NoticeKind.Info,
        )
    }

    override var autoRestart: Boolean
        get() {
            val status = packageManager.getComponentEnabledSetting(
                RestartReceiver::class.componentName
            )

            return status == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        set(value) {
            val status = if (value)
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED

            packageManager.setComponentEnabledSetting(
                RestartReceiver::class.componentName,
                status,
                PackageManager.DONT_KILL_APP,
            )
        }

    private suspend fun requestNotifications() {
        if (!requestNotificationPermission())
            return

        uiStore.notificationsRequested = true

        design?.refreshNotifications()
    }

    private fun openNotificationSettings() {
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", packageName, null))

        // До Android 8 экран уведомлений приложения ждёт другие ключи и без них
        // молча закрывается с «Приложение не найдено» — там страница приложения,
        // в ней есть пункт «Уведомления»
        val intents = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
                details,
            )
        } else {
            listOf(details)
        }

        for (intent in intents) {
            try {
                startActivity(intent)

                return
            } catch (e: Exception) {
                Log.w("Open notification settings: $e", e)
            }
        }
    }

    private suspend fun onReset() {
        clearPersistedOverride()

        AppStore(this).apply {
            autoCheckUpdate = true
            prereleaseChannel = false
            skippedVersionCode = 0
        }

        UpdateNotice.withdrawIf(this) { it.prerelease }

        UpdateTask.dropStaleApk(this)
    }

    private fun onHideIconChange(hide: Boolean) {
        val newState = if (hide) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        packageManager.setComponentEnabledSetting(
            mainActivityAlias,
            newState,
            PackageManager.DONT_KILL_APP
        )

        refreshDynamicShortcuts(hide)
    }

    private companion object {
        private const val BACKUP_VERSION = 1
        private const val BACKUP_MAX_BYTES = 1024 * 1024
        private const val BACKUP_FILE_NAME = "clodclash-subscriptions.json"
    }
}
