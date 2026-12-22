package com.example.bd2modmanager

import android.content.Context
import android.net.Uri
import com.example.bd2modmanager.service.*
import com.example.bd2modmanager.data.model.*
import kotlinx.coroutines.CancellationException
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InstallDiscoveryTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private val cache get() = File(app.cacheDir, "UnityCache").apply { mkdirs() }
    private fun game(name: String, bytes: String): File {
        return File(cache, "Shared/$name/current/__data").also { it.parentFile!!.mkdirs(); it.writeText(bytes) }
    }
    private fun entry(name: String, target: String = "stand") = ModInfo(
        name, "Liatris", "Neon Stalker", "idle", modifiedAt = 23L,
        uri = Uri.parse("content://mods/" + name), targetHashedName = target,
        resolutionState = ResolutionState.KNOWN, isDirectory = true, assetNames = listOf("char001206.png"))
    private val first = entry("one")
    private val second = entry("two")
    private val third = entry("cut", "cut")
    private val rows = listOf(first, second, third)
    private val index = listOf("stand","cut","alternate").associateWith { OriginalFile("$it/current/__data", 12L) }
    private var comparisons = 0
    private var blocks = 0
    private var access = ""
    private val worker = object : TestTransferWorker() {
        override fun checkAccess() = access
        override fun writeExport(uri: String, path: String, byteCount: Long, digest: String): String =
            error("Detection attempted to write")
        override fun inspect(path: String, byteCount: Long, digest: String): String =
            error("No probe for write access during detection")
        override fun snapshot(path: String, previous: String, sink: ICacheSink): String =
            GameBundleWriter(cache).snapshot(path, previous) { blocks++; sink.receive(it) }
    }
    private fun scanner() = InstallDiscovery(app, "HD") { file, mods ->
        comparisons++
        AssetMatches(mods.indices.filter { mods[it].name == file.readText() })
    }

    @Test fun freshInstallRecoversOnlyMatchingSiblingsThenRechecksTheGame() {
        val original = game("stand", "two")
        game("cut", "cut")
        assertTrue(VerifiedInstalls(app,"HD").proofs(rows).isEmpty())
        val result = scanner().inspect(rows, index, worker)
        assertEquals(mapOf(second.uri to "stand", third.uri to "cut"), result.found)
        assertEquals(2, comparisons)
        assertEquals(2, blocks)
        assertEquals(2, VerifiedInstalls(app,"FHD").proofs(rows).size)
        assertTrue(VerifiedInstalls(app,"SD").proofs(rows).isEmpty())
        assertEquals(result.found, scanner().inspect(rows, index, worker).found)
        assertEquals(2, comparisons)
        assertEquals(2, blocks)
        assertEquals("two", original.readText())
        original.writeText("one")  // same-length swap
        assertEquals(setOf(first.uri,third.uri), scanner().inspect(rows,index,worker).found.keys)
        original.writeText("base")
        assertEquals(setOf(third.uri), scanner().inspect(rows,index,worker).found.keys)
        assertTrue(VerifiedInstalls(app, "HD").proofs(rows).none { it.target == "stand" })
        original.delete()
        assertEquals(setOf(third.uri), scanner().inspect(rows,index,worker).found.keys)
        assertFalse(app.cacheDir.resolve("install-inspection").exists())
    }

    @Test fun recoveryUsesTheActualAlternativeAndValidatesCatalogVersions() {
        val alternative = first.copy(alternativeHashes = listOf("alternate"))
        game("stand","base")
        game("alternate","one")
        assertEquals("alternate", scanner().inspect(listOf(alternative), index, worker).found[first.uri])
        assertEquals("alternate", InstalledTargets(app,"FHD").known(alternative))
        val changed = index + ("alternate" to OriginalFile("alternate/next/__data",12))
        assertTrue(scanner().inspect(listOf(alternative),changed,worker).found.isEmpty())
        access = "Permission needed"
        assertEquals(access,scanner().inspect(rows,index,worker).issue)
        assertTrue(scanner().inspect(rows,index,worker).found.isEmpty())
    }

    @Test fun unchangedMissesAreCachedUntilASourceOrGameFileChanges() {
        val file = game("stand", "two")
        assertTrue(scanner().inspect(listOf(first),index,worker).found.isEmpty())
        assertTrue(scanner().inspect(listOf(first),index,worker).found.isEmpty())
        assertEquals(1, comparisons)
        assertTrue(scanner().inspect(listOf(first),index,worker,deep=true).found.isEmpty())
        assertEquals(2, comparisons)
        assertEquals(setOf(second.uri), scanner().inspect(rows,index,worker).found.keys)
        file.writeText("one")
        assertEquals(setOf(first.uri),scanner().inspect(rows,index,worker).found.keys)
    }

    @Test fun interruptedAndAmbiguousInspectionsNeverEarnChecks() {
        val file = game("stand","one")
        val ambiguous = InstallDiscovery(app,"HD") { _,_ -> AssetMatches(emptyList(), true) }
        assertEquals(1, ambiguous.inspect(rows,index,worker).ambiguous)
        val racing = InstallDiscovery(app,"HD") { _,_ ->
            file.writeText("two")
            AssetMatches(listOf(0))
        }
        assertTrue(racing.inspect(rows,index,worker).found.isEmpty())
        assertTrue(VerifiedInstalls(app,"HD").proofs(rows).isEmpty())
        var active = true
        val cancelled = InstallDiscovery(app,"HD") { _,_ ->
            active = false
            AssetMatches(listOf(1))
        }
        assertThrows(CancellationException::class.java) { cancelled.inspect(rows,index,worker,active={ active }) }
        assertFalse(app.cacheDir.resolve("install-inspection").exists())
        assertTrue(VerifiedInstalls(app,"HD").proofs(rows).isEmpty())
    }

    @Test fun deniedReadDoesNotReportAnEmptyVerifiedLibrary() {
        val mod = listOf(first)
        val blocked = object : TestTransferWorker() {
            override fun checkAccess() = ""
            override fun writeExport(uri: String, path: String, byteCount: Long, digest: String): String = error("write")
            override fun inspect(path: String, byteCount: Long, digest: String): String = error("write probe")
            override fun snapshot(path: String, previous: String, sink: ICacheSink) = "blocked"
        }
        val result = scanner().inspect(mod, index, blocked)
        assertTrue(result.found.isEmpty())
        assertNotNull(result.issue)
        assertEquals(1, result.skipped)
    }

    @Test fun snapshotsAreBoundedAndCannotFollowLinksOrEscapeTheGame() {
        val target = game("stand","x")
        val writer = GameBundleWriter(cache)
        target.writeBytes(ByteArray(SCAN_BLOCK * 2 + 1) { it.toByte() })
        val received = mutableListOf<Int>()
        val path = "stand/current/__data"
        val stamp = writer.snapshot(path, "") { received.add(it.size); true }
        assertEquals(target.length().toString() + ":" + target.bundleDigest(), stamp)
        assertEquals(listOf(SCAN_BLOCK, SCAN_BLOCK, 1), received)
        assertEquals("same",writer.snapshot(path,stamp) { error("Unexpected transfer") })
        assertEquals("cancelled",writer.snapshot(path,"") { false })
        assertEquals("blocked",writer.snapshot("../outside/__data","") { error("Traversal") })
        val other = app.cacheDir.resolve("other").apply { writeText("outside") }
        target.delete()
        Files.createSymbolicLink(target.toPath(), other.toPath())
        assertEquals("blocked",writer.snapshot(path,"") { error("Link") })
        assertEquals("outside", other.readText())
    }

    @Test fun arrivalsAreFolderScopedPersistAcrossRestartsAndFollowSplitPackages() {
        val a = Uri.parse("content://storage/tree/A")
        val b = Uri.parse("content://storage/tree/B")
        val split = third.copy(sourceUri = second.sourceUri)
        val batch = listOf(first, second, split)
        assertTrue(ModArrivals(app,a).update(listOf(first)).isEmpty())
        assertEquals(setOf(second.sourceUri), ModArrivals(app,a).update(batch))
        assertEquals(setOf(second.sourceUri), ModArrivals(app,a).update(batch.reversed()))
        assertTrue(ModArrivals(app,b).update(batch).isEmpty())
        ModArrivals(app,a).seen(split.sourceUri)
        assertTrue(ModArrivals(app,a).update(batch).isEmpty())
        assertTrue(ModArrivals(app,a).update(listOf(first.copy(modifiedAt=99L))).isEmpty())
        assertEquals(setOf(second.sourceUri), ModArrivals(app,a).update(batch))
        assertEquals(setOf(second.sourceUri), ModArrivals(app, Uri.parse("content://storage/tree/C"))
            .update(batch, setOf(first.uri.toString())))
    }
}
