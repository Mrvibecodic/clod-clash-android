package com.github.kr328.clash.common.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.OverlappingFileLockException

class GeoAssetsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val bundled = GeoAssets.stamp(1000, 500)
    private val imported = GeoAssets.stamp(2000, 900)

    @Test
    fun `a missing or empty file is always extracted`() {
        assertEquals(true, GeoAssets.replaces(present = false, updated = false, recorded = null, actual = bundled))
        assertEquals(true, GeoAssets.replaces(present = false, updated = true, recorded = bundled, actual = bundled))
        assertEquals(true, GeoAssets.replaces(present = false, updated = true, recorded = bundled, actual = imported))
    }

    @Test
    fun `a file that is newer than the apk is kept`() {
        assertEquals(false, GeoAssets.replaces(present = true, updated = false, recorded = null, actual = bundled))
        assertEquals(false, GeoAssets.replaces(present = true, updated = false, recorded = bundled, actual = bundled))
        assertEquals(false, GeoAssets.replaces(present = true, updated = false, recorded = bundled, actual = imported))
    }

    @Test
    fun `an untouched bundled file is replaced after an apk update`() {
        assertEquals(true, GeoAssets.replaces(present = true, updated = true, recorded = bundled, actual = bundled))
    }

    @Test
    fun `a file rewritten since extraction survives an apk update`() {
        assertEquals(false, GeoAssets.replaces(present = true, updated = true, recorded = bundled, actual = imported))
    }

    @Test
    fun `a file without a record is replaced after an apk update`() {
        assertEquals(true, GeoAssets.replaces(present = true, updated = true, recorded = null, actual = imported))
    }

    @Test
    fun `a stamp joins size and modification time`() {
        assertEquals("1000:500", bundled)
    }

    @Test(timeout = 60_000)
    fun `a lock held by another process does not let the write run`() {
        val lockFile = folder.newFile("geo.lock")
        val source = folder.newFile("Holder.java").apply { writeText(HOLDER) }
        val java = File(System.getProperty("java.home"), "bin/java").path

        val holder = ProcessBuilder(java, source.path, lockFile.path)
            .redirectError(folder.newFile("holder.log"))
            .start()

        try {
            assertEquals("locked", holder.inputStream.bufferedReader().readLine())

            var ran = false

            assertThrows(IOException::class.java) {
                GeoAssets.fileGuarded(lockFile, { true }) { ran = true }
            }

            assertFalse(ran)
        } finally {
            holder.destroy()
            holder.waitFor()
        }
    }

    @Test
    fun `a lock held in this process does not let the write run`() {
        val lockFile = folder.newFile("geo.lock")
        var ran = false

        RandomAccessFile(lockFile, "rw").use { holder ->
            holder.channel.lock().use {
                assertThrows(OverlappingFileLockException::class.java) {
                    GeoAssets.fileGuarded(lockFile, { false }) { ran = true }
                }
            }
        }

        assertFalse(ran)
    }

    @Test
    fun `a free lock runs the write and is released after it`() {
        val lockFile = folder.newFile("geo.lock")

        assertEquals("written", GeoAssets.fileGuarded(lockFile, { true }) { "written" })

        RandomAccessFile(lockFile, "rw").use { file ->
            val lock = file.channel.tryLock()

            assertNotNull(lock)
            assertTrue(lock!!.isValid)
        }
    }

    private companion object {
        const val HOLDER = """
            import java.io.RandomAccessFile;

            public class Holder {
                public static void main(String[] args) throws Exception {
                    try (RandomAccessFile file = new RandomAccessFile(args[0], "rw")) {
                        file.getChannel().lock();
                        System.out.println("locked");
                        System.out.flush();
                        System.in.read();
                    }
                }
            }
        """
    }
}
