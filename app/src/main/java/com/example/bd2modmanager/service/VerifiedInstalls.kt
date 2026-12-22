package com.example.bd2modmanager.service

import android.content.Context
import android.net.Uri
import com.example.bd2modmanager.ITransferWorker
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.utils.ExportedBundle
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

/** A receipt ties a successful game file comparison to the exact mod revisions in that export.
 * Selection, scans and successful repacks alone never create a receipt. */
internal class VerifiedInstalls(context: Context, private val quality: String) {
    private val app = context.applicationContext
    private val family = if (quality == "SD") "sd" else "hd"
    private val prefs = app.getSharedPreferences("studio_installed_" + family, Context.MODE_PRIVATE)

    internal fun revision(m: ModInfo) = listOf(m.uri.toString(), m.modifiedAt.toString(), m.targetHash.orEmpty())
        .joinToString("\n")

    // An edited target replaces its previous contents, including any other mod on that target.
    fun record(files: Collection<ExportedBundle>, jobs: List<InstallJob>, restore: Boolean) {
        val byPath = jobs.filter { it.status is JobStatus.Finished }
            .groupBy { (it.status as JobStatus.Finished).relativePath }
        val editor = prefs.edit()
        val accepted = mutableListOf<InstallJob>()
        for (file in files) {
            val target = checkedBundlePath(file.path).substringBefore('/')
            editor.remove(target)
            if (restore) continue
            val job = byPath[file.path]?.singleOrNull() ?: continue
            if ((job.status as JobStatus.Finished).warning != null) continue
            val mods = job.job.modsToInstall
            if (mods.isEmpty()) continue
            accepted.add(job)
            // A later variant in the same job can supersede an earlier one.
            val used = mutableSetOf<String>()
            val revisions = JSONArray()
            for (mod in mods.asReversed()) {
                val filesInMod = mod.installKeys()
                if (filesInMod.none { it in used }) revisions.put(revision(mod))
                used.addAll(filesInMod)
            }
            val receipt = JSONObject().put("path", file.path).put("size", file.size)
                .put("digest", file.digest).put("mods", revisions)
            editor.putString(target, receipt.toString())
        }
        editor.apply()
        if (accepted.isNotEmpty()) InstalledTargets(app, quality).record(accepted)
    }

    // Rebuild a missing receipt only after a complete asset-level comparison.
    internal fun recovered(proof: Proof, matches: List<ModInfo>) {
        require(matches.isNotEmpty() && matches.map { it.uri } == proof.mods)
        val receipt = JSONObject().put("path", checkedBundlePath(proof.path)).put("size", proof.bytes)
            .put("digest", proof.digest).put("mods", JSONArray(matches.map(::revision)))
        prefs.edit().putString(proof.target, receipt.toString()).apply()
        InstalledTargets(app, quality).remember(proof.target, matches)
    }

    fun clear(targets: Collection<String>) {
        val edit = prefs.edit()
        for (target in targets) edit.remove(target)
        edit.apply()
    }

    internal data class Proof(val path: String, val bytes: Long, val digest: String, val mods: List<Uri>) {
        val target get() = path.substringBefore('/')
    }

    fun proofs(mods: List<ModInfo>): List<Proof> {
        val wanted = mods.filter { it.ready }.associate { revision(it) to it.uri }
        if (wanted.isEmpty()) return emptyList()
        return prefs.all.mapNotNull { (target, value) ->
            runCatching {
                val record = JSONObject(value as String)
                val path = checkedBundlePath(record.getString("path"))
                require(path.substringBefore('/') == target)
                val entries = record.getJSONArray("mods")
                val ids = (0 until entries.length()).mapNotNull { wanted[entries.getString(it)] }
                if (ids.isEmpty()) return@runCatching null
                Proof(path, record.getLong("size"), record.getString("digest"), ids)
            }.getOrNull()
        }
    }

    /** Always recheck the version and bytes after reopening Studio or rescanning. No writes. */
    suspend fun recheck(mods: List<ModInfo>): Map<Uri, String> = withContext(Dispatchers.IO) {
        val saved = proofs(mods)
        if (saved.isEmpty()) return@withContext emptyMap()
        val index = originalIndex(app.filesDir, quality, saved.mapTo(mutableSetOf()) { it.target })
        val task = currentCoroutineContext().job
        TransferClient.connected(app, { emptyMap() }) { worker ->
            validate(saved, index, worker) { task.isActive }
        }
    }

    internal fun validate(saved: List<Proof>, index: Map<String, OriginalFile>, worker: ITransferWorker,
                          active: () -> Boolean = { true }): Map<Uri, String> {
        if (worker.checkAccess() != "") return emptyMap()
        val result = mutableMapOf<Uri, String>()
        for (receipt in saved) {
            if (!active()) break
            if (index[receipt.target]?.path != receipt.path) continue
            when (worker.inspect(receipt.path, receipt.bytes, receipt.digest)) {
                "same" -> receipt.mods.forEach { result[it] = receipt.target }
                "different", "different:editable", "different:locked", "missing" -> Unit
                else -> break
            }
        }
        return result
    }
}
