package com.example.bd2modmanager

import com.example.bd2modmanager.service.*
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder

/** Host-side fixtures only. Exercise real OS permission denials where the host supports them. */
class CachePermissionsTest {
    @get:Rule val temp = TemporaryFolder()
    private val cache by lazy { temp.newFolder("UnityCache") }
    private val path = "dec70fe9282cc1aaf72ef983dc30a86c/d977f76d14e5c1c98f0114176d2e5f02/__data"
    private val file by lazy { cache.resolve("Shared/$path").apply {
        parentFile!!.mkdirs()
        writeBytes(old)
    } }
    private val old = ByteArray(298765) { (it % 119).toByte() }
    private val export by lazy { temp.newFile("export.bin").apply {
        writeBytes(ByteArray(523410) { (it % 219).toByte() })
    } }
    private val recovery by lazy { temp.newFolder("Recovery") }
    private val backup by lazy { ExistingBundleUpdate(recovery) }
    private val folderDenied = { _: File -> throw AccessDeniedException("bdroid-123.tmp") }
    private fun copy(writer: GameBundleWriter, payload: ByteArray = export.readBytes()): String =
        writer.write(payload.inputStream(), path, export.length(), export.bundleDigest())
    private fun noLeftovers() {
        assertTrue(recovery.list()!!.isEmpty())
        assertEquals(listOf("__data"), file.parentFile!!.list()!!.toList())
    }

    private fun readOnly(lockFile: Boolean, action: () -> Unit) {
        val dir = file.parentFile!!
        Assume.assumeTrue(Files.getFileStore(dir.toPath()).supportsFileAttributeView("posix"))
        val oldDirMode = Files.getPosixFilePermissions(dir.toPath())
        val oldMode = Files.getPosixFilePermissions(file.toPath())
        try {
            Files.setPosixFilePermissions(dir.toPath(), PosixFilePermissions.fromString("r-x------"))
            if (lockFile) Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("r--------"))
            Assume.assumeFalse(dir.canWrite())
            action()
        } finally {
            Files.setPosixFilePermissions(dir.toPath(), oldDirMode)
            Files.setPosixFilePermissions(file.toPath(), oldMode)
        }
    }

    @Test fun actualReadOnlyDirectoryWithWritableFileWorks() {
        readOnly(false) {
            val writer = GameBundleWriter(cache, backup)
            assertEquals("different:editable", writer.inspect(path, export.length(), export.bundleDigest()))
            assertArrayEquals(old, file.readBytes())
            assertEquals("", copy(writer))
            assertEquals(export.bundleDigest(), file.bundleDigest())
            assertEquals("same", writer.inspect(path, export.length(), export.bundleDigest()))
            noLeftovers()
        }
    }

    @Test fun actualReadOnlyFileAndDirectoryRefuseChange() {
        readOnly(true) {
            val writer = GameBundleWriter(cache, backup)
            assertEquals("different:locked", writer.inspect(path, export.length(), export.bundleDigest()))
            val msg = copy(writer)
            assertTrue(msg, msg.contains("editing the existing game file"))
            assertFalse(msg.contains("bdroid-"))
            assertArrayEquals(old, file.readBytes())
            noLeftovers()
        }
    }

    @Test fun deniedTempWithMissingFileDoesNotInventNewFile() {
        assertTrue(file.delete())
        val writer = GameBundleWriter(cache, backup, createStage = folderDenied)
        assertEquals("missing", writer.inspect(path, export.length(), export.bundleDigest()))
        val msg = copy(writer)
        assertTrue(msg, msg.contains("No existing file"))
        assertFalse(file.exists())
        assertTrue(recovery.list()!!.isEmpty())
    }

    @Test fun deniedTempBackupSupportsShorterAndLargerBundles() {
        val writer = GameBundleWriter(cache, backup, createStage = folderDenied)
        assertTrue(file.isFile)
        for (n in listOf(1489, 2000101, 1, 131072)) {
            export.writeBytes(ByteArray(n) { (it % 187).toByte() })
            assertEquals("", copy(writer))
            assertArrayEquals(export.readBytes(), file.readBytes())
            noLeftovers()
        }
    }

    @Test fun backupRefusesIncompleteOrChangedExports() {
        val writer = GameBundleWriter(cache, backup, createStage = folderDenied)
        assertTrue(file.isFile)
        for (bad in listOf(old, export.readBytes().apply { this[5] = 99 }, export.readBytes() + 89.toByte())) {
            assertTrue(copy(writer, bad).contains("verify the export"))
            assertArrayEquals(old, file.readBytes())
            noLeftovers()
        }
    }

    @Test fun deniedRenameUsesVerifiedStagedBytes() {
        assertTrue(file.isFile)
        val writer = GameBundleWriter(cache, backup, replace = { _, _ -> throw IOException("EPERM") })
        assertEquals("", copy(writer))
        assertArrayEquals(export.readBytes(), file.readBytes())
        noLeftovers()
    }

    @Test fun failureToBackUpLeavesFileIntact() {
        assertTrue(file.isFile)
        val writer = GameBundleWriter(cache, ExistingBundleUpdate(temp.newFile("blocked")), createStage = folderDenied)
        val msg = copy(writer)
        assertTrue(msg, msg.contains("recovery storage"))
        assertArrayEquals(old, file.readBytes())
    }

    @Test fun writeFailureAfterPartialUpdateRestoresExactBackup() {
        assertTrue(file.isFile)
        val updater = ExistingBundleUpdate(recovery, install = { game, input, _ ->
            assertArrayEquals(old, recovery.listFiles()!!.single().resolve("__data").readBytes())
            val bytes = ByteArray(32768)
            val n = input.read(bytes)
            game.position(0)
            game.write(ByteBuffer.wrap(bytes, 0, n))
            game.truncate(n.toLong())
            throw IOException("storage interruption")
        })
        val msg = copy(GameBundleWriter(cache, updater, createStage = folderDenied))
        assertTrue(msg, msg.contains("previous game file was verified"))
        assertArrayEquals(old, file.readBytes())
        noLeftovers()
    }

    @Test fun lostHandleRetainsRecoveryFileAndTarget() {
        assertTrue(file.isFile)
        val updater = ExistingBundleUpdate(recovery, install = { game, _, _ ->
            game.truncate(4)
            game.close()
            throw IOException("lost device")
        })
        val msg = copy(GameBundleWriter(cache, updater, createStage = folderDenied))
        val saved = recovery.listFiles()!!.single()
        assertTrue(msg, msg.contains("Recovery/" + saved.name))
        assertArrayEquals(old, saved.resolve("__data").readBytes())
        assertTrue(saved.resolve("target.txt").readText().contains("Shared/" + path))
        assertFalse(saved.resolve("incoming").exists())
    }

    @Test fun destinationSymlinkIsRefused() {
        assertTrue(file.delete())
        val other = temp.newFile("other").also { it.writeBytes(old) }
        Files.createSymbolicLink(file.toPath(), other.toPath())
        val writer = GameBundleWriter(cache, backup, createStage = folderDenied)
        assertTrue(copy(writer).isNotBlank())
        assertArrayEquals(old, other.readBytes())
        assertTrue(recovery.list()!!.isEmpty())
    }
}
