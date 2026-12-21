package com.example.bd2modmanager.utils

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.bd2modmanager.BuildConfig
import com.example.bd2modmanager.service.bundleDigest
import com.example.bd2modmanager.service.checkedBundlePath
import java.io.File
import java.util.UUID

internal data class ExportedBundle(val uri: Uri, val path: String, val size: Long, val digest: String,
                                   val displayName: String)

/** Each job retains exactly the files returned by the storage provider for this operation. */
class BatchOutput {
    val folder = "BDroidStudio/" + System.currentTimeMillis() + "-" +
        UUID.randomUUID().toString().take(8) + "/Shared"
    val relative = if (Build.VERSION.SDK_INT >= 29) "Download/" + folder
                   else "Android/data/" + BuildConfig.APPLICATION_ID + "/files/Download/" + folder
    val source get() = "/storage/emulated/0/" + relative
    private val entries = linkedMapOf<String, ExportedBundle>()

    internal fun record(context: Context, uri: Uri, path: String, original: File) {
        val name = if (uri.scheme == "file") uri.lastPathSegment else runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        val entry = ExportedBundle(uri, checkedBundlePath(path), original.length(),
            original.bundleDigest(), name ?: "__data")
        require(entry.size > 0) { "Empty bundle. Export it again." }
        synchronized(entries) { entries[path] = entry }
    }

    internal fun snapshot() = synchronized(entries) { entries.values.sortedBy { it.path } }

    // Only emit commands for known exports and safe provider-generated names.
    // Use a temporary file and verify each copy before replacing a game file.
    val command: String get() {
        val files = snapshot()
        if (files.isEmpty()) return ""
        val acceptedName = Regex("""__data(?: \([0-9]+\))?(?:\.[a-zA-Z0-9_-]+)?""")
        if (files.any { !it.displayName.matches(acceptedName) }) return ""
        val steps = files.map { file ->
            val parent = file.path.substringBeforeLast('/')
            val src = source + "/" + parent + "/" + file.displayName
            val dest = CACHE + "Shared/" + parent
            "test -s '$src' && mkdir -p '$dest' && test ! -d '$dest/__data' && " +
                "tmp=\$(mktemp '$dest/bdroid-XXXXXX') && { cp '$src' \"\$tmp\" && " +
                "test \"\$(sha256sum \"\$tmp\" | cut -d' ' -f1)\" = '" + file.digest + "' && " +
                "mv -f \"\$tmp\" '$dest/__data' || { rm -f \"\$tmp\"; false; }; }"
        }
        return "( test -d '$CACHE' && " + steps.joinToString(" && ") +
            " && echo 'Batch copied' ) || echo 'Copy stopped. Check the batch and game folder.'"
    }

    companion object {
        const val CACHE = "/storage/emulated/0/Android/data/com.neowizgames.game.browndust2/files/UnityCache/"
    }
}
