package com.messagevault.app.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Format file backup MessageVault (.mvbak), terenkripsi dengan password pengguna:
 *
 *   "MVBK" (4 byte) | versi (1) | iterasi PBKDF2 (4) | salt (16) | IV (12) | ciphertext+tag AES-256-GCM
 *
 * - Kunci = PBKDF2-HMAC-SHA256(password, salt, iterasi), 256 bit.
 * - Header ikut diautentikasi (AAD), jadi perubahan header terdeteksi.
 * - Isi yang dienkripsi = JSON arsip yang sudah dikompresi GZIP.
 * File backup sengaja TIDAK memakai kunci Android Keystore supaya bisa dipulihkan di HP lain.
 */
object BackupCrypto {
    private val MAGIC = byteArrayOf(0x4D, 0x56, 0x42, 0x4B) // "MVBK"
    const val FORMAT_VERSION: Byte = 1
    const val DEFAULT_ITERATIONS = 310_000
    const val MIN_PASSWORD_LENGTH = 8
    private const val SALT_LENGTH = 16
    private const val IV_LENGTH = 12
    private const val TAG_BITS = 128
    private const val HEADER_LENGTH = 4 + 1 + 4 + SALT_LENGTH + IV_LENGTH

    class WrongPasswordException : Exception("Password salah atau file backup rusak.")
    class InvalidBackupException(message: String) : Exception(message)

    fun looksLikeBackup(prefix: ByteArray): Boolean =
        prefix.size >= 4 && prefix.copyOfRange(0, 4).contentEquals(MAGIC)

    fun encrypt(
        plain: ByteArray,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom()
    ): ByteArray {
        require(password.size >= MIN_PASSWORD_LENGTH) { "Password minimal $MIN_PASSWORD_LENGTH karakter." }
        val salt = ByteArray(SALT_LENGTH).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LENGTH).also { random.nextBytes(it) }
        val header = ByteBuffer.allocate(HEADER_LENGTH)
            .put(MAGIC)
            .put(FORMAT_VERSION)
            .putInt(iterations)
            .put(salt)
            .put(iv)
            .array()
        val key = deriveKey(password, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        val ciphertext = cipher.doFinal(plain)
        return header + ciphertext
    }

    fun decrypt(data: ByteArray, password: CharArray): ByteArray {
        if (data.size < HEADER_LENGTH + TAG_BITS / 8) throw InvalidBackupException("File terlalu kecil untuk backup MessageVault.")
        if (!looksLikeBackup(data)) throw InvalidBackupException("Ini bukan file backup MessageVault (.mvbak).")
        val buffer = ByteBuffer.wrap(data)
        buffer.position(4)
        val version = buffer.get()
        if (version != FORMAT_VERSION) throw InvalidBackupException("Versi backup ($version) tidak didukung aplikasi ini.")
        val iterations = buffer.int
        if (iterations !in 10_000..5_000_000) throw InvalidBackupException("Header backup tidak valid.")
        val salt = ByteArray(SALT_LENGTH).also { buffer.get(it) }
        val iv = ByteArray(IV_LENGTH).also { buffer.get(it) }
        val header = data.copyOfRange(0, HEADER_LENGTH)
        val ciphertext = data.copyOfRange(HEADER_LENGTH, data.size)
        val key = deriveKey(password, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        return try {
            cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            throw WrongPasswordException()
        } catch (e: BadPaddingException) {
            throw WrongPasswordException()
        }
    }

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun gzip(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(maxOf(32, data.size / 3))
        GZIPOutputStream(out).use { it.write(data) }
        return out.toByteArray()
    }

    fun gunzip(data: ByteArray, maxBytes: Long = 512L * 1024 * 1024): ByteArray {
        GZIPInputStream(ByteArrayInputStream(data)).use { input ->
            val out = ByteArrayOutputStream(maxOf(64, data.size * 3))
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw InvalidBackupException("Isi backup terlalu besar.")
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }
}
