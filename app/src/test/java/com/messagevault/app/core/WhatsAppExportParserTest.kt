package com.messagevault.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class WhatsAppExportParserTest {

    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private fun epoch(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi, s).atZone(zone).toInstant().toEpochMilli()

    private val androidIndonesia = """
        20/12/26 13.20 - Pesan dan panggilan terenkripsi secara end-to-end. Tidak seorang pun di luar chat ini yang dapat membacanya.
        20/12/26 13.24 - Budi: Halo, ini daftar belanja:
        - beras 5 kg
        - minyak 2 liter
        20/12/26 13.25 - Ani: Oke siap
        20/12/26 13.25 - Ani: Oke siap
        20/12/26 13.26 - Budi: <Media tidak disertakan>
        20/12/26 13.27 - Budi: Pesan ini telah dihapus
        20/12/26 13.28 - Ani: Sudah kubeli <Pesan ini diedit>
        21/12/26 07.05 - Budi: IMG-20261221-WA0003.jpg (file terlampir)
        Struk belanja
        21/12/26 07.06 - Ani: lokasi: https://maps.google.com/?q=-0.54,123.06
    """.trimIndent()

    @Test
    fun androidIndonesia_multilineMediaHapusEditDanDuplikat() {
        val chat = WhatsAppExportParser.parse(androidIndonesia, "Chat WhatsApp dengan Budi.txt", zone = zone)
        assertEquals("Budi", chat.suggestedTitle)
        assertEquals(DateOrder.DAY_FIRST, chat.dateOrder)
        assertFalse(chat.dateOrderAmbiguous)
        assertEquals(9, chat.messages.size)

        val system = chat.messages[0]
        assertTrue(system.isSystem)
        assertNull(system.sender)
        assertEquals(MessageType.SYSTEM, system.type)

        val multiline = chat.messages[1]
        assertEquals("Budi", multiline.sender)
        assertEquals("Halo, ini daftar belanja:\n- beras 5 kg\n- minyak 2 liter", multiline.body)
        assertEquals(epoch(2026, 12, 20, 13, 24), multiline.timestamp)

        // Dua pesan identik di menit yang sama tetap dua pesan dengan urutan berbeda.
        assertEquals(0, chat.messages[2].sequenceIndex)
        assertEquals(1, chat.messages[3].sequenceIndex)

        assertEquals(MessageType.MEDIA_OMITTED, chat.messages[4].type)
        assertEquals(MessageType.DELETED_PLACEHOLDER, chat.messages[5].type)

        val edited = chat.messages[6]
        assertTrue(edited.isEdited)
        assertEquals("Sudah kubeli", edited.body)

        val attachment = chat.messages[7]
        assertEquals("IMG-20261221-WA0003.jpg", attachment.attachmentName)
        assertEquals(MessageType.IMAGE, attachment.type)
        assertEquals("Struk belanja", attachment.body)

        assertEquals(MessageType.LOCATION, chat.messages[8].type)
        // Jumlah pesan sama (4-4), jadi diurutkan menurut nama.
        assertEquals(listOf("Ani", "Budi"), chat.participants)
        assertEquals(2, chat.attachmentCount)
        assertEquals(1, chat.systemCount)
        assertEquals(1, chat.editedCount)
    }

    @Test
    fun androidInggrisAS_ampmDenganSpasiSempit() {
        val txt = "12/20/26, 1:24\u202FPM - Budi: Hello\n12/20/26, 12:05\u202FAM - Ani: Late night\n12/21/26, 12:30 PM - Budi: Lunch?"
        val chat = WhatsAppExportParser.parse(txt, "WhatsApp Chat with Budi.txt", zone = zone)
        assertEquals(DateOrder.MONTH_FIRST, chat.dateOrder)
        assertEquals(epoch(2026, 12, 20, 13, 24), chat.messages[0].timestamp)
        assertEquals(epoch(2026, 12, 20, 0, 5), chat.messages[1].timestamp)
        assertEquals(epoch(2026, 12, 21, 12, 30), chat.messages[2].timestamp)
    }

    @Test
    fun iphone_kurungSikuDetikDanLampiran() {
        val txt = "\u200E[20/12/26 13.24.10] Budi: Halo\n" +
            "[20/12/26 13.25.02] Ani: \u200E<terlampir: 00000012-PHOTO-2026-12-20-13-25-02.jpg>\n" +
            "[20/12/26 13.26.40] Budi: Lanjut\nbaris kedua"
        val chat = WhatsAppExportParser.parse(txt, "_chat.txt", zone = zone)
        assertNull(chat.suggestedTitle)
        assertEquals(3, chat.messages.size)
        assertEquals(epoch(2026, 12, 20, 13, 24, 10), chat.messages[0].timestamp)
        assertEquals("00000012-PHOTO-2026-12-20-13-25-02.jpg", chat.messages[1].attachmentName)
        assertEquals(MessageType.IMAGE, chat.messages[1].type)
        assertEquals("", chat.messages[1].body)
        assertEquals("Lanjut\nbaris kedua", chat.messages[2].body)
    }

    @Test
    fun urutanTanggalAmbigu_bisaDipaksaPengguna() {
        val txt = "05/06/26 10.00 - Budi: A\n07/08/26 11.00 - Budi: B"
        val auto = WhatsAppExportParser.parse(txt, zone = zone)
        assertTrue(auto.dateOrderAmbiguous)
        assertEquals(epoch(2026, 6, 5, 10, 0), auto.messages[0].timestamp)
        val forced = WhatsAppExportParser.parse(txt, forcedOrder = DateOrder.MONTH_FIRST, zone = zone)
        assertFalse(forced.dateOrderAmbiguous)
        assertEquals(epoch(2026, 5, 6, 10, 0), forced.messages[0].timestamp)
    }

    @Test
    fun formatIsoDanJerman() {
        val iso = WhatsAppExportParser.parse("2026-12-20 13:24 - Budi: Halo", zone = zone)
        assertEquals(DateOrder.YEAR_FIRST, iso.dateOrder)
        assertEquals(epoch(2026, 12, 20, 13, 24), iso.messages.single().timestamp)

        val de = WhatsAppExportParser.parse("20.12.26, 13:24 - Budi: Hallo", zone = zone)
        assertEquals(epoch(2026, 12, 20, 13, 24), de.messages.single().timestamp)
    }

    @Test
    fun barisBiasaBerisiAngka_tidakDianggapHeader() {
        val txt = "20/12/26 13.24 - Budi: Jadwal:\n1.2.3 versi baru rilis\n12/05 rapat"
        val chat = WhatsAppExportParser.parse(txt, zone = zone)
        assertEquals(1, chat.messages.size)
        assertEquals("Jadwal:\n1.2.3 versi baru rilis\n12/05 rapat", chat.messages.single().body)
    }

    @Test
    fun pesanSistemDenganTitikDua_tidakSalahDianggapPengirim() {
        val txt = "20/12/26 13.24 - Budi mengubah subjek dari \"Lama\" menjadi \"Baru: 2026\""
        val chat = WhatsAppExportParser.parse(txt, zone = zone)
        assertTrue(chat.messages.single().isSystem)
    }

    @Test
    fun fileBukanExportChat_ditolakDenganPesanJelas() {
        try {
            WhatsAppExportParser.parse("Ini hanya catatan biasa\ntanpa format WhatsApp", zone = zone)
            fail("Seharusnya melempar ExportParseException")
        } catch (e: ExportParseException) {
            assertTrue(e.message!!.contains("Ekspor chat"))
        }
    }

    @Test
    fun bomDanCrlf_ditangani() {
        val txt = "\uFEFF20/12/26 13.24 - Budi: Halo\r\n20/12/26 13.25 - Ani: Hai\r\n"
        val chat = WhatsAppExportParser.parse(txt, zone = zone)
        assertEquals(listOf("Halo", "Hai"), chat.messages.map { it.body })
    }

    @Test
    fun judulDariNamaFile() {
        assertEquals("Keluarga", WhatsAppExportParser.titleFromFileName("WhatsApp Chat with Keluarga.txt"))
        assertEquals("Tim A", WhatsAppExportParser.titleFromFileName("WhatsApp Chat - Tim A.zip"))
        assertEquals("catatan", WhatsAppExportParser.titleFromFileName("catatan.txt"))
        // Hanya nama yang ditulis WhatsApp sendiri yang dianggap pasti.
        val isi = "20/12/26 13.24 - Budi: Halo"
        assertTrue(WhatsAppExportParser.parse(isi, "Chat WhatsApp dengan Grup BD.txt").titleCertain)
        assertFalse(WhatsAppExportParser.parse(isi, "catatan.txt").titleCertain)
        assertFalse(WhatsAppExportParser.parse(isi, "_chat.txt").titleCertain)
    }

    @Test
    fun grupDicocokkanDariNamaBerkasTanpaMenebak() {
        val grup = listOf("BD/RFU Plant \uD83D\uDD27", "Grup BD", "Grup BD Malam", "Shift (2)")
        fun cocok(judul: String?) = TextTools.sameTitle(judul, grup) { it }
        assertEquals(listOf("Grup BD"), cocok("grup  bd"))
        // Tanda yang tidak boleh ada di nama berkas, dan akhiran berkas yang tersimpan dua kali.
        assertEquals(listOf("BD/RFU Plant \uD83D\uDD27"), cocok("BD_RFU Plant"))
        assertEquals(listOf("Grup BD"), cocok("Grup BD (1)"))
        assertEquals(listOf("Shift (2)"), cocok("Shift (2)"))
        // Yang sekadar mirip bukan grup yang sama.
        assertTrue(cocok("Grup BD Siang").isEmpty())
        assertTrue(cocok(null).isEmpty() && cocok("").isEmpty() && cocok("\uD83D\uDD27").isEmpty())
    }
}
