import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

plugins {
    kotlin("android")
    id("com.android.application")
    id("kotlinx-serialization")
}

android {
    androidResources {
        localeFilters += listOf("en", "ru")
    }
}

dependencies {
    // Заглушка скрытого API нужна и здесь: `common` зовёт `ActivityThread` из
    // getCurrentProcessName, а подключён модуль compileOnly — без него R8 в
    // релизной сборке падает на отсутствующем классе.
    compileOnly(project(":hideapi"))

    implementation(project(":core"))
    implementation(project(":service"))
    implementation(project(":design"))
    implementation(project(":common"))

    implementation(libs.kotlin.coroutine)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    // Приложение работает с Lifecycle напрямую (LifecycleRegistry в util/Activity.kt,
    // lifecycleScope в мастерах профиля), поэтому зависимость объявлена явно, а не
    // подобрана транзитивно: иначе её версия зависит от того, кто ещё в графе.
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlin.serialization.json)

    testImplementation(libs.junit)
}

val geoFilesDownloadDir = "src/main/assets"

val geoFilesConnectTimeout = 30_000

val geoFilesReadTimeout = 120_000

val geoFilesMaxAge = 24L * 60 * 60 * 1000

val geoFilesRetryDelays = listOf(10_000L, 30_000L, 60_000L, 120_000L)

// Та же таблица, что GeoAssets.files в :common (скрипт сборки модуль не видит)
val geoFilesBase = "https://github.com/MetaCubeX/meta-rules-dat/releases/download/latest"

val geoFilesUrls = mapOf(
    "$geoFilesBase/geoip.metadb" to "geoip.metadb",
    "$geoFilesBase/geosite.dat" to "geosite.dat",
    "$geoFilesBase/GeoLite2-ASN.mmdb" to "ASN.mmdb",
    "$geoFilesBase/BundleMRS.7z" to "BundleMRS.7z",
)

val geoFilesChecksums = layout.buildDirectory.file("geo/geo-sha256.txt")

task("downloadGeoFiles") {
    mustRunAfter("clean")

    inputs.property("sources", geoFilesUrls.keys.sorted())

    outputs.files(geoFilesUrls.values.map { file("$geoFilesDownloadDir/$it") })
    outputs.file(geoFilesChecksums)
    outputs.upToDateWhen {
        geoFilesUrls.values.all {
            val downloaded = file("$geoFilesDownloadDir/$it")

            downloaded.isFile &&
                downloaded.length() > 0 &&
                System.currentTimeMillis() - downloaded.lastModified() < geoFilesMaxAge
        }
    }

    doLast {
        val checksums = StringBuilder()

        geoFilesUrls.forEach { (downloadUrl, outputFileName) ->
            val outputPath = file("$geoFilesDownloadDir/$outputFileName")

            outputPath.parentFile.mkdirs()

            var attempt = 0

            while (true) {
                val connection = URL(downloadUrl).openConnection() as HttpURLConnection

                connection.connectTimeout = geoFilesConnectTimeout
                connection.readTimeout = geoFilesReadTimeout
                connection.instanceFollowRedirects = true

                val failure = try {
                    if (connection.responseCode !in 200..299) {
                        throw GradleException("HTTP ${connection.responseCode}")
                    }

                    connection.inputStream.use { input ->
                        Files.copy(input, outputPath.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    }

                    null
                } catch (e: IOException) {
                    e
                } catch (e: GradleException) {
                    e
                } finally {
                    connection.disconnect()
                }

                if (failure == null) break
                if (attempt >= geoFilesRetryDelays.size) {
                    throw GradleException("$outputFileName: ${failure.message}", failure)
                }

                val delay = geoFilesRetryDelays[attempt++]

                println("$outputFileName: ${failure.message}, retry in ${delay / 1000} s")
                Thread.sleep(delay)
            }

            val checksum = MessageDigest.getInstance("SHA-256")
                .digest(outputPath.readBytes())
                .joinToString("") { "%02x".format(it) }

            checksums.appendLine("$checksum  $outputFileName")

            println("$outputFileName downloaded to $outputPath")
        }

        val report = geoFilesChecksums.get().asFile

        report.parentFile.mkdirs()
        report.writeText(checksums.toString())

        println(checksums.toString().trimEnd())
    }
}

tasks.matching {
    it.name.startsWith("assemble") ||
        (it.name.startsWith("bundle") && !it.name.contains("ClassesTo")) ||
        it.name.contains("Assets") ||
        it.name.contains("lint", ignoreCase = true)
}.configureEach {
    dependsOn("downloadGeoFiles")
}

tasks.getByName("clean", type = Delete::class) {
    delete(file(geoFilesDownloadDir))
}
