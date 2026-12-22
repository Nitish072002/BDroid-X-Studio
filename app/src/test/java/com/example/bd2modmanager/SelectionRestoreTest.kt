package com.example.bd2modmanager

import android.net.Uri
import android.os.DeadObjectException
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.service.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.AccessDeniedException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SelectionRestoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val app get() = RuntimeEnvironment.getApplication()
    private val cache by lazy { temp.newFolder("UnityCache") }
    private val recovery by lazy { temp.newFolder("Recovery") }
    private val originals by lazy { temp.newFolder("original") }
    private val writer by lazy {
        GameBundleWriter(cache, ExistingBundleUpdate(recovery),
            createStage = { throw AccessDeniedException("bdroid-91.tmp") })
    }
    private fun mod(i: Int, target: String? = "bundle$i") =
        ModInfo("Mod $i", "Outfit $i", "Test $i", "idle", uri = Uri.parse("content://test/$i"),
            targetHashedName = target, isDirectory = false,
            resolutionState = if (target == null) ResolutionState.UNKNOWN else ResolutionState.KNOWN)
    private fun entry(target: String) = OriginalFile("$target/abc/__data", "clean-$target".toByteArray().size.toLong())
    private fun original(t: String) = originals.resolve(entry(t).path).apply {
        if (!exists()) { parentFile!!.mkdirs(); writeText("clean-$t") }
    }
    private fun game(t: String) = cache.resolve("Shared/" + entry(t).path)
    private fun install(t: String, contents: String = "MOD-$t") {
        game(t).apply { parentFile!!.mkdirs(); writeText(contents) }
    }
    private fun plan(rows: List<ModInfo>, selected: List<ModInfo> = rows) =
        requireNotNull(RestoreSelection.from(rows, selected.map { it.uri }.toSet(), "FHD"))
    private var stop = false
    private var afterWrite = {}
    private var access = ""
    private var corrupt = false
    private var loadOverride: ((String) -> File)? = null
    private val writes = mutableListOf<String>()
    private val loads = mutableListOf<String>()
    private var releases = 0
    private var last = ""
    private val worker by lazy {
        object : TestTransferWorker() {
            override fun checkAccess() = access
            override fun inspect(path: String, byteCount: Long, digest: String) =
                writer.inspect(path, byteCount, digest)
            override fun writeExport(uri: String, path: String, byteCount: Long, digest: String): String {
                writes.add(path)
                val stream = requireNotNull(app.contentResolver.openInputStream(Uri.parse(uri)))
                val result = stream.use {
                    writer.write(BlockInput(ExportReader(it), byteCount), path, byteCount, digest)
                }
                if (corrupt) cache.resolve("Shared/$path").writeText("lost verification")
                afterWrite()
                return result
            }
        }
    }

    private fun restore(p: RestoreSelection,
        index: Map<String, OriginalFile> = p.groups.associate { it.target to entry(it.target) }) =
        SelectionRestorer(p, { stop }) { last = it.current }.execute(worker, index, { item, _ ->
            val target = item.path.substringBefore('/')
            loads.add(target)
            loadOverride?.invoke(target) ?: original(target)
        }, { releases++ })

    @Test fun all386PassThroughAliasedCacheAndOriginalPreparation() {
        val rows = List(386) { mod(it) }
        val p = plan(rows)
        val root = temp.newFolder("private")
        val alias = java.nio.file.Files.createSymbolicLink(temp.root.resolve("phoneAlias").toPath(), root.toPath()).toFile()
        val privateCache = root.resolve("cache").apply { mkdirs() }
        val ctx = object : android.content.ContextWrapper(app) {
            override fun getCacheDir() = alias.resolve("cache")
        }
        val catalog = org.json.JSONObject()
        rows.indices.forEach { i ->
            val name = "bundle$i"
            install(name)
            catalog.put(name, org.json.JSONObject().put("hash", "abc").put("size", 99999))
            if (i % 2 == 0) {
                val file = privateCache.resolve("bundle_cache/$name/abc/__data")
                file.parentFile!!.mkdirs()
                file.writeBytes(originalFixture(name))
            }
        }
        root.resolve("catalog_index_hd.json").writeText(org.json.JSONObject().put("bundles", catalog).toString())
        val index = originalIndex(root, p)
        var downloads = 0
        val done = OriginalFiles(ctx, "FHD") { target, out, _ ->
            downloads++
            val file = out.resolve("$target/abc/__data")
            file.parentFile!!.mkdirs()
            file.writeBytes(originalFixture(target))
            true to file.path
        }.use { provider ->
            SelectionRestorer(p, { false }) {}.execute(worker, index, provider::load, provider::release)
        }
        assertTrue(done.issue ?: done.counts.failures.take(1).toString(), done.complete)
        assertEquals(386, done.counts.restored)
        assertEquals(386, done.counts.verified.size)
        assertEquals(386, writes.size)
        assertEquals(193, downloads)
        assertEquals(listOf("bundle_cache"), privateCache.list()!!.toList())
        for (i in rows.indices) assertArrayEquals(originalFixture("bundle$i"), game("bundle$i").readBytes())
        assertTrue(recovery.list()!!.isEmpty())
    }

    @Test fun repeatedPreparationFailuresStopWithoutWriting() {
        val p = plan(List(386) { mod(it) })
        for (group in p.groups) install(group.target)
        val broken = originals.resolve("partial").apply { writeBytes(originalFixture().copyOf(40)) }
        loadOverride = { broken }
        val result = restore(p)
        assertEquals(3, loads.size)
        assertEquals(3, releases)
        assertEquals(3, result.counts.failures.size)
        assertEquals(383, result.remaining)
        assertTrue(result.counts.verified.isEmpty())
        assertTrue(result.issue.orEmpty().contains("three consecutive"))
        assertTrue(writes.isEmpty())
        for (group in p.groups) assertEquals("MOD-" + group.target, game(group.target).readText())
    }

    @Test fun successfulPreparationResetsFailureCount() {
        val p = plan(List(6) { mod(it) })
        for (group in p.groups) install(group.target)
        loadOverride = { if (it == "bundle2" || it == "bundle5") original(it) else error("Offline") }
        val result = restore(p)
        assertEquals(6, loads.size)
        assertEquals(4, result.counts.failures.size)
        assertEquals(2, result.counts.restored)
        assertNull(result.issue)
        assertEquals(0, result.remaining)
    }

    @Test fun restore386SelectionsOncePerGroupLeavesUnselectedFilesAlone() {
        val chosen = List(386) { mod(it, "g" + (it % 300)) }
        val library = chosen + List(12) { mod(500 + it, null) }
        val p = plan(library, chosen)
        assertEquals(386, p.modCount)
        assertEquals(300, p.groups.size)
        for (group in p.groups) install(group.target)
        install("unrelated")
        val done = restore(p)
        assertTrue(done.issue, done.complete)
        assertEquals(300, done.counts.restored)
        assertEquals(386, done.counts.verified.size)
        assertEquals(300, writes.distinct().size)
        assertEquals(300, writes.size)
        assertEquals(300, releases)
        assertEquals(300, loads.size)
        assertTrue(recovery.list()!!.isEmpty())
        for (group in p.groups) assertArrayEquals(original(group.target).readBytes(), game(group.target).readBytes())
        assertEquals("MOD-unrelated", game("unrelated").readText())
        assertEquals(300, restore(p).counts.original)
        assertEquals(300, writes.size)
    }

    @Test fun hiddenSelectionAndSharedWarningAreScoped() {
        val rows = listOf(mod(1), mod(2), mod(3,"bundle1"), mod(4), mod(5, null))
        val p = plan(rows, listOf(rows[0], rows[3]))
        assertEquals(listOf("Mod 3"), p.otherMods)
        assertNull(RestoreSelection.from(rows, emptySet(), "FHD"))
        assertNull(RestoreSelection.from(rows, setOf(rows.last().uri), "FHD"))
        assertNull(RestoreSelection.from(rows, setOf(mod(99).uri), "FHD"))
        install("bundle1")
        install("bundle2")
        install("bundle4")
        val done = restore(p)
        assertEquals(2, done.counts.restored)
        assertEquals(setOf(rows[0].uri, rows[3].uri), done.counts.verified)
        assertEquals("MOD-bundle2", game("bundle2").readText())
    }

    @Test fun absentAndAlreadyOriginalFilesAreSkipped() {
        val p = plan(listOf(mod(1), mod(2), mod(3)))
        install("bundle1", "clean-bundle1")
        install("bundle3")
        val result = restore(p)
        assertEquals(1, result.counts.original)
        assertEquals(1, result.counts.missing)
        assertEquals(1, result.counts.restored)
        assertEquals(listOf("bundle1", "bundle3"), loads)
        assertEquals(listOf(entry("bundle3").path), writes)
        assertFalse(game("bundle2").exists())
        assertFalse(mod(2).uri in result.counts.verified)
    }

    @Test fun stopAfterFirstWriteVerifiesAndLeavesRemainder() {
        val p = plan(listOf(mod(1), mod(2)))
        install("bundle1")
        install("bundle2")
        afterWrite = { stop = true }
        val result = restore(p)
        assertTrue(result.stopped)
        assertEquals(1, result.counts.restored)
        assertEquals(1, result.remaining)
        assertEquals("MOD-bundle2", game("bundle2").readText())
        assertEquals(1, writes.size)
    }

    @Test fun stopDuringPreparationDoesNotStartWriting() {
        val p = plan(listOf(mod(1)))
        install("bundle1")
        loadOverride = { stop = true; original(it) }
        val result = restore(p)
        assertTrue(result.stopped)
        assertEquals(1, result.remaining)
        assertEquals(1, releases)
        assertTrue(writes.isEmpty())
        assertEquals("MOD-bundle1", game("bundle1").readText())
    }

    @Test fun missingCatalogAndFailedDownloadKeepSelectionAndContinue() {
        val p = plan(listOf(mod(1), mod(2), mod(3)))
        for (g in p.groups) install(g.target)
        loadOverride = { if (it == "bundle2") error("No connection") else original(it) }
        val result = restore(p, mapOf("bundle2" to entry("bundle2"),"bundle3" to entry("bundle3")))
        assertFalse(result.complete)
        assertEquals(2, result.counts.failures.size)
        assertEquals(1, result.counts.restored)
        assertEquals(setOf(mod(3).uri), result.counts.verified)
        assertEquals(1, writes.size)
        assertEquals("MOD-bundle2", game("bundle2").readText())
        assertEquals("MOD-bundle1", game("bundle1").readText())
    }

    @Test fun disconnectAfterWriteDoesNotRetryOrClaimSuccess() {
        val p = plan(listOf(mod(1),mod(2)))
        install("bundle1")
        install("bundle2")
        afterWrite = { throw DeadObjectException() }
        val result = restore(p)
        assertTrue(result.issue.orEmpty().contains("unknown"))
        assertTrue(result.counts.verified.isEmpty())
        assertEquals(1, writes.size)
        assertEquals(2, result.remaining)
        assertEquals(1, releases)
        assertEquals("MOD-bundle2", game("bundle2").readText())
    }

    @Test fun accessFailureOrBadVerificationStopsTheBatch() {
        val p = plan(listOf(mod(1), mod(2)))
        install("bundle1")
        install("bundle2")
        access = "Shizuku disconnected"
        assertNotNull(restore(p).issue)
        assertTrue(loads.isEmpty())
        access = ""
        corrupt = true
        val result = restore(p)
        assertNotNull(result.issue)
        assertTrue(result.counts.verified.isEmpty())
        assertEquals(1, writes.size)
        assertEquals("MOD-bundle2", game("bundle2").readText())
    }

    @Test fun catalogReadsOnlySelectedQualityAndValidatedTargets() {
        val p = plan(listOf(mod(1), mod(2), mod(3)))
        val root = temp.newFolder("index")
        root.resolve("catalog_index_hd.json").writeText("""
            {"schemaVersion":1, "bundles":{
              "bundle1":{"name":"bundle1", "hash":"hdVersion","size":42},
              "bundle2":{"hash":"../unexpected"},
              "bundle3":{"hash":"latest","size":0},
              "unselected":{"hash":"other"}},"exact":{"a":{}}}
        """.trimIndent())
        root.resolve("catalog_index_sd.json").writeText("""{"bundles":{"bundle1":{"hash":"small"}}}""")
        val index = originalIndex(root, p)
        assertEquals(setOf("bundle1", "bundle3"), index.keys)
        assertEquals(OriginalFile("bundle1/hdVersion/__data",42), index.getValue("bundle1"))
        assertFalse(index.getValue("bundle1").accepts(original("bundle1")))
        assertEquals("bundle1/small/__data", originalIndex(root,p.copy(quality="SD")).getValue("bundle1").path)
    }

    @Test fun verifiedFallbackSurvivesReopenAndRespectsRevisionAndQuality() {
        val m = mod(42).copy(alternativeHashes = listOf("second"))
        val job = RepackJob("bundle42", listOf(m))
        val saved = InstalledTargets(app, "FHD")
        saved.record(listOf(InstallJob(job, JobStatus.Finished("second/abc/__data"))))
        val reopened = InstalledTargets(app, "HD")
        val p = RestoreSelection.from(listOf(m,mod(43,"second")), setOf(m.uri), "HD", reopened::known)!!
        assertEquals("second", p.groups.single().target)
        assertEquals(listOf("Mod 43"),p.otherMods)
        assertNull(InstalledTargets(app,"SD").known(m))
        assertNull(reopened.known(m.copy(modifiedAt = 2L)))
        saved.record(listOf(InstallJob(job, JobStatus.Finished("bundle42/abc/__data"))))
        assertNull(reopened.known(m))
    }

    @Test fun fileUriReadsCurrentPrivateOriginalAndLeavesCacheIntact() {
        val item = entry("sample")
        val cached = app.cacheDir.resolve("bundle_cache/" + item.path)
        cached.parentFile!!.mkdirs()
        cached.writeBytes(originalFixture())
        OriginalFiles(app, "FHD").use { provider ->
            val file = provider.load(item) {}
            val bytes = app.contentResolver.openInputStream(Uri.fromFile(file))!!.use { it.readBytes() }
            assertArrayEquals(originalFixture(), bytes)
            provider.release()
        }
        assertArrayEquals(originalFixture(), cached.readBytes())
    }
}
