package com.messagevault.app.data.repo

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import com.messagevault.app.security.CryptoManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Menyimpan foto profil dalam bentuk terenkripsi: kontak dari notifikasi (large icon) dan penonton Status
 * (potongan foto dari layar "Dilihat oleh", kunci berawalan "v_"). Jika foto tidak tersedia, UI menampilkan inisial.
 */
class AvatarStore(context: Context, private val crypto: CryptoManager) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "avatars")
    private val lastSaved = ConcurrentHashMap<String, Long>()
    private val cache = LruCache<String, Bitmap>(48)
    private val missing = ConcurrentHashMap.newKeySet<String>()

    /** Dipanggil dari thread pengarsipan. Maksimal sekali per 6 jam per percakapan. */
    fun maybeSave(conversationKey: String, notification: Notification) {
        val now = System.currentTimeMillis()
        val previous = lastSaved[conversationKey] ?: file(conversationKey).takeIf { it.exists() }?.lastModified() ?: 0L
        if (now - previous < SIX_HOURS) return
        lastSaved[conversationKey] = now
        try {
            val icon = notification.getLargeIcon() ?: return
            val drawable = icon.loadDrawable(appContext) ?: return
            val bitmap = drawable.toBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
            dir.mkdirs()
            val atomic = AtomicFile(file(conversationKey))
            val stream = atomic.startWrite()
            try {
                stream.write(crypto.encryptBytes(bytes, CryptoManager.Field.AVATAR))
                atomic.finishWrite(stream)
            } catch (e: Exception) {
                atomic.failWrite(stream)
                return
            }
            cache.put(conversationKey, bitmap)
            missing.remove(conversationKey)
        } catch (_: Exception) {
            // Ikon tidak bisa dibaca (mis. URI milik WhatsApp) → tetap pakai inisial.
        }
    }

    /**
     * Menyimpan foto yang sudah jadi (mis. potongan foto penonton Status dari layar). Blocking.
     * [key] harus aman untuk nama file (heksadesimal / huruf-angka).
     */
    fun saveBitmap(key: String, bitmap: Bitmap): Boolean {
        return try {
            val scaled = if (bitmap.width == SIZE && bitmap.height == SIZE) bitmap
            else Bitmap.createScaledBitmap(bitmap, SIZE, SIZE, true)
            val bytes = ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
            dir.mkdirs()
            val atomic = AtomicFile(file(key))
            val stream = atomic.startWrite()
            try {
                stream.write(crypto.encryptBytes(bytes, CryptoManager.Field.AVATAR))
                atomic.finishWrite(stream)
            } catch (e: Exception) {
                atomic.failWrite(stream)
                return false
            }
            cache.put(key, scaled)
            missing.remove(key)
            lastSaved[key] = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Umur file foto dalam milidetik, atau null jika belum ada. */
    fun ageMillis(key: String): Long? {
        val f = file(key)
        return if (f.exists()) System.currentTimeMillis() - f.lastModified() else null
    }

    /** Memuat foto profil (blocking, panggil dari background). */
    fun load(conversationKey: String): Bitmap? {
        cache.get(conversationKey)?.let { return it }
        if (conversationKey in missing) return null
        val f = file(conversationKey)
        if (!f.exists()) {
            missing.add(conversationKey)
            return null
        }
        return try {
            val bytes = crypto.decryptBytes(AtomicFile(f).readFully(), CryptoManager.Field.AVATAR)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { cache.put(conversationKey, it) }
        } catch (_: Exception) {
            null
        }
    }

    fun delete(conversationKey: String) {
        cache.remove(conversationKey)
        file(conversationKey).delete()
    }

    fun deleteAll() {
        cache.evictAll()
        missing.clear()
        lastSaved.clear()
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun file(conversationKey: String) = File(dir, "$conversationKey.bin")

    private companion object {
        const val SIZE = 128
        const val SIX_HOURS = 6 * 60 * 60 * 1000L
    }
}
