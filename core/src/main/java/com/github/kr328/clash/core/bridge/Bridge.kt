package com.github.kr328.clash.core.bridge

import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import com.github.kr328.clash.common.Global
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.common.util.clashDir
import kotlinx.coroutines.CompletableDeferred
import java.io.File

@Keep
object Bridge {
    external fun nativeReset()
    external fun nativeForceGc()
    external fun nativeQueryTrafficNow(): Long
    external fun nativeQueryTrafficTotal(): Long
    external fun nativeNotifyDnsChanged(dnsList: String)
    external fun nativeNotifyTimeZoneChanged(name: String, offset: Int)
    external fun nativeNotifyInstalledAppChanged(uidList: String)
    external fun nativeStartTun(fd: Int, stack: String, gateway: String, dns: String): Int
    external fun nativeAttachSocketCallbacks(cb: TunInterface)
    external fun nativeStopTun()
    external fun nativeStartHttp(listenAt: String): String?
    external fun nativeStopHttp()
    external fun nativeQueryGroupNames(): String?
    external fun nativeQueryGroup(name: String): String?
    external fun nativeHealthCheck(completable: CompletableDeferred<Unit>, name: String, node: String)
    external fun nativeHealthCheckGroups(completable: CompletableDeferred<Unit>, request: String)
    external fun nativeNotifyNetworkChanged(closeConnections: Boolean, holdProbes: Boolean)
    external fun nativeProbeCurrentNodes()
    external fun nativeRecoverDeadNodes(force: Boolean)
    external fun nativeNotifyNetworkReady()
    external fun nativeAwaitNetworkSettled()
    external fun nativeSetCellular(cellular: Boolean): Boolean
    external fun nativeTestProfileDelays(path: String, cellular: Boolean, node: String): String?
    external fun nativeQueryProfileDelayProgress(): Long
    external fun nativeQueryNodeFingerprints(path: String): String?
    external fun nativeDownloadChecks(request: String): String?
    external fun nativeClientReport(request: String)
    external fun nativeSetDeviceInfo(hwid: String, os: String, osVersion: String, model: String)
    external fun nativePatchSelector(profile: String, selector: String, name: String, restore: Boolean): Int
    external fun nativeFetchAndValid(
        completable: FetchCallback,
        path: String,
        url: String,
        force: Boolean,
        probe: Boolean,
        secure: Boolean,
    )

    external fun nativeLoad(completable: CompletableDeferred<Unit>, path: String)
    external fun nativeQueryProviders(): String?
    external fun nativeUpdateProvider(
        completable: CompletableDeferred<Unit>,
        type: String,
        name: String
    )

    external fun nativeQueryLoaded(): Boolean
    external fun nativeReadOverride(slot: Int): String?
    external fun nativeWriteOverride(slot: Int, content: String): Boolean
    external fun nativeClearOverride(slot: Int): Boolean
    external fun nativeQueryModeOf(path: String, session: String): String?
    external fun nativeSwitchMode(path: String, session: String): Boolean
    external fun nativeQueryProviderValues(path: String, session: String): String?
    external fun nativeResetProviderValues(keys: String): Boolean
    external fun nativeMarkProfileUpdated(path: String, interval: Long)
    external fun nativeReloadGeoData()
    external fun nativeSubscribeLogcat(callback: LogcatInterface)
    external fun nativeCoreVersion(): String

    private external fun nativeInit(home: String, versionName: String, sdkVersion: Int)

    init {
        System.loadLibrary("bridge")

        val ctx = Global.application

        ParcelFileDescriptor.open(File(ctx.packageCodePath), ParcelFileDescriptor.MODE_READ_ONLY)
            .detachFd()

        val home = ctx.clashDir.apply { mkdirs() }.absolutePath
        val versionName = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "unknown"
        val sdkVersion = Build.VERSION.SDK_INT

        Log.d("Home = $home")

        nativeInit(home, versionName, sdkVersion)
    }
}
