package com.github.kr328.clash.update

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UpdateApkKeptTest {
    @get:Rule
    val folder = TemporaryFolder()

    // sha256 строки «clod»
    private val clodSha = "721e9f2ae20a050bcf100a926d50cc2f7e133ae917e061b56e02cab166bf2e1d"

    private fun apk(text: String): File = folder.newFile().apply { writeText(text) }

    @Test
    fun downloadedFileWithManifestDigestIsReused() = runBlocking {
        assertTrue(Updater.sameDigest(apk("clod"), clodSha))
        assertTrue(Updater.sameDigest(apk("clod"), clodSha.uppercase()))
    }

    @Test
    fun otherOrMissingFileIsDownloadedAgain() = runBlocking {
        assertFalse(Updater.sameDigest(apk("clod!"), clodSha))
        assertFalse(Updater.sameDigest(apk(""), clodSha))
        assertFalse(Updater.sameDigest(File(folder.root, "update.apk"), clodSha))
        assertFalse(Updater.sameDigest(folder.newFolder(), clodSha))
    }

    @Test
    fun cancelledInstallKeepsDownloadedFile() {
        assertTrue(ApkInstaller.keepsApk(UpdateTask.InstallOutcome.Returned))
    }

    @Test
    fun finishedOrRefusedInstallDropsFile() {
        assertFalse(ApkInstaller.keepsApk(UpdateTask.InstallOutcome.Installed))
        assertFalse(ApkInstaller.keepsApk(UpdateTask.InstallOutcome.NoSpace))
        assertFalse(ApkInstaller.keepsApk(UpdateTask.InstallOutcome.Refused("conflict")))
        assertFalse(ApkInstaller.keepsApk(UpdateTask.InstallOutcome.Refused(null)))
    }

    @Test
    fun fileOfInstalledOrOlderVersionIsStale() {
        assertTrue(Updater.staleApk(fileVersion = 12999, installed = 12999))
        assertTrue(Updater.staleApk(fileVersion = 12903, installed = 12999))
    }

    @Test
    fun newerOrUnreadableFileStays() {
        assertFalse(Updater.staleApk(fileVersion = 13001, installed = 12999))
        assertFalse(Updater.staleApk(fileVersion = null, installed = 12999))
    }
}
