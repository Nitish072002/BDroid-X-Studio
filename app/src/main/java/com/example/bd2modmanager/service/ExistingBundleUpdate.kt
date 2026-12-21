package com.example.bd2modmanager.service

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.*
import java.security.MessageDigest
import java.util.UUID

/** Opens only an existing regular file. No CREATE or TRUNCATE even for the write access check. */
internal fun openForUpdate(file: File): FileChannel {
    check(file.canonicalFile == file && Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)) {
        "The destination is missing or has changed."
    }
    return FileChannel.open(file.toPath(), READ, WRITE, NOFOLLOW_LINKS)
}

private const val BUFFER = 128 * 1024

private fun FileChannel.digest(): String {
    position(0)
    val hash = MessageDigest.getInstance("SHA-256")
    val block = ByteBuffer.allocate(BUFFER)
    while (true) {
        block.clear()
        val n = read(block)
        if (n < 0) break
        check(n > 0) { "A file stopped responding." }
        hash.update(block.array(), 0, n)
    }
    return hash.digest().hexDigest()
}

private fun FileChannel.copyFrom(input: InputStream, size: Long) {
    position(0)
    val block = ByteBuffer.allocate(BUFFER)
    var count = 0L
    while (true) {
        val n = input.read(block.array())
        if (n < 0) break
        if (n == 0 || n > size - count) throw IOException("The file size changed.")
        block.clear()
        block.limit(n)
        while (block.hasRemaining()) {
            if (write(block) <= 0) throw IOException("The storage device stopped writing.")
        }
        count += n
    }
    if (count != size) throw IOException("The file was incomplete.")
    truncate(size)
    force(true)
}

/**
 * Used only when a same-directory replacement is unavailable. Keep both complete
 * files on disk, so the write and recovery do not depend on another Binder call.
 * All paths are derived here, never supplied by an archive or a remote caller.
 */
internal class ExistingBundleUpdate(
    private val recoveryRoot: File,
    private val install: (FileChannel, InputStream, Long) -> Unit = { file, data, bytes ->
        file.copyFrom(data, bytes)
    }
) {
    private fun openScratch(file: File): FileChannel =
        FileChannel.open(file.toPath(), CREATE_NEW, READ, WRITE, NOFOLLOW_LINKS)

    fun update(target: File, relative: String, input: InputStream, bytes: Long, hash: String): String {
        checkedBundlePath(relative)
        val id = UUID.randomUUID().toString()
        val folder = File(recoveryRoot, id)
        val staged = File(folder, "incoming")
        val backup = File(folder, "__data")
        val info = File(folder, "target.txt")
        var created = false
        var keep = false
        var phase = "open the existing game file"
        try {
            openForUpdate(target).use { game ->
                val oldSize = game.size()
                val oldHash = game.digest()
                if (oldSize == bytes && oldHash == hash) return ""
                phase = "prepare recovery storage"
                check(recoveryRoot.canonicalFile == recoveryRoot)
                Files.createDirectories(recoveryRoot.toPath())
                check(recoveryRoot.canonicalFile == recoveryRoot)
                Files.createDirectory(folder.toPath())
                created = true
                check(folder.canonicalFile == folder)
                val space = folder.usableSpace
                if (space > 0 && space - bytes - oldSize < maxOf(0L, bytes - oldSize) + 1024L * 1024)
                    return "Free space for a verified backup and export first. This game file is unchanged."
                phase = "verify the export"
                openScratch(staged).use { next ->
                    next.copyFrom(input, bytes)
                    check(next.size() == bytes && next.digest() == hash) { "Export changed. Repack again." }
                    phase = "back up the current game file"
                    openScratch(backup).use { previous ->
                        game.position(0)
                        previous.copyFrom(Channels.newInputStream(game), oldSize)
                        check(previous.size() == oldSize && previous.digest() == oldHash)
                        val metadata = ("Shared/" + relative + "\nPrevious SHA-256 " + oldHash +
                            "\nReplacement SHA-256 " + hash + "\n").toByteArray()
                        openScratch(info).use { it.copyFrom(metadata.inputStream(), metadata.size.toLong()) }
                        phase = "confirm the current file"
                        check(target.canonicalFile == target && !Files.isSymbolicLink(target.toPath()) &&
                            target.length() == oldSize && target.bundleDigest() == oldHash && game.digest() == oldHash)
                        // Nothing has been written to the game before this point.
                        next.position(0)
                        keep = true
                        try {
                            install(game, Channels.newInputStream(next), bytes)
                            check(game.size() == bytes && game.digest() == hash &&
                                target.length() == bytes && target.bundleDigest() == hash)
                            keep = false
                            return ""
                        } catch (failure: Exception) {
                            val reason = failure.shortReason()
                            val restored = runCatching {
                                if (game.size() != oldSize || game.digest() != oldHash) {
                                    check(previous.size() == oldSize && previous.digest() == oldHash)
                                    previous.position(0)
                                    game.copyFrom(Channels.newInputStream(previous), oldSize)
                                }
                                game.size() == oldSize && game.digest() == oldHash &&
                                    target.length() == oldSize && target.bundleDigest() == oldHash
                            }.getOrDefault(false)
                            if (restored) {
                                keep = false
                                return "Update failed ($reason). The previous game file was verified."
                            }
                            return recoveryWarning(id)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (keep) return recoveryWarning(id)
            if (phase == "open the existing game file" && e.accessDenied())
                return CHECK_REQUIRED + "Android blocked both a temporary file and editing the existing game file. " +
                    "This file is unchanged. Keep the export and recheck access before trying again."
            if (phase == "open the existing game file" && !target.exists())
                return missingCacheMessage()
            return "Could not $phase (" + e.shortReason() + "). Check the file before retrying."
        } finally {
            // A killed process leaves the previous file and its target record for recovery.
            // Never delete unrecognized files or follow a replaced directory.
            if (created && runCatching { folder.canonicalFile == folder }.getOrDefault(false)) {
                runCatching { staged.delete() }
                if (!keep) {
                    runCatching { backup.delete() }
                    runCatching { info.delete() }
                    runCatching { folder.delete() }
                }
            }
        }
    }

    private fun recoveryWarning(id: String) =
        CHECK_REQUIRED + "Could not verify the game file or roll back. Keep the game closed. " +
            "Previous file saved in Download/BDroidStudio/Recovery/$id with target.txt."
}
