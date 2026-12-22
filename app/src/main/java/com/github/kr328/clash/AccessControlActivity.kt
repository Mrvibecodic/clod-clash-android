package com.github.kr328.clash

import android.Manifest.permission.INTERNET
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.getSystemService
import androidx.core.os.ConfigurationCompat
import com.github.kr328.clash.common.Global
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.design.AccessControlDesign
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.model.AppInfo
import com.github.kr328.clash.design.model.AppInfoSort
import com.github.kr328.clash.design.ui.ToastDuration
import com.github.kr328.clash.design.util.toAppInfo
import com.github.kr328.clash.remote.Remote
import com.github.kr328.clash.remote.StatusClient
import com.github.kr328.clash.service.model.AccessControlMode
import com.github.kr328.clash.service.model.TunPrefs
import com.github.kr328.clash.service.store.ServiceSettings
import com.github.kr328.clash.service.util.activeTunPrefs
import com.github.kr328.clash.service.util.tunAccessFingerprint
import com.github.kr328.clash.service.util.uidLookup
import com.github.kr328.clash.util.SelectionOps
import com.github.kr328.clash.util.startClashService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class AccessControlActivity : BaseActivity<AccessControlDesign>() {
    private var current: MutableSet<String>? = null
    private var tunPrefs: TunPrefs? = null

    override suspend fun main() {
        val (stored, storedMode) = ServiceSettings.access { accessControlPackages to accessControlMode }

        val selected = restored?.getStringArray("selected")?.toMutableSet() ?: stored.toMutableSet()
        val mode = restored?.getString("mode")?.let { name -> AccessControlMode.entries.firstOrNull { it.name == name } }
            ?: storedMode

        this.current = selected

        val (tunPrefs, included) = withContext(Dispatchers.IO) {
            activeTunPrefs().let { it to it?.includePackages?.filter(::installed)?.toSet().orEmpty() }
        }

        this.tunPrefs = tunPrefs

        val design = AccessControlDesign(
            this,
            uiStore,
            mode,
            selected,
            included,
            tunPrefs?.excludePackages?.toSet() ?: emptySet(),
            withContext(Dispatchers.IO) { selected.filterNot(::installed).toSet() },
            tunPrefs?.allApps == true,
        )

        setContentDesign(design)

        // Режим и выбор уходят в настройки службы разом, когда с экрана ушли:
        // туннель пересобирается по законченной правке, а не по каждой галочке
        defer { apply(selected, design.mode) }

        design.requests.send(AccessControlDesign.Request.ReloadApps)

        while (isActive) {
            select<Unit> {
                events.onReceive {
                    // Ушли с экрана, не закрыв его («Домой», другое приложение):
                    // выбор действует сразу, а не когда экран закроют
                    if (it == Event.ActivityStop && !isChangingConfigurations && !isFinishing) {
                        apply(selected, design.mode)
                    }
                }
                design.requests.onReceive {
                    when (it) {
                        AccessControlDesign.Request.Back -> {
                            finish()
                        }

                        AccessControlDesign.Request.ReloadApps -> {
                            design.patchApps(loadApps(selected))
                        }

                        AccessControlDesign.Request.SelectAll -> {
                            applySelection(selected, SelectionOps.Op.SelectAll, design)
                        }

                        AccessControlDesign.Request.SelectNone -> {
                            applySelection(selected, SelectionOps.Op.SelectNone, design)
                        }

                        AccessControlDesign.Request.SelectInvert -> {
                            applySelection(selected, SelectionOps.Op.Invert, design)
                        }

                        AccessControlDesign.Request.Import -> {
                            val clipboard = getSystemService<ClipboardManager>()
                            val data = clipboard?.primaryClip

                            val text = data?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.text
                                ?.toString()
                                .orEmpty()

                            val imported = withContext(Dispatchers.IO) {
                                text.lineSequence()
                                    .map { line -> line.trim() }
                                    .filter { line -> line.isNotEmpty() }
                                    .filter { line -> installed(line) }
                                    .toSet()
                            }

                            if (imported.isEmpty()) {
                                design.showToast(R.string.clod_access_import_none, ToastDuration.Long)
                            } else {
                                selected.clear()
                                selected.addAll(imported)

                                design.rebindAll()
                                design.showToast(
                                    getString(R.string.clod_access_import_done, imported.size),
                                    ToastDuration.Short,
                                )
                            }
                        }

                        AccessControlDesign.Request.Export -> {
                            val clipboard = getSystemService<ClipboardManager>()

                            val data = ClipData.newPlainText(
                                "packages",
                                selected.joinToString("\n")
                            )

                            clipboard?.setPrimaryClip(data)

                            // С Android 13 копирование подтверждает сама система
                            if (clipboard != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                design.showToast(R.string.copied, ToastDuration.Short)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        current?.let { outState.putStringArray("selected", it.toTypedArray()) }
        design?.let { outState.putString("mode", it.mode.name) }
    }

    private suspend fun applySelection(
        selected: MutableSet<String>,
        op: SelectionOps.Op,
        design: AccessControlDesign,
    ) {
        val visible = withContext(Dispatchers.Default) {
            design.apps.map(AppInfo::packageName).toSet()
        }
        val result = SelectionOps.apply(op, selected.toSet(), visible)

        selected.clear()
        selected.addAll(result)

        design.rebindAll()
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) {
            retainedApps = null
            labels = emptyMap()
        }

        super.onDestroy()
    }

    // Отпечаток, с которым туннель уже отправлен на перезапуск: повторный уход с
    // экрана с тем же выбором, пока перезапуск идёт, его не повторяет
    private var restartedFor: String? = null

    // «Назад» и сразу «Домой» дают два применения подряд: второе ждёт первое и
    // видит уже отправленный перезапуск
    private val applying = Mutex()

    private suspend fun apply(selected: Set<String>, mode: AccessControlMode) = applying.withLock {
        val wanted = ServiceSettings.access {
            accessControlMode = mode
            accessControlPackages = selected.toSet()

            tunAccessFingerprint(mode, selected, this@AccessControlActivity.tunPrefs ?: TunPrefs(), packageManager.uidLookup())
                .takeIf { it != accessControlApplied }
        }

        if (wanted == null || wanted == restartedFor) return@withLock

        val restart = uiStore.enableVpn && withContext(Dispatchers.IO) {
            StatusClient(this@AccessControlActivity).isActive()
        }
        if (restart) {
            restartedFor = wanted

            val app = applicationContext

            Global.launch(Dispatchers.IO) {
                Remote.broadcasts.requestStop()
                withTimeoutOrNull(10_000) {
                    while (StatusClient(app).isActive()) {
                        delay(200)
                    }
                }
                if (app.startClashService(unattended = true) != null) {
                    Log.w("Access control: VPN permission required, service not restarted")
                }
            }
        }
    }

    private fun installed(packageName: String): Boolean =
        runCatching { packageManager.getApplicationInfo(packageName, 0) }.isSuccess

    private suspend fun loadApps(selected: Set<String>): List<AppInfo> {
        val chosen = selected.toSet()
        val reverse = uiStore.accessControlReverse
        val sort = uiStore.accessControlSort
        val systemApp = uiStore.accessControlSystemApp

        retainedApps
            ?.takeIf { it.sort == sort && it.reverse == reverse && it.systemApp == systemApp }
            ?.let { return it.apps }

        val known = HashMap(labels)
        val apps = withContext(Dispatchers.IO) {
            val base = compareByDescending<AppInfo> { it.packageName in chosen }
            val comparator = if (reverse) base.thenDescending(sort) else base.then(sort)

            val pm = packageManager
            val locales = ConfigurationCompat.getLocales(resources.configuration).toLanguageTags()
            val packages = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            val launchable = if (systemApp) emptySet() else launchablePackages(pm)

            packages.asSequence()
                .filter {
                    it.packageName != packageName
                }
                .filter {
                    it.applicationInfo != null
                }
                .filter {
                    it.requestedPermissions?.contains(INTERNET) == true || it.applicationInfo!!.uid < android.os.Process.FIRST_APPLICATION_UID
                }
                .filter {
                    systemApp || !it.isSystemApp || it.packageName in launchable || it.packageName == GMS_PACKAGE
                }
                .map {
                    it.toAppInfo(
                        known.getOrPut(LabelKey(it.packageName, it.lastUpdateTime, locales)) {
                            it.applicationInfo!!.loadLabel(pm).toString()
                        },
                    )
                }
                .sortedWith(comparator)
                .toList()
        }

        // Экран закрыли посреди чтения — сюда не дойдёт: следующий прочитает список заново
        retainedApps = RetainedApps(sort, reverse, systemApp, apps)
        labels = known

        return apps
    }

    private val PackageInfo.isSystemApp: Boolean
        get() {
            return applicationInfo?.flags?.and(ApplicationInfo.FLAG_SYSTEM) != 0
        }

    // Пакеты со значком в лаунчере телефона или ТВ: заводские приложения пользователя
    // (YouTube, YouTube Music, Google, Chrome, Play Маркет…) показываются и без фильтра
    // «Системные приложения», служебные части системы — нет. Сервисы Google Play значка
    // не имеют и добавлены отдельно; Google Services Framework идёт с ними под одним UID.
    private fun launchablePackages(pm: PackageManager): Set<String> {
        return listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)
            .flatMap { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
            .mapTo(HashSet()) { it.activityInfo.packageName }
    }
}

private const val GMS_PACKAGE = "com.google.android.gms"

private data class RetainedApps(
    val sort: AppInfoSort,
    val reverse: Boolean,
    val systemApp: Boolean,
    val apps: List<AppInfo>,
)

private var retainedApps: RetainedApps? = null

// Название система читает из пакета самого приложения — самая долгая часть списка.
// Сам список при сортировке читается заново: установленное за это время в нём есть
private data class LabelKey(val packageName: String, val updatedAt: Long, val locales: String)

private var labels: Map<LabelKey, String> = emptyMap()
