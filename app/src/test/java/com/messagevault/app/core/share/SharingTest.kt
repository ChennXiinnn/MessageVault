package com.messagevault.app.core.share

import com.messagevault.app.core.BackupCrypto
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Bekal asisten yang dititipkan di berkas aplikasi. Semua datanya fiktif. */
class SharingTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val signature = ByteArray(900) { (it * 7).toByte() }

    /** ZIP biasa dengan "APK Signing Block" di depan daftar isinya, seperti berkas APK sungguhan. */
    private fun apk(padded: Boolean = true): File {
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("classes.dex")); z.write(ByteArray(5_000) { (it % 251).toByte() }); z.closeEntry()
                z.putNextEntry(ZipEntry("AndroidManifest.xml")); z.write("manifest".toByteArray()); z.closeEntry()
            }
        }.toByteArray()
        val end = zip.size - 22
        val directory = ByteBuffer.wrap(zip).order(ByteOrder.LITTLE_ENDIAN).getInt(end + 16)
        val pairs = listOf(0x7109871a to signature)
        var size = 8 + pairs.sumOf { 12 + it.second.size } + 24
        val filler = if (padded) 4096 - size % 4096 else 0
        size += filler
        val block = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).putLong(size - 8L)
        for ((id, v) in pairs) block.putLong(v.size + 4L).putInt(id).put(v)
        if (filler > 0) block.putLong(filler - 8L).putInt(0x42726577).put(ByteArray(filler - 12))
        block.putLong(size - 8L).put("APK Sig Block 42".toByteArray())
        val tail = ByteBuffer.wrap(zip.copyOfRange(end, zip.size)).order(ByteOrder.LITTLE_ENDIAN).putInt(16, directory + size)
        return folder.newFile().apply { writeBytes(zip.copyOf(directory) + block.array() + zip.copyOfRange(directory, end) + tail.array()) }
    }

    private fun carry(source: File, payload: ByteArray?): File = folder.newFile().also { f -> f.outputStream().use { ApkPack.write(source, payload, it) } }

    private fun entries(f: File): Map<String, List<Byte>> = ZipFile(f).use { z -> z.entries().toList().associate { it.name to z.getInputStream(it).readBytes().toList() } }

    @Test
    fun titipanTerbacaDanIsiAplikasinyaTetap() {
        for (padded in listOf(true, false)) {
            val source = apk(padded)
            assertNull("aplikasi yang diunduh biasa", ApkPack.read(source))
            for (size in listOf(1, 3_000, 4_096, 70_000)) {
                val payload = ByteArray(size) { (it * 31).toByte() }
                val out = carry(source, payload)
                assertArrayEquals(payload, ApkPack.read(out))
                assertEquals("berkas di dalamnya tidak berubah", entries(source), entries(out))
                val bytes = out.readBytes()
                assertTrue("tanda tangannya ikut apa adanya", indexOf(bytes, signature) > 0)
                if (padded) {
                    val directory = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(bytes.size - 22 + 16)
                    val block = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getLong(directory - 24) + 8
                    assertEquals("panjang bloknya kelipatan 4096", 0L, block % 4096)
                }
            }
        }
    }

    /** Aplikasi dengan otak bawaan lebih dari 1,5 GB: kemajuannya terlihat, dan bisa dihentikan di tengah jalan. */
    @Test
    fun kemajuannyaDilaporkanDanBisaDihentikan() {
        val source = apk()
        val steps = ArrayList<Long>()
        val out = folder.newFile().also { f -> f.outputStream().use { ApkPack.write(source, byteArrayOf(1, 2, 3), it) { n -> steps += n } } }
        assertArrayEquals(byteArrayOf(1, 2, 3), ApkPack.read(out))
        assertTrue(steps.isNotEmpty() && steps == steps.sorted() && steps.last() <= source.length())
        val stopped = runCatching { ApkPack.write(source, null, java.io.ByteArrayOutputStream()) { throw IllegalStateException("berhenti") } }
        assertEquals("berhenti", stopped.exceptionOrNull()?.message)
    }

    private fun indexOf(all: ByteArray, part: ByteArray): Int = (0..all.size - part.size).firstOrNull { i -> part.indices.all { all[i + it] == part[it] } } ?: -1

    @Test
    fun dibagikanLagiMenggantiTitipanLama() {
        val source = apk()
        val first = carry(source, "bekal pertama".toByteArray())
        val second = carry(first, "bekal kedua".toByteArray())
        assertEquals("bekal kedua", ApkPack.read(second)!!.toString(Charsets.UTF_8))
        assertEquals("tidak menumpuk", -1, indexOf(second.readBytes(), "bekal pertama".toByteArray()))
        assertArrayEquals("tanpa titipan kembali seperti semula", source.readBytes(), carry(second, null).readBytes())
    }

    @Test
    fun berkasYangBukanAplikasiDitolak() {
        val zip = folder.newFile().apply { ZipOutputStream(outputStream()).use { z -> z.putNextEntry(ZipEntry("a.txt")); z.write(ByteArray(100)); z.closeEntry() } }
        assertThrows(ApkPack.NotSignedApk::class.java) { ApkPack.read(zip) }
        assertThrows(ApkPack.NotSignedApk::class.java) { ApkPack.read(folder.newFile().apply { writeBytes(ByteArray(40)) }) }
    }

    private val pack = SkillPack(
        createdAt = 1_798_000_000_000, appVersion = "2.2.0", lessons = listOf(PackLesson("DT 911 perdana RNI", false, "INFO", 5), PackLesson("DT 903 kopling \"slip\"\nmp dedi", true, null, 6)),
        fields = listOf(PackField("LOKASI", "DT 901 di CE3", "CE3", 7)), words = "ngadat", prefixes = "merah=ex, xkz", groups = listOf("Grup BD Uji"), checked = 48, right = 44, knowledge = """{"units":{}}""".toByteArray()
    )

    @Test
    fun bekalUtuhSesudahDikirim() {
        for (password in listOf(null, "sandi-uji-1")) {
            val bytes = pack.encode(password?.toCharArray())
            assertEquals(password != null, SkillPack.isLocked(bytes))
            val got = SkillPack.decode(bytes, password?.toCharArray())
            assertEquals(pack.lessons, got.lessons)
            assertEquals(pack.fields, got.fields)
            assertEquals(listOf("ngadat", "merah=ex, xkz", "2.2.0"), listOf(got.words, got.prefixes, got.appVersion))
            assertEquals(listOf("Grup BD Uji") to (48 to 44), got.groups to (got.checked to got.right))
            assertArrayEquals(pack.knowledge, got.knowledge)
            assertFalse(got.isEmpty)
        }
        assertTrue(SkillPack(1, "2.2.0").isEmpty)
        assertNull("pengetahuan yang tidak diikutkan", SkillPack.decode(SkillPack(1, "2.2.0", words = "ngadat").encode()).knowledge)
    }

    @Test
    fun bekalTerkunciAtauRusakTidakDipakai() {
        val locked = pack.encode("sandi-uji-1".toCharArray())
        assertThrows(BackupCrypto.WrongPasswordException::class.java) { SkillPack.decode(locked, "sandi-lain-9".toCharArray()) }
        assertThrows(SkillPack.Invalid::class.java) { SkillPack.decode(locked) }
        assertEquals("isinya tidak terbaca tanpa kata sandi", -1, indexOf(locked, "RNI".toByteArray()))
        val open = pack.encode()
        assertThrows(SkillPack.Invalid::class.java) { SkillPack.decode(open.copyOf(open.size / 2)) }
        assertThrows(SkillPack.Invalid::class.java) { SkillPack.decode("bukan bekal".toByteArray()) }
        assertThrows("dari versi yang lebih baru", SkillPack.Invalid::class.java) { SkillPack.decode(open.copyOf().also { it[7] = 9 }) }
    }
}
