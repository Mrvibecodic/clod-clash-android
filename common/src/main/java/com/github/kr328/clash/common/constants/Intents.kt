package com.github.kr328.clash.common.constants

import com.github.kr328.clash.common.util.packageName

object Intents {
    val ACTION_START_CLASH = "$packageName.action.START_CLASH"
    val ACTION_STOP_CLASH = "$packageName.action.STOP_CLASH"
    val ACTION_TOGGLE_CLASH = "$packageName.action.TOGGLE_CLASH"


    val ACTION_SERVICE_RECREATED = "$packageName.intent.action.CLASH_RECREATED"
    val ACTION_CLASH_STARTING = "$packageName.intent.action.CLASH_STARTING"
    val ACTION_CLASH_STARTED = "$packageName.intent.action.CLASH_STARTED"
    val ACTION_CLASH_STOPPED = "$packageName.intent.action.CLASH_STOPPED"
    val ACTION_CLASH_REQUEST_STOP = "$packageName.intent.action.CLASH_REQUEST_STOP"
    val ACTION_PROFILE_CHANGED = "$packageName.intent.action.PROFILE_CHANGED"
    val ACTION_PROFILE_UPDATE_STARTED = "$packageName.intent.action.PROFILE_UPDATE_STARTED"
    val ACTION_PROFILE_UPDATE_COMPLETED = "$packageName.intent.action.PROFILE_UPDATE_COMPLETED"
    val ACTION_PROFILE_UPDATE_FAILED = "$packageName.intent.action.PROFILE_UPDATE_FAILED"
    val ACTION_PROFILE_LOADED = "$packageName.intent.action.PROFILE_LOADED"
    val ACTION_PROFILE_LOAD_FAILED = "$packageName.intent.action.PROFILE_LOAD_FAILED"
    val ACTION_OVERRIDE_CHANGED = "$packageName.intent.action.OVERRIDE_CHANGED"
    val ACTION_FREEZE_MARKS_CHANGED = "$packageName.intent.action.FREEZE_MARKS_CHANGED"
    val ACTION_HIDDEN_SERVERS_CHANGED = "$packageName.intent.action.HIDDEN_SERVERS_CHANGED"
    val ACTION_TUNNEL_APPS_CHANGED = "$packageName.intent.action.TUNNEL_APPS_CHANGED"
    val ACTION_TUN_STACK_CHANGED = "$packageName.intent.action.TUN_STACK_CHANGED"
    val ACTION_NEW_YEAR_DECOR_CHANGED = "$packageName.intent.action.NEW_YEAR_DECOR_CHANGED"

    const val EXTRA_STOP_REASON = "stop_reason"
    const val EXTRA_UUID = "uuid"
    const val EXTRA_UNATTENDED = "unattended"
    const val EXTRA_FAIL_REASON = "fail_reason"
    const val EXTRA_WARNING = "warning"
    const val EXTRA_STAGE = "stage"

    const val STAGE_PREPARING = "preparing"
    const val STAGE_LOADING = "loading"
    const val STAGE_SELECTING = "selecting"
    const val STAGE_TUNNEL = "tunnel"
}
