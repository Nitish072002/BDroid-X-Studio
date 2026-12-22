package com.example.bd2modmanager.service

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.DigestInputStream
import java.security.MessageDigest

internal fun ByteArray.hexDigest(): String = joinToString("") { "%02x".format(it.toInt() and 255) }

internal fun File.bundleDigest(): String {
    val md = MessageDigest.getInstance("SHA-256")
    inputStream().buffered().use { input ->
        val block = ByteArray(128 * 1024)
        while (true) {
            val size = input.read(block)
            if (size == -1) break
            md.update(block, 0, size)
        }
    }
    return md.digest().hexDigest()
}

internal fun checkedBundlePath(path: String): String {
    val parts = path.split('/')
    val segment = Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,239}")
    require(parts.size in 2..3 && parts.last() == "__data" &&
        parts.dropLast(1).all { it.matches(segment) }) { "Unsupported game bundle path. Refresh the catalog and export again." }
    return path
}

internal fun Exception.accessDenied(): Boolean {
    val detail = message.orEmpty()
    return this is java.nio.file.AccessDeniedException || this is SecurityException ||
        "EACCES" in detail || "EPERM" in detail || "EROFS" in detail ||
        detail.contains("permission denied", true) || detail.contains("read-only", true)
}

internal fun Exception.shortReason(): String = when {
    accessDenied() -> "Android denied access"
    message.orEmpty().contains("ENOSPC") || message.orEmpty().contains("no space", true) -> "storage full"
    else -> (message?.takeIf { !it.contains('/') } ?: javaClass.simpleName).take(112)
}

internal const val SCAN_BLOCK = 128 * 1024
internal const val MAX_SCAN_BYTES = 256L * 1024 * 1024
internal const val CHECK_REQUIRED = "CHECK_REQUIRED|"

internal fun missingCacheMessage() = CHECK_REQUIRED +
    "The game folder blocked a new file. No existing file was available to edit. " +
        "Check texture quality, load this costume in the game, then close the game and check again."

/** Only the authorized service supplies the two fixed storage roots. */
internal class GameBundleWriter(
    private val cache: File,
    private val existing: ExistingBundleUpdate? = null,
    private val createStage: (File) -> File = { Files.createTempFile(it.toPath(), "bdroid-", ".tmp").toFile() },
    private val replace: (File, File) -> Unit = { staged, target ->
        Files.move(staged.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }
) {
    fun checkAccess(): String = when {
        !cache.isDirectory -> "Cannot open UnityCache. Start BrownDust II in the main phone profile, let its download finish, then close the game. Android may also restrict this folder."
        !cache.canRead() -> "Android denied read access to UnityCache."
        else -> ""
    }

    // Restricted to the same catalog targets as transfers. This path never opens
    // a file for update, including when the previous digest no longer matches.
    fun snapshot(path: String, previous: String, receive: (ByteArray) -> Boolean): String {
        return try {
            checkedBundlePath(path)
            val root = cache.canonicalFile
            check(cache.absoluteFile == root && checkAccess().isEmpty())
            val file = File(root, "Shared/" + path)
            val location = file.toPath()
            check(file.canonicalFile == file && !Files.isSymbolicLink(location))
            fun stat() = Files.readAttributes(location, java.nio.file.attribute.BasicFileAttributes::class.java,
                java.nio.file.LinkOption.NOFOLLOW_LINKS)
            val before = stat()
            if (!before.isRegularFile || !file.canRead()) return "blocked"
            fun unchanged(): Boolean {
                val after = stat()
                return before.size() == after.size() && before.lastModifiedTime() == after.lastModifiedTime() &&
                    before.fileKey() == after.fileKey() && after.isRegularFile && file.canonicalFile == file
            }
            val size = before.size()
            if (previous.startsWith("$size:") && previous == "$size:" + file.bundleDigest() && unchanged())
                return "same"
            if (size !in 1L..MAX_SCAN_BYTES) return "unsupported"
            val md = MessageDigest.getInstance("SHA-256")
            var total = 0L
            Files.newInputStream(location, java.nio.file.LinkOption.NOFOLLOW_LINKS).use { input ->
                val buffer = ByteArray(SCAN_BLOCK)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (count == 0 || total > size) return "changed"
                    md.update(buffer, 0, count)
                    if (!receive(if (count == buffer.size) buffer else buffer.copyOf(count))) return "cancelled"
                }
            }
            if (total != size || !unchanged()) "changed" else "$size:" + md.digest().hexDigest()
        } catch (_: java.nio.file.NoSuchFileException) {
            "missing"
        } catch (e: Exception) {
            "blocked"
        }
    }

    /** A differing file is opened without creating, writing or truncating it. */
    private fun accessToExisting(dest: File): String = try {
        openForUpdate(dest).use { "different:editable" }
    } catch (e: Exception) {
        if (e.accessDenied()) "different:locked" else "different"
    }

    fun inspect(path: String, bytes: Long, digest: String): String {
        return try {
            checkedBundlePath(path)
            val error = checkAccess()
            if (error.isNotEmpty()) return error
            check(cache.canonicalFile == cache.absoluteFile) { "Unexpected cache link." }
            val dest = File(cache.canonicalFile, "Shared/" + path)
            if (dest.canonicalFile != dest || Files.isSymbolicLink(dest.toPath()))
                return "Unexpected link at the game file."
            // exists() also returns false on EACCES. Only ENOENT means missing.
            val meta = Files.readAttributes(dest.toPath(), java.nio.file.attribute.BasicFileAttributes::class.java,
                java.nio.file.LinkOption.NOFOLLOW_LINKS)
            when {
                !meta.isRegularFile || !dest.canRead() -> "Android denied access to the game file."
                // Bulk restore can check for a cached target without downloading its original.
                bytes == 0L && digest.isEmpty() -> "present"
                meta.size() == bytes && dest.bundleDigest() == digest -> "same"
                else -> accessToExisting(dest)
            }
        } catch (_: java.nio.file.NoSuchFileException) {
            "missing"
        } catch (e: Exception) {
            "Could not check game file. " + e.shortReason()
        }
    }


    @Suppress("UNUSED_VALUE") // step is read when an Android storage call throws.
    fun write(input: InputStream, path: String, bytes: Long, digest: String): String {
        var step = "Check export"

        try {
            checkedBundlePath(path)
            require(bytes > 0 && digest.matches(Regex("[a-f0-9]{64}"))) { "Missing export information." }
            step = "Open game cache"
            if (!cache.isDirectory) return "Cannot access BrownDust II's UnityCache. Open the game in the main Android profile, let it finish downloading, then close it and retry. If it already exists, Android may be blocking access."
            val root = cache.canonicalFile
            check(cache.absoluteFile == root) { "Unexpected cache link." }
            val dir = File(root, "Shared/" + path.substringBeforeLast('/'))
            check(dir.canonicalFile == dir) { "Unexpected directory link." }
            step = "Create game folder"
            if (!dir.isDirectory) Files.createDirectories(dir.toPath())
            check(dir.canonicalFile == dir) { "Unexpected directory link." }
            val target = File(dir, "__data")
            check(!Files.isSymbolicLink(target.toPath()) && (!target.exists() || target.isFile)) { "Unexpected destination." }
            step = "Create temporary game file"
            val staged = try {
                createStage(dir)
            } catch (e: Exception) {
                if (!e.accessDenied() || existing == null) throw e
                if (Files.notExists(target.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
                    return missingCacheMessage()
                // The export stream hasn't been consumed. This path requires a verified
                // backup and an existing writable __data file, never a new game file.
                return existing.update(target, path, input, bytes, digest)
            }
            try {
                step = "Copy exported data"
                val sha = MessageDigest.getInstance("SHA-256")
                val count = staged.outputStream().use { out ->
                    DigestInputStream(input, sha).copyTo(out, 128 * 1024)
                }
                check(count == bytes && staged.length() == bytes && sha.digest().hexDigest() == digest) {
                    "The export changed or is incomplete. Export it again."
                }
                step = "Verify temporary game file"
                check(staged.bundleDigest() == digest) { "The copy did not match. Check free space and retry." }
                step = "Replace game file"
                try {
                    replace(staged, target)
                } catch (e: Exception) {
                    if (existing == null || !(e.accessDenied() ||
                            e is java.nio.file.AtomicMoveNotSupportedException)) throw e
                    // A replacement may have gone through despite an error. Never repeat
                    // a write if we cannot verify both the staged file and destination.
                    if (!staged.isFile || staged.bundleDigest() != digest)
                        return "Replacement result unknown. Check the file before retrying."
                    if (Files.notExists(target.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
                        return missingCacheMessage()
                    return staged.inputStream().use { existing.update(target, path, it, bytes, digest) }
                }
            } finally {
                if (staged.exists()) runCatching { staged.delete() }
            }
            return ""
        } catch (e: Exception) {
            if (step == "Create game folder" && e.accessDenied()) return missingCacheMessage()
            return "$step failed. " + e.shortReason()
        }
    }
}
