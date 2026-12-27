package com.messagevault.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class KeyUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Enkripsi lokal MessageVault dengan pola "envelope encryption":
 *
 * 1. Master key AES-256-GCM dibuat di Android Keystore (hardware-backed bila tersedia).
 *    Kunci ini tidak pernah bisa diekspor dari Keystore.
 * 2. Data key (DEK) acak 256-bit dibungkus (dienkripsi) oleh master key lalu disimpan di
 *    files/keys/dek_v1.bin. DEK polos hanya ada di memori proses.
 * 3. Setiap field sensitif dienkripsi AES-256-GCM memakai DEK, IV acak 12 byte, dan AAD
 *    berbeda per jenis field (agar ciphertext tidak bisa ditukar antar kolom).
 *
 * Mengapa tidak langsung memakai Keystore untuk tiap pesan: operasi Keystore berjalan lewat
 * IPC dan lambat jika dipanggil ribuan kali (pencarian, daftar chat). Dengan DEK, Keystore
 * hanya dipakai sekali setiap proses aplikasi dimulai.
 *
 * Kunci TIDAK diikat ke autentikasi pengguna, karena pengarsipan harus tetap jalan saat layar
 * terkunci. Kunci aplikasi (PIN/sidik jari) melindungi tampilan, enkripsi melindungi penyimpanan.
 */
class CryptoManager(context: Context) {

    enum class Field(aadText: String) {
        MESSAGE_BODY("mv:message_body"),
        SENDER_NAME("mv:sender_name"),
        CONVERSATION_TITLE("mv:conversation_title"),
        CONVERSATION_KEY_SOURCE("mv:conversation_key_source"),
        CONTACT_NAME("mv:contact_name"),
        ATTACHMENT_NAME("mv:attachment_name"),
        FILE_NAME("mv:file_name"),
        AVATAR("mv:avatar"),
        VIEWER_NAME("mv:viewer_name"),
        STATUS_LABEL("mv:status_label"),
        ACTIVITY_TEXT("mv:activity_text"),
        BD_PAYLOAD("mv:bd_payload"),
        BD_RULE("mv:bd_rule"),
        BD_LESSON("mv:bd_lesson"),
        BD_SKILL("mv:bd_skill"),
        BD_KNOWLEDGE("mv:bd_knowledge"),
        CHAT("mv:chat"),
        PACK("mv:pack"),
        UNIT_BOOK("mv:unit-book"),
        SEND_LINK("mv:send-link"),
        SEND_MARKS("mv:send-marks"),
        SHEET_LOG("mv:sheet-log"),
        SHEET_CHECK("mv:sheet-check"),
        SHEET_DAY("mv:sheet-day");

        val aad: ByteArray = aadText.toByteArray(Charsets.UTF_8)
    }

    sealed interface Status {
        data object NotLoaded : Status
        data object Ready : Status
        data class Failed(val message: String) : Status
    }

    private val appContext = context.applicationContext
    private val keyDir = File(appContext.filesDir, "keys")
    private val dekFile = File(keyDir, "dek_v1.bin")
    private val random = SecureRandom()
    private val lock = Any()

    @Volatile private var dataKey: SecretKey? = null
    @Volatile private var fingerprintKey: SecretKey? = null

    private val _status = MutableStateFlow<Status>(Status.NotLoaded)
    val status: StateFlow<Status> = _status.asStateFlow()

    /** Menyiapkan kunci. Aman dipanggil berkali-kali dan dari thread mana pun. */
    fun ensureReady() {
        if (dataKey != null) return
        synchronized(lock) {
            if (dataKey != null) return
            try {
                val master = getOrCreateMasterKey()
                val dek = if (dekFile.exists()) {
                    unwrap(master, AtomicFile(dekFile).readFully())
                } else {
                    createAndStoreDek(master)
                }
                dataKey = SecretKeySpec(dek, "AES")
                fingerprintKey = SecretKeySpec(
                    hmac(dek, "messagevault-fingerprint-v1".toByteArray(Charsets.UTF_8)),
                    "HmacSHA256"
                )
                dek.fill(0)
                _status.value = Status.Ready
            } catch (e: Exception) {
                val message = "Kunci enkripsi tidak dapat dibuka (${e.javaClass.simpleName}). " +
                    "Data arsip lama tidak bisa dibaca di perangkat ini."
                _status.value = Status.Failed(message)
                throw KeyUnavailableException(message, e)
            }
        }
    }

    fun isReady(): Boolean = dataKey != null

    fun encrypt(plain: String, field: Field): ByteArray = encryptBytes(plain.toByteArray(Charsets.UTF_8), field)

    fun encryptBytes(plain: ByteArray, field: Field): ByteArray {
        val key = requireDataKey()
        val iv = ByteArray(IV_LENGTH).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(field.aad)
        val ciphertext = cipher.doFinal(plain)
        val out = ByteArray(1 + IV_LENGTH + ciphertext.size)
        out[0] = FIELD_FORMAT_VERSION
        System.arraycopy(iv, 0, out, 1, IV_LENGTH)
        System.arraycopy(ciphertext, 0, out, 1 + IV_LENGTH, ciphertext.size)
        return out
    }

    fun decrypt(blob: ByteArray, field: Field): String = String(decryptBytes(blob, field), Charsets.UTF_8)

    fun decryptBytes(blob: ByteArray, field: Field): ByteArray {
        require(blob.size > 1 + IV_LENGTH && blob[0] == FIELD_FORMAT_VERSION) { "Format data terenkripsi tidak dikenal" }
        val key = requireDataKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, blob, 1, IV_LENGTH))
        cipher.updateAAD(field.aad)
        return cipher.doFinal(blob, 1 + IV_LENGTH, blob.size - 1 - IV_LENGTH)
    }

    /** Dekripsi yang tidak melempar error; null jika data rusak/kunci berbeda. */
    fun decryptOrNull(blob: ByteArray?, field: Field): String? {
        if (blob == null) return null
        return try {
            decrypt(blob, field)
        } catch (e: KeyUnavailableException) {
            null
        } catch (e: Exception) {
            null
        }
    }

    /** Sidik jari HMAC-SHA256 (heksadesimal) untuk kunci unik & anti-duplikat tanpa membocorkan isi. */
    fun fingerprint(source: String): String {
        requireDataKey()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(fingerprintKey ?: throw KeyUnavailableException("Kunci sidik jari belum siap"))
        return mac.doFinal(source.toByteArray(Charsets.UTF_8)).toHex()
    }

    /** Menghapus semua kunci. Dipakai saat "Hapus seluruh arsip" agar sisa data lama tidak bisa dibaca. */
    fun destroyKeys() {
        synchronized(lock) {
            dataKey = null
            fingerprintKey = null
            dekFile.delete()
            try {
                KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(MASTER_ALIAS)
            } catch (_: Exception) {
            }
            _status.value = Status.NotLoaded
        }
    }

    private fun requireDataKey(): SecretKey {
        dataKey?.let { return it }
        ensureReady()
        return dataKey ?: throw KeyUnavailableException("Kunci enkripsi belum siap")
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(MASTER_ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            MASTER_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(spec)
        return generator.generateKey()
    }

    private fun createAndStoreDek(master: SecretKey): ByteArray {
        val dek = ByteArray(32).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, master)
        val iv = cipher.iv
        val wrapped = cipher.doFinal(dek)
        val blob = ByteArray(2 + iv.size + wrapped.size)
        blob[0] = 1
        blob[1] = iv.size.toByte()
        System.arraycopy(iv, 0, blob, 2, iv.size)
        System.arraycopy(wrapped, 0, blob, 2 + iv.size, wrapped.size)
        keyDir.mkdirs()
        val atomic = AtomicFile(dekFile)
        val stream = atomic.startWrite()
        try {
            stream.write(blob)
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
        return dek
    }

    private fun unwrap(master: SecretKey, blob: ByteArray): ByteArray {
        require(blob.size > 2 && blob[0].toInt() == 1) { "File kunci data rusak" }
        val ivLength = blob[1].toInt()
        val iv = blob.copyOfRange(2, 2 + ivLength)
        val wrapped = blob.copyOfRange(2 + ivLength, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, master, GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(wrapped)
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun ByteArray.toHex(): String {
        val chars = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = HEX[v ushr 4]
            chars[i * 2 + 1] = HEX[v and 0x0F]
        }
        return String(chars)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val MASTER_ALIAS = "messagevault_master_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
        const val FIELD_FORMAT_VERSION: Byte = 1
        val HEX = "0123456789abcdef".toCharArray()
    }
}
