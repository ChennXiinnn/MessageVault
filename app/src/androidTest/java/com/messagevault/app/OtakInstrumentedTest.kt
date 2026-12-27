package com.messagevault.app

import android.net.Uri
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.messagevault.app.core.otak.OtakFile
import com.messagevault.app.core.otak.OtakModel
import com.messagevault.app.core.otak.OtakModels
import com.messagevault.app.core.otak.OtakPart
import com.messagevault.app.otak.OtakClient
import com.messagevault.app.otak.OtakPartProvider
import com.messagevault.app.otak.OtakShelf
import java.io.File
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Memasang dan membagikan otak yang berkasnya terpisah, dengan model karangan yang kecil. Model sungguhan diuji di APK rilis (uji-otak.yml). */
@RunWith(AndroidJUnit4::class)
class OtakInstrumentedTest {
    private val context = ApplicationProvider.getApplicationContext<MessageVaultApp>()
    private val work = File(context.cacheDir, "otak-uji")
    private val folder = File(context.noBackupFilesDir, "otak-uji")

    /** Dua setengah bagian, isinya acak. */
    private val body = "GGUF".toByteArray() + Random(7).nextBytes(2_600_000)
    private val model = model("uji", body)
    private val shelf = OtakShelf(context, listOf(model), folder)

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun model(id: String, body: ByteArray, size: Int = 1 shl 20) =
        OtakModel(id, "Otak $id", "Untuk uji.", "Karangan.", body.size.toLong(), size.toLong(), 1, 1, 1, null, body.toList().chunked(size).map { sha(it.toByteArray()) })

    private fun file(name: String, bytes: ByteArray): Uri = Uri.fromFile(File(work, name).apply { writeBytes(bytes) })
    private fun part(p: Int, m: OtakModel = model, from: ByteArray = body): ByteArray = OtakPart.head(m, p) + from.copyOfRange(m.offset(p).toInt(), (m.offset(p) + m.length(p)).toInt())

    @Before
    fun siapkan() {
        clear()
        work.mkdirs()
    }

    @After
    fun bersihkan() {
        OtakPartProvider.source = null
        OtakPartProvider.seekable = true
        clear()
    }

    private fun clear() {
        work.deleteRecursively()
        folder.deleteRecursively()
        context.getSharedPreferences("otak", 0).edit().clear().commit()
    }

    @Test
    fun dipasangDicicilDanBerkasRusakDitolak() = runBlocking {
        assertEquals(3, model.parts.size)
        assertNull(shelf.current())
        // Nama berkasnya boleh berganti; bagian dikenali dari isinya.
        val pertama = shelf.install(listOf(file("unduhan (1).bin", part(3)), file("foto.jpg", ByteArray(9000) { 1 })))
        assertEquals(listOf(model to 3), pertama.added)
        assertEquals(1, pertama.used.size)
        assertTrue(pertama.problems.toString(), pertama.problems.single().let { "foto.jpg" in it && "bukan berkas otak" in it })
        assertEquals(listOf(1, 2), shelf.look().single().missing)

        val rusak = part(1).also { it[500_000] = (it[500_000] + 1).toByte() }
        val gagal = shelf.install(listOf(file("rusak.otak", rusak), file("putus.otak", part(2).copyOf(300_000))))
        assertTrue(gagal.added.isEmpty() && gagal.used.isEmpty())
        assertTrue(gagal.problems.toString(), gagal.problems.any { "isinya rusak" in it && "bagian 1" in it } && gagal.problems.any { "belum selesai diunduh" in it && "bagian 2" in it })
        assertNull(shelf.current())

        // Otak dari versi aplikasi yang lebih baru: diberi tahu, bukan dipasang.
        val baru = shelf.install(listOf(file("baru.otak", part(1, model("lain", body)))))
        assertTrue(baru.problems.toString(), "lebih baru" in baru.problems.single())

        val akhir = shelf.install(listOf(file("a.otak", part(1)), file("b.otak", part(2)), file("c.otak", part(3))))
        assertEquals("bagian 3 sudah ada", listOf(1, 2), akhir.added.map { it.second })
        assertEquals(listOf(model), akhir.completed)
        assertEquals("semua unduhannya boleh dihapus", 3, akhir.used.size)
        val (m, f) = shelf.current()!!
        assertEquals("uji", m.id)
        assertArrayEquals(body, f.readBytes())
        assertTrue(shelf.look().single().let { it.ready && it.used && it.missing.isEmpty() })
        assertEquals("tidak ada sisa berkas sementara", listOf("uji.gguf"), folder.list()!!.toList())

        shelf.remove(model)
        assertNull(shelf.current())
        assertTrue(folder.list()!!.isEmpty())
    }

    @Test
    fun diambilDariAplikasiVersiLama() = runBlocking {
        val apk = File(work, "MessageVault-3.1.0.apk")
        ZipOutputStream(apk.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("classes.dex"))
            z.write(ByteArray(5000))
            z.closeEntry()
            z.putNextEntry(ZipEntry(OtakFile.ENTRY).apply {
                method = ZipEntry.STORED
                size = body.size.toLong()
                crc = CRC32().apply { update(body) }.value
            })
            z.write(body)
            z.closeEntry()
        }
        val o = shelf.install(listOf(Uri.fromFile(apk)))
        assertEquals(o.problems.toString(), listOf(model), o.completed)
        assertArrayEquals(body, shelf.current()!!.second.readBytes())
        shelf.remove(model)
        // Berkas model yang utuh juga diterima, asal isinya persis sama.
        assertEquals(listOf(model), shelf.install(listOf(file("model.gguf", body))).completed)
        shelf.remove(model)
        assertTrue("tidak dikenal" in shelf.install(listOf(file("lain.gguf", body.copyOf(1_000_000)))).problems.single())
    }

    @Test
    fun yangDipakaiBisaDiganti() = runBlocking {
        val lain = "GGUF".toByteArray() + ByteArray(1_500_000) { (it * 3).toByte() }
        val kedua = model("kedua", lain)
        val dua = OtakShelf(context, listOf(model, kedua), folder)
        dua.install((1..3).map { file("$it.otak", part(it)) })
        dua.install((1..2).map { file("k$it.otak", part(it, kedua, lain)) })
        assertEquals("yang baru dipasang langsung dipakai", "kedua", dua.current()!!.first.id)
        dua.choose(model)
        assertEquals("uji", OtakShelf(context, listOf(model, kedua), folder).current()!!.first.id)
        dua.remove(model)
        assertEquals("yang masih ada menggantikan", "kedua", dua.current()!!.first.id)
    }

    /** Berkas yang dibagikan disusun saat dibaca: bisa dilompati, ukurannya benar, dan sama persis dengan yang diterbitkan. */
    @Test
    fun dibagikanTanpaSalinan() = runBlocking {
        shelf.install((1..3).map { file("$it.otak", part(it)) })
        OtakPartProvider.source = shelf
        val resolver = context.contentResolver
        for (p in 1..3) {
            val uri = OtakPartProvider.uri(context, model, p)
            resolver.query(uri, null, null, null, null)!!.use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("MessageVault-otak-uji-$p-dari-3.otak", c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)))
                assertEquals(model.length(p) + OtakPart.HEAD, c.getLong(c.getColumnIndexOrThrow(OpenableColumns.SIZE)))
            }
            assertArrayEquals("bagian $p", part(p), resolver.openInputStream(uri)!!.use { it.readBytes() })
            resolver.openFileDescriptor(uri, "r")!!.use { d ->
                assertEquals(model.length(p) + OtakPart.HEAD, d.statSize)
                val tengah = ByteArray(6000)
                Os.lseek(d.fileDescriptor, 3000, OsConstants.SEEK_SET)
                var n = 0
                while (n < tengah.size) n += Os.read(d.fileDescriptor, tengah, n, tengah.size - n)
                assertArrayEquals(part(p).copyOfRange(3000, 9000), tengah)
            }
        }
        assertTrue(runCatching { resolver.openFileDescriptor(OtakPartProvider.uri(context, model, 3), "rw") }.isFailure)
        assertTrue(runCatching { resolver.openInputStream(OtakPartProvider.uri(context, model, 4)) }.isFailure)
        // HP lain memasangnya langsung dari kiriman itu.
        val penerima = OtakShelf(context, listOf(model), File(folder, "penerima"))
        assertEquals(listOf(model), penerima.install((1..3).map { OtakPartProvider.uri(context, model, it) }).completed)
        assertArrayEquals(body, penerima.current()!!.second.readBytes())
        // Di HP yang tidak menyediakan berkas perantara isinya dialirkan, dan tetap sama persis.
        OtakPartProvider.seekable = false
        for (p in 1..3) assertArrayEquals("dialirkan, bagian $p", part(p), resolver.openInputStream(OtakPartProvider.uri(context, model, p))!!.use { it.readBytes() })
        penerima.remove(model)
        assertEquals(listOf(model), penerima.install((1..3).map { OtakPartProvider.uri(context, model, it) }).completed)
        assertArrayEquals(body, penerima.current()!!.second.readBytes())
    }

    /** Tanpa otak yang terpasang, asistennya tidak mencoba memuat apa pun. */
    @Test
    fun tanpaOtakTidakAdaYangDimuat() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val client = OtakClient(context, scope, shelf)
            assertEquals(OtakClient.State.Absent, client.check())
            assertFalse(client.wake())
            assertNull(client.write("halo", 5) { true })
            assertNotNull(OtakModels.all.firstOrNull { it.page != null })
        } finally {
            scope.cancel()
        }
    }
}
