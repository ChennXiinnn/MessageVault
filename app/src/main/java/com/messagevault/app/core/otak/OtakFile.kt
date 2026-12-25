package com.messagevault.app.core.otak

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Mencari model bahasa yang ditanam di dalam berkas APK. Modelnya disimpan tanpa dimampatkan, jadi dibaca langsung dari letaknya: tidak ada yang
 * diunduh, dan tidak ada salinan kedua di penyimpanan HP.
 */
object OtakFile {
    const val ENTRY = "assets/otak.gguf"

    /** Letak isi modelnya di dalam APK, dalam bita. */
    class Place(val offset: Long, val size: Long)

    private const val END = 0x06054B50
    private const val LISTED = 0x02014B50
    private const val LOCAL = 0x04034B50
    private const val STORED = 0
    private val MAGIC = "GGUF".toByteArray(Charsets.US_ASCII)

    /** Null bila versi aplikasi ini tidak membawa model, atau isinya tidak bisa dibaca langsung. */
    fun find(apk: File, entry: String = ENTRY): Place? = try {
        RandomAccessFile(apk, "r").use { it.locate(entry) }
    } catch (_: java.io.IOException) {
        null
    }

    private fun RandomAccessFile.at(offset: Long, size: Int): ByteBuffer? {
        if (offset < 0 || size < 0 || offset + size > length()) return null
        val b = ByteArray(size)
        seek(offset)
        readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    }

    private fun ByteBuffer.short(at: Int): Int = getShort(at).toInt() and 0xFFFF
    private fun ByteBuffer.long32(at: Int): Long = getInt(at).toLong() and 0xFFFFFFFFL

    private fun RandomAccessFile.locate(entry: String): Place? {
        val size = length()
        val tailSize = minOf(size, 22L + 0xFFFF).toInt()
        val tail = at(size - tailSize, tailSize) ?: return null
        val end = (tailSize - 22 downTo 0).firstOrNull { tail.getInt(it) == END && tail.short(it + 20) == tailSize - 22 - it } ?: return null
        val directory = at(tail.long32(end + 16), tail.long32(end + 12).toInt()) ?: return null
        val wanted = entry.toByteArray(Charsets.UTF_8)
        var i = 0
        while (i + 46 <= directory.capacity() && directory.getInt(i) == LISTED) {
            val name = directory.short(i + 28)
            if (name == wanted.size && wanted.indices.all { directory.get(i + 46 + it) == wanted[it] }) {
                val length = directory.long32(i + 24)
                if (directory.short(i + 10) != STORED || directory.long32(i + 20) != length) return null
                val header = directory.long32(i + 42)
                val local = at(header, 30) ?: return null
                if (local.getInt(0) != LOCAL) return null
                val offset = header + 30 + local.short(26) + local.short(28)
                val magic = at(offset, 4) ?: return null
                return Place(offset, length).takeIf { magic.array().contentEquals(MAGIC) && offset + length <= size }
            }
            i += 46 + name + directory.short(i + 30) + directory.short(i + 32)
        }
        return null
    }
}
