package com.github.kr328.clash

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.Configuration
import com.github.kr328.clash.common.Global
import com.github.kr328.clash.common.compat.currentProcessName
import com.github.kr328.clash.common.compat.isTelevision
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.common.util.GeoAssets
import com.github.kr328.clash.remote.Remote
import com.github.kr328.clash.service.ProfileUpdateWorker
import com.github.kr328.clash.service.util.sendServiceRecreated
import com.github.kr328.clash.update.UpdateNotice
import com.github.kr328.clash.update.UpdateTask
import com.github.kr328.clash.design.store.UiStore
import com.github.kr328.clash.design.store.UiStore.Companion.mainActivityAlias
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Suppress("unused")
class MainApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setDefaultProcessName("$packageName:background")
            // На каждую подписку до трёх задач (периодическая, после истечения
            // срока и отчёт между редкими обновлениями); умолчание WorkManager — 20 слотов JobScheduler на всё
            // приложение, и с десятком подписок периодические ждали бы, пока
            // долгие задачи истечения освободят место.
            .setMaxSchedulerLimit(50)
            .build()

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)

        Global.init(this)
    }

    override fun onCreate() {
        super.onCreate()

        val processName = currentProcessName

        GeoAssets.extract(this)

        Log.i("Process $processName started")

        if (processName == packageName) {
            UiStore(this).darkMode.applyToSystem(this)
            restoreLauncherIconIfUnsupported()

            Remote.launch()

            UpdateTask.dropStaleApk(this)
        } else {
            sendServiceRecreated()

            ToggleWidgetProvider.renderRecreated(this)

            // Раньше любого воркера этого процесса: «Обновление подписки…» в шторке
            // осталось от загрузки погибшего процесса, снять его больше некому
            ProfileUpdateWorker.dropOrphanedStatus(this)

            // WorkManager поднимается не на главном потоке: на нём ждёт запуск VPN
            Global.launch(Dispatchers.IO) { UpdateNotice.onBackgroundStart(this@MainApplication) }
        }
    }

    private fun restoreLauncherIconIfUnsupported() {
        val uiStore = UiStore(this)

        if (!uiStore.hideAppIcon) return
        if (!isTelevision() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) return

        uiStore.hideAppIcon = false

        packageManager.setComponentEnabledSetting(
            mainActivityAlias,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

}
