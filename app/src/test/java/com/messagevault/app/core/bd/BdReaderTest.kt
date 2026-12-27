package com.messagevault.app.core.bd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Pembaca lembar laporan: format resmi (6.1–6.4) dan ketikan bebas. Semua data fiktif. */
class BdReaderTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private fun at(day: Int, hour: Int, minute: Int) = LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun sheets(text: String, sent: Long = at(3, 12, 0), edits: Map<BdPart, String> = emptyMap()): List<BdSheet> {
        val r = BdFilter.classify(BdInput(text, sent, zone))
        return BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift, edits = edits)
    }

    private fun sheet(text: String, sent: Long = at(3, 12, 0)) = sheets(text, sent).single()

    @Test fun formatOperator() {
        val s = sheet(BdFilterTest.F61)
        assertEquals("DT-901", s.value(BdPart.UNIT))
        assertEquals("6430,5", s.value(BdPart.HM))
        assertEquals("Jalan hauling km 5", s.value(BdPart.LOKASI))
        assertEquals("Retarder tidak berfungsi", s.value(BdPart.PROBLEM))
        assertEquals("Tono", s.value(BdPart.OPERATOR))
        assertEquals("Surya", s.value(BdPart.PENGAWAS))
        assertEquals("Kamis, 3 Desember 2026", s.value(BdPart.TANGGAL))
        assertEquals(BdOrigin.TERTULIS, s[BdPart.PROBLEM]!!.origin)
        // Format ini memang tidak memuat jam mulai: isiannya tetap kosong, dan tidak disebut kurang karena BD-nya memakai jam pesannya dikirim.
        assertNull(s.value(BdPart.MULAI))
        assertTrue(s.missing.isEmpty())
    }

    @Test fun formatService() {
        val s = sheet(BdFilterTest.F62)
        assertEquals("Cek wiring retarder\nGanti relay retarder", s.value(BdPart.TINDAKAN))
        assertEquals("Dedi, Yoga", s.value(BdPart.MEKANIK))
        assertEquals("Retarder tidak berfungsi", s.value(BdPart.PROBLEM))
        assertEquals("08.15", s.value(BdPart.MULAI))
        assertEquals("10.40", s.value(BdPart.SELESAI))
        assertTrue(s.missing.isEmpty())
        assertNull("Noted kosong bukan isian", s.value(BdPart.CATATAN))
    }

    @Test fun formatGreasing_mulaiDihitung() {
        val s = sheet(BdFilterTest.F63)
        assertEquals("16.15", s.value(BdPart.SELESAI))
        assertEquals("16.10", s.value(BdPart.MULAI))
        assertEquals(BdOrigin.HITUNG, s[BdPart.MULAI]!!.origin)
        assertEquals("Greasing, Inspeksi +cleaning tanki fuel kompresor", s.value(BdPart.TINDAKAN))
        assertEquals("Bayu, Wawan", s.value(BdPart.MEKANIK))
    }

    @Test fun formatBaseControl() {
        val s = sheet(BdFilterTest.F64)
        assertEquals("08.15", s.value(BdPart.MULAI))
        assertEquals("6430", s.value(BdPart.HM))
        assertEquals("BD", s.value(BdPart.STATUS))
        assertTrue(s.missing.isEmpty())
    }

    @Test fun ketikanBebas_dibacaAi() {
        val s = sheet("DT 901 ready jam 10.40, ganti relay retarder. mp dedi, yoga")
        assertEquals("ganti relay retarder", s.value(BdPart.TINDAKAN))
        assertEquals("dedi, yoga", s.value(BdPart.MEKANIK))
        assertEquals("10.40", s.value(BdPart.SELESAI))
        assertEquals(BdOrigin.AI, s[BdPart.TINDAKAN]!!.origin)
        assertTrue(BdPart.MULAI in s.missing)
        assertTrue(BdPart.PROBLEM in s.missing)
    }

    @Test fun ketikanBebas_lokasiOperatorPart() {
        val a = sheet("EX 950 BD hose boom bocor di front utara operator Tono jam 13.10")
        assertEquals("hose boom bocor", a.value(BdPart.PROBLEM))
        assertEquals("front utara", a.value(BdPart.LOKASI))
        assertEquals("Tono", a.value(BdPart.OPERATOR))
        assertNull("operator bukan mekanik", a.value(BdPart.MEKANIK))
        val b = sheet("DT 901 menunggu part kampas rem")
        assertEquals("kampas rem", b.value(BdPart.TUNGGU))
        assertEquals("menunggu kampas rem", b.headline)
        assertEquals("km 12", sheet("DT 901 BD ban pos 3 pecah km 12").value(BdPart.LOKASI))
        assertEquals("14023", sheet("Dt 901 hm 14023 rfu ganti ban pos 4").value(BdPart.HM))
    }

    @Test fun beberapaUnit_tiapUnitSatuLembar() {
        val list = sheets("DT 901 RFU 10.40 ganti relay\nEX 950 BD hose bocor jam 09.30 di front 2")
        assertEquals(listOf("DT-901", "EX-950"), list.map { it.value(BdPart.UNIT) })
        assertEquals("ganti relay", list[0].value(BdPart.TINDAKAN))
        assertNull("lokasi EX tidak bocor ke DT", list[0].value(BdPart.LOKASI))
        assertEquals("hose bocor", list[1].value(BdPart.PROBLEM))
        assertEquals("front 2", list[1].value(BdPart.LOKASI))
        assertEquals("09.30", list[1].value(BdPart.MULAI))
    }

    @Test fun isianSelaluKutipanDariPesan() {
        for (t in listOf("DT 230 ganti kampas rem pos 1 2 3 4 selesai jam 14.20 oleh asep dan yusuf", "MG 03 *bocor oli hidrolik* silinder kiri posisi disposal 2 🙏", "DT-205 Ban Pos 3 KEMPES parkiran atas")) {
            for (e in sheet(t).entries) if (e.origin == BdOrigin.AI && e.part != BdPart.STATUS) {
                assertTrue("\"${e.value}\" harus ada di \"$t\"", t.replace("*", "").contains(e.value.substringBefore(", ")))
                assertNotNull(e.range)
            }
        }
    }

    @Test fun isianDariPenggunaMenang() {
        val s = sheets("DT 901 BD rem blong", edits = mapOf(BdPart.LOKASI to "Workshop", BdPart.PROBLEM to "Rem blong sebelah kiri")).single()
        assertEquals("Workshop", s.value(BdPart.LOKASI))
        assertEquals("Rem blong sebelah kiri", s.value(BdPart.PROBLEM))
        assertEquals(BdOrigin.ANDA, s[BdPart.PROBLEM]!!.origin)
    }

    @Test fun susunanRapi_dibacaSamaOlehPenyaring() {
        val s = sheet("DT 901 RFU 10.40 ganti relay retarder di workshop mp dedi, yoga hm 6430")
        val text = BdReader.tidy(s)
        assertTrue(text.startsWith("🟢 *DT-901 · RFU*\nKAMIS, 3 DESEMBER 2026\nSHIFT 1 (DAY)\n\n*CODE UNIT:* DT-901\n*HM/KM:* 6430\n*FINISH:* 10.40\n*LOCATION:* workshop\n*ACTION:* ganti relay retarder\n*STATUS:* RFU\n*MP:* dedi, yoga"))
        val r = BdFilter.classify(BdInput(text, at(3, 12, 5), zone))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals("DT-901", r.units.single().code)
        assertEquals("10.40", r.finish)
        assertEquals(LocalDate.of(2026, 12, 3), r.shiftDate)
    }

    /** Beberapa unit dalam satu baris: status dan masalahnya milik unitnya sendiri. */
    @Test fun satuBarisBeberapaUnit() {
        fun baca(text: String): List<String> {
            val r = BdFilter.classify(BdInput(text, 1_766_500_000_000L))
            return BdReader.read(text, r.units, r.job, r.status).map { x -> listOf(x.value(BdPart.UNIT), x.status.name, x.value(BdPart.PROBLEM) ?: x.value(BdPart.TINDAKAN)).joinToString("|") }
        }
        assertEquals(listOf("DT-903|BD|kopling slip", "DT-906|RFU|ganti lampu"), baca("DT 903 BD kopling slip, DT 906 RFU ganti lampu"))
        assertEquals("daftar unit dengan masalah yang sama", listOf("DT-903|BD|ban bocor", "DT-906|BD|ban bocor"), baca("DT 903, DT 906 BD ban bocor"))
        assertEquals("masalah ditulis di depan unitnya", listOf("DT-903|BD|kopling slip", "DT-906|BD|lampu mati"), baca("kopling slip DT 903, lampu mati DT 906"))
        assertEquals("kata pembuka berlaku untuk semua", listOf("DT-903|RFU", "DT-906|RFU"), baca("RFU : DT 903 ganti lampu & DT 906 stel rem").map { it.substringBeforeLast('|') })
    }

    /** Contoh sungguhan 24/12: START dan FINISH di satu baris; jam 19.20 itu jam selesainya, bukan jam mulainya. */
    @Test fun mulaiDanSelesaiSatuBaris() {
        fun form(jam: String, problem: String = "Schedule greasing") = sheet("Code  Unit.: ST 90\nHM/KM : 12314\n$jam\nProblem : $problem\nStatus : RFU", at(24, 19, 30))
        for (jam in listOf("START : FINISH : 19.20", "*START :*   *FINISH :* 19,20", "START : 00.00\nFINISH : 1920", "START: FINISH: 19:20 wita", "START : FINISH : 19 20", "START : 00 00\nFINISH : 19. 20")) {
            val s = form(jam)
            assertEquals(jam, "19.20", s.value(BdPart.SELESAI))
            assertEquals(jam, "19.15", s.value(BdPart.MULAI))
            assertEquals(jam, BdOrigin.HITUNG, s[BdPart.MULAI]!!.origin)
            assertEquals(jam, "Kamis, 24 Desember 2026", s.value(BdPart.TANGGAL))
        }
        // Contoh sungguhan 27/12: "FINISH : 23 54" ditampilkan mentah, dan jam selesainya tidak ikut terhitung.
        val spasi = BdFilter.classify(BdInput("Code Unit. : DT.947\nSTART : 08 10\nFINISH : 09 20\nProblem : ganti lampu\nStatus : RFU", at(24, 19, 30))).units.single()
        assertEquals("08.10" to "09.20", spasi.start to spasi.finish)
        val dua = form("START : 08.10 FINISH : 09.20", "ganti lampu")
        assertEquals("08.10", dua.value(BdPart.MULAI))
        assertEquals("09.20", dua.value(BdPart.SELESAI))
        // Perbaikan yang memang mulai tengah malam tidak ikut dikosongkan.
        assertEquals("00.00", form("START : 00.00\nFINISH : 04.20", "hose bocor").value(BdPart.MULAI))
    }

    /** Laporan yang disalin dari grup lain membawa jam dan nama pengirim aslinya; itu bukan isi laporannya. */
    @Test fun kepalaPesanSalinanTidakDibaca() {
        val text = "[18.44, 24/12/2026] Tono Uji: DT 901 BD rem blong di km 12\n[18.45, 24/12/2026] +62 811-0000-0000: DT 905 RFU 10.40 ganti lampu depan"
        val (a, b) = sheets(text, at(24, 19, 0))
        assertEquals("rem blong", a.value(BdPart.PROBLEM))
        assertEquals("km 12", a.value(BdPart.LOKASI))
        assertNull(a.value(BdPart.MULAI))
        assertNull(a.value(BdPart.MEKANIK))
        assertNull(b.value(BdPart.MULAI))
        assertEquals("10.40", b.value(BdPart.SELESAI))
        // Letak katanya di teks asli tidak bergeser, dan pesan yang sama tetap dikenali sebagai pesan yang sama.
        assertEquals("rem blong", text.substring(a[BdPart.PROBLEM]!!.range!!))
        assertEquals(BdFilter.matchKey("DT 901 BD rem blong"), BdFilter.matchKey("[18.44, 24/12/2026] Tono Uji: DT 901 BD rem blong"))
        // Kurung siku biasa bukan kepala pesan.
        assertEquals(BdFilter.matchKey("[penting] DT 901: BD"), "pentingdt901bd")
    }
}
