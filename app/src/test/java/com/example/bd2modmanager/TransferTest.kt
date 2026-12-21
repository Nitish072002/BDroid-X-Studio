package com.example.bd2modmanager

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.service.*
import com.example.bd2modmanager.ui.dialogs.*
import com.example.bd2modmanager.ui.theme.BD2ModManagerTheme
import com.example.bd2modmanager.utils.BatchOutput
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.io.InputStream
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class TransferTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private val relative = "bundle_name/0123456789abcdef/__data"
    private val cache by lazy { folder.newFolder("UnityCache") }
    private val target get() = cache.resolve("Shared/$relative")
    private val writer by lazy { GameBundleWriter(cache) }
    private val source by lazy { folder.newFolder("Downloads").resolve(relative + ".bin").also {
        it.parentFile!!.mkdirs()
        it.writeBytes(ByteArray(287135) { i -> (i % 251).toByte() })
        it.parentFile!!.resolve(".nomedia").writeText("ignored")
    } }

    @Test fun renamedFileViaDescriptorAndUnrelatedFiles() {
        val batch = BatchOutput()
        batch.record(compose.activity, Uri.fromFile(source), relative, source)
        val item = batch.snapshot().single()
        assertEquals("__data.bin", item.displayName)
        assertFalse(batch.command.contains(".nomedia"))
        assertTrue(batch.command.contains("__data.bin"))
        val input = requireNotNull(compose.activity.contentResolver.openFileDescriptor(item.uri, "r"))
        val result = ParcelFileDescriptor.AutoCloseInputStream(input).use {
            writer.write(it, item.path, item.size, item.digest)
        }
        assertEquals("", result)
        assertArrayEquals(source.readBytes(), target.readBytes())
        assertEquals(listOf("__data"), target.parentFile!!.list()!!.toList())
        assertTrue(source.exists())
    }

    @Test fun truncatedOrChangedExportKeepsOriginalAndCanRetry() {
        target.parentFile!!.mkdirs()
        target.writeText("existing bytes")
        val originalDigest = source.bundleDigest()
        val bytes = source.readBytes()
        for (bad in listOf(bytes.copyOf(113), bytes.clone().also { it[5] = 73 })) {
            val result = writer.write(bad.inputStream(), relative, source.length(), originalDigest)
            assertTrue(result, result.contains("incomplete"))
            assertEquals("existing bytes", target.readText())
            assertEquals(1, target.parentFile!!.list()!!.size)
        }
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("EACCES")
        }
        val failed = writer.write(broken, relative, source.length(), originalDigest)
        assertTrue(failed, failed.contains("Android denied access"))
        assertEquals("existing bytes", target.readText())
        assertEquals(1, target.parentFile!!.list()!!.size)
        assertEquals("", writer.write(bytes.inputStream(), relative, source.length(), originalDigest))
        assertArrayEquals(bytes, target.readBytes())
    }

    @Test fun missingGameAndInvalidTargets() {
        val noGame = GameBundleWriter(folder.root.resolve("missing"))
        val safe = source.bundleDigest()
        assertTrue(noGame.write(source.readBytes().inputStream(), relative, 5, safe).contains("UnityCache"))
        for (invalid in listOf("../__data", "/outside/__data", "a/../__data", "a/b/random.png", "a;b/c/__data")) {
            assertTrue(writer.write(byteArrayOf(1).inputStream(), invalid, 1, safe).contains("Unsupported"))
        }
        assertEquals(0, cache.list()!!.size)
    }

    @Test fun fallbackUsesTheExactBatchAndVerifiesBeforeReplacing() {
        val batch = BatchOutput()
        batch.record(compose.activity, Uri.fromFile(source), relative, source)
        assertFalse(batch.command.contains("cp -R"))
        assertTrue(batch.command.contains(source.bundleDigest()))
        if (!File("/bin/sh").canExecute()) return
        // Map both roots to this test's sandbox. No platform-tools or real storage are involved.
        val paths = batch.command.replace(batch.source, folder.root.resolve("Downloads").path)
            .replace(BatchOutput.CACHE, cache.path + "/")
        assertFalse(paths.contains("/storage/"))
        fun runScript(): String {
            val process = ProcessBuilder("/bin/sh", "-c", paths).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            process.waitFor()
            return output
        }
        val ok = runScript()
        assertTrue(ok, ok.contains("Batch copied"))
        val original = source.readBytes()
        assertArrayEquals(original, target.readBytes())
        source.writeText("changed")
        val stop = runScript()
        assertTrue(stop, stop.contains("Copy stopped"))
        assertArrayEquals(original, target.readBytes())
        assertEquals(listOf("__data"), target.parentFile!!.list()!!.toList())
    }

    @Test fun retryRestoreAndOptionalCommand() {
        var state by mutableStateOf<MoveState>(MoveState.Failed("Cannot read test export"))
        var retries = 0
        compose.setContent {
            BD2ModManagerTheme {
                UninstallDialog(UninstallState.Finished("test command", "Download/BDroidStudio/restore-id/Shared"),
                    state, true, {}, { retries++ }, {})
            }
        }
        compose.onNodeWithText("Restore interrupted").assertExists()
        compose.onNodeWithText("Retry restore").performScrollTo().performClick()
        assertEquals(1, retries)
        compose.onNodeWithText("Copy error details").assertExists()
        compose.onNodeWithText("Copy shell command").assertDoesNotExist()
        compose.onNodeWithText("Manual transfer options").performScrollTo().performClick()
        compose.onNodeWithText("Copy shell command").performScrollTo().assertExists()
        compose.runOnIdle { state = MoveState.Success("1 file copied and verified.") }
        compose.onNodeWithText("Original restored").assertExists()
        compose.onNodeWithText("Retry restore").assertDoesNotExist()
    }

    @Test fun repackKeepsAccessAndCopySeparate() {
        var connected by mutableStateOf(false)
        var copies = 0
        compose.setContent {
            BD2ModManagerTheme {
                ParallelInstallDialog(emptyList(), FinalInstallResult(1, 0, "cmd", "Download/BDroidStudio/new-id/Shared"),
                    MoveState.Idle, connected, { connected = true }, { copies++ }, {})
            }
        }
        compose.onNodeWithText("Check Shizuku access").performScrollTo().performClick()
        assertEquals(0, copies)
        compose.onNodeWithText("Copy batch to game").performScrollTo().performClick()
        assertEquals(1, copies)
    }
}
