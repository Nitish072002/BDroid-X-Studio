package com.example.bd2modmanager

import android.net.Uri
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.service.*
import com.example.bd2modmanager.utils.ExportedBundle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VerifiedInstallsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private fun store(quality: String = "FHD") = VerifiedInstalls(app, quality)
    private fun skin(id: String, target: String = "idle") = ModInfo(id, "Liatris", "Neon Stalker", "idle",
        modifiedAt = 7L, uri = Uri.parse("content://mods/$id"), targetHashedName = target, isDirectory = true,
        resolutionState = ResolutionState.KNOWN, assetNames = listOf("char001206.skel", "char001206.png"))
    private val a = skin("red")
    private val b = skin("blue")
    private val cut = skin("cut", "cutscene")
    private val mods = listOf(a, b, cut)
    private fun file(target: String = "idle") = ExportedBundle(Uri.EMPTY, "$target/version/__data", 12L, "e".repeat(64), "__data")
    private fun job(m: ModInfo) = InstallJob(RepackJob(m.targetHash!!, listOf(m)), JobStatus.Finished(file(requireNotNull(m.targetHash)).path))
    private fun active() = store().proofs(mods).flatMap { it.mods }.toSet()
    private var status = "same"
    private var inspected = 0
    private val worker = object : TestTransferWorker() {
        override fun checkAccess() = ""
        override fun inspect(path: String, byteCount: Long, digest: String): String {
            inspected++
            assertEquals(12L, byteCount)
            assertEquals("e".repeat(64), digest)
            return status
        }
        override fun writeExport(uri: String, path: String, byteCount: Long, digest: String): String =
            error("An install check must not write")
    }
    @Test fun selectionExportOrNonMatchingComparisonCannotMakeATick() {
        val jobs = listOf(job(a))
        assertTrue(active().isEmpty())
        status = "different"
        fun check() = TransferClient.exchange(worker, listOf(file()), true, false,
            { store().record(listOf(it), jobs, false) }) {}
        assertFalse((check() as MoveState.Checked).matches)
        assertTrue(active().isEmpty())
        status = "same"
        assertTrue((check() as MoveState.Checked).matches)
        assertEquals(setOf(a.uri), active())
    }
    @Test fun replacementAndBothRestoreModesRemoveOnlyAffectedTicks() {
        store().record(listOf(file(), file("cutscene")), listOf(job(a),job(cut)), false)
        assertEquals(setOf(a.uri, cut.uri), active())
        store().record(listOf(file()), listOf(job(b)), false)
        assertEquals(setOf(b.uri, cut.uri), active())
        store().record(listOf(file()), emptyList(), true)
        assertEquals(setOf(cut.uri), active())
        store().clear(setOf("cutscene"))
        assertTrue(active().isEmpty())
    }
    @Test fun reopenRequiresSameCatalogQualityModRevisionAndActualBytes() {
        store().record(listOf(file()),listOf(job(a)),false)
        assertTrue(store("SD").proofs(mods).isEmpty())
        assertTrue(store().proofs(listOf(a.copy(modifiedAt=8))).isEmpty())
        val saved = store("HD").proofs(mods)
        fun verify(version: String = "version") = store().validate(saved, mapOf(
            "idle" to OriginalFile("idle/$version/__data", 85L)), worker)
        assertTrue(verify("new").isEmpty())
        assertEquals(0, inspected)
        assertEquals(mapOf(a.uri to "idle"), verify())
        for (outcome in listOf("missing", "different", "different:locked", "disconnected")) {
            status = outcome
            assertTrue(verify().isEmpty())
        }
    }
    @Test fun incompleteAndShadowedVariantsNeverClaimInstallation() {
        val both = job(a).copy(job = RepackJob("idle", listOf(a,b)))
        store().record(listOf(file()),listOf(both,job(cut)),false)
        assertEquals(setOf(b.uri),active())
        store().record(listOf(file()),listOf(job(a).copy(status=JobStatus.Finished(file().path,"Partial"))),false)
        assertTrue(active().isEmpty())
    }
    @Test fun partialTransfersOnlyReportVerifiedTargets() {
        var calls = 0
        val fake = object : TestTransferWorker() {
            override fun checkAccess() = ""
            override fun inspect(path: String, byteCount: Long, digest: String) =
                if (path == file().path && calls > 0) "same" else "different"
            override fun writeExport(uri: String, path: String, byteCount: Long, digest: String): String {
                calls++
                return if (calls == 1) "" else "failed"
            }
        }
        val files = mutableListOf<ExportedBundle>()
        val result = TransferClient.exchange(fake, listOf(file(),file("cutscene")), false, false,
            { files.add(it) }) {}
        assertTrue(result is MoveState.Failed)
        store().record(files, listOf(job(a),job(cut)),false)
        assertEquals(setOf(a.uri), active())
    }
}
