package com.example.bd2modmanager.utils

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.example.bd2modmanager.data.model.ModInfo
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Materialize just one selected PC skin in a private working directory.
 * Neither a .modfile nor a ZIP path can choose a destination outside staging. */
internal object PcSkinFiles {
    private val asset = Regex("""(?i).+\.(?:skel(?:\.bytes|\.txt)?|atlas(?:\.txt)?|png|json)$""")
    private fun relative(value: String): Boolean = value.isNotBlank() && ':' !in value && '\\' !in value &&
        value.none { it.isISOControl() } && value.split('/').none { it.isEmpty() || it == "." || it == ".." }

    fun stage(context: Context, mod: ModInfo, destination: File) {
        val files = mod.pcFiles
        require(files.isNotEmpty())
        require(files.values.map { it.lowercase() }.distinct().size == files.size) { "Duplicate PC asset names." }
        for ((source, name) in files) {
            require(relative(source) && relative(name) && '/' !in name && asset.matches(name) &&
                asset.matches(source.substringAfterLast('/')) && !ModEntryUtils.shouldIgnoreModEntry(source)) {
                "Unexpected PC skin asset. Rescan the folder."
            }
        }
        materialize(context, mod, destination, files, null)
    }

    // Resolve ordinary nested Android folders with the same SAF document IDs used by
    // the catalog scan. Never walk the user's entire tree or trust a ZIP path.
    fun forInspection(context: Context, mod: ModInfo, destination: File, active: () -> Boolean) {
        val mapped = mod.pcFiles.isNotEmpty()
        val files = if (mapped) mod.pcFiles else mod.assetNames
            .map { it.replace('\\', '/') }.filterNot(ModEntryUtils::shouldIgnoreModEntry).associateWith { it }
        require(files.isNotEmpty() && files.size <= 1024)
        for ((source, name) in files) {
            require(relative(source) && relative(name) && !ModEntryUtils.shouldIgnoreModEntry(source))
            if (mapped) require('/' !in name && asset.matches(name) && asset.matches(source.substringAfterLast('/')))
        }
        require(files.values.map { it.lowercase() }.distinct().size == files.size)
        materialize(context, mod, destination, files, active)
    }

    private fun materialize(context: Context, mod: ModInfo, destination: File, files: Map<String, String>,
                            scanning: (() -> Boolean)?) {
        val resolver = context.contentResolver
        var remaining = 256L * 1024 * 1024
        val seen = mutableSetOf<String>()
        fun write(path: String, stream: InputStream) {
            val name = files.getValue(path)
            require(seen.add(path)) { "Duplicate ZIP entry for $name." }
            val output = requireNotNull(ModEntryUtils.resolveZipEntrySafely(destination, name))
            if (scanning != null) output.parentFile?.mkdirs()
            output.outputStream().use { out ->
                if (scanning == null) stream.copyTo(out, 64 * 1024) else {
                    val block = ByteArray(64 * 1024)
                    while (true) {
                        if (!scanning()) throw kotlinx.coroutines.CancellationException("Scan stopped")
                        val size = stream.read(block)
                        if (size < 0) break
                        remaining -= size
                        check(size > 0 && remaining >= 0)
                        out.write(block, 0, size)
                    }
                }
            }
            check(output.length() > 0) { "Empty skin file — $name" }
        }
        if (!destination.isDirectory) check(destination.mkdirs())
        if (mod.isDirectory) {
            fun collect(parent: Uri, prefix: String, depth: Int) {
                if (depth > 5) return
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(mod.sourceUri,
                    DocumentsContract.getDocumentId(parent))
                val columns = arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID, Document.COLUMN_MIME_TYPE)
                resolver.query(children, columns, null, null, null)?.use { cursor ->
                    val nameCol = cursor.getColumnIndexOrThrow(columns[0])
                    val idCol = cursor.getColumnIndexOrThrow(columns[1])
                    val typeCol = cursor.getColumnIndexOrThrow(columns[2])
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameCol) ?: continue
                        if ('/' in name || !relative(name)) continue
                        val path = prefix + name
                        val child = DocumentsContract.buildDocumentUriUsingTree(mod.sourceUri, cursor.getString(idCol))
                        if (cursor.getString(typeCol) == Document.MIME_TYPE_DIR) {
                            if (files.keys.any { it.startsWith("$path/") }) collect(child, "$path/", depth + 1)
                        } else if (path in files) {
                            resolver.openInputStream(child)?.use { write(path, it) }
                        }
                    }
                }
            }
            collect(mod.sourceUri, "", 0)
        } else {
            val input = resolver.openInputStream(mod.sourceUri) ?: error("Can't open the PC mod ZIP.")
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    if (scanning != null && !scanning()) throw kotlinx.coroutines.CancellationException("Scan stopped")
                    val next = zip.nextEntry ?: break
                    val path = next.name.replace('\\', '/')
                    if (!next.isDirectory && path in files) write(path, zip)
                }
            }
        }
        check(seen == files.keys) { "PC skin files changed. Rescan the folder. Missing " +
            (files.keys - seen).take(3).joinToString() }
        if (mod.pcFiles.isEmpty()) return
        val textures = files.filterValues { it.endsWith(".png", true) }
        for (name in files.values.filter { it.endsWith(".atlas", true) || it.endsWith(".atlas.txt", true) }) {
            val atlas = File(destination, name)
            require(atlas.length() <= 16L * 1024 * 1024) { "Unexpectedly large Spine atlas." }
            val pages = textures.entries.associate { it.key.substringAfterLast('/').lowercase() to it.value }
            val lines = atlas.readText().removePrefix("\uFEFF").lines()
            val adjusted = lines.mapIndexed { i, line ->
                val file = line.trim().replace('\\', '/').substringAfterLast('/').lowercase()
                val header = i == 0 || lines[i - 1].isBlank() ||
                    lines.getOrNull(i + 1)?.trimStart()?.substringBefore(':') in setOf("size", "format", "filter", "pma")
                if (header && file.endsWith(".png")) {
                    pages[file] ?: pages.values.singleOrNull { it.equals(file, true) }
                        ?: error("Missing PC atlas page — $file. Include the matching PNG files.")
                } else line
            }
            atlas.writeText(adjusted.joinToString("\n"))
        }
    }
}
