package com.example.bd2modmanager.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import com.example.bd2modmanager.ITransferWorker
import com.example.bd2modmanager.data.model.MoveState
import com.example.bd2modmanager.utils.BatchOutput
import com.example.bd2modmanager.utils.ExportedBundle
import kotlinx.coroutines.*

internal object TransferClient {
    internal suspend fun <T> connected(
        context: Context, unavailable: (String) -> T, block: (ITransferWorker) -> T
    ): T {
        val waiting = CompletableDeferred<ITransferWorker?>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                waiting.complete(ITransferWorker.Stub.asInterface(binder))
            }
            override fun onServiceDisconnected(name: ComponentName?) { waiting.complete(null) }
            override fun onBindingDied(name: ComponentName?) { waiting.complete(null) }
            override fun onNullBinding(name: ComponentName?) { waiting.complete(null) }
        }
        val bound = context.bindService(Intent(context, TransferWorker::class.java), connection, Context.BIND_AUTO_CREATE)
        if (!bound) return unavailable("Android could not start the transfer worker.")
        try {
            val worker = withTimeoutOrNull(12000) { waiting.await() }
                ?: return unavailable("The transfer worker did not connect. No copy was started.")
            currentCoroutineContext().ensureActive()
            return block(worker)
        } finally {
            runCatching { context.unbindService(connection) }
        }
    }

    suspend fun run(context: Context, batch: BatchOutput?, restore: Boolean, checkOnly: Boolean,
                    verified: (ExportedBundle) -> Unit = {}): MoveState =
        withContext(Dispatchers.IO) {
            val log = TransferRecord(context)
            val action = when {
                batch == null -> "Transfer check"
                checkOnly -> if (restore) "Compare original" else "Check mod files"
                restore -> "Restore"
                else -> "Apply"
            }
            val label = if (batch == null) action else action + " · " +
                batch.folder.substringBeforeLast('/').substringAfterLast('/')
            fun note(stage: String) { runCatching { log.note(checkOnly, label, stage) } }
            note("Starting the transfer worker")
            val result = try {
                connected(context, { MoveState.Failed(it) }) { worker ->
                    exchange(worker, batch?.snapshot(), checkOnly, restore, verified, ::note)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MoveState.Failed("Could not connect to the transfer worker. " + (e.message ?: e.javaClass.simpleName))
            } catch (e: LinkageError) {
                MoveState.Failed("Worker unavailable. " + e.javaClass.simpleName)
            }
            note(when (result) {
                is MoveState.Failed -> result.error
                is MoveState.Checked -> result.message
                is MoveState.Success -> result.message
                else -> "No result received"
            })
            result
        }

    /** All writes are explicit. A lost reply is never retried automatically. */
    internal fun exchange(worker: ITransferWorker, files: List<ExportedBundle>?, checkOnly: Boolean,
                          restore: Boolean = true, verified: (ExportedBundle) -> Unit = {}, note: (String) -> Unit): MoveState {
        var stage = "Opening the game cache"
        var completed = 0
        var activeWrite = false
        var copied = 0
        fun record(s: String) {
            stage = s
            note(s)
        }
        fun fail(message: String): MoveState.Failed {
            val progress = if (files != null && !checkOnly) "$completed of ${files.size} verified. " else ""
            return MoveState.Failed(progress + stage + ". " + message.removePrefix(CHECK_REQUIRED),
                checkBeforeRetry = message.startsWith(CHECK_REQUIRED))
        }
        return try {
            record("Checking Shizuku and game folder access")
            val access = worker.checkAccess()
            if (!access.isNullOrEmpty()) return fail(access)
            if (access == null) return fail("No reply from Shizuku.")
            if (files == null) return MoveState.Checked(true, "Shizuku can read the game folder. To check a specific file, tap Check game files after repacking or Check original after preparing a restore.")
            if (files.isEmpty()) return fail("No completed exports. Prepare a fresh export.")
            val status = mutableListOf<String>()
            for ((index, item) in files.withIndex()) {
                record("Checking file ${index + 1} of ${files.size}")
                val result = worker.inspect(item.path, item.size, item.digest)
                if (result == "same") verified(item)
                when (result) {
                    "same", "different", "different:editable", "different:locked", "missing" -> status.add(result)
                    else -> return fail(result ?: "No comparison result.")
                }
            }
            if (checkOnly) return comparison(status, restore)
            for ((index, item) in files.withIndex()) {
                if (status[index] == "same") { completed++; continue }
                record("Copying file ${index + 1} of ${files.size}")
                activeWrite = true
                val response = worker.writeExport(item.uri.toString(), item.path, item.size, item.digest)
                if (response == null || response.isNotEmpty()) return fail(response ?: "Copy result unknown. Check before retrying.")
                record("Verifying file ${index + 1} of ${files.size}")
                if (worker.inspect(item.path, item.size, item.digest) != "same")
                    return fail("Could not confirm the saved file. Check before retrying.")
                activeWrite = false
                verified(item)
                completed++
                copied++
            }
            MoveState.Success(when {
                copied == 0 -> "All files already matched. Nothing was rewritten."
                files.size == 1 -> "1 file copied and verified."
                else -> "$completed files verified, $copied copied."
            })
        } catch (e: RemoteException) {
            fail("The transfer process stopped. " + if (activeWrite) "The last result is unknown. Check before retrying." else "No further files were copied.")
        } catch (e: Exception) {
            fail((e.message ?: e.javaClass.simpleName).take(300))
        }
    }

    private fun comparison(status: List<String>, restore: Boolean): MoveState.Checked {
        val same = status.count { it == "same" }
        if (same == status.size) return MoveState.Checked(true,
            if (restore) "The game file already matches the original. No copy is needed."
            else "All game files already match this export. No copy is needed.")
        val missing = status.count { it == "missing" }
        val editable = status.count { it == "different:editable" }
        val locked = status.count { it == "different:locked" }
        val unknown = status.count { it == "different" }
        val summary = buildList {
            if (status.size == 1) {
                add(when {
                    missing > 0 -> "No cached file was found at this quality and version."
                    restore -> "The game file differs from the original."
                    else -> "The game file differs from this export."
                })
                if (editable > 0) add("Android allowed opening it for editing.")
                if (locked > 0) add("Android denied editing the existing file.")
                if (unknown > 0) add("Could not confirm edit access.")
            } else {
                add("$same of ${status.size} match. $editable open for editing, $locked denied, $missing missing, $unknown uncertain.")
            }
            if (missing > 0) add("Check texture quality and load the costume in the game before trying again.")
            add("No files were changed.")
        }
        return MoveState.Checked(false, summary.joinToString(" "))
    }
}
