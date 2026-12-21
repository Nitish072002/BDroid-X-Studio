package com.example.bd2modmanager.service

import com.example.bd2modmanager.IExportReader
import java.io.IOException
import java.io.InputStream

private const val BLOCK_SIZE = 48 * 1024

/** Exactly one stream per request. No content URI, open descriptor or directory is sent to Shizuku. */
internal class ExportReader(private val input: InputStream) : IExportReader.Stub() {
    private val block = ByteArray(BLOCK_SIZE)
    @Synchronized override fun nextBlock(): ByteArray {
        val count = input.read(block)
        if (count < 0) return ByteArray(0)
        if (count == 0) throw IllegalStateException("The saved file stopped responding.")
        return block.copyOf(count)
    }
}

internal class BlockInput(private val reader: IExportReader, private val limit: Long) : InputStream() {
    private var current = ByteArray(0)
    private var pos = 0
    private var received = 0L
    private var done = false

    private fun availableBlock(): Boolean {
        if (done) return false
        if (pos < current.size) return true
        current = reader.nextBlock() ?: throw IOException("Lost the export reader.")
        if (current.size > BLOCK_SIZE || current.size.toLong() > limit - received)
            throw IOException("The export changed. Prepare it again.")
        received += current.size
        pos = 0
        done = current.isEmpty()
        return !done
    }

    override fun read(): Int = if (availableBlock()) current[pos++].toInt() and 255 else -1

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!availableBlock()) return -1
        val count = minOf(length, current.size - pos)
        current.copyInto(buffer, offset, pos, pos + count)
        pos += count
        return count
    }
}
