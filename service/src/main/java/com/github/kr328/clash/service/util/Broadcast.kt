package com.github.kr328.clash.service.util

import android.content.Context
import android.content.Intent
import com.github.kr328.clash.common.constants.Intents
import com.github.kr328.clash.service.ServiceLog
import com.github.kr328.clash.common.constants.Permissions
import java.util.*

fun Context.sendBroadcastSelf(intent: Intent) {
    sendBroadcast(
        intent.setPackage(this.packageName),
        Permissions.RECEIVE_SELF_BROADCASTS
    )
}

fun Context.sendControlBroadcastSelf(intent: Intent) {
    sendBroadcastSelf(intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND))
}

fun Context.sendProfileChanged(uuid: UUID) {
    val intent = Intent(Intents.ACTION_PROFILE_CHANGED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())

    sendBroadcastSelf(intent)
}

fun Context.sendProfileLoaded(uuid: UUID) {
    val intent = Intent(Intents.ACTION_PROFILE_LOADED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())

    sendBroadcastSelf(intent)
}

fun Context.sendProfileUpdateStarted(uuid: UUID) {
    val intent = Intent(Intents.ACTION_PROFILE_UPDATE_STARTED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())

    sendBroadcastSelf(intent)
}

fun Context.sendProfileUpdateCompleted(uuid: UUID, warning: String?) {
    val intent = Intent(Intents.ACTION_PROFILE_UPDATE_COMPLETED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())
        .putExtra(Intents.EXTRA_WARNING, warning)

    sendBroadcastSelf(intent)
}

fun Context.sendProfileUpdateFailed(uuid: UUID, reason: String) {
    val intent = Intent(Intents.ACTION_PROFILE_UPDATE_FAILED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())
        .putExtra(Intents.EXTRA_FAIL_REASON, reason)

    sendBroadcastSelf(intent)
}

// clod:freeze — пометки 16–20 подписки пересчитаны
fun Context.sendFreezeMarksChanged(uuid: UUID) {
    val intent = Intent(Intents.ACTION_FREEZE_MARKS_CHANGED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())

    sendBroadcastSelf(intent)
}

// Серверы только для мобильной сети скрыты или показаны: группы ядра другие
fun Context.sendHiddenServersChanged() {
    sendBroadcastSelf(Intent(Intents.ACTION_HIDDEN_SERVERS_CHANGED))
}

fun Context.sendTunnelAppsChanged() {
    sendBroadcastSelf(Intent(Intents.ACTION_TUNNEL_APPS_CHANGED))
}

fun Context.sendTunStackChanged() {
    sendBroadcastSelf(Intent(Intents.ACTION_TUN_STACK_CHANGED))
}

fun Context.sendNewYearDecorChanged() {
    sendBroadcastSelf(Intent(Intents.ACTION_NEW_YEAR_DECOR_CHANGED))
}

fun Context.sendOverrideChanged() {
    val intent = Intent(Intents.ACTION_OVERRIDE_CHANGED)

    sendBroadcastSelf(intent)
}

fun Context.sendServiceRecreated() {
    ServiceLog.mark("broadcast: service recreated")

    sendControlBroadcastSelf(Intent(Intents.ACTION_SERVICE_RECREATED))
}

fun Context.sendProfileLoadFailed(uuid: UUID, reason: String) {
    val intent = Intent(Intents.ACTION_PROFILE_LOAD_FAILED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())
        .putExtra(Intents.EXTRA_FAIL_REASON, reason)

    sendBroadcastSelf(intent)
}

fun Context.sendClashStarting(stage: String) {
    ServiceLog.mark("broadcast: clash starting, stage = $stage")

    sendControlBroadcastSelf(Intent(Intents.ACTION_CLASH_STARTING).putExtra(Intents.EXTRA_STAGE, stage))
}

fun Context.sendClashStarted() {
    ServiceLog.mark("broadcast: clash started")

    sendControlBroadcastSelf(Intent(Intents.ACTION_CLASH_STARTED))
}

fun Context.sendClashStopped(reason: String?) {
    ServiceLog.mark("broadcast: clash stopped, with reason = ${reason != null}")

    sendControlBroadcastSelf(
        Intent(Intents.ACTION_CLASH_STOPPED).putExtra(
            Intents.EXTRA_STOP_REASON,
            reason
        )
    )
}
