package com.github.kr328.clash.design.util

import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.github.kr328.clash.common.compat.foreground
import com.github.kr328.clash.design.model.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Значки приложений для видимых строк списка. Живёт вместе с экраном: Drawable
// держит ресурсы чужого приложения
class AppIcons(private val read: (packageName: String) -> Drawable) {
    private val memory = LruCache<String, Drawable>(MEMORY_LIMIT)

    private val AppInfo.key: String
        get() = "$packageName:$updateDate"

    fun cached(app: AppInfo): Drawable? = memory[app.key]

    suspend fun load(app: AppInfo): Drawable = cached(app) ?: withContext(reading) {
        read(app.packageName).also { memory.put(app.key, it) }
    }

    companion object {
        private const val MEMORY_LIMIT = 128

        // Быстрая прокрутка не занимает чтением значков все потоки ввода-вывода
        private val reading = Dispatchers.IO.limitedParallelism(4)

        // Приложение могли удалить, пока список открыт, а диспетчер пакетов — отказать:
        // строка без своего значка не повод закрывать экран
        fun of(packages: PackageManager): AppIcons = AppIcons { packageName ->
            try {
                packages.getApplicationIcon(packageName).foreground()
            } catch (e: Exception) {
                packages.defaultActivityIcon
            }
        }
    }
}
