package com.example.bd2modmanager.service

import android.content.Context
import android.util.JsonReader
import com.chaquo.python.Python
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.FileVisitResult
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID

internal data class OriginalFile(val path: String, val size: Long) {
    fun accepts(file: File) = problem(file) == null

    /** UnityFS records the byte length of the actual container. Compare it with the
     * bytes on disk, independently of the catalog's download size. The target
     * and version are checked separately, before any file is passed to Shizuku. */
    fun problem(file: File): String? {
        if (!file.isFile || !file.canRead()) return "The original file is missing or unreadable."
        val actual = file.length()
        if (actual <= 0) return "The original file is empty."
        return try {
            DataInputStream(file.inputStream().buffered(512)).use { input ->
                val magic = ByteArray(8)
                if (actual >= magic.size) input.readFully(magic)
                if (!magic.contentEquals(UNITY_FS)) {
                    // A non-UnityFS file cannot override a missing or different catalog size.
                    return if (size > 0 && actual == size) null
                        else "Unrecognized original. Received $actual bytes, catalog lists $size."
                }
                val format = input.readInt()
                if (format < 6) return "Unsupported UnityFS format $format."
                val headerSize = 12L + input.versionBytes() + input.versionBytes() + 20L
                val declared = input.readLong()
                val packed = input.readInt().toLong() and 0xffffffffL
                val unpacked = input.readInt().toLong() and 0xffffffffL
                input.readInt() // block and alignment flags
                val start = if (format >= 7) (headerSize + 15) / 16 * 16 else headerSize
                when {
                    declared != actual -> "Incomplete or changed UnityFS file. Expected $declared bytes, received $actual."
                    packed <= 0 || unpacked <= 0 || packed > actual - start ->
                        "Invalid UnityFS block information. The original was skipped."
                    else -> null
                }
            }
        } catch (_: IOException) {
            "Could not read the complete UnityFS header ($actual bytes)."
        }
    }

    // Same big-endian header layout as the bundled UnityPy BundleFile.read_fs.
    private fun DataInputStream.versionBytes(): Int {
        for (n in 1..128) if (readUnsignedByte() == 0) return n
        throw IOException("Invalid version string")
    }

    private companion object {
        val UNITY_FS = "UnityFS\u0000".toByteArray(Charsets.US_ASCII)
    }
}

/** The resolver stores the HD catalog for both HD and FHD. Stream just the selected records. */
internal fun originalIndex(root: File, plan: RestoreSelection): Map<String, OriginalFile> {
    return originalIndex(root, plan.quality, plan.groups.mapTo(mutableSetOf()) { it.target })
}

internal fun originalIndex(root: File, quality: String, wanted: Set<String>): Map<String, OriginalFile> {
    val family = if (quality == "SD") "sd" else "hd"
    val catalog = File(root, "catalog_index_${family}.json")
    check(catalog.isFile) { "No catalog for this quality. Refresh the game catalog in Tools." }
    val result = mutableMapOf<String, OriginalFile>()
    JsonReader(catalog.bufferedReader()).use { reader ->
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() != "bundles") {
                reader.skipValue()
                continue
            }
            reader.beginObject()
            while (reader.hasNext()) {
                val name = reader.nextName()
                if (name !in wanted) {
                    reader.skipValue()
                    continue
                }
                var version = ""
                var size = 0L
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "hash" -> version = reader.nextString()
                        "size" -> size = reader.nextLong()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if ('/' in name || '/' in version) continue
                val relative = if (version.isBlank()) "$name/__data" else "$name/$version/__data"
                val safe = runCatching { checkedBundlePath(relative) }.getOrNull() ?: continue
                result[name] = OriginalFile(safe, size)
            }
            // All selected records have now been examined. Skip unrelated resolver tables.
            break
        }
    }
    return result
}

/** Use Studio's original cache when possible. New downloads are temporary and private. */
internal class OriginalFiles(
    context: Context, quality: String,
    private val download: (String, File, (String) -> Unit) -> Pair<Boolean, String> = { target, output, report ->
        if (!Python.isStarted()) Python.start(com.chaquo.python.android.AndroidPlatform(context))
        ModdingService.downloadBundle(target, quality, output.absolutePath, context.filesDir.absolutePath, report)
    }
) : AutoCloseable {
    // Android can expose the same private cache by more than one absolute path.
    // Resolve the OS-provided root once, then forbid links below that trusted root.
    private val root = context.cacheDir.canonicalFile
    private val cache = File(root, "bundle_cache")
    private val temporary = File(root, "restore-" + UUID.randomUUID())
    private var fresh: File? = null

    fun load(entry: OriginalFile, report: (String) -> Unit): File {
        release()
        val relative = checkedBundlePath(entry.path)
        val existing = File(cache, relative)
        if (existing.canonicalFile == existing && entry.accepts(existing)) return existing
        check((temporary.isDirectory || temporary.mkdirs()) && temporary.canonicalFile == temporary) {
            "Could not open private storage for the original."
        }
        val expected = File(temporary, relative)
        fresh = expected
        val (success, message) = download(relative.substringBefore('/'), temporary, report)
        check(success) { "Original download failed. Check your connection and game catalog." }
        check(expected.canonicalFile == expected) { "Unexpected link inside the download folder." }
        check(File(message).canonicalFile == expected) {
            "The downloader returned a different target or version. Refresh the game catalog in Tools."
        }
        entry.problem(expected)?.let { error(it) }
        return expected
    }

    fun release() {
        fresh?.let { runCatching { if (it.canonicalFile == it) it.delete() } }
        fresh = null
    }

    override fun close() {
        // Only remove our own scratch directory. Never traverse a linked child.
        runCatching {
            if (temporary.exists() && temporary.canonicalFile == temporary) {
                Files.walkFileTree(temporary.toPath(), object : SimpleFileVisitor<Path>() {
                    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                        Files.deleteIfExists(file)
                        return FileVisitResult.CONTINUE
                    }
                    override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                        Files.deleteIfExists(dir)
                        return FileVisitResult.CONTINUE
                    }
                })
            }
        }
    }
}
