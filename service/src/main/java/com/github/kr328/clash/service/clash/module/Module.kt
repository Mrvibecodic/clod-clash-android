package com.github.kr328.clash.service.clash.module

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.github.kr328.clash.common.compat.registerReceiverCompat
import com.github.kr328.clash.common.constants.Permissions
import com.github.kr328.clash.common.log.Log
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.selects.SelectClause1
import kotlinx.coroutines.withContext

abstract class Module<E>(val service: Service) {
    private val events: Channel<E> = Channel(Channel.UNLIMITED)
    private val receivers: MutableList<BroadcastReceiver> = mutableListOf()

    val onEvent: SelectClause1<E>
        get() = events.onReceive

    protected suspend fun enqueueEvent(event: E) {
        events.send(event)
    }

    protected fun receiveBroadcast(
        requireSelf: Boolean = true,
        capacity: Int = Channel.UNLIMITED,
        accept: (Intent) -> Boolean = { true },
        configure: IntentFilter.() -> Unit
    ): ReceiveChannel<Intent> {
        val filter = IntentFilter().apply(configure)
        val channel = Channel<Intent>(capacity)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (context == null || intent == null) {
                    channel.close()

                    return
                }

                if (accept(intent)) channel.trySend(intent)
            }
        }

        if (requireSelf) {
            service.registerReceiverCompat(receiver, filter, Permissions.RECEIVE_SELF_BROADCASTS, null)
        } else {
            service.registerReceiverCompat(receiver, filter)
        }

        receivers.add(receiver)

        return channel
    }

    suspend fun execute() {
        val moduleName = this.javaClass.simpleName

        try {
            Log.i("$moduleName: initialize")

            run()
        } finally {
            withContext(NonCancellable) {
                receivers.forEach {
                    runCatching { it.onReceive(null, null) }
                        .onFailure { error -> Log.w("$moduleName: $error", error) }

                    runCatching { service.unregisterReceiver(it) }
                        .onFailure { error -> Log.w("$moduleName: $error", error) }
                }

                receivers.clear()

                Log.i("$moduleName: destroyed")
            }
        }
    }

    // Упавший модуль рантайм запускает заново: run() должен начинаться с чистого
    // листа, оставленного своим же finally
    open val restartable: Boolean
        get() = true

    protected abstract suspend fun run()
}
