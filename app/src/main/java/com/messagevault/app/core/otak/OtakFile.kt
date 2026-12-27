package com.messagevault.app.core.otak

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Mencari model bahasa di dalam berkas APK MessageVault 3.0 dan 3.1, yang masih membawanya. Sejak 3.2 otaknya terpisah; yang masih menyimpan berkas APK
 * lama bisa mengambil otaknya dari sana, tanpa mengunduh lagi. Modelnya tidak dimampatkan, jadi disalin langsung dari letaknya.
 */
object OtakFile {
    const val ENTRY = "assets/otak.gguf"

    /** Letak isi modelnya di dalam berkas, dalam bita. */
    class Place(val offset: Long, val size: Long)

    private const val END = 0x06054B50
    private const val LISTED = 0x02014B50
    private const val LOCAL = 0x04034B50
    private const val STORED = 0
    private val MAGIC = "GGUF".toByteArray(Charsets.US_ASCII)

    /** Null bila berkasnya bukan APK yang membawa model, atau isinya tidak bisa dibaca langsung. */
    fun find(apk: FileChannel, entry: String = ENTRY): Place? = try {
        apk.locate(entry)
    } catch (_: IOException) {
        null
    }

    private fun FileChannel.at(offset: Long, size: Int): ByteBuffer? {
        if (offset < 0 || size < 0 || offset + size > size()) return null
        val b = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        while (b.hasRemaining()) if (read(b, offset + b.position()) < 0) return null
        b.flip()
        return b
    }

    private fun ByteBuffer.short(at: Int): Int = getShort(at).toInt() and 0xFFFF
    private fun ByteBuffer.long32(at: Int): Long = getInt(at).toLong() and 0xFFFFFFFFL

    private fun FileChannel.locate(entry: String): Place? {
        val size = size()
        val tailSize = minOf(size, 22L + 0xFFFF).toInt()
        val tail = at(size - tailSize, tailSize) ?: return null
        val end = (tailSize - 22 downTo 0).firstOrNull { tail.getInt(it) == END && tail.short(it + 20) == tailSize - 22 - it } ?: return null
        val directory = at(tail.long32(end + 16), tail.long32(end + 12).toInt()) ?: return null
        val wanted = entry.toByteArray(Charsets.UTF_8)
        var i = 0
        while (i + 46 <= directory.limit() && directory.getInt(i) == LISTED) {
            val name = directory.short(i + 28)
            if (name == wanted.size && i + 46 + name <= directory.limit() && wanted.indices.all { directory.get(i + 46 + it) == wanted[it] }) {
                val length = directory.long32(i + 24)
                if (directory.short(i + 10) != STORED || directory.long32(i + 20) != length) return null
                val header = directory.long32(i + 42)
                val local = at(header, 30) ?: return null
                if (local.getInt(0) != LOCAL) return null
                val offset = header + 30 + local.short(26) + local.short(28)
                val magic = at(offset, 4) ?: return null
                return Place(offset, length).takeIf { MAGIC.indices.all { magic.get(it) == MAGIC[it] } && offset + length <= size }
            }
            i += 46 + name + directory.short(i + 30) + directory.short(i + 32)
        }
        return null
    }
}
