package com.messagevault.app.otak

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.annotation.VisibleForTesting
import com.messagevault.app.MessageVaultApp
import com.messagevault.app.core.otak.OtakModel
import com.messagevault.app.core.otak.OtakPart
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/**
 * Bagian-bagian otak untuk menu Bagikan. Tiap bagian disusun langsung dari otak yang terpasang saat dibaca penerimanya, jadi membagikan beberapa GB tidak
 * memerlukan ruang tambahan. Hanya aplikasi yang dipilih di menu Bagikan yang diberi izin, dan hanya untuk membaca.
 */
class OtakPartProvider : ContentProvider() {
    private val handler: Handler by lazy { Handler(HandlerThread("bagi-otak").apply { start() }.looper) }

    override fun onCreate(): Boolean = true

    private fun shelf(): OtakShelf? = source ?: (context?.applicationContext as? MessageVaultApp)?.container?.shelf

    private fun find(uri: Uri): Triple<OtakModel, Int, File>? {
        val path = uri.pathSegments
        val (model, file) = shelf()?.file(path.getOrNull(0) ?: return null) ?: return null
        val part = path.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..model.parts.size } ?: return null
        return Triple(model, part, file)
    }

    override fun getType(uri: Uri): String = OtakPart.MIME

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val (model, part, _) = find(uri) ?: return null
        val columns = (projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }.toTypedArray()
        return MatrixCursor(columns, 1).apply { addRow(columns.map { if (it == OpenableColumns.SIZE) model.length(part) + OtakPart.HEAD else model.fileName(part) }) }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("hanya bisa dibaca")
        val (model, part, file) = find(uri) ?: throw FileNotFoundException("bagian otaknya tidak ada")
        val head = OtakPart.head(model, part)
        val size = head.size + model.length(part)
        val from = model.offset(part) - head.size
        if (!seekable) return stream(uri, head, file, model.offset(part), model.length(part))
        val input = FileInputStream(file)
        try {
            return context!!.getSystemService(StorageManager::class.java).openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, object : ProxyFileDescriptorCallback() {
                override fun onGetSize(): Long = size

                override fun onRead(offset: Long, count: Int, data: ByteArray): Int {
                    var at = 0
                    val total = minOf(count.toLong(), size - offset).toInt()
                    try {
                        while (at < total) {
                            val here = offset + at
                            if (here < head.size) {
                                val n = minOf(total - at, head.size - here.toInt())
                                head.copyInto(data, at, here.toInt(), here.toInt() + n)
                                at += n
                            } else {
                                val n = Os.pread(input.fd, data, at, total - at, from + here)
                                if (n <= 0) break
                                at += n
                            }
                        }
                    } catch (e: IOException) {
                        throw ErrnoException("onRead", OsConstants.EIO, e)
                    }
                    return at
                }

                override fun onRelease() = input.close()
            }, handler)
        } catch (_: Exception) {
            // Tidak semua HP menyediakan berkas perantara seperti itu. Sistem mengabarkannya sebagai IOException atau IllegalStateException ("Failed to mount").
            input.close()
            return stream(uri, head, file, model.offset(part), model.length(part))
        }
    }

    /** Isinya dialirkan berurutan lewat pipa: tidak bisa dilompati, tetapi cukup untuk aplikasi yang menyalinnya dari awal sampai akhir. */
    private fun stream(uri: Uri, head: ByteArray, file: File, from: Long, length: Long): ParcelFileDescriptor = openPipeHelper<Unit>(uri, OtakPart.MIME, null, null) { output, _, _, _, _ ->
        try {
            FileOutputStream(output.fileDescriptor).use { out ->
                out.write(head)
                FileInputStream(file).use { input ->
                    input.channel.position(from)
                    val buffer = ByteArray(1 shl 18)
                    var left = length
                    while (left > 0) {
                        val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        left -= n
                    }
                }
            }
        } catch (_: IOException) {
            // Penerimanya berhenti membaca di tengah jalan.
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        /** Diganti hanya untuk pengujian. */
        @VisibleForTesting
        var source: OtakShelf? = null

        /** False = seperti HP yang tidak menyediakan berkas perantara; diganti hanya untuk pengujian. */
        @VisibleForTesting
        var seekable = true

        /** Alamat satu bagian; nama berkasnya ikut di belakang untuk aplikasi yang tidak menanyakannya. */
        fun uri(context: Context, m: OtakModel, part: Int): Uri =
            Uri.Builder().scheme("content").authority("${context.packageName}.otak").appendPath(m.id).appendPath(part.toString()).appendPath(m.fileName(part)).build()
    }
}
