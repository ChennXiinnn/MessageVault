package com.messagevault.app.data.repo

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.messagevault.app.core.DateOrder
import com.messagevault.app.core.ParsedChat
import com.messagevault.app.core.WhatsAppExportParser
import com.messagevault.app.security.CryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Membaca file hasil "Ekspor chat" WhatsApp (.txt, atau .zip berisi .txt) lewat
 * Storage Access Framework, lalu menyerahkannya ke parser & repository.
 * Lampiran (foto/video) di dalam ZIP TIDAK diekstrak — hanya dicatat namanya.
 */
class ChatImportManager(
    context: Context,
    private val archive: ArchiveRepository,
    private val crypto: CryptoManager
) {
    private val appContext = context.applicationContext

    data class LoadedFile(
        val displayName: String?,
        val innerFileName: String?,
        val content: String,
        val fileFormat: String,
        val contentSha256: String,
        val sizeBytes: Long
    )

    suspend fun load(uri: Uri): LoadedFile = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(uri)
        val bytes = appContext.contentResolver.openInputStream(uri)?.use { readLimited(it, MAX_FILE_BYTES) }
            ?: throw IOException("File tidak dapat dibuka.")
        if (isZip(bytes)) {
            val (innerName, text) = extractChatText(bytes)
            LoadedFile(displayName, innerName, text, ImportSources.EXPORT_ZIP, sha256(text), bytes.size.toLong())
        } else {
            val text = String(bytes, Charsets.UTF_8)
            LoadedFile(displayName, null, text, ImportSources.EXPORT_TXT, sha256(text), bytes.size.toLong())
        }
    }

    suspend fun parse(file: LoadedFile, forcedOrder: DateOrder?): ParsedChat = withContext(Dispatchers.Default) {
        val nameForTitle = file.innerFileName?.takeUnless { it.equals("_chat.txt", ignoreCase = true) } ?: file.displayName
        WhatsAppExportParser.parse(file.content, nameForTitle, forcedOrder)
    }

    fun fileFingerprint(file: LoadedFile): String = crypto.fingerprint("file|${file.contentSha256}")

    suspend fun previousImportAt(file: LoadedFile): Long? = withContext(Dispatchers.IO) {
        crypto.ensureReady()
        archive.findPreviousImport(fileFingerprint(file))?.importedAt
    }

    private fun extractChatText(zipBytes: ByteArray): Pair<String, String> {
        var fallback: Pair<String, String>? = null
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.substringAfterLast('/')
                val safe = !entry.isDirectory && !entry.name.contains("..") && name.endsWith(".txt", ignoreCase = true)
                if (safe) {
                    val text = String(readLimited(zip, MAX_TEXT_BYTES), Charsets.UTF_8)
                    if (name.equals("_chat.txt", ignoreCase = true) || name.contains("WhatsApp", ignoreCase = true)) {
                        return name to text
                    }
                    if (fallback == null) fallback = name to text
                }
                zip.closeEntry()
            }
        }
        return fallback ?: throw IOException("File ZIP tidak berisi file .txt hasil Ekspor chat.")
    }

    private fun queryDisplayName(uri: Uri): String? {
        val fromProvider: String? = try {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
        return fromProvider ?: uri.lastPathSegment
    }

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size > 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() && bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()

    private fun readLimited(input: InputStream, max: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > max) throw IOException("File terlalu besar (maks ${max / (1024 * 1024)} MB).")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_FILE_BYTES = 300L * 1024 * 1024
        const val MAX_TEXT_BYTES = 80L * 1024 * 1024
    }
}
