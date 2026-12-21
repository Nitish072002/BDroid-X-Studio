package com.example.bd2modmanager

import android.net.Uri
import android.os.DeadObjectException
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.service.*
import com.example.bd2modmanager.ui.dialogs.UninstallDialog
import com.example.bd2modmanager.ui.theme.BD2ModManagerTheme
import com.example.bd2modmanager.utils.ExportedBundle
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class TransferRecoveryTest {
    @get:Rule val device = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val temp = TemporaryFolder()
    private val cache by lazy { temp.newFolder("UnityCache") }
    private val dst by lazy { GameBundleWriter(cache) }
    private val source by lazy {
        temp.newFile("fixture.bin").apply { writeBytes(ByteArray(516120) { (it % 233).toByte() }) }
    }
    private val file by lazy { ExportedBundle(Uri.fromFile(source), "abc/def/__data", source.length(), source.bundleDigest(), source.name) }
    private var writes = 0
    private var disconnect = false
    private var corrupt = false
    private val worker by lazy {
        object : ITransferWorker.Stub() {
            override fun checkAccess() = dst.checkAccess()
            override fun inspect(path: String, byteCount: Long, digest: String) = dst.inspect(path, byteCount, digest)
            override fun writeExport(uri: String, path: String, byteCount: Long, digest: String): String {
                writes++
                val stream = requireNotNull(device.activity.contentResolver.openInputStream(Uri.parse(uri)))
                val msg = stream.use {
                    dst.write(BlockInput(ExportReader(it), byteCount), path, byteCount, digest)
                }
                if (disconnect) throw DeadObjectException()
                if (corrupt) cache.resolve("Shared/" + path).writeText("different")
                return msg
            }
        }
    }
    private fun runExchange(readOnly: Boolean) = TransferClient.exchange(worker, listOf(file), readOnly) {}

    @Test fun transferCheckAndCompareAreReadOnly() {
        assertTrue((TransferClient.exchange(worker, null, true) {} as MoveState.Checked).matches)
        assertTrue(cache.list()!!.isEmpty())
        assertFalse((runExchange(true) as MoveState.Checked).matches)
        assertTrue(cache.list()!!.isEmpty())
        val target = cache.resolve("Shared/" + file.path)
        target.parentFile!!.mkdirs()
        target.writeText("different")
        assertFalse((runExchange(true) as MoveState.Checked).matches)
        assertEquals("different", target.readText())
        assertEquals(0, writes)
    }

    @Test fun lostReplyDoesNotRepeatWriteAndCompareCanConfirm() {
        disconnect = true
        val result = runExchange(false)
        assertTrue(result.toString(), result is MoveState.Failed && result.error.contains("unknown"))
        assertEquals(1, writes)
        assertTrue((runExchange(true) as MoveState.Checked).matches)
        assertTrue(runExchange(false) is MoveState.Success)
        assertEquals(1, writes)
    }

    @Test fun blockReaderMakesAnExactCopyAndSkipsRepeat() {
        assertTrue(runExchange(false) is MoveState.Success)
        assertArrayEquals(source.readBytes(), cache.resolve("Shared/" + file.path).readBytes())
        assertTrue(runExchange(false) is MoveState.Success)
        assertEquals(1, writes)
    }

    @Test fun oversizedStreamKeepsOldFile() {
        val original = cache.resolve("Shared/" + file.path)
        original.parentFile!!.mkdirs()
        original.writeText("keep")
        val bytes = ByteArray(80200) { 6 }
        val problem = dst.write(BlockInput(ExportReader(bytes.inputStream()), 60000), file.path, 60000, file.digest)
        assertTrue(problem.isNotBlank())
        assertEquals("keep", original.readText())
        assertEquals(listOf("__data"), original.parentFile!!.list()!!.toList())
    }

    @Test fun verificationFailsIfDataChangesAfterCopy() {
        corrupt = true
        assertTrue(runExchange(false) is MoveState.Failed)
        assertEquals(1, writes)
    }

    @Test fun directRestoreButtonShowsProgressAndThenSuccess() {
        var state by mutableStateOf<MoveState>(MoveState.Idle)
        var dismissed = false
        device.setContent {
            BD2ModManagerTheme {
                UninstallDialog(UninstallState.Finished("cmd", "Download/BDroidStudio/session/Shared"),
                    state, true, {}, { state = MoveState.Moving }, { dismissed = true })
            }
        }
        device.onNodeWithText("Copy original to game").performScrollTo().performClick()
        device.onNodeWithText("Copying original").assertExists()
        device.onNodeWithText("OK").assertDoesNotExist()
        device.runOnIdle { state = MoveState.Success("Verified") }
        device.onNodeWithText("Original restored").assertExists()
        device.onNodeWithText("OK").assertExists()
        assertFalse(dismissed)
    }

    @Test fun directBatchButtonShowsProgressAndThenSuccess() {
        var state by mutableStateOf<MoveState>(MoveState.Idle)
        var dismissed = false
        device.setContent {
            BD2ModManagerTheme {
                com.example.bd2modmanager.ui.dialogs.ParallelInstallDialog(emptyList(),
                    FinalInstallResult(1, 0, "cmd", "Download/BDroidStudio/session/Shared"),
                    state, true, {}, { state = MoveState.Moving }, { dismissed = true })
            }
        }
        device.onNodeWithText("Copy batch to game").performScrollTo().performClick()
        device.onNodeWithText("Copying mods").assertExists()
        device.onNodeWithText("OK").assertDoesNotExist()
        device.runOnIdle { state = MoveState.Success("Verified") }
        device.onNodeWithText("Mods copied").assertExists()
        device.onNodeWithText("OK").assertExists()
        assertFalse(dismissed)
    }

    @Test fun restoreUiKeepsDialogAcrossCheckCopyAndLostProcess() {
        var state by mutableStateOf<MoveState>(MoveState.Idle)
        var dismissed = false
        device.setContent {
            BD2ModManagerTheme {
                UninstallDialog(UninstallState.Finished("cmd", "Download/BDroidStudio/session/Shared"),
                    state, true, {}, { state = MoveState.Moving }, { dismissed = true },
                    { state = MoveState.Checking })
            }
        }
        device.onNodeWithText("Check original").performScrollTo().performClick()
        device.onNodeWithText("Checking original").assertExists()
        device.onNodeWithText("OK").assertDoesNotExist()
        device.runOnIdle { state = MoveState.Checked(false, "File differs") }
        device.onNodeWithText("Copy original to game").performScrollTo().performClick()
        device.onNodeWithText("Copying original").assertExists()
        device.onNodeWithText("OK").assertDoesNotExist()
        device.runOnIdle { state = MoveState.Failed("The transfer process stopped.") }
        device.onNodeWithText("Copy error details").assertExists()
        device.onNodeWithText("Check original").performScrollTo().performClick()
        device.runOnIdle { state = MoveState.Checked(true, "Original matches") }
        device.onNodeWithText("Original verified").assertExists()
        device.onNodeWithText("Copy original to game").assertDoesNotExist()
        assertFalse(dismissed)
    }

    @Test fun lastTransferSurvivesNewRecordInstance() {
        val app = device.activity.applicationContext
        val log = TransferRecord(app)
        log.note(false, "Restore", "Verifying file 1 of 1")
        log.note(true, "Transfer check", "No changes")
        val history = TransferRecord(app).report()
        assertTrue(history.contains("Verifying file 1 of 1"))
        assertTrue(history.contains("No changes"))
    }

    @Test fun checkModsIsReadOnlyAcrossMixedResults() {
        val replies = listOf("same", "different:editable", "different:locked", "missing")
        val batch = replies.indices.map { file.copy(path = "bundle/$it/__data") }
        var checks = 0
        val remote = object : ITransferWorker.Stub() {
            override fun checkAccess() = ""
            override fun inspect(path: String, byteCount: Long, digest: String) = replies[checks++]
            override fun writeExport(uri: String, path: String, byteCount: Long, digest: String): String {
                error("Unexpected write")
            }
        }
        val check = TransferClient.exchange(remote, batch, true, false) {} as MoveState.Checked
        assertFalse(check.matches)
        assertEquals(4, checks)
        assertTrue(check.message, check.message.contains("1 of 4 match"))
        assertTrue(check.message.contains("1 open for editing, 1 denied, 1 missing"))
        assertTrue(check.message.contains("No files were changed"))
    }

    @Test fun checkGameFilesDoesNotStartCopyAndRecognizesMatch() {
        var state by mutableStateOf<MoveState>(MoveState.Idle)
        var copies = 0
        device.setContent {
            BD2ModManagerTheme {
                com.example.bd2modmanager.ui.dialogs.ParallelInstallDialog(emptyList(),
                    FinalInstallResult(1, 0, "cmd", "Download/BDroidStudio/session/Shared"),
                    state, true, {}, { copies++ }, {}, { state = MoveState.Checking })
            }
        }
        device.onNodeWithText("Check game files").performScrollTo().performClick()
        device.onNodeWithText("Checking game files").assertExists()
        device.runOnIdle { state = MoveState.Checked(false, "Android allowed opening it for editing.") }
        device.onNodeWithText("Game file check").assertExists()
        device.onNodeWithText("Copy batch to game").performScrollTo().assertExists()
        device.onNodeWithText("Copying the original will remove mods in this group.").assertDoesNotExist()
        assertEquals(0, copies)
        device.runOnIdle { state = MoveState.Checked(true, "Already installed") }
        device.onNodeWithText("Mods verified").assertExists()
        device.onNodeWithText("Copy batch to game").assertDoesNotExist()
    }

    @Test fun deniedRestoreHasNoBlindRetryOrSameCommand() {
        val remote = object : ITransferWorker.Stub() {
            override fun checkAccess() = ""
            override fun inspect(path: String, byteCount: Long, digest: String) = "different:locked"
            override fun writeExport(uri: String, path: String, byteCount: Long, digest: String) =
                CHECK_REQUIRED + "Android blocked both operations."
        }
        val result = TransferClient.exchange(remote, listOf(file), false) {} as MoveState.Failed
        assertTrue(result.checkBeforeRetry)
        assertFalse(result.error.contains(CHECK_REQUIRED))
        var state by mutableStateOf<MoveState>(result)
        device.setContent {
            BD2ModManagerTheme {
                UninstallDialog(UninstallState.Finished("cmd", "Download/BDroidStudio/session/Shared"),
                    state, true, {}, { writes++ }, {}, { state = MoveState.Checking })
            }
        }
        device.onNodeWithText("Copy error details").assertExists()
        device.onNodeWithText("Retry restore").assertDoesNotExist()
        device.onNodeWithText("Manual transfer options").assertDoesNotExist()
        device.onNodeWithText("Export folder").performScrollTo().assertExists()
        device.onNodeWithText("Check original").performScrollTo().performClick()
        device.onNodeWithText("Checking original").assertExists()
        assertEquals(0, writes)
    }

    @Test fun deniedTempWithRemoteStreamVerifiesOnBothSides() {
        val target = cache.resolve("Shared/" + file.path)
        target.parentFile!!.mkdirs()
        target.writeText("old")
        val destination = GameBundleWriter(cache, ExistingBundleUpdate(temp.newFolder("Recovery")),
            createStage = { throw java.nio.file.AccessDeniedException("bdroid-910.tmp") })
        val remote = object : ITransferWorker.Stub() {
            override fun checkAccess() = destination.checkAccess()
            override fun inspect(path: String, byteCount: Long, digest: String) =
                destination.inspect(path, byteCount, digest)
            override fun writeExport(uri: String, path: String, byteCount: Long, digest: String): String {
                writes++
                return source.inputStream().use {
                    destination.write(BlockInput(ExportReader(it), byteCount), path, byteCount, digest)
                }
            }
        }
        val saved = listOf(file)
        val before = TransferClient.exchange(remote, saved, true, false) {} as MoveState.Checked
        assertTrue(before.message, before.message.contains("allowed opening"))
        assertEquals(0, writes)
        assertEquals("old", target.readText())
        assertTrue(TransferClient.exchange(remote, saved, false, false) {} is MoveState.Success)
        assertArrayEquals(source.readBytes(), target.readBytes())
        assertTrue((TransferClient.exchange(remote, saved, true, false) {} as MoveState.Checked).matches)
        assertEquals(1, writes)
    }

    @Test fun applyOneModAndRestoreSameTargetWithTempCreationDenied() {
        val target = cache.resolve("Shared/" + file.path)
        target.parentFile!!.mkdirs()
        val pristine = temp.newFile("original.bundle")
        pristine.writeBytes(ByteArray(371201) { (it % 201).toByte() })
        target.writeBytes(pristine.readBytes())
        val original = file.copy(uri = Uri.fromFile(pristine), size = pristine.length(),
            digest = pristine.bundleDigest(), displayName = pristine.name)
        val recovery = temp.newFolder("Recovery")
        val destination = GameBundleWriter(cache, ExistingBundleUpdate(recovery),
            createStage = { throw java.nio.file.AccessDeniedException("bdroid-91.tmp") })
        val remote = object : ITransferWorker.Stub() {
            override fun checkAccess() = destination.checkAccess()
            override fun inspect(path: String, byteCount: Long, digest: String) =
                destination.inspect(path, byteCount, digest)
            override fun writeExport(uri: String, path: String, byteCount: Long, digest: String): String {
                writes++
                val stream = requireNotNull(device.activity.contentResolver.openInputStream(Uri.parse(uri)))
                return stream.use {
                    destination.write(BlockInput(ExportReader(it), byteCount), path, byteCount, digest)
                }
            }
        }
        fun exchange(restore: Boolean, checkOnly: Boolean): MoveState = TransferClient.exchange(
            remote, listOf(if (restore) original else file), checkOnly, restore) {}
        assertTrue((exchange(true, true) as MoveState.Checked).matches)
        assertFalse((exchange(false, true) as MoveState.Checked).matches)
        assertEquals(0, writes)
        assertTrue(exchange(false, false) is MoveState.Success)
        assertEquals(1, writes)
        assertTrue((exchange(false, true) as MoveState.Checked).matches)
        assertArrayEquals(source.readBytes(), target.readBytes())
        assertFalse((exchange(true, true) as MoveState.Checked).matches)
        assertTrue(exchange(true, false) is MoveState.Success)
        assertEquals(2, writes)
        assertTrue((exchange(true, true) as MoveState.Checked).matches)
        assertTrue(exchange(true, false) is MoveState.Success)
        assertEquals(2, writes)
        assertArrayEquals(pristine.readBytes(), target.readBytes())
        assertTrue(recovery.list()!!.isEmpty())
    }
}
