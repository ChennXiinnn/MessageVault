package com.messagevault.app.core.bd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/** AI Penyaring BD (1.3.0): laporan dibedakan dari info operasional menurut maksud kalimatnya. */
class BdAiTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private val sentAt = ZonedDateTime.of(2026, 12, 23, 22, 3, 0, 0, zone).toInstant().toEpochMilli()

    private fun nilai(text: String, vararg lessons: BdLesson) =
        BdFilter.classify(BdInput(text, sentAt, zone, lessons = BdLessonBook(lessons.toList())))

    private fun bukanLaporan(text: String): BdResult = nilai(text).also { assertEquals("\"$text\" → ${it.reasons}", BdVerdict.OBROLAN, it.verdict) }
    private fun laporan(text: String): BdResult = nilai(text).also { assertEquals("\"$text\" → ${it.reasons}", BdVerdict.LAPORAN, it.verdict) }
    private fun tab(r: BdResult) = BdCategory.of(r.units, r.job, r.status)

    private fun baris(path: String): List<List<String>> {
        val file = listOf(File("../$path"), File(path)).first { it.exists() }
        return file.readLines().filter { it.isNotBlank() && !it.startsWith("# ") }.map { it.split('\t') }
    }

    // ------------------------------------------------------------------ model

    @Test
    fun modelTerbacaDanAngkanyaSamaDenganPelatihnya() {
        assertTrue("model AI harus ikut di dalam aplikasi", BdBrain.available)
        val lines = checkNotNull(javaClass.getResourceAsStream("/bd_ai/cek_model.tsv")).bufferedReader().readLines().filter { !it.startsWith("# ") }
        assertTrue(lines.size > 60)
        for (line in lines) {
            val (report, intent, top, text) = line.split('\t', limit = 4)
            val opinion = checkNotNull(BdBrain.read(text.replace("\\n", "\n")))
            assertTrue("$text: ${opinion.report} vs $report", abs(opinion.report - report.toFloat()) < 0.003f)
            assertTrue("$text: ${opinion[BdIntent.valueOf(intent)]} vs $top", abs(opinion[BdIntent.valueOf(intent)] - top.toFloat()) < 0.003f)
        }
    }

    // ------------------------------------------------------------------ contoh pengguna (nomor disamarkan)

    @Test
    fun contohPenggunaYangBukanLaporanDisaring() {
        val coaching = bukanLaporan("Pak pengawas @+6281200000001 Tolong di coaching DT 941 terkait overspeed malam ini dengan keadaan sedang ada muatan. terimakasih...")
        assertEquals(BdIntent.HSE, coaching.intent)
        assertEquals(BdIntent.INFO, bukanLaporan("Dt 965 RNI per jam sekarang @~mus").intent)
        assertEquals(BdIntent.INFO, bukanLaporan("Info muatan 920").intent)
        val perdana = bukanLaporan("DT 911 perdana RNI")
        assertEquals(BdIntent.INFO, perdana.intent)
        assertTrue(perdana.confidence!! >= 90)
        assertTrue("alasannya harus menyebut kata penentu: ${perdana.reasons}", perdana.reasons.any { it.contains("perdana") })
        assertTrue(perdana.flags.isEmpty())
    }

    /** Set ujian: tidak ada laporan yang hilang, dan info biasa hampir tidak pernah masuk sebagai laporan. */
    @Test
    fun setUjianTidakKehilanganLaporan() {
        val hilang = ArrayList<String>()
        val salahMasuk = ArrayList<String>()
        var laporan = 0
        var langsung = 0
        var bukan = 0
        for ((_, jawaban, text) in baris("tools/bd-ai/uji_manual.tsv")) {
            val kinds = jawaban.split('/').map { BdIntent.valueOf(it).isReport }.distinct()
            if (kinds.size > 1) continue
            val r = nilai(text.replace("\\n", "\n"))
            if (kinds.single()) {
                laporan++
                if (r.verdict == BdVerdict.LAPORAN) langsung++
                if (r.verdict == BdVerdict.OBROLAN) hilang += text
            } else {
                bukan++
                if (r.verdict == BdVerdict.LAPORAN) salahMasuk += text
            }
        }
        assertTrue("soal ujian terbaca", laporan > 170 && bukan > 230)
        assertEquals("laporan hilang", emptyList<String>(), hilang)
        assertTrue("langsung masuk $langsung/$laporan", langsung >= laporan * 0.97)
        assertTrue("salah masuk: $salahMasuk", salahMasuk.size <= 2)
    }

    // ------------------------------------------------------------------ tab

    @Test
    fun setiapLaporanMasukTabnyaSendiri() {
        assertEquals(setOf(BdCategory.BD), tab(laporan("DT 901 rem blong di km 5")))
        assertEquals(setOf(BdCategory.CONTINUE), tab(laporan("DT 901 menunggu part kampas kopling")))
        assertEquals(setOf(BdCategory.RFU), tab(laporan("DT 901 RFU 10.40 ganti lampu")))
        assertEquals(setOf(BdCategory.SERVICE), tab(laporan("DT 901 service PS 3 selesai 11.20")))
        assertEquals(setOf(BdCategory.GREASING), tab(laporan("EX 950 gresing slesai jm 10.20")))
        assertEquals(setOf(BdCategory.RUNNING), tab(laporan("DT 901 masih running, rem bunyi")))
        // Satu pesan, beberapa unit: masuk ke tiap tabnya.
        assertEquals(
            setOf(BdCategory.BD, BdCategory.GREASING, BdCategory.CONTINUE),
            tab(laporan("Laporan BD\nDT 901 rem blong\nDT 902 greasing selesai\nEX 950 menunggu part hose"))
        )
    }

    @Test
    fun unitYangHanyaInfoDiPesanCampuranTidakDihitung() {
        val r = laporan("Update malam ini:\nDT 901 perdana RNI\nDT 902 ban bocor pos 3 km 12\nDT 903 lanjut hauling")
        assertEquals(listOf("DT-902"), r.units.map { it.code })
        assertEquals(2, r.flags.count { it.contains("hanya info") })
    }

    @Test
    fun belumReadyBukanRfu() {
        assertEquals(BdStatus.CONTINUE, laporan("DT 901 belum ready, masih ganti kampas rem").units.single().status)
        assertEquals(BdStatus.CONTINUE, laporan("DT 901 belum RFU masih menunggu part").units.single().status)
        assertEquals(BdStatus.RFU, laporan("DT 901 tadi belum ready, sekarang sudah ready ganti kampas rem").units.single().status)
        // Tanpa kata status: dibaca dari maksudnya, dan perbedaannya dengan alat ditulis.
        val jalan = laporan("DT 901 sudah bisa jalan lagi ganti hose rem")
        assertEquals(BdStatus.RFU, jalan.units.single().status)
        assertTrue(jalan.flags.any { it.contains("oleh AI") })
    }

    @Test
    fun kataAlatDanKondisiJalanTidakMengecoh() {
        for (text in listOf(
            "DT 911 lepas timbangan jam 9.10", "DT 911 selesai muat jam 08.15", "DT 911 ready muat", "DT 911 ganti operator shift malam", "EX 950 stop loading hujan",
            "DT 911 isi solar 180 liter", "WT 912 siram jalan km 14", "timbangan 31 error antrian panjang", "Jadwal service besok DT 901 DT 902", "lampu mess mati",
            "unit ready DT 88 BD 21", "tolong cek DT 911", "DT 911 posisi di mana?", "siap lanjut pak"
        )) bukanLaporan(text)
        for (text in listOf(
            "DT 911 baut roda lepas", "DT 911 selesai ganti ban jam 08.15", "DT 911 ready ganti kampas", "DT 911 ganti kampas rem", "EX 950 stop engine panas",
            "DT 911 tambah oli transmisi", "WT 912 pompa air macet", "monitor EX 950 error", "DT 901 service PS 2 selesai", "DT 911 lampu kiri mati"
        )) laporan(text)
    }

    @Test
    fun rekapJumlahUnitBukanLaporan() {
        for (text in listOf("unit ready DT 88 BD 21", "DT ready 88 BD 21 standby 4", "Populasi DT 109\nReady : 88\nBD : 21")) bukanLaporan(text)
        // "BD" yang diikuti jam atau lama waktu tetap status.
        assertEquals("08.15", laporan("DT 901 BD 08.15 rem blong").units.single().start)
        assertEquals(BdStatus.BD, laporan("DT 901 BD 3 jam karena rem blong").units.single().status)
    }

    @Test
    fun pertanyaanPendekDisaringKecualiMenyebutKerusakanAtauJam() {
        val tanya = bukanLaporan("dt 921 sudah bisa dipakai belum pak?")
        assertTrue(tanya.reasons.none { it.startsWith("AI: laporan") })
        assertEquals(BdVerdict.CEK, nilai("DT 901 rem blong bisa ditangani?").verdict)
    }

    // ------------------------------------------------------------------ formulir

    @Test
    fun formulirProduksiBukanLaporanMekanik() {
        bukanLaporan("TIMESHEET\nNama : Tono\nUnit : DT 901\nJam mulai : 07.00\nJam selesai : 19.00\nHM awal : 6430\nHM akhir : 6442")
        bukanLaporan("LAPORAN RITASE\nTanggal : 23/12/2026\nUnit : DT 901\nOperator : Tono\nRit : 9\nTonase : 280 ton")
        bukanLaporan("Laporan pelanggaran\nUnit : DT 901\nDriver : Tono\nPelanggaran : overspeed 58 km/jam\nLokasi : km 9\nJam : 21.10")
        bukanLaporan("Unit : DT 901\nStatus : loading\nLokasi : front utara")
    }

    @Test
    fun formulirLaporanTidakPernahDibuangAi() {
        val r = laporan("Code Unit : DT 901\nHM : 6430\nStart : 08.15\nLokasi : km 5\nProblem : perdana RNI\nStatus : BD")
        assertEquals("DT-901", r.units.single().code)
        assertEquals(BdVerdict.OBROLAN, nilai("Laporan BD mana pak").verdict)
        assertEquals(BdVerdict.LAPORAN, nilai("Laporan BD\nDT 901 rem blong").verdict)
    }

    // ------------------------------------------------------------------ unit yang tidak dibaca alat

    @Test
    fun unitTertulisLonggarDibacaDanTetapTerlihat() {
        for ((text, unit) in listOf("DT.901 BD rem blong jam 08.15" to "DT-901", "exca 950 hose bucket pecah" to "EX-950", "dt no 901 rem blong" to "DT-901")) {
            val r = laporan(text)
            assertEquals(unit, r.units.single().code)
            assertTrue(r.reasons.toString(), r.reasons.any { it.startsWith("unit ditulis \"") && it.contains("dibaca $unit") })
        }
        assertEquals(listOf("unitnya tertulis \"xkz 905\", belum dikenal"), nilai("xkz 905 bd rem blong").flags)
        assertEquals(listOf("unit tidak tertulis"), nilai("tolong mekanik, rem blong di km 14").flags)
        val r = nilai("920 ban bocor di km 14")
        assertEquals(BdVerdict.CEK, r.verdict)
        assertEquals("920", r.numberOnly)
        assertTrue("alasannya tidak boleh bertentangan: ${r.reasons}", r.reasons.single().startsWith("AI: laporan"))
        assertEquals("unit DT-911", laporan("DT 911 mogok di tanjakan").reasons.first())
        assertNull(nilai("DT 901 rem blong").numberOnly)
    }

    @Test
    fun daftarNomorTanpaJenisIkutDihitungDanDiperingatkan() {
        val r = laporan("DT 901, 905, 911 greasing selesai 10.20")
        assertEquals(listOf("DT-901", "DT-905", "DT-911"), r.units.map { it.code })
        assertTrue(r.flags.any { it.contains("alat hanya membaca DT-901") })
        assertEquals(listOf("DT-901"), laporan("DT 901, 8.15 rem blong").units.map { it.code })
        assertEquals(listOf("DT-901"), laporan("DT 901 / 6430 rem blong").units.map { it.code })
    }

    // ------------------------------------------------------------------ belajar dari koreksi

    private fun bukan(text: String, id: Long = 1) = BdLesson(id, isReport = false, text = text, createdAt = id)
    private fun ya(text: String, id: Long = 1) = BdLesson(id, isReport = true, text = text, createdAt = id)

    @Test
    fun pesanSerupaDenganYangDihapusIkutDisaring() {
        val before = laporan("DT 911 tambah angin pos 4 di CE 3")
        assertTrue(before.lessonUsed.not())
        val after = nilai("Dt 918 tambah angin pos 2 di CE 5", bukan("DT 911 tambah angin pos 4 di CE 3"))
        assertEquals(after.reasons.toString(), BdVerdict.OBROLAN, after.verdict)
        assertTrue(after.lessonUsed)
        assertTrue(after.reasons.first().contains("Anda hapus"))
        // Pesan lain tidak ikut terpengaruh.
        assertEquals(BdVerdict.LAPORAN, nilai("DT 918 ban pecah pos 2", bukan("DT 911 tambah angin pos 4 di CE 3")).verdict)
    }

    @Test
    fun laporanJelasTidakHilangKarenaPelajaran() {
        assertEquals(BdVerdict.LAPORAN, nilai("DT 902 BD rem blong", bukan("DT 901 BD rem blong")).verdict)
        assertEquals(BdVerdict.LAPORAN, nilai("DT 902 RFU", bukan("DT 901 RFU")).verdict)
        val form = "Code Unit : DT 902\nStart : 08.15\nProblem : rem blong"
        assertEquals(BdVerdict.LAPORAN, nilai(form, bukan(form.replace("902", "901"))).verdict)
        // Kerusakan tanpa kata BD: satu koreksi belum cukup, dua koreksi yang sama dituruti.
        assertEquals(BdVerdict.LAPORAN, nilai("DT 902 ban bocor", bukan("DT 901 ban bocor")).verdict)
        assertEquals(BdVerdict.OBROLAN, nilai("DT 902 ban bocor", bukan("DT 901 ban bocor", 1), bukan("DT 903 ban bocor pak", 2)).verdict)
    }

    @Test
    fun pesanYangDikembalikanMembuatSerupanyaMasuk() {
        val r = nilai("DT 918 perdana RNI", ya("DT 911 perdana RNI"))
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertTrue(r.reasons.first().contains("Anda tandai laporan"))
        // Tanpa kode unit, koreksi hanya membawa pesan ke "Perlu cek".
        assertEquals(BdVerdict.CEK, nilai("masih di atas pak", ya("masih di atas pak")).verdict)
        // Yang terbaru menang bila sama miripnya.
        assertEquals(BdVerdict.OBROLAN, nilai("DT 918 perdana RNI", ya("DT 911 perdana RNI", 1), bukan("DT 912 perdana RNI", 2)).verdict)
    }

    @Test
    fun kemiripanMengabaikanNomorJamDanSapaan() {
        fun mirip(a: String, b: String) = BdLikeness.similarity(BdLikeness.bag(BdFeatures.prepare(a)), BdLikeness.bag(BdFeatures.prepare(b)))
        assertTrue(mirip("DT 901 perdana RNI", "pagi pak dt-905 perdana rni 🙏") >= BdLikeness.SAME)
        assertTrue(mirip("DT 901 rem blong", "DT 901 ban bocor") < BdLikeness.SIMILAR)
        assertEquals(0f, mirip("", "DT 901 ban bocor"), 0f)
    }

    @Test
    fun aiMatiMemakaiAturanSaja() {
        val r = BdFilter.classify(BdInput("DT 901 perdana RNI", sentAt, zone, useAi = false))
        assertEquals(BdVerdict.CEK, r.verdict)
        assertNull(r.intent)
        assertNotNull(nilai("DT 901 perdana RNI").intent)
        assertFalse(nilai("DT 901 BD rem blong").lessonUsed)
    }
}
