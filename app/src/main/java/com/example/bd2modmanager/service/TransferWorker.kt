package com.example.bd2modmanager.service

import com.example.bd2modmanager.R
import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import com.example.bd2modmanager.IFileService
import com.example.bd2modmanager.ICacheSink
import com.example.bd2modmanager.ITransferWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.ShizukuProvider

/**
 * Private Android service in Studio's :transfer process. Only this process binds the
 * Shizuku user service. A stopped helper is reported to the UI as a failed IPC call.
 */
class TransferWorker : Service() {
    companion object {
        private var listening = false
    }
    private var startError: String? = null

    override fun onCreate() {
        super.onCreate()
        if (!listening) {
            try {
                ShizukuProvider.enableMultiProcessSupport(false)
                ShizukuProvider.requestBinderForNonProviderProcess(applicationContext)
                listening = true
            } catch (e: Exception) {
                startError = "Could not start the Shizuku connection. " + e.javaClass.simpleName
            }
        }
    }

    private fun callRemote(action: (IFileService) -> String): String {
        startError?.let { return it }
        return try {
            // The service's Binder thread can wait. Its main thread handles the connection.
            val remote = runBlocking(Dispatchers.IO) {
                val authorized = withTimeoutOrNull(3500) {
                    while (!ShizukuManager.isAvailable()) delay(100)
                    true
                }
                if (authorized == true) ShizukuManager.ensureServiceBound() else null
            } ?: return "Could not reach the Shizuku file service. Check that Shizuku is running and " + getString(R.string.app_name) + " is authorized."
            action(remote)
        } catch (e: Exception) {
            ShizukuManager.invalidate()
            "Transfer service stopped. " + (e.message ?: e.javaClass.simpleName).take(260)
        } catch (e: LinkageError) {
            "Android could not load the transfer service. " + e.javaClass.simpleName
        }
    }

    private val binder = object : ITransferWorker.Stub() {
        override fun checkAccess() = callRemote { it.checkAccess() }
        override fun inspect(path: String, byteCount: Long, digest: String) =
            callRemote { it.inspect(path, byteCount, digest) }

        override fun snapshot(path: String, previous: String, sink: ICacheSink) =
            callRemote { it.snapshot(checkedBundlePath(path), previous, sink) }

        override fun writeExport(uri: String, path: String, byteCount: Long, digest: String): String =
            callRemote { remote ->
                val saved = Uri.parse(uri)
                val input = contentResolver.openInputStream(saved)
                    ?: return@callRemote "Could not read this export. Prepare it again."
                input.buffered(64 * 1024).use {
                    remote.copyBundle(ExportReader(it), checkedBundlePath(path), byteCount, digest)
                }
            }
    }

    override fun onBind(intent: Intent): IBinder = binder
}
