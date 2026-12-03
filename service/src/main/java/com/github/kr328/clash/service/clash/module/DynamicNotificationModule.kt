package com.github.kr328.clash.service.clash.module

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import com.github.kr328.clash.common.constants.Intents
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.common.util.ticker
import com.github.kr328.clash.core.Clash
import com.github.kr328.clash.core.util.trafficDownload
import com.github.kr328.clash.core.util.trafficUpload
import com.github.kr328.clash.service.R
import com.github.kr328.clash.service.StatusProvider
import com.github.kr328.clash.service.util.newYearIconNow
import com.github.kr328.clash.service.util.notificationIcon
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import java.util.concurrent.TimeUnit

class DynamicNotificationModule(service: Service) : Module<Unit>(service) {
    private val builder = StaticNotificationModule.ongoingBuilder(service, R.id.nf_clash_status)
        .setContentTitle(service.getString(R.string.launch_name))
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

    private val notificationManager = NotificationManagerCompat.from(service)

    private var shown: Notification? = null

    private var newYear = service.newYearIconNow()

    private fun update() {
        val now = Clash.queryTrafficNow()
        val total = Clash.queryTrafficTotal()

        val uploading = now.trafficUpload()
        val downloading = now.trafficDownload()
        val uploaded = total.trafficUpload()
        val downloaded = total.trafficDownload()

        val notification = builder
            .setSmallIcon(notificationIcon(newYear))
            .setContentText(
                service.getString(
                    R.string.clash_notification_content,
                    "$uploading/s", "$downloading/s"
                )
            )
            .setSubText(
                service.getString(
                    R.string.clash_notification_content,
                    uploaded, downloaded
                )
            )
            .build()

        shown = notification

        notificationManager.notify(R.id.nf_clash_status, notification)
    }

    override suspend fun run() = coroutineScope {
        var shouldUpdate = service.getSystemService<PowerManager>()?.isInteractive ?: true

        val screenToggle = receiveBroadcast(false, Channel.CONFLATED) {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }

        val profileLoaded = receiveBroadcast(capacity = Channel.CONFLATED) {
            addAction(Intents.ACTION_PROFILE_LOADED)
        }

        val decorChanged = receiveBroadcast(capacity = Channel.CONFLATED) {
            addAction(Intents.ACTION_NEW_YEAR_DECOR_CHANGED)
        }

        val ticker = ticker(TimeUnit.SECONDS.toMillis(1))
        val guard = ticker(StaticNotificationModule.STATUS_GUARD_MS)
        val restored = StaticNotificationModule.StatusGuard(service)

        var failing = false

        fun refresh() {
            try {
                update()

                failing = false
            } catch (e: Exception) {
                if (!failing) Log.w("Update status notification: $e", e)

                failing = true
            }
        }

        // Уже показанное уведомление меняет значок и при погашенном экране
        fun refreshIcon() {
            val season = service.newYearIconNow()

            if (season == newYear) return

            newYear = season

            if (shown != null) refresh()
        }

        try {
            while (true) {
                select<Unit> {
                    screenToggle.onReceive {
                        when (it.action) {
                            Intent.ACTION_SCREEN_ON ->
                                shouldUpdate = true
                            Intent.ACTION_SCREEN_OFF ->
                                shouldUpdate = false
                        }
                    }
                    profileLoaded.onReceive {
                        builder.setContentTitle(StatusProvider.currentProfile ?: service.getString(R.string.launch_name))
                    }
                    decorChanged.onReceive {
                        refreshIcon()
                    }
                    guard.onReceive {
                        refreshIcon()

                        shown?.let(restored::check)
                    }
                    if (shouldUpdate) {
                        ticker.onReceive {
                            refresh()
                        }
                    }
                }
            }
        } finally {
            StaticNotificationModule.cancelStatus(service)
        }
    }
}
