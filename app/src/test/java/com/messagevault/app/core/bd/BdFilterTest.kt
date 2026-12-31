package com.messagevault.app.core.bd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 26 contoh uji dari "Panduan Integrasi Aplikasi Base Control" bagian 9.10 (jam kirim WITA, tahun 2026),
 * ditambah format 6.1–6.5 persis seperti di dokumen. Teks salinan selalu sama dengan pesan aslinya (9.7, 23/12).
 */
class BdFilterTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private fun at(day: Int, month: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun c(text: String?, sent: Long, media: Boolean = false, extraUnits: List<String> = emptyList(), extraWords: List<String> = emptyList()) =
        BdFilter.classify(BdInput(text, sent, zone, isMedia = media, extraUnitPrefixes = extraUnits, extraProblemWords = extraWords))

    private fun d(day: Int) = LocalDate.of(2026, 12, day)

    companion object {
        const val F61 = "🚨 LAPORAN KERUSAKAN UNIT / BREAKDOWN REPORT 🚨\n\n📅 Hari / Tanggal:kamis,03-12-2026\n\n👷‍♂️ DRIVER/OPERATOR:  Tono\n\n" +
            "🚜 Unit No.: DT 901\n\n⏱️ Hour Meter (HM): 6430,5\n\n📍 Lokasi / Posisi: Jalan hauling km 5\n\n👨‍💼 Pengawas Lapangan : Surya\n\n" +
            "❌ PROBLEM / KENDALA: Retarder tidak berfungsi"
        const val F62 = "✅ LAPORAN UNIT ✅ \n  Code Number :  DT 901\n  Hm : 6430,5\n  Location : Jalan hauling km 5\n  Date : 03-12-26\n" +
            "  Start : 08.15\n  Finish : 10.40\n  Status :Rfu\n\n😵 Keluhan operator : Retarder tidak berfungsi\n\n☣️ Trouble :\n" +
            "        • Retarder tidak berfungsi\n\n🩺 Analisa :\n\n⚒️ Action:\n- Cek wiring retarder\n- Ganti relay retarder\n\n\n" +
            "🔓 HIERARCHY.  COMPONENT \nmajor comp : \nComp sect : \n\n🚨 P/N Causing Failure\nPart  Number :... \n\nPengawas:Surya\n\n" +
            "👷🏻‍♂️Mekanik :\n- Dedi\n- Yoga\n\nNoted:"
        const val F63 = "*Kamis, 03 Desember 2026*\n   *Shift: 1 (day)*\n  Code  Unit.    : ST 90\n   HM/KM         : 6330,3\n \n" +
            "  START          : \n   FINISH          : 16:15\n\nLocation          : Workshop\n\nProblem          : Greasing & Inspeksi\n\n" +
            "Action             : Greasing, Inspeksi +cleaning tanki fuel kompresor\n\n Status            : RFU \n MP                 : Bayu, Wawan\nNOTE               :"
        const val F64 = "🔴 *DT-901 · BREAKDOWN*\nKAMIS, 3 DESEMBER 2026\nSHIFT 1 (DAY)\n\n*CODE UNIT:* DT-901\n*HM/KM:* 6430\n*START:* 08:15\n" +
            "*LOCATION:* Jalan hauling km 5\n*PROBLEM:* Retarder tidak berfungsi\n*STATUS:* BD\n\n*OPERATOR:* Tono\n*PENGAWAS:* Surya"
        const val F65 = "🔴 *DT-901 · BREAKDOWN*\nKAMIS, 3 DESEMBER 2026\nSHIFT 1 (DAY)\n\n_Rincian laporan di pesan berikutnya._"
    }

    // ---------------------------------------------------------------- contoh 1–16

    @Test fun contoh01_bdBaru() {
        val r = c("DT 901 BD rem blong jam 08.15", at(3, 12, 8, 20))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.BD, r.status)
        assertEquals(listOf("DT-901"), r.units.map { it.code })
        assertEquals("08.15", r.start)
        assertEquals(BdShift.DAY, r.shift)
        assertEquals(d(3), r.shiftDate)
    }

    @Test fun contoh02_rfu() {
        val r = c("DT 901 ready jam 10.40, ganti relay retarder. mp dedi, yoga", at(3, 12, 10, 42))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.RFU, r.status)
        assertEquals("DT-901", r.units.single().code)
        assertEquals("10.40", r.finish)
        assertNull(r.start)
    }

    @Test fun contoh03_continue() {
        val r = c("DT 901 menunggu part kampas rem", at(3, 12, 11, 5))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.CONTINUE, r.status)
        assertEquals("DT-901", r.units.single().code)
    }

    @Test fun contoh04_running() {
        val r = c("EX 950 masih running, bunyi di swing", at(3, 12, 11, 0))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.RUNNING, r.status)
        assertEquals("EX-950", r.units.single().code)
        assertTrue(r.flags.any { it.contains("running") })
    }

    @Test fun contoh05_greasingSelesai() {
        val r = c("ST 90 greasing selesai 16.15 mp bayu, wawan", at(3, 12, 16, 20))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdJob.GREASING, r.job)
        assertEquals(BdStatus.RFU, r.status)
        assertEquals("ST-90", r.units.single().code)
        assertEquals("16.15", r.finish)
        assertNull(r.start)
    }

    @Test fun contoh06_readyTanpaJam() {
        val r = c("DT 901 ready", at(3, 12, 12, 0))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.RFU, r.status)
        assertTrue(r.flags.any { it.startsWith("jam selesai tidak tertulis") })
    }

    @Test fun contoh07_unitTidakTertulis() {
        val r = c("Unit sudah ready ya pak", at(3, 12, 12, 1))
        assertEquals(BdVerdict.CEK, r.verdict)
        assertTrue(r.flags.contains("unit tidak tertulis"))
    }

    @Test fun contoh08_pertanyaan() = assertEquals(BdVerdict.OBROLAN, c("DT 901 sudah ready?", at(3, 12, 12, 3)).verdict)

    @Test fun contoh09_penugasan() = assertEquals(BdVerdict.OBROLAN, c("@Dedi tolong cek DT 901", at(3, 12, 12, 5)).verdict)

    @Test fun contoh10_sapaan() = assertEquals(BdVerdict.OBROLAN, c("siap pak", at(3, 12, 12, 6)).verdict)

    @Test fun contoh11_fotoTanpaKeterangan() {
        assertEquals(BdVerdict.OBROLAN, c(BdFilter.mediaCaption("📷 Foto"), at(3, 12, 12, 7), media = true).verdict)
        assertEquals(BdVerdict.OBROLAN, c(null, at(3, 12, 12, 7), media = true).verdict)
    }

    @Test fun contoh12_laporanSudahDikirim() = assertEquals(BdVerdict.OBROLAN, c("Laporan unit sudah saya kirim", at(3, 12, 12, 10)).verdict)

    @Test fun contoh13_dinihari() {
        val r = c("DT 901 BD jam 02.55 lampu mati", at(4, 12, 3, 10))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.BD, r.status)
        assertEquals(BdShift.NIGHT, r.shift)
        assertEquals(d(3), r.shiftDate)
    }

    @Test fun contoh14_jamKejadianKemarin() {
        val r = c("DT 901 BD jam 23.00 oli bocor", at(4, 12, 7, 30))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.BD, r.status)
        assertEquals(BdShift.NIGHT, r.shift)
        assertEquals(d(3), r.shiftDate)
    }

    @Test fun contoh15_duaUnit() {
        val r = c("DT 901 RFU 10.40 ganti relay\nEX 950 BD hose bocor jam 09.30", at(3, 12, 10, 45))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(listOf("DT-901", "EX-950"), r.units.map { it.code })
        assertEquals(BdStatus.RFU, r.units[0].status)
        assertEquals("10.40", r.units[0].finish)
        assertEquals(BdStatus.BD, r.units[1].status)
        assertEquals("09.30", r.units[1].start)
        assertEquals(BdShift.DAY, r.shift)
        assertEquals(d(3), r.shiftDate)
    }

    @Test fun contoh16_atDiTengahLaporan() {
        val text = "DT 901 @Dedi BD rem blong jam 08.15"
        val r = c(text, at(3, 12, 9, 0))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.BD, r.status)
        assertEquals("08.15", r.start)
        assertEquals(BdCopy.Adjusted(text, emptyList()), BdCopy.adjust(text))
    }

    // ---------------------------------------------------------------- contoh 17–22 (format)

    @Test fun contoh17_formatOperator() {
        val r = c(F61, at(3, 12, 8, 20))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.BD, r.status)
        assertEquals("DT-901", r.units.single().code)
        assertEquals(BdShift.DAY, r.shift)
        assertEquals(d(3), r.shiftDate)
        assertEquals(d(3), r.writtenDate)
    }

    @Test fun contoh18_formatService() {
        val r = c(F62, at(3, 12, 10, 42))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.RFU, r.status)
        assertEquals("DT-901", r.units.single().code)
        assertEquals("08.15", r.start)
        assertEquals("10.40", r.finish)
        assertEquals(d(3), r.shiftDate)
    }

    @Test fun contoh19_formatGreasing() {
        val r = c(F63, at(3, 12, 16, 20))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdJob.GREASING, r.job)
        assertEquals(BdStatus.RFU, r.status)
        assertEquals("ST-90", r.units.single().code)
        assertEquals("16.15", r.finish)
        assertEquals(BdShift.DAY, r.shift)
    }

    @Test fun contoh20_formatBaseControl() {
        val r = c(F64, at(3, 12, 8, 20))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.BD, r.status)
        assertEquals("DT-901", r.units.single().code)
        assertEquals("08.15", r.start)
    }

    @Test fun contoh21_fotoLaluTeksLengkap() {
        val photo = c(F65, at(3, 12, 8, 20), media = true)
        assertEquals(BdVerdict.CEK, photo.verdict)
        assertTrue(photo.detailFollows)
        val full = c(F64, at(3, 12, 8, 21))
        assertEquals(BdVerdict.LAPORAN, full.verdict)
        assertTrue(BdMerge.isFollowUp(photo, "Tono", 1L, at(3, 12, 8, 20), full, "Tono", 1L, at(3, 12, 8, 21)))
        // Pengirim lain atau grup lain bukan lanjutan.
        assertFalse(BdMerge.isFollowUp(photo, "Tono", 1L, at(3, 12, 8, 20), full, "Dedi", 1L, at(3, 12, 8, 21)))
        assertFalse(BdMerge.isFollowUp(photo, "Tono", 1L, at(3, 12, 8, 20), full, "Tono", 2L, at(3, 12, 8, 21)))
    }

    @Test fun contoh22_pesanSamaDiGrupLain() {
        val a = "DT 901 BD rem blong jam 08.15"
        val b = "DT 901 BD rem blong jam 08.15 "
        assertTrue(BdMerge.sameText(BdFilter.matchKey(a), at(3, 12, 8, 20), BdFilter.matchKey(b), at(3, 12, 8, 25)))
        assertFalse(BdMerge.sameText(BdFilter.matchKey(a), at(3, 12, 8, 20), BdFilter.matchKey(b), at(4, 12, 8, 25)))
        assertFalse(BdMerge.sameText(BdFilter.matchKey(a), at(3, 12, 8, 20), BdFilter.matchKey("DT 905 BD rem blong jam 08.15"), at(3, 12, 8, 25)))
    }

    // ---------------------------------------------------------------- contoh 23–26

    @Test fun contoh23_judulSatuBaris() {
        val text = "Laporan BD DT 901 rem blong jam 08.15"
        val r = c(text, at(3, 12, 8, 20))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.BD, r.status)
        assertEquals("DT-901", r.units.single().code)
        assertEquals("08.15", r.start)
        assertEquals(text, BdCopy.adjust(text).text)
    }

    @Test fun contoh24_pertanyaanBerisiMasalah() {
        val text = "DT 901 BD rem blong, bisa ditangani?"
        assertEquals(BdVerdict.CEK, c(text, at(3, 12, 8, 20)).verdict)
        assertEquals(text, BdCopy.adjust(text).text)
    }

    @Test fun contoh25_atDiAkhir() {
        val text = "DT 901 rem blong @Dedi tolong dicek"
        val r = c(text, at(3, 12, 8, 20))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.BD, r.status)
        assertEquals("DT-901", r.units.single().code)
        assertEquals(text, BdCopy.adjust(text).text)
    }

    @Test fun contoh26_siapOperasiTanpaUnit() {
        val r = c("Siap operasi pak", at(3, 12, 12, 0))
        assertEquals(BdVerdict.CEK, r.verdict)
        assertTrue(r.flags.contains("unit tidak tertulis"))
    }

    /** Bagian unitnya disebut, tetapi kata kerusakannya tidak baku: paling sedikit ditanyakan, tidak hilang tanpa jejak. */
    @Test fun kerusakanDenganKataTidakBakuTidakHilang() {
        for (t in listOf("DT 901 gear 6 netral sendiri", "DT 901 ganti emergency stop", "DT 901 drak link bengkok", "DT 901 drag link bengkok",
            "DT 901 penutup vesel tidak rapat", "DT 901 clutch slipping", "DT 901 spakboard belakang lh rapat di tyre", "EX 919 cleaning & painting"))
            for (tail in listOf("", ", posisi km 9"))
                assertTrue(t + tail, c(t + tail, at(3, 12, 9, 3)).verdict != BdVerdict.OBROLAN)
        // Yang bukan laporan mekanik tetap tidak ikut.
        for (t in listOf("DT 901 muat ore ke RNI", "DT 901 antri di timbangan", "DT 901 overspeed 45 km/jam, sudah di coaching", "DT 901 posisi km 9"))
            assertEquals(t, BdVerdict.OBROLAN, c(t, at(3, 12, 9, 3)).verdict)
    }
}

class BdCopyTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private fun at(day: Int, month: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun salinanContoh1dan2SamaDenganDokumen() {
        val out = BdCopy.join(
            listOf(
                BdCopy.Block(at(3, 12, 10, 42), "Dedi", "DT 901 ready jam 10.40, ganti relay retarder. mp dedi, yoga"),
                BdCopy.Block(at(3, 12, 8, 20), "Tono", "DT 901 BD rem blong jam 08.15")
            ),
            zone
        )
        assertEquals(
            "[08.20, 3/12/2026] Tono: DT 901 BD rem blong jam 08.15\n" +
                "[10.42, 3/12/2026] Dedi: DT 901 ready jam 10.40, ganti relay retarder. mp dedi, yoga",
            out
        )
    }

    @Test fun salinanContoh15dan18() {
        val c15 = BdCopy.block(BdCopy.Block(at(3, 12, 10, 45), "Rudi", "DT 901 RFU 10.40 ganti relay\nEX 950 BD hose bocor jam 09.30"), zone)
        assertEquals("[10.45, 3/12/2026] Rudi: DT 901 RFU 10.40 ganti relay\nEX 950 BD hose bocor jam 09.30", c15)
        val c18 = BdCopy.block(BdCopy.Block(at(3, 12, 10, 42), "Dedi", BdFilterTest.F62), zone)
        assertTrue(c18.startsWith("[10.42, 3/12/2026] Dedi: ✅ LAPORAN UNIT ✅"))
        assertTrue(c18.contains("\n  Status :Rfu\n"))
        assertFalse(c18.contains('@'))
    }

    @Test fun namaPengirimDirapikan() {
        assertEquals("Tanpa Nama", BdCopy.cleanName(" "))
        assertEquals("Pak Budi Shift 1", BdCopy.cleanName("Pak Budi: Shift 1"))
        assertEquals(40, BdCopy.cleanName("x".repeat(60)).length)
        assertEquals("[07.05, 4/12/2026] Tanpa Nama: DT 901 BD", BdCopy.block(BdCopy.Block(at(4, 12, 7, 5), null, "DT 901 BD"), zone))
    }

    @Test fun kodeUnitDariSaranDitambahkanDiDepan() {
        val adj = BdCopy.adjust("Unit sudah ready ya pak", chosen = "DT-901")
        assertEquals("DT-901 Unit sudah ready ya pak", adj.text)
        assertEquals(1, adj.adjustments.size)
    }
}

class BdExtraTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private fun at(day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun normalisasiMembuangEmojiDanTanda() {
        assertEquals("DT-901 · BREAKDOWN", BdFilter.normalize("🔴 *DT-901 · BREAKDOWN*"))
        assertEquals("Status : RFU", BdFilter.normalize("\u200B Status\u00A0: _RFU_ "))
        assertEquals("dt901bdremblong", BdFilter.matchKey("*DT 901* — BD rem blong!!"))
    }

    @Test fun bentukPesanUntukAturanBelajar() {
        assertEquals(BdFilter.shape("DT 905 aman pak"), BdFilter.shape("dt901 aman pak"))
        assertTrue(BdFilter.shape("DT 901 aman pak?").endsWith("?"))
        assertTrue(BdFilter.shape("DT 901 aman pak") != BdFilter.shape("DT 901 BD rem blong"))
    }

    @Test fun awalanUnitTambahanPengguna() {
        assertEquals(BdVerdict.CEK, BdFilter.classify(BdInput("hjp 905 bd rem blong", at(3, 9, 0), zone)).verdict)
        val r = BdFilter.classify(BdInput("hjp 905 bd rem blong", at(3, 9, 0), zone, extraUnitPrefixes = listOf("hjp")))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals("HJP-905", r.units.single().code)
    }

    @Test fun kataMasalahTambahanPengguna() {
        val text = "DT 901 ngadat di tanjakan"
        assertEquals(BdVerdict.CEK, BdFilter.classify(BdInput(text, at(3, 9, 0), zone, useAi = false)).verdict)
        assertEquals(BdVerdict.LAPORAN, BdFilter.classify(BdInput(text, at(3, 9, 0), zone, extraProblemWords = listOf("ngadat"), useAi = false)).verdict)
        assertEquals(BdVerdict.LAPORAN, BdFilter.classify(BdInput(text, at(3, 9, 0), zone, extraProblemWords = listOf("ngadat"))).verdict)
    }

    @Test fun serviceTruckBukanPekerjaanService() {
        val r = BdFilter.classify(BdInput("ST 12 service truck ban bocor", at(3, 9, 0), zone))
        assertEquals(BdJob.BREAKDOWN, r.job)
        assertEquals(BdJob.SERVICE, BdFilter.classify(BdInput("DT 901 service PS 2 selesai 10.00", at(3, 11, 0), zone)).job)
    }

    @Test fun keteranganMedia() {
        assertNull(BdFilter.mediaCaption("📄 15 NOVEMBER 7.00.pdf"))
        assertNull(BdFilter.mediaCaption("📷 Foto"))
        assertEquals("DT 901 BD rem blong", BdFilter.mediaCaption("📷 DT 901 BD rem blong"))
    }

    @Test fun readyPartBukanStatusRfu() {
        val r = BdFilter.classify(BdInput("DT 901 BD rem blong, ready part besok", at(3, 9, 0), zone))
        assertEquals(BdStatus.BD, r.status)
    }

    @Test fun statusBeroperasiDariLabel() {
        val r = BdFilter.classify(BdInput("LAPORAN UNIT\nUnit : DT 901\nProblem : AC kurang dingin\nStatus Unit : Beroperasi", at(3, 9, 0), zone))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.RUNNING, r.status)
    }

    @Test fun tanggalBukanJam() {
        val r = BdFilter.classify(BdInput("DT 901 BD tgl 03.12.2026 rem blong", at(3, 9, 0), zone))
        assertNull(r.start)
        assertEquals(LocalDate.of(2026, 12, 3), r.writtenDate)
    }

    @Test fun shiftBerjalan() {
        assertEquals(LocalDate.of(2026, 12, 2) to BdShift.NIGHT, BdFilter.currentShift(at(3, 6, 59), zone))
        assertEquals(LocalDate.of(2026, 12, 3) to BdShift.DAY, BdFilter.currentShift(at(3, 7, 0), zone))
        assertEquals(LocalDate.of(2026, 12, 3) to BdShift.NIGHT, BdFilter.currentShift(at(3, 19, 0), zone))
    }

    @Test fun pesanSistemDanHapus() {
        assertEquals(BdVerdict.OBROLAN, BdFilter.classify(BdInput("Pesan ini telah dihapus", at(3, 9, 0), zone)).verdict)
        assertEquals(BdVerdict.OBROLAN, BdFilter.classify(BdInput("anything", at(3, 9, 0), zone, isSystem = true)).verdict)
        assertEquals(BdVerdict.OBROLAN, BdFilter.classify(BdInput("👍", at(3, 9, 0), zone)).verdict)
    }
}

class BdScheduleAndMediaTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")

    @Test fun pengingatBerikutnya() {
        fun next(h: Int, m: Int) = BdSchedule.nextReminder(ZonedDateTime.of(2026, 12, 3, h, m, 0, 0, zone))
        assertEquals(ZonedDateTime.of(2026, 12, 3, 6, 30, 0, 0, zone), next(1, 0))
        assertEquals(ZonedDateTime.of(2026, 12, 3, 18, 30, 0, 0, zone), next(6, 30))
        assertEquals(ZonedDateTime.of(2026, 12, 3, 18, 30, 0, 0, zone), next(12, 0))
        assertEquals(ZonedDateTime.of(2026, 12, 4, 6, 30, 0, 0, zone), next(18, 30))
        assertEquals(ZonedDateTime.of(2026, 12, 4, 6, 30, 0, 0, zone), next(23, 59))
    }

    @Test fun teksPengingatHanyaJumlah() {
        assertEquals("5 laporan belum disalin, 2 unit BD belum ada RFU", BdSchedule.message(5, 0, 2))
        assertEquals("1 perlu cek", BdSchedule.message(0, 1, 0))
        assertNull(BdSchedule.message(0, 0, 0))
    }

    @Test fun keteranganFotoDipertahankanApaAdanya() {
        val caption = BdFilter.mediaCaption("📷 " + BdFilterTest.F65)
        assertEquals(BdFilterTest.F65, caption)
        assertEquals("DT 901 *BD* rem blong", BdFilter.mediaCaption("📷 DT 901 *BD* rem blong"))
        assertNull(BdFilter.mediaCaption("🎥 Video"))
        assertNull(BdFilter.mediaCaption("📄 Laporan harian.pdf"))
    }

    @Test fun barisMediaTidakDisertakanDibuang() {
        assertEquals("DT 901 BD rem blong", BdFilter.stripMediaPlaceholder("<Media tidak disertakan>\nDT 901 BD rem blong"))
        assertEquals("", BdFilter.stripMediaPlaceholder("<Media omitted>"))
        assertEquals("<DT 901> BD", BdFilter.stripMediaPlaceholder("<DT 901> BD"))
    }

    @Test fun jendelaPesanSama() {
        val shortKey = BdFilter.matchKey("DT 901 ready")
        val t = ZonedDateTime.of(2026, 12, 3, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertTrue(BdMerge.sameText(shortKey, t, shortKey, t + 90 * 60_000L))
        // Teks pendek yang sama 12 jam kemudian bisa kejadian lain: tidak digabung.
        assertFalse(BdMerge.sameText(shortKey, t, shortKey, t + 12 * 60 * 60_000L))
        val longKey = BdFilter.matchKey(BdFilterTest.F64)
        assertTrue(BdMerge.sameText(longKey, t, longKey, t + 12 * 60 * 60_000L))
    }

    @Test fun shiftSebelumnya() {
        assertEquals(LocalDate.of(2026, 12, 2) to BdShift.NIGHT, BdFilter.previousShift(LocalDate.of(2026, 12, 3), BdShift.DAY))
        assertEquals(LocalDate.of(2026, 12, 3) to BdShift.DAY, BdFilter.previousShift(LocalDate.of(2026, 12, 3), BdShift.NIGHT))
    }
}
