package com.github.kr328.clash.util

import android.content.Context
import android.os.SystemClock
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.common.util.GeoAssets
import com.github.kr328.clash.common.util.clashDir
import com.github.kr328.clash.common.util.moveDurablyTo
import com.github.kr328.clash.design.compose.screen.GeoFileState
import com.github.kr328.clash.service.util.UpdateFailures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.Proxy
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

object GeoData {
    private const val TAG = "GeoData"

    private val FILES = GeoAssets.files.mapNotNull { entry -> entry.update?.let { entry.name to it } }.toMap()

    private const val CONNECT_TIMEOUT = 10_000
    private const val READ_TIMEOUT = 30_000
    private const val TOTAL_BUDGET = 180_000L
    private const val STALE_TEMP = 60L * 60 * 1000
    private const val MIN_SIZE = 512L * 1024
    private const val SIZE_LIMIT = 64L * 1024 * 1024

    private const val GEOSITE = "geosite.dat"
    private const val GEOSITE_REQUIRED = "cn"

    private val MMDB_MARKER = byteArrayOf(
        0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte(),
    ) + "MaxMind.com".toByteArray()

    data class UpdateResult(
        val updated: List<String>,
        val failed: List<String>,
        val noSpace: Boolean = false,
    )

    suspend fun query(context: Context): List<GeoFileState> = withContext(Dispatchers.IO) {
        GeoAssets.awaitReady(context)

        FILES.keys.map { name ->
            val file = File(context.clashDir, name)

            GeoFileState(
                name = name,
                sizeBytes = if (file.isFile) file.length() else 0,
                updatedAt = if (file.isFile) file.lastModified() else 0,
            )
        }
    }

    suspend fun update(
        context: Context,
        mixedPort: Int?,
        tunnelActive: Boolean,
    ): UpdateResult {
        val updated = mutableListOf<String>()
        val failed = mutableListOf<String>()
        var noSpace = false

        runCatching {
            withContext(Dispatchers.IO) {
                val port = mixedPort?.takeIf { tunnelActive }
                val deadline = SystemClock.elapsedRealtime() + TOTAL_BUDGET
                val downloaded = mutableMapOf<String, File>()

                context.clashDir.mkdirs()

                sweep(context.clashDir)

                FILES.forEach { (name, url) ->
                    val temp = File(context.clashDir, "$name.download")

                    val received = SystemClock.elapsedRealtime() < deadline &&
                        download(url, listOfNotNull(port?.let(Transfer::localProxy)) + null, temp, name) { noSpace = true }

                    if (received) {
                        downloaded[name] = temp
                    } else {
                        temp.delete()

                        failed += name
                    }
                }

                if (downloaded.isNotEmpty()) {
                    try {
                        GeoAssets.writeGuarded(context) {
                            downloaded.forEach { (name, temp) ->
                                if (temp.moveDurablyTo(File(context.clashDir, name))) {
                                    updated += name
                                } else {
                                    Log.w("$TAG: unable to replace $name")

                                    failed += name
                                }
                            }
                        }
                    } finally {
                        downloaded.values.forEach { it.delete() }
                    }
                }
            }
        }.onFailure { error ->
            Log.w("$TAG: $error", error)

            if (UpdateFailures.noSpace(error)) noSpace = true

            FILES.keys.forEach { name ->
                if (name !in updated && name !in failed) {
                    failed += name
                }
            }
        }

        return UpdateResult(updated = updated.toList(), failed = failed.toList(), noSpace = noSpace)
    }

    private fun sweep(dir: File) {
        val now = System.currentTimeMillis()

        dir.listFiles()?.forEach {
            if (it.isFile && it.name.endsWith(".download") && now - it.lastModified() > STALE_TEMP) {
                it.delete()
            }
        }
    }

    private suspend fun download(url: String, routes: List<Proxy?>, target: File, name: String, onFull: () -> Unit): Boolean =
        Transfer.firstRoute(TAG, url, routes, CONNECT_TIMEOUT, READ_TIMEOUT) { connection ->
            val length = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L

            if (length !in MIN_SIZE..SIZE_LIMIT) {
                Log.w("$TAG: $url -> declared $length bytes")

                return@firstRoute null
            }

            val copied = try {
                connection.inputStream.use { input ->
                    FileOutputStream(target).use { output -> Transfer.copy(input, output, length) }
                }
            } catch (e: Transfer.TooLarge) {
                Log.w("$TAG: $url is larger than declared")

                return@firstRoute null
            } catch (e: IOException) {
                if (UpdateFailures.noSpace(e)) onFull()

                throw e
            }

            if (copied != length) {
                Log.w("$TAG: $url -> $copied of $length bytes")

                return@firstRoute null
            }

            readable(target, name).takeIf { it }
        } == true

    // Базу, которую ядро не откроет, оно удаляет и качает взамен само, мимо
    // блокировки, — такую не ставим. false — только там, где ядро откажет, как
    // только база понадобится (GeoSite без cn — при первом правиле GEOSITE);
    // ошибка чтения — исключением
    fun readable(file: File, name: String): Boolean {
        val accepted = RandomAccessFile(file, "r").use {
            val buffer = it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())

            when {
                name.endsWith(".mmdb") || name.endsWith(".metadb") -> hasMaxMindMetadata(buffer)
                name == GEOSITE -> geoSiteHas(buffer, GEOSITE_REQUIRED) != false
                else -> true
            }
        }

        if (!accepted) {
            Log.w("$TAG: $name is not a database")
        }

        return accepted
    }

    fun listRequired(name: String): Boolean = name == GEOSITE

    internal fun hasMaxMindMetadata(buffer: ByteBuffer): Boolean {
        for (start in buffer.limit() - MMDB_MARKER.size downTo 0) {
            var matched = 0

            while (matched < MMDB_MARKER.size && buffer.get(start + matched) == MMDB_MARKER[matched]) {
                matched++
            }

            if (matched == MMDB_MARKER.size) {
                return true
            }
        }

        return false
    }

    // Есть ли в GeoSiteList список с этим кодом. Загрузчики ядра строже друг
    // друга по-разному: один читает файл целиком, другой — записи до нужной, —
    // поэтому найденный список засчитывается, что бы ни было в остальном файле.
    // false — списка не найти ни одному загрузчику; null — разбор не по силам
    internal fun geoSiteHas(buffer: ByteBuffer, code: String): Boolean? {
        var found = false
        var unsure = false

        val listed = fields(buffer, 0, buffer.limit()) { field, start, end ->
            if (field != 1 || found) return@fields

            val entry = fields(buffer, start, end) { inner, from, to ->
                if (inner == 1 && ascii(buffer, from, to).equals(code, ignoreCase = true)) found = true
            }

            if (entry == null) unsure = true
        }

        return when {
            found -> true
            listed == null || unsure -> null
            else -> false
        }
    }

    private fun ascii(buffer: ByteBuffer, from: Int, to: Int): String =
        String(ByteArray(to - from) { buffer.get(from + it) }, Charsets.ISO_8859_1)

    // Поля сообщения protobuf в [from, to): onBytes — для полей с длиной.
    // false — разметка битая, null — группа или длина, которую ядро читает
    // по-своему (разбор оставлен ядру)
    private fun fields(buffer: ByteBuffer, from: Int, to: Int, onBytes: (Int, Int, Int) -> Unit): Boolean? {
        var at = from

        fun varint(): Long? {
            var value = 0L
            var shift = 0

            while (shift < 64 && at < to) {
                val byte = buffer.get(at++).toInt()

                value = value or ((byte and 0x7F).toLong() shl shift)

                if (byte and 0x80 == 0) return value

                shift += 7
            }

            return null
        }

        while (at < to) {
            val tag = varint() ?: return false
            val field = tag ushr 3

            if (field < 1 || field > Int.MAX_VALUE) return false

            when ((tag and 7).toInt()) {
                0 -> varint() ?: return false
                1 -> if (to - at < 8) return false else at += 8
                2 -> {
                    val length = varint() ?: return false

                    // Длину от 2^63 один из загрузчиков ядра читает как шаг назад
                    if (length < 0) return null

                    if (length > to - at) return false

                    val start = at

                    at += length.toInt()

                    onBytes(field.toInt(), start, at)
                }
                5 -> if (to - at < 4) return false else at += 4
                3 -> return null
                else -> return false
            }
        }

        return true
    }
}
