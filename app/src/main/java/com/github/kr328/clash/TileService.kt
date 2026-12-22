package com.github.kr328.clash

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.github.kr328.clash.common.compat.registerReceiverCompat
import com.github.kr328.clash.common.constants.Intents
import com.github.kr328.clash.common.constants.Permissions
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.common.util.intent
import com.github.kr328.clash.remote.Remote
import com.github.kr328.clash.remote.StatusClient
import com.github.kr328.clash.util.startClashService
import com.github.kr328.clash.service.R
import com.github.kr328.clash.service.util.newYearIconNow
import com.github.kr328.clash.service.util.notificationIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@RequiresApi(Build.VERSION_CODES.N)
class TileService : TileService() {
    private var currentProfile = ""
    private var clashRunning = false
    private var clashStarting = false
    // null — ещё не прочитано: значок плитки остаётся прежним
    private var newYear: Boolean? = null

    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var refreshing: Job? = null

    // Счёт рассылок о состоянии: ответ службы, начатый до рассылки, старее её
    private var heard = 0

    override fun onClick() {
        val tile = qsTile ?: return

        when (tile.state) {
            Tile.STATE_INACTIVE -> {
                if (startClashService(unattended = true) != null) {
                    val intent = WidgetToggleActivity::class.intent
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        startActivityAndCollapse(
                            PendingIntent.getActivity(
                                this,
                                0,
                                intent,
                                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                            ),
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        startActivityAndCollapse(intent)
                    }
                }
            }
            Tile.STATE_ACTIVE -> {
                Remote.broadcasts.requestStop()

                tile.state = Tile.STATE_UNAVAILABLE

                tile.updateTile()
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()

        registerReceiverCompat(
            receiver,
            IntentFilter().apply {
                addAction(Intents.ACTION_CLASH_STARTING)
                addAction(Intents.ACTION_CLASH_STARTED)
                addAction(Intents.ACTION_CLASH_STOPPED)
                addAction(Intents.ACTION_PROFILE_LOADED)
                addAction(Intents.ACTION_SERVICE_RECREATED)
            },
            Permissions.RECEIVE_SELF_BROADCASTS,
            null
        )

        updateTile()

        refresh()
    }

    override fun onStopListening() {
        super.onStopListening()

        refreshing?.cancel()

        unregisterReceiver(receiver)
    }

    override fun onDestroy() {
        scope.cancel()

        super.onDestroy()
    }

    private fun refresh() {
        refreshing?.cancel()

        val since = heard

        refreshing = scope.launch {
            val (status, season) = withContext(Dispatchers.IO) {
                val season = try {
                    newYearIconNow()
                } catch (e: Exception) {
                    Log.w("Tile: read new year decor: $e", e)

                    null
                }

                StatusClient(this@TileService).statusIfAlive() to season
            }

            season?.let { newYear = it }

            if (since == heard) {
                clashRunning = status?.running == true
                clashStarting = status?.starting == true
                currentProfile = status?.name?.takeIf { status.running } ?: ""
            }

            updateTile()
        }
    }

    private fun updateTile() {
        val tile = qsTile ?: return

        tile.state = when {
            clashRunning -> Tile.STATE_ACTIVE
            clashStarting -> Tile.STATE_UNAVAILABLE
            else -> Tile.STATE_INACTIVE
        }

        tile.label = if (currentProfile.isEmpty())
            getText(R.string.launch_name)
        else
            currentProfile

        newYear?.let { tile.icon = Icon.createWithResource(this, notificationIcon(it)) }

        tile.updateTile()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intents.ACTION_CLASH_STARTING -> {
                    heard++

                    clashStarting = true
                }
                Intents.ACTION_CLASH_STARTED -> {
                    heard++

                    clashRunning = true
                    clashStarting = false

                    // Имя подписки — у службы: «подписка загружена» приходит
                    // раньше «запущено», и её имя тогда ещё не отдавалось
                    refresh()
                }
                Intents.ACTION_CLASH_STOPPED, Intents.ACTION_SERVICE_RECREATED -> {
                    heard++

                    clashRunning = false
                    clashStarting = false

                    currentProfile = ""

                    // Процесс службы новый: в нём уже могут запускать VPN
                    if (intent.action == Intents.ACTION_SERVICE_RECREATED) refresh()
                }
                Intents.ACTION_PROFILE_LOADED -> {
                    refresh()
                }
            }

            updateTile()
        }
    }
}
