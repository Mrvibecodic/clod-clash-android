package com.github.kr328.clash.design.util

import android.content.pm.PackageInfo
import com.github.kr328.clash.design.model.AppInfo

fun PackageInfo.toAppInfo(label: String): AppInfo {
    return AppInfo(
        packageName = packageName,
        label = label,
        installTime = firstInstallTime,
        updateDate = lastUpdateTime,
    )
}
