package com.example.bd2modmanager.service

import android.content.Context
import android.net.Uri
import com.example.bd2modmanager.ITransferWorker
import kotlinx.coroutines.*
import java.io.File

/** One worker binding per batch, one original at a time. Never send a list through Binder. */
internal class SelectionRestorer(
    private val plan: RestoreSelection,
    private val stop: () -> Boolean,
    private val progress: (SelectionRestoreState.Active) -> Unit
) {
    private var counts = RestoreCounts()
    private var current = ""
    private var writing = false
    private var lastUpdate = 0L

    private fun show(phase: String) {
        progress(SelectionRestoreState.Active(plan, counts, phase, current))
    }

    private fun interrupted(reason: String) = SelectionRestoreState.Done(plan, counts,
        (if (current.isBlank()) "" else current + "\n") + reason.take(420))

    suspend fun run(context: Context): SelectionRestoreState.Done = withContext(Dispatchers.IO) {
        val log = TransferRecord(context)
        fun note(message: String) { runCatching { log.note(false, "Restore selected", message) } }
        note("Starting ${plan.groups.size} selected groups")
        val result = try {
            val task = currentCoroutineContext().job
            show("Reading the ${plan.quality} catalog…")
            val index = originalIndex(context.filesDir, plan)
            TransferClient.connected(context, ::interrupted) { worker ->
                OriginalFiles(context, plan.quality).use { originals ->
                    execute(worker, index, originals::load, originals::release, { task.isActive }, ::note)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            interrupted(e.message ?: "Unable to prepare this restore. Refresh the catalog and try again.")
        } catch (_: LinkageError) {
            interrupted("The original file downloader is unavailable.")
        }
        note(result.counts.summary() + " · ${result.remaining} pending" +
            if (result.issue != null) " · Interrupted" else if (result.stopped) " · Stopped" else "")
        result
    }

    internal fun execute(
        worker: ITransferWorker,
        index: Map<String, OriginalFile>,
        load: (OriginalFile, (String) -> Unit) -> File,
        release: () -> Unit = {},
        active: () -> Boolean = { true },
        note: (String) -> Unit = {}
    ): SelectionRestoreState.Done {
        var preparationErrors = 0
        fun stopping() = stop() || !active()
        fun stopped() = SelectionRestoreState.Done(plan, counts, stopped = true)
        fun failed(message: String) {
            counts = counts.copy(failures = counts.failures + (current + " · " + message.take(160)))
        }
        fun missing() { counts = counts.copy(missing = counts.missing + 1) }
        fun verified(group: RestoreGroup, changed: Boolean) {
            counts = counts.copy(
                restored = counts.restored + if (changed) 1 else 0,
                original = counts.original + if (changed) 0 else 1,
                verified = counts.verified + group.mods.map { it.uri }
            )
        }
        try {
            if (stopping()) return stopped()
            val access = worker.checkAccess() ?: return interrupted("No reply from Shizuku.")
            if (access.isNotEmpty()) return interrupted(access)
            for ((i, group) in plan.groups.withIndex()) {
                if (stopping()) return stopped()
                current = group.label
                show("Checking game file")
                val entry = index[group.target]
                if (entry == null || entry.path.substringBefore('/') != group.target ||
                    runCatching { checkedBundlePath(entry.path) }.isFailure) {
                    failed("No matching game file in the catalog. Refresh it in Tools.")
                    continue
                }
                // Ask for presence before spending data on a bundle the game never cached.
                when (val status = worker.inspect(entry.path, 0L, "")) {
                    "missing" -> { missing(); continue }
                    "present" -> Unit
                    else -> return interrupted(status ?: "No reply for the game file check.")
                }
                try {
                    show("Preparing original")
                    val original: File
                    val digest: String
                    val size: Long
                    try {
                        original = load(entry) { message ->
                            val now = System.nanoTime()
                            if (now - lastUpdate > 250_000_000L) {
                                show(message.take(96))
                                lastUpdate = now
                            }
                        }
                        if (stopping()) return stopped()
                        entry.problem(original)?.let { error(it) }
                        size = original.length()
                        digest = original.bundleDigest()
                        preparationErrors = 0
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed(e.message ?: "Could not prepare the original.")
                        preparationErrors++
                        if (preparationErrors >= 3 && i < plan.groups.lastIndex) {
                            return SelectionRestoreState.Done(plan, counts,
                                "Stopped after three consecutive preparation failures to avoid more downloads.")
                        }
                        continue
                    }
                    if (stopping()) return stopped()
                    show("Comparing with original")
                    when (val status = worker.inspect(entry.path, size, digest)) {
                        "missing" -> { missing(); continue }
                        "same" -> { verified(group, false); continue }
                        "different", "different:editable", "different:locked" -> Unit
                        else -> return interrupted(status ?: "No comparison result.")
                    }
                    if (stopping()) return stopped()
                    show("Restoring game file")
                    note("Restoring game file ${i + 1} of ${plan.groups.size}")
                    // Finish and verify an in-flight write before honoring Stop.
                    writing = true
                    val reply = worker.writeExport(Uri.fromFile(original).toString(), entry.path, size, digest)
                        ?: return interrupted("Copy result unknown. Check this group before retrying.")
                    if (reply.isNotEmpty()) return interrupted(reply.removePrefix(CHECK_REQUIRED))
                    show("Verifying restored file")
                    if (worker.inspect(entry.path, size, digest) != "same")
                        return interrupted("Could not verify this group. Check it before retrying.")
                    writing = false
                    verified(group, true)
                } finally {
                    release()
                }
            }
            return SelectionRestoreState.Done(plan, counts)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return interrupted(if (writing) "Copy result unknown. Check this group before retrying."
                else "The transfer stopped. " + (e.message ?: e.javaClass.simpleName))
        }
    }
}
