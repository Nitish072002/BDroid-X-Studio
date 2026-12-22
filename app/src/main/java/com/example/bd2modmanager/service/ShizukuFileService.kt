package com.example.bd2modmanager.service

import android.content.Context
import com.example.bd2modmanager.IExportReader
import com.example.bd2modmanager.IFileService
import com.example.bd2modmanager.ICacheSink
import com.example.bd2modmanager.utils.BatchOutput
import java.io.File

@Suppress("UNUSED_PARAMETER")
class ShizukuFileService(context: Context? = null) : IFileService.Stub() {
    private val writer = GameBundleWriter(File(BatchOutput.CACHE), ExistingBundleUpdate(
        File("/storage/emulated/0/Download/BDroidStudio/Recovery")
    ))

    override fun checkAccess() = writer.checkAccess()

    override fun inspect(relativePath: String, expectedBytes: Long, expectedDigest: String) =
        writer.inspect(relativePath, expectedBytes, expectedDigest)

    override fun snapshot(path: String, previous: String, sink: ICacheSink) =
        writer.snapshot(path, previous) { sink.receive(it) }

    override fun copyBundle(reader: IExportReader, relativePath: String,
                            expectedBytes: Long, expectedDigest: String): String {
        return try {
            BlockInput(reader, expectedBytes).use { input ->
                writer.write(input, relativePath, expectedBytes, expectedDigest)
            }
        } catch (e: Exception) {
            "The export stream stopped. " + (e.message ?: e.javaClass.simpleName)
        }
    }

    override fun destroy() {
        // Only the remote Shizuku user service owns this lifecycle. Never exit an app UID.
        val uid = android.os.Process.myUid()
        if (uid == 2000 || uid == 0) android.os.Process.killProcess(android.os.Process.myPid())
    }
}
