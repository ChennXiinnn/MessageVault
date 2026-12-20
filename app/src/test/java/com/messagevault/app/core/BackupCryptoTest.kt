package com.messagevault.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupCryptoTest {
    // Iterasi rendah agar test cepat; aplikasi memakai DEFAULT_ITERATIONS.
    private val iterations = 10_000
    private val payload = "{\"format\":\"messagevault-backup\",\"messages\":[{\"body\":\"Halo 👋\"}]}".toByteArray()

    @Test
    fun enkripsiLaluDekripsi_kembaliUtuh() {
        val packed = BackupCrypto.gzip(payload)
        val encrypted = BackupCrypto.encrypt(packed, "rahasia-123".toCharArray(), iterations)
        assertTrue(BackupCrypto.looksLikeBackup(encrypted))
        val decrypted = BackupCrypto.gunzip(BackupCrypto.decrypt(encrypted, "rahasia-123".toCharArray()))
        assertArrayEquals(payload, decrypted)
    }

    @Test
    fun passwordSalah_ditolak() {
        val encrypted = BackupCrypto.encrypt(payload, "rahasia-123".toCharArray(), iterations)
        try {
            BackupCrypto.decrypt(encrypted, "salah-12345".toCharArray())
            fail("Password salah harus ditolak")
        } catch (e: BackupCrypto.WrongPasswordException) {
            // sesuai harapan
        }
    }

    @Test
    fun fileDiubah_ditolak() {
        val encrypted = BackupCrypto.encrypt(payload, "rahasia-123".toCharArray(), iterations)
        encrypted[encrypted.size - 5] = (encrypted[encrypted.size - 5].toInt() xor 0x01).toByte()
        try {
            BackupCrypto.decrypt(encrypted, "rahasia-123".toCharArray())
            fail("File yang diubah harus ditolak")
        } catch (e: BackupCrypto.WrongPasswordException) {
            // sesuai harapan
        }
    }

    @Test
    fun bukanFileBackup_ditolak() {
        assertFalse(BackupCrypto.looksLikeBackup("PK\u0003\u0004 zip".toByteArray()))
        try {
            BackupCrypto.decrypt(ByteArray(100) { 7 }, "rahasia-123".toCharArray())
            fail("Bukan backup harus ditolak")
        } catch (e: BackupCrypto.InvalidBackupException) {
            // sesuai harapan
        }
    }

    @Test
    fun enkripsiDuaKali_hasilBerbeda() {
        val a = BackupCrypto.encrypt(payload, "rahasia-123".toCharArray(), iterations)
        val b = BackupCrypto.encrypt(payload, "rahasia-123".toCharArray(), iterations)
        assertFalse(a.contentEquals(b))
    }
}
