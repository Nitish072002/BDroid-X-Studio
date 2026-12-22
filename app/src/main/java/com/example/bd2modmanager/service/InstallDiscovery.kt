package com.example.bd2modmanager.service

import android.content.Context
import android.net.Uri
import com.chaquo.python.Python
import com.example.bd2modmanager.ICacheSink
import com.example.bd2modmanager.ITransferWorker
import com.example.bd2modmanager.data.model.ModInfo
import com.example.bd2modmanager.data.model.ready
import com.example.bd2modmanager.utils.PcSkinFiles
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest

internal data class InstallScan(
    val running: Boolean = false, val checked: Int = 0, val total: Int = 0,
    val found: Map<Uri, String> = emptyMap(), val skipped: Int = 0, val ambiguous: Int = 0,
    val issue: String? = null
) {
    val progress get() = if (total == 0) "Checking game files…" else "Checking game files · $checked/$total"
    val detail get() = when {
        issue != null -> issue
        running -> progress
        total == 0 -> "Read game files without changing them"
        else -> listOfNotNull("${found.size} verified", if (skipped > 0) "$skipped could not be checked" else null,
            if (ambiguous > 0) "$ambiguous ambiguous" else null).joinToString(" · ")
    }
}

internal data class AssetMatches(val indices: List<Int>, val ambiguous: Boolean = false)

private class SnapshotSink(private val dest: File, private val active: () -> Boolean) : ICacheSink.Stub() {
    private var stream: OutputStream? = null
    private var closed = false
    private var count = 0L
    private val digest = MessageDigest.getInstance("SHA-256")

    @Synchronized override fun receive(bytes: ByteArray): Boolean {
        if (closed || !active() || bytes.isEmpty() || bytes.size > SCAN_BLOCK ||
            count + bytes.size > MAX_SCAN_BYTES) return false
        val out = stream ?: dest.outputStream().buffered().also { stream = it }
        out.write(bytes)
        count += bytes.size
        digest.update(bytes)
        return true
    }

    @Synchronized fun close() {
        closed = true
        stream?.close()
    }
    fun checked(stamp: String) = closed && count > 0 && count == dest.length() &&
        stamp == "$count:" + digest.digest().hexDigest()
}

/** One disposable, read-only cache snapshot at a time. No downloader or transfer writes. */
internal class InstallDiscovery(
    context: Context, private val quality: String,
    private val compare: ((File, List<ModInfo>) -> AssetMatches)? = null
) {
    private val app = context.applicationContext
    private val verified = VerifiedInstalls(app, quality)
    private val targets = InstalledTargets(app, quality)
    private val misses = app.getSharedPreferences(
        if (quality == "SD") "scan_misses_sd" else "scan_misses_hd", Context.MODE_PRIVATE)

    private companion object {
        val oneScan = Mutex()
    }

    private fun candidates(rows: List<ModInfo>, proofs: List<VerifiedInstalls.Proof>): Map<String, List<ModInfo>> {
        val groups = linkedMapOf<String, MutableList<ModInfo>>()
        val saved = proofs.flatMap { p -> p.mods.map { it to p.target } }.toMap()
        val options = rows.filter { it.ready }.map { mod ->
            mod to (listOfNotNull(saved[mod.uri], targets.known(mod)) +
                (listOf(requireNotNull(mod.targetHash)) + mod.alternativeHashes).distinct().take(3)).distinct()
        }
        // Try the last verified location or preferred Android target before alternate bundles.
        for (round in 0..4) for ((mod, paths) in options) paths.getOrNull(round)?.let {
            groups.getOrPut(it) { mutableListOf() }.add(mod)
        }
        return groups
    }

    suspend fun check(rows: List<ModInfo>, deep: Boolean, progress: (InstallScan) -> Unit): InstallScan =
        withContext(Dispatchers.IO) {
            oneScan.withLock {
                val task = currentCoroutineContext().job
                val saved = verified.proofs(rows)
                val groups = candidates(rows, saved)
                if (groups.isEmpty()) return@withLock InstallScan(issue = "No resolved mods to check.")
                val index = originalIndex(app.filesDir, quality, groups.keys)
                if (index.isEmpty()) return@withLock InstallScan(issue = "Refresh the game catalog for this quality.")
                TransferClient.connected(app, { InstallScan(issue = it) }) { worker ->
                    inspect(rows, index, worker, deep, { task.isActive }, progress)
                }
            }
        }

    internal fun inspect(
        rows: List<ModInfo>, index: Map<String, OriginalFile>, worker: ITransferWorker, deep: Boolean = false,
        active: () -> Boolean = { true }, progress: (InstallScan) -> Unit = {}
    ): InstallScan {
        val saved = verified.proofs(rows)
        val byTarget = saved.associateBy { it.target }
        val groups = candidates(rows, saved).filterKeys { it in index }
        val available = groups.values.flatten().mapTo(hashSetOf()) { it.uri }
        var skipped = rows.count { it.ready && it.uri !in available }
        var checked = 0
        var accessed = 0
        var ambiguous = 0
        val found = linkedMapOf<Uri, String>()
        fun state(busy: Boolean = false, issue: String? = null) =
            InstallScan(busy, checked, groups.size, found.toMap(), skipped, ambiguous, issue)
        fun ensureRunning() { if (!active()) throw CancellationException("Scan stopped") }
        progress(state(true))
        val error = worker.checkAccess()
        if (!error.isNullOrEmpty()) return state(issue = error)
        val scratch = File(app.cacheDir.canonicalFile, "install-inspection")
        if (scratch.isDirectory && scratch.canonicalFile == scratch) scratch.deleteRecursively()
        check(scratch.canonicalFile == scratch && scratch.mkdirs())
        try {
            for ((target, group) in groups) {
                ensureRunning()
                val mods = group.filterNot { it.uri in found }
                val location = index.getValue(target)
                val proof = byTarget[target]?.takeIf { it.path == location.path && it.mods.any { id -> id !in found } }
                val temp = File(scratch, "current")
                try {
                    if (mods.isEmpty()) continue
                    checkedBundlePath(location.path)
                    require(location.path.substringBefore('/') == target)
                    val fingerprint = scope(location.path, mods)
                    val older = if (deep) null else misses.getString(target, null)?.let {
                        if (it.startsWith("$fingerprint/")) it.substringAfter('/') else null
                    }
                    val previous = if (proof != null) "${proof.bytes}:${proof.digest}" else older.orEmpty()
                    val file = File(temp, "__data")
                    check(temp.mkdir())
                    val sink = SnapshotSink(file, active)
                    val result = try { worker.snapshot(location.path, previous, sink) } finally { sink.close() }
                    ensureRunning()
                    when (result) {
                        "same" -> {
                            check(previous.isNotEmpty())
                            accessed++
                            proof?.mods?.forEach { if (it !in found) found[it] = target }
                        }
                        "missing" -> accessed++
                        "blocked", "unsupported", "changed", "cancelled" -> skipped++
                        else -> {
                            if (result == null || !sink.checked(result)) {
                                return state(issue = "File check interrupted. Reconnect Shizuku and scan again.")
                            }
                            val matches = compare?.invoke(file, mods) ?: matchAssets(file, mods, active)
                            ensureRunning()
                            accessed++
                            if (matches.ambiguous) ambiguous++
                            val confirmed = matches.indices.distinct().map { mods[it] }
                            if (confirmed.isEmpty()) {
                                if (!matches.ambiguous) {
                                    // An external restore can invalidate the previous installation.
                                    // Stop checking a stale positive receipt before consulting this miss.
                                    if (proof != null) verified.clear(listOf(target))
                                    misses.edit().putString(target, "$fingerprint/$result").apply()
                                }
                            } else {
                                // A running game might replace a bundle during asset comparison.
                                val reject = object : ICacheSink.Stub() {
                                    override fun receive(bytes: ByteArray) = false
                                }
                                if (worker.snapshot(location.path, result, reject) != "same") {
                                    skipped++
                                    continue
                                }
                                ensureRunning()
                                val record = VerifiedInstalls.Proof(location.path, file.length(), result.substringAfter(':'),
                                    confirmed.map { it.uri })
                                verified.recovered(record, confirmed)
                                misses.edit().remove(target).apply()
                                confirmed.forEach { found[it.uri] = target }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: android.os.RemoteException) {
                    return state(issue = "Shizuku disconnected. Reconnect to finish checking.")
                } catch (_: Exception) {
                    // No claim if a file vanished, failed to parse or couldn't be read.
                    skipped++
                } finally {
                    temp.deleteRecursively()
                    checked++
                    if (active() && (checked == 1 || checked % 4 == 0 || checked == groups.size)) progress(state(true))
                }
            }
        } finally { scratch.deleteRecursively() }
        return if (accessed == 0 && skipped > 0) state(issue =
            "No targets could be checked. Check folder access, Shizuku and texture quality.")
        else state()
    }

    private fun scope(path: String, mods: List<ModInfo>): String {
        val key = path + "\n" + mods.joinToString("\n") {
            verified.revision(it) + "\n" + it.assetNames.sorted() + "\n" + it.pcFiles.toSortedMap()
        }
        return MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).hexDigest()
    }

    private fun matchAssets(file: File, mods: List<ModInfo>, active: () -> Boolean): AssetMatches {
        check(OriginalFile("snapshot", 0L).accepts(file))
        val request = JSONArray()
        for ((idx, mod) in mods.withIndex()) {
            if (!active()) throw CancellationException()
            val stage = File(file.parentFile, "mod-$idx")
            PcSkinFiles.forInspection(app, mod, stage, active)
            request.put(JSONObject().put("directory", stage.absolutePath).put("pc", mod.pcFiles.isNotEmpty()))
        }
        if (!active()) throw CancellationException()
        if (!Python.isStarted()) Python.start(com.chaquo.python.android.AndroidPlatform(app))
        val py = Python.getInstance()
        py.getModule("main_script") // Initialize the bundled UnityPy import path.
        val answer = JSONObject(py.getModule("installed_scan").callAttr("inspect_bundle",
            file.absolutePath, request.toString()).toString())
        val matched = answer.getJSONArray("matched")
        return AssetMatches((0 until matched.length()).map { matched.getInt(it) }, answer.getBoolean("ambiguous"))
    }
}
