package com.messagevault.app.core.share

import com.messagevault.app.core.BackupCrypto
import com.messagevault.app.core.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Contoh pesan yang diajarkan: laporan atau bukan, dan jenisnya bila dipilih pengguna. */
data class PackLesson(val text: String, val report: Boolean, val intent: String?, val at: Long)

/** Isian yang dibetulkan, komponen atau nama yang dipilih, dan cara bertanya di obrolan. */
data class PackField(val part: String, val text: String, val value: String, val at: Long)

/**
 * Bekal yang ikut saat aplikasi dibagikan: semua yang diajarkan pengguna, dan bila dipilih, pengetahuan Base Control dan nama grup yang dibaca.
 * Tidak berisi laporan, arsip pesan, PIN, atau pengaturan lain.
 */
class SkillPack(
    val createdAt: Long,
    val appVersion: String,
    val lessons: List<PackLesson> = emptyList(),
    val fields: List<PackField> = emptyList(),
    /** Kata masalah dan awalan unit tambahan dari Pengaturan laporan. */
    val words: String = "",
    val prefixes: String = "",
    /** Nama grup yang dibaca di HP pengirim; di HP penerima hanya disarankan, tidak dipilih sendiri. */
    val groups: List<String> = emptyList(),
    /** Ketepatan asisten di HP pengirim saat dibagikan: laporan yang diperiksa dan yang benar. */
    val checked: Int = 0,
    val right: Int = 0,
    /** Berkas pengetahuan Base Control apa adanya (JSON). */
    val knowledge: ByteArray? = null
) {
    val isEmpty: Boolean get() = lessons.isEmpty() && fields.isEmpty() && words.isBlank() && prefixes.isBlank() && groups.isEmpty() && knowledge == null

    fun encode(password: CharArray? = null): ByteArray {
        val json = Json.write(
            mapOf(
                "created" to createdAt, "app" to appVersion, "words" to words, "prefixes" to prefixes, "groups" to groups, "checked" to checked, "right" to right,
                "lessons" to lessons.map { listOf(it.text, it.report, it.intent, it.at) }, "fields" to fields.map { listOf(it.part, it.text, it.value, it.at) }
            )
        ).toByteArray()
        val body = ByteArrayOutputStream()
        GZIPOutputStream(body).use { zip ->
            DataOutputStream(zip).apply {
                writeInt(json.size)
                write(json)
                writeInt(knowledge?.size ?: 0)
                knowledge?.let(::write)
                flush()
            }
        }
        val out = ByteArrayOutputStream()
        out.write(MAGIC)
        out.write(VERSION)
        out.write(if (password == null) 0 else 1)
        out.write(if (password == null) body.toByteArray() else BackupCrypto.encrypt(body.toByteArray(), password))
        return out.toByteArray()
    }

    class Invalid(message: String) : IOException(message)

    companion object {
        private val MAGIC = "MVBEKAL".toByteArray(Charsets.US_ASCII)
        private const val VERSION = 1
        private const val HEADER = 9
        private const val MAX_JSON = 4 * 1024 * 1024
        private const val MAX_KNOWLEDGE = 8 * 1024 * 1024
        private const val MAX_ITEMS = 5_000
        private const val MAX_TEXT = 2_000

        private fun check(bytes: ByteArray) {
            if (bytes.size < HEADER || !bytes.copyOf(MAGIC.size).contentEquals(MAGIC)) throw Invalid("Bekalnya tidak dikenali.")
            if (bytes[MAGIC.size].toInt() > VERSION) throw Invalid("Bekalnya dibuat oleh versi MessageVault yang lebih baru.")
        }

        fun isLocked(bytes: ByteArray): Boolean {
            check(bytes)
            return bytes[MAGIC.size + 1].toInt() == 1
        }

        /** Melempar [Invalid], atau [BackupCrypto.WrongPasswordException] bila kata sandinya salah. */
        fun decode(bytes: ByteArray, password: CharArray? = null): SkillPack {
            val locked = isLocked(bytes)
            val rest = bytes.copyOfRange(HEADER, bytes.size)
            val body = if (locked) BackupCrypto.decrypt(rest, password ?: throw Invalid("Bekalnya dikunci dengan kata sandi.")) else rest
            try {
                DataInputStream(GZIPInputStream(ByteArrayInputStream(body))).use { input ->
                    fun part(max: Int): ByteArray {
                        val size = input.readInt()
                        if (size !in 0..max) throw Invalid("Bekalnya rusak.")
                        return ByteArray(size).also(input::readFully)
                    }
                    val o = Json.parse(part(MAX_JSON).toString(Charsets.UTF_8)) as Map<*, *>
                    val knowledge = part(MAX_KNOWLEDGE).takeIf { it.isNotEmpty() }
                    fun rows(key: String) = (o[key] as? List<*>).orEmpty().take(MAX_ITEMS).filterIsInstance<List<*>>()
                    fun text(v: Any?) = (v as? String)?.take(MAX_TEXT)
                    fun number(v: Any?) = (v as? Double)?.toLong() ?: 0L
                    return SkillPack(
                        createdAt = number(o["created"]), appVersion = text(o["app"]).orEmpty(), words = text(o["words"]).orEmpty(), prefixes = text(o["prefixes"]).orEmpty(),
                        groups = (o["groups"] as? List<*>).orEmpty().mapNotNull { text(it)?.trim()?.ifEmpty { null } }.take(50), checked = number(o["checked"]).toInt(), right = number(o["right"]).toInt(),
                        lessons = rows("lessons").mapNotNull { r -> text(r.getOrNull(0))?.takeIf { it.isNotBlank() }?.let { PackLesson(it, r.getOrNull(1) == true, text(r.getOrNull(2)), number(r.getOrNull(3))) } },
                        fields = rows("fields").mapNotNull { r ->
                            val part = text(r.getOrNull(0)) ?: return@mapNotNull null
                            val content = text(r.getOrNull(1)) ?: return@mapNotNull null
                            PackField(part, content, text(r.getOrNull(2)) ?: return@mapNotNull null, number(r.getOrNull(3)))
                        },
                        knowledge = knowledge
                    )
                }
            } catch (e: Invalid) {
                throw e
            } catch (e: Exception) {
                throw Invalid("Bekalnya rusak: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }
}
