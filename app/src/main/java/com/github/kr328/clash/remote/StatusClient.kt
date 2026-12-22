package com.github.kr328.clash.remote

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import androidx.core.content.getSystemService
import com.github.kr328.clash.common.constants.Authorities
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.service.StatusProvider
import java.util.UUID

class StatusClient(private val context: Context) {
    private val uri: Uri
        get() {
            return Uri.Builder()
                .scheme("content")
                .authority(Authorities.STATUS_PROVIDER)
                .build()
        }

    data class Status(
        val running: Boolean,
        val name: String?,
        val starting: Boolean = false,
        val stage: String? = null,
        val uuid: String? = null,
        val restartedBySystem: Boolean = false,
        val systemProxyRefused: Boolean = false,
        val startedAt: Long = 0L,
        val startedElapsed: Long = 0L,
        val tunnelOnlySelf: Boolean? = null,
    )

    fun status(): Status {
        return try {
            val result = context.contentResolver.call(
                uri,
                StatusProvider.METHOD_CURRENT_PROFILE,
                null,
                null
            ) ?: return Status(running = false, name = null)

            Status(
                running = result.getBoolean(StatusProvider.KEY_RUNNING),
                name = result.getString(StatusProvider.KEY_NAME),
                starting = result.getBoolean(StatusProvider.KEY_STARTING),
                stage = result.getString(StatusProvider.KEY_STAGE),
                uuid = result.getString(StatusProvider.KEY_UUID),
                restartedBySystem = result.getBoolean(StatusProvider.KEY_RESTARTED),
                systemProxyRefused = result.getBoolean(StatusProvider.KEY_PROXY_REFUSED),
                startedAt = result.getLong(StatusProvider.KEY_STARTED_AT),
                startedElapsed = result.getLong(StatusProvider.KEY_STARTED_ELAPSED),
                tunnelOnlySelf = if (result.containsKey(StatusProvider.KEY_TUNNEL_ONLY_SELF)) {
                    result.getBoolean(StatusProvider.KEY_TUNNEL_ONLY_SELF)
                } else {
                    null
                },
            )
        } catch (e: Exception) {
            Log.w("Query clash status: $e", e)

            Status(running = false, name = null)
        }
    }

    fun updatingProfiles(): UpdatingProfiles {
        return try {
            val result = context.contentResolver.call(
                uri,
                StatusProvider.METHOD_UPDATING_PROFILES,
                null,
                null
            ) ?: return UpdatingProfiles.Unavailable

            val reported = result.getStringArrayList(StatusProvider.KEY_UPDATING)
                ?: return UpdatingProfiles.Unavailable

            UpdatingProfiles.Known(
                reported.mapNotNull { runCatching { UUID.fromString(it) }.getOrNull() }.toSet(),
            )
        } catch (e: Exception) {
            Log.w("Query updating profiles: $e", e)

            UpdatingProfiles.Unavailable
        }
    }

    // Туннель живёт только в процессе :background. Нет процесса — ответ известен
    // без вопроса (null), а вопрос поднял бы этот процесс и ждал его запуска.
    fun statusIfAlive(): Status? = if (backgroundAlive()) status() else null

    private fun backgroundAlive(): Boolean {
        val processes = context.getSystemService<ActivityManager>()?.runningAppProcesses ?: return true
        val name = context.packageName + BACKGROUND_PROCESS

        return processes.any { it.processName == name }
    }

    fun isRunning(): Boolean = status().running

    fun isActive(): Boolean = status().let { it.running || it.starting }

    private companion object {
        const val BACKGROUND_PROCESS = ":background"
    }
}
