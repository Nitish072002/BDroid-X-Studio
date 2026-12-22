package com.example.bd2modmanager

import android.content.ContextWrapper
import com.example.bd2modmanager.service.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files

/** A small, uncompressed UnityFS container with a single content block and directory entry. */
internal fun originalFixture(contents: String = "sample content"): ByteArray {
    fun encode(block: DataOutputStream.() -> Unit): ByteArray {
        val stream = ByteArrayOutputStream()
        DataOutputStream(stream).use { it.block() }
        return stream.toByteArray()
    }
    val data = contents.toByteArray()
    val index = encode {
        write(ByteArray(16))
        writeInt(1)
        writeInt(data.size)
        writeInt(data.size)
        writeShort(0)
        writeInt(1)
        writeLong(0)
        writeLong(data.size.toLong())
        writeInt(0)
        writeBytes("sample.resource")
        writeByte(0)
    }
    fun header(size: Long) = encode {
        writeBytes("UnityFS"); writeByte(0)
        writeInt(7)
        writeBytes("5.x.x"); writeByte(0)
        writeBytes("2022.3.22f1"); writeByte(0)
        writeLong(size)
        writeInt(index.size)
        writeInt(index.size)
        writeInt(64)
        while (size() % 16 != 0) writeByte(0)
    }
    return header(header(0).size.toLong() + index.size + data.size) + index + data
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OriginalPreparationTest {
    @get:Rule val temp = TemporaryFolder()
    private val actual by lazy { temp.newFolder("actual") }
    private val cache by lazy { actual.resolve("cache").apply { mkdirs() } }
    private val alias by lazy {
        Files.createSymbolicLink(temp.root.resolve("alias").toPath(), actual.toPath())
            .resolve("cache").toFile()
    }
    private val bytes = originalFixture()
    private val entry = OriginalFile("dec70fe9282cc1aaf72ef983dc30a86c/d977f76d14e5c1c98f0114176d2e5f02/__data", bytes.size.toLong())
    private var downloads = 0
    private fun contextAt(root: File) = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
        override fun getCacheDir() = root
    }
    private fun provider(root: File, payload: ByteArray = bytes, path: String = entry.path) =
        OriginalFiles(contextAt(root), "FHD") { target, output, _ ->
            downloads++
            assertEquals(entry.path.substringBefore('/'), target)
            val out = output.resolve(path)
            out.parentFile!!.mkdirs()
            out.writeBytes(payload)
            true to out.absolutePath
        }

    @Test fun aliasedAppCacheUsesExistingOriginalWithoutDownloading() {
        val file = cache.resolve("bundle_cache/" + entry.path)
        file.parentFile!!.mkdirs()
        file.writeBytes(bytes)
        provider(alias).use { assertArrayEquals(bytes, it.load(entry) {}.readBytes()) }
        assertEquals(0, downloads)
        assertTrue(file.isFile)
        assertEquals(listOf("bundle_cache"), cache.list()!!.toList())
    }

    @Test fun aliasedFreshOriginalSurvivesVerificationAndCleansUp() {
        provider(alias).use {
            val ready = it.load(entry) {}
            assertArrayEquals(bytes, ready.readBytes())
            it.release()
            assertFalse(ready.exists())
        }
        assertEquals(1, downloads)
        assertTrue(cache.list()!!.isEmpty())
    }

    @Test fun truncatedUnityFileFailsEvenWhenCatalogSizeMatches() {
        val partial = bytes.copyOf(bytes.size - 8)
        val err = runCatching {
            provider(cache, partial).use { it.load(entry.copy(size = partial.size.toLong())) {} }
        }.exceptionOrNull()
        assertTrue(err?.message.orEmpty().contains("Incomplete or changed UnityFS"))
        assertTrue(cache.list()!!.isEmpty())
    }

    @Test fun wrongVersionFailsEvenWithCompleteBundle() {
        val err = runCatching {
            provider(cache, path = entry.path.substringBefore('/') + "/different/__data").use { it.load(entry) {} }
        }.exceptionOrNull()
        assertTrue(err?.message.orEmpty().contains("different target or version"))
        assertTrue(cache.list()!!.isEmpty())
    }

    @Test fun arbitraryResponseCannotOverrideCatalogLength() {
        val err = runCatching {
            provider(cache, "<html>offline</html>".toByteArray()).use { it.load(entry) {} }
        }.exceptionOrNull()
        assertTrue(err?.message.orEmpty().contains("Unrecognized original"))
        assertTrue(cache.list()!!.isEmpty())
    }

    @Test fun linksBelowPrivateRootCannotSupplyCachedOriginal() {
        val other = temp.newFolder("other")
        Files.createSymbolicLink(cache.resolve("bundle_cache").toPath(), other.toPath())
        val file = other.resolve(entry.path)
        val unrelated = originalFixture("unrelated")
        file.parentFile!!.mkdirs()
        file.writeBytes(unrelated)
        provider(alias).use { assertArrayEquals(bytes, it.load(entry) {}.readBytes()) }
        assertEquals(1, downloads)
        assertArrayEquals(unrelated, file.readBytes())
    }

    @Test fun linkedDownloadFolderIsRejectedAndCleanupPreservesItsContents() {
        val other = temp.newFolder("outside")
        val file = other.resolve(entry.path.substringAfter('/'))
        file.parentFile!!.mkdirs()
        file.writeBytes(bytes)
        val err = runCatching {
            OriginalFiles(contextAt(alias), "FHD") { target, output, _ ->
                Files.createSymbolicLink(output.resolve(target).toPath(), other.toPath())
                true to output.resolve(entry.path).absolutePath
            }.use { it.load(entry) {} }
        }.exceptionOrNull()
        assertTrue(err?.message.orEmpty().contains("Unexpected link"))
        assertArrayEquals(bytes, file.readBytes())
        assertTrue(cache.list()!!.isEmpty())
    }

    @Test fun completeUnityBundleWithDifferentCatalogLength() {
        val mismatch = entry.copy(size = bytes.size + 32768L)
        provider(cache).use { assertArrayEquals(bytes, it.load(mismatch) {}.readBytes()) }
        assertEquals(1, downloads)
    }
}
