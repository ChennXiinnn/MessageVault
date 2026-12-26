package com.messagevault.app.core.share

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Menitipkan data di dalam berkas APK tanpa merusak tanda tangannya.
 *
 * Tanda tangan APK (skema v2 ke atas) disimpan di "APK Signing Block", tepat sebelum daftar isi ZIP. Blok itu berisi pasangan nomor dan isi, dan
 * Android mengabaikan nomor yang tidak dikenalnya. Bekal asisten dititipkan sebagai satu pasangan tambahan, jadi berkasnya tetap bisa dipasang
 * seperti biasa, juga di atas versi yang sudah ada. Karena di luar yang ditandatangani, isinya diperlakukan sebagai data dari luar: hanya dibaca
 * sebagai pelajaran, tidak pernah dijalankan.
 */
object ApkPack {
    /** "MVSK" */
    const val ID = 0x4D56534B

    /** Pengisi supaya panjang blok kelipatan 4096; dibuat ulang setiap kali isinya berubah. */
    private const val PADDING = 0x42726577
    private const val PAGE = 4096
    private val MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)
    private const val EOCD = 0x06054B50
    const val MAX_BYTES = 12 * 1024 * 1024

    class NotSignedApk : IOException("Berkas aplikasinya tidak dikenali.")

    private class Layout(val block: Long, val directory: Long, val end: Long, val pairs: List<Pair<Int, ByteArray>>)

    private fun RandomAccessFile.bytes(at: Long, size: Int): ByteBuffer {
        if (at < 0 || size < 0 || at + size > length()) throw NotSignedApk()
        val b = ByteArray(size)
        seek(at)
        readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    }

    /** Akhir daftar isi ZIP: 22 bita ditambah komentar (biasanya kosong). */
    private fun RandomAccessFile.findEnd(): Long {
        val size = length()
        val tail = bytes(maxOf(0, size - 22 - 0xFFFF), minOf(size, 22L + 0xFFFF).toInt())
        for (i in tail.capacity() - 22 downTo 0) if (tail.getInt(i) == EOCD && (tail.getShort(i + 20).toInt() and 0xFFFF) == tail.capacity() - 22 - i) return size - tail.capacity() + i
        throw NotSignedApk()
    }

    private fun RandomAccessFile.layout(): Layout {
        val end = findEnd()
        val directory = bytes(end + 16, 4).int.toLong() and 0xFFFFFFFFL
        val foot = bytes(directory - 24, 24)
        val size = foot.long
        if (!ByteArray(16).also { foot.get(it) }.contentEquals(MAGIC) || size !in 24..Int.MAX_VALUE.toLong()) throw NotSignedApk()
        val block = directory - size - 8
        if (bytes(block, 8).long != size) throw NotSignedApk()
        val body = bytes(block + 8, (size - 24).toInt())
        val pairs = ArrayList<Pair<Int, ByteArray>>()
        while (body.remaining() > 0) {
            if (body.remaining() < 12) throw NotSignedApk()
            val length = body.long
            if (length < 4 || length > body.remaining()) throw NotSignedApk()
            val id = body.int
            pairs += id to ByteArray((length - 4).toInt()).also { body.get(it) }
        }
        return Layout(block, directory, end, pairs)
    }

    /** Titipannya, atau null bila tidak ada (aplikasi yang diunduh biasa). */
    fun read(apk: File): ByteArray? = RandomAccessFile(apk, "r").use { f -> f.layout().pairs.firstOrNull { it.first == ID }?.second }

    /**
     * Menulis salinan [source] yang membawa [payload]; null = tanpa titipan. Isi dan tanda tangan aplikasinya tidak berubah.
     * [copied] dipanggil berkala dengan banyaknya bita yang sudah disalin; berkasnya bisa lebih dari 1,5 GB.
     */
    fun write(source: File, payload: ByteArray?, out: OutputStream, copied: (Long) -> Unit = {}) {
        require(payload == null || payload.size <= MAX_BYTES) { "Isinya terlalu besar untuk dititipkan." }
        RandomAccessFile(source, "r").use { f ->
            val l = f.layout()
            val aligned = l.pairs.any { it.first == PADDING } || (l.directory - l.block) % PAGE == 0L
            val pairs = l.pairs.filter { it.first != ID && it.first != PADDING } + listOfNotNull(payload?.let { ID to it })
            val block = block(pairs, aligned)
            f.copy(0, l.block, out, copied)
            out.write(block)
            f.copy(l.directory, l.end, out) {}
            val end = f.bytes(l.end, (f.length() - l.end).toInt())
            end.putInt(16, (l.block + block.size).toInt())
            out.write(end.array())
        }
    }

    private fun block(pairs: List<Pair<Int, ByteArray>>, aligned: Boolean): ByteArray {
        var size = 8 + pairs.sumOf { 12 + it.second.size } + 24
        var filler = 0
        if (aligned && size % PAGE != 0) {
            filler = PAGE - size % PAGE
            // Pasangan pengisi sendiri memakan 12 bita.
            if (filler < 12) filler += PAGE
            size += filler
        }
        val b = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        b.putLong(size - 8L)
        for ((id, value) in pairs) b.putLong(value.size + 4L).putInt(id).put(value)
        if (filler > 0) b.putLong(filler - 8L).putInt(PADDING).put(ByteArray(filler - 12))
        b.putLong(size - 8L).put(MAGIC)
        return b.array()
    }

    private fun RandomAccessFile.copy(from: Long, to: Long, out: OutputStream, copied: (Long) -> Unit) {
        val buffer = ByteArray(minOf(to - from, 1L shl 20).toInt())
        var at = from
        seek(from)
        while (at < to) {
            val n = read(buffer, 0, minOf(buffer.size.toLong(), to - at).toInt())
            if (n < 0) throw NotSignedApk()
            out.write(buffer, 0, n)
            at += n
            copied(at - from)
        }
    }
}
