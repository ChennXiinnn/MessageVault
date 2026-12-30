package com.messagevault.app.core.bd

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pesan satu kalimat dari grup: ribuan gabungan kata siap, cara menulis jam, dan kabar tambahan. Yang diperiksa: laporannya tidak hilang, statusnya,
 * jam mulai dan jam selesainya, serta problem dan tindakannya. Aturannya sama dengan alat Base Control. Semua unit dan nama fiktif.
 */
class BdWritingTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private val sent = ZonedDateTime.of(2026, 12, 29, 10, 45, 0, 0, zone).toInstant().toEpochMilli()

    private class Read(val verdict: BdVerdict, val status: BdStatus, val unit: String?, val start: String, val finish: String, val problem: String, val action: String, val place: String, val reasons: List<String>)

    private fun read(text: String): Read {
        val r = BdFilter.classify(BdInput(text, sent, zone))
        val s = BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift).first()
        fun v(p: BdPart) = s.value(p).orEmpty()
        return Read(r.verdict, r.status, r.units.firstOrNull()?.code, v(BdPart.MULAI), v(BdPart.SELESAI), v(BdPart.PROBLEM), v(BdPart.TINDAKAN), v(BdPart.LOKASI), r.reasons)
    }

    private fun plain(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    /** Yang salah dikumpulkan dulu, supaya terlihat berapa banyak dan yang mana. */
    private fun none(total: Int, wrong: List<String>) = assertEquals("${wrong.size} dari $total salah baca:\n" + wrong.take(12).joinToString("\n"), 0, wrong.size)

    /** Jam yang tertulis 10.40, dengan berbagai cara. */
    private val written = listOf(
        "jam 10.40", "jam 10:40", "jam 10;40", "jam 10,40", "jam 10 40", "jam 1040", "jam10.40", "jm 10.40", "jm10.40", "pkl 10.40", "pkl10.40", "pukul 10.40", "10.40", "perjam 10.40", "per jam 10.40", "prjam 10.40", "per 10.40", "pada jam 10.40",
        "pas jam 10.40", "mulai jam 10.40", "sejak jam 10.40", "dari jam 10.40", "tadi jam 10.40", "jam 10.40 wita", "mulai per jam 10.40", "terhitung jam 10.40"
    )

    /** Tanpa angka: jam pesannya dikirim. */
    private val now = listOf("jam sekarang", "per jam sekarang", "perjam sekarang", "perjam skrg", "prjam skrg", "jm skrg", "per jam ini", "skrg", "sekarang", "saat ini", "baru saja", "baru aja", "per skrg", "jam segini", "mulai sekarang", "terhitung jam sekarang")

    @Test
    fun readySemuaCaraMenulisJam() {
        val ready = listOf("ready", "rfu", "sudah ready", "udh ready", "unit ready", "redy", "reddy", "ready to use", "siap operasi", "sudah normal", "done rfu", "R.F.U", "sudah bisa jalan")
        val wrong = ArrayList<String>()
        var n = 0
        for (r in ready) for (t in written + now) for (gap in listOf(" ", ", ")) {
            val text = "DT 901 $r$gap$t"
            n++
            val x = read(text)
            // "sudah bisa jalan" baru berarti bila unitnya memang sedang BD; bacaannya diuji di BdMoveTest.
            if (r == "sudah bisa jalan" && x.verdict != BdVerdict.LAPORAN) continue
            val time = if (t in written) x.finish == "10.40" else x.finish in setOf("", "10.45")
            if (x.verdict != BdVerdict.LAPORAN || x.status != BdStatus.RFU || !time || x.start.isNotEmpty() || x.problem.isNotEmpty() || x.action.isNotEmpty())
                wrong += "$text → ${x.verdict} ${x.status} ${x.start}-${x.finish} P=${x.problem} T=${x.action}"
        }
        assertTrue("$n", n > 1000)
        none(n, wrong)
    }

    @Test
    fun bdSemuaCaraMenulisJam() {
        val wrong = ArrayList<String>()
        var n = 0
        for (head in listOf("DT 901 bd rem blong", "DT 901 rem blong", "DT 901 stop rem blong")) for (t in written - "tadi jam 10.40" + now) for (place in listOf("", " di KM 12")) {
            val text = "$head$place $t"
            n++
            val x = read(text)
            val time = if (t in written) x.start == "10.40" else x.start in setOf("", "10.45")
            if (x.verdict != BdVerdict.LAPORAN || x.status != BdStatus.BD || !time || x.finish.isNotEmpty() || plain(x.problem) != "rem blong") wrong += "$text → ${x.verdict} ${x.status} ${x.start}-${x.finish} P=${x.problem}"
        }
        none(n, wrong)
    }

    @Test
    fun jamMulaiDanSelesaiTidakTertukar() {
        val begins = listOf("bd jam 08.15", "bd 08.15", "stop jam 08.15", "mulai jam 08.15", "dari jam 08.15", "start 08.15", "bd dari jam 08.15", "tadi jam 08.15")
        val ends = mapOf("ready jam 10.40" to "10.40", "rfu 10.40" to "10.40", "selesai jam 10.40" to "10.40", "ready per jam 10.40" to "10.40", "jam 10.40 sudah ready" to "10.40", "ready perjam sekarang" to "10.45", "sudah ready" to "", "sekarang sudah ready" to "")
        val wrong = ArrayList<String>()
        var n = 0
        for (a in begins) for ((b, end) in ends) for (p in listOf("rem blong", "ban pos 5 bocor")) for (body in listOf("$a $p, $b", "$p $a, $b", "$a $p $b", "$p $a $b", "$b, $a $p", "$p, $a, $b")) {
            val x = read("DT 901 $body")
            n++
            if (x.status != BdStatus.RFU || x.start != "08.15" || x.finish != end || plain(x.problem) != p) wrong += "DT 901 $body → ${x.status} ${x.start}-${x.finish} P=${x.problem}"
        }
        assertTrue("$n", n > 700)
        none(n, wrong)
    }

    @Test
    fun satuDanDuaJamDiKalimatYangSama() {
        fun times(text: String) = read(text).let { Triple(it.status, it.start, it.finish) }
        assertEquals(Triple(BdStatus.RFU, "08.15", "10.40"), times("DT 901 rfu 08.15 - 10.40 ganti hose"))
        assertEquals(Triple(BdStatus.RFU, "08.15", "10.40"), times("DT 901 RFU jam 08.15 s/d 10.40 ganti hose"))
        assertEquals("s/d 10 bukan unit D-10", "DT-901", read("DT 901 RFU jam 08.15 s/d 10.40 ganti hose").unit)
        assertEquals(Triple(BdStatus.RFU, "08.15", "10.40"), times("DT 901 08.15-10.40 rem blong rfu"))
        // Unitnya berhenti jam itu, jadi BD mulai; bukan selesai.
        assertEquals(Triple(BdStatus.BD, "10.40", ""), times("DT 901 stop jam 10.40 rem blong"))
        // Jamnya ikut kerusakannya, atau ikut kata siapnya.
        assertEquals("08.15", read("DT 901 rem blong jam 08.15, sudah ready").start)
        assertEquals("10.40", read("DT 901 rem blong, jam 10.40 sudah ready").finish)
        assertEquals("10.40", read("Jam 10.40 DT 901 ready").finish)
        // Pesannya dikirim 10.45: 10.35 baru saja, 08.15 sudah lama.
        assertEquals("" to "10.35", read("DT 901 rem blong jam 10.35 sudah ready").let { it.start to it.finish })
        assertEquals("08.15", read("DT 901 rem blong jam 08.15 sudah ready").start)
        // Angka biasa.
        assertEquals("" to "10.40", read("DT 901 ready jam 10.40 replace tyre pos 9.10 new").let { it.start to it.finish })
    }

    @Test
    fun kabarTambahanTidakIkutProblem() {
        val problems = listOf("rem blong", "ban pos 5 bocor", "low power", "per patah pos 3", "hose hidrolik bocor", "wiper tidak berfungsi")
        val talk = listOf(
            "unit standby", "unit parkir di KM 12", "mohon bantuan mekanik", "mohon dibantu", "tolong dicek", "mohon tindak lanjut", "posisi di KM 12", "muatan kosong", "unit bermuatan", "posisi muatan", "kosongan", "unit aman di pinggir jalan",
            "driver Beni", "info pak", "ya pak", "terimakasih", "🙏", "sudah di info ke mekanik", "tunggu mekanik", "mekanik belum datang", "mohon infonya", "unit menghalangi jalan", "mohon mekanik merapat", "mohon arahan", "perlu penanganan",
            "cc mekanik", "tolong diperbaiki", "unit off dulu", "unit tidak bisa lanjut", "unit sudah di parkir", "stop operasi", "mohon di input", "pagi ini", "sejak tadi", "mekanik otw", "segera merapat", "minta tolong", "mohon monitor", "dilokasi"
        )
        val wrong = ArrayList<String>()
        var n = 0
        for (p in problems) for (k in talk) for (text in listOf("DT 901 bd $p, $k", "DT 901 bd $p $k")) {
            val x = read(text)
            n++
            if (x.verdict != BdVerdict.LAPORAN || x.status != BdStatus.BD || plain(x.problem) != p) wrong += "$text → ${x.verdict} ${x.status} P=${x.problem}"
        }
        none(n, wrong)
    }

    @Test
    fun kabarUntukDriverBukanTindakan() {
        for (k in listOf(
            "sudah bisa dibawa", "bisa diambil di ws", "siap digunakan", "langsung jalan", "kembali beroperasi", ", diinfokan ke driver", "info ke drivernya", "sudah di bawa driver", "ya ndan, kunci di office", "kunci di unit",
            "buat driver silahkan merapat ke ws", "yang bawa unit merapat", "aman terkendali", "gaskan", "tidak ada kendala", "no problem", "unit sudah kami serahkan ke driver", "serah terima dengan operator", "info pak pengawas", "laporan menyusul"
        )) {
            val x = read("DT 901 ready $k".replace(" ,", ","))
            assertEquals("DT 901 ready $k", listOf(BdVerdict.LAPORAN, BdStatus.RFU, "", ""), listOf(x.verdict, x.status, x.problem, x.action))
            assertTrue(k, plain(x.place) != "bawa")
        }
        // Pekerjaan yang sebenarnya tetap ditulis.
        assertEquals("ganti kampas rem", plain(read("DT 901 ready, ganti kampas rem, sudah bisa dibawa drivernya").action))
        assertEquals("hose baru terpasang", plain(read("DT 901 ready hose baru terpasang").action))
    }

    @Test
    fun yangTidakBolehTerpotong() {
        assertEquals("Per pegas tetap ditulis", "patah per", BdWriting.content("patah per"))
        assertEquals("patah per", plain(read("DT 901 bd patah per jam 10.40").problem))
        for (s in listOf("kaca pintu driver pecah", "lampu sein driver mati", "vessel tidak kuat naik muatan", "tidak bisa start", "driver seat rusak", "foot boom aus (progres replace unit ke EX 950)", "lampu stop mati", "unit tidak normal")) assertEquals(s, BdWriting.content(s))
        assertEquals("rem blong", BdWriting.content("rem blong, unit aman di pinggir jalan, driver Beni"))
        for (s in listOf("layar monitor off", "engine stop")) assertEquals(s, BdWriting.content(s))
        for (s in listOf("Reset Monitor", "Repair Relay Engine Stop", "Check fuse, Jumper unit", "Welding Pipe Unit")) assertEquals(s, BdWriting.content(s, action = true))
        assertEquals("rem blong, lampu mati", BdWriting.content("rem blong, mohon dibantu, lampu mati"))
        assertEquals("ban bocor", BdWriting.content("Izin pak ban bocor"))
        assertNull(BdWriting.content("sudah bisa dibawa"))
    }

    @Test
    fun jamYangDiubahSelaluDisebut() {
        assertTrue(read("DT 901 ready jam 10,40").reasons.toString(), "jam \"10,40\" dibaca 10.40" in read("DT 901 ready jam 10,40").reasons)
        assertTrue("jam \"1040\" dibaca 10.40" in read("DT 901 bd rem blong jam 1040").reasons)
        // Bukan jam, dan isian berlabel tidak disentuh.
        assertNull(BdWriting.tidy("DT 901 ban bocor jam 10 20 menit yang lalu")?.notes?.firstOrNull())
        assertNull(BdWriting.tidy("Unit : DT 901\nHM : jam 1040\nStart : 10,40"))
        assertNull(BdWriting.tidy("DT 901 rem blong jam 10.40"))
    }

    @Test
    fun amanTempatnyaBukanUnitnya() {
        for (t in listOf("DT 901 hose hidrolik bocor. unit aman di pinggir jalan", "DT 901 ban pos 5 bocor, unit aman")) assertEquals(t, BdStatus.BD, read(t).status)
        assertEquals(BdStatus.RFU, read("DT 901 hose hidrolik bocor sudah diganti, unit aman").status)
    }

    @Test
    fun kerusakanPastiTetapDitulis() {
        // Tanpa kata BD, AI pernah tidak menandai apa pun di kalimat sependek ini, jadi problemnya kosong.
        val texts = mapOf(
            "DT 901 low power" to "low power", "DT 901 low power berhenti jam 08.15" to "low power", "DT 901 low power stop jam 08.15" to "low power", "DT 901 cant running" to "can't running",
            "DT 901 cant running di workshop jam 10.20" to "can't running", "DT 901 error 7241" to "error 7241", "DT 901 bd cant start" to "can't start", "DT 901 ban pos 5 bocor. minta tyre man" to "ban pos 5 bocor"
        )
        for ((t, p) in texts) assertEquals(t, plain(p), plain(read(t).problem))
        // Tidak ada kerusakan yang disebut: tetap kosong, tidak dikarang.
        for (t in listOf("DT 901 bd", "DT 901 stop jam 08.15", "DT 901 sudah tiba di workshop")) assertEquals(t, "", plain(read(t).problem))
    }

    @Test
    fun readyYangSudahLewatLaluRusakLagi() {
        val broken = mapOf(
            "DT 901 tadi sudah ready, sekarang rem blong lagi" to "rem blong", "DT 901 baru ready sudah BD lagi, rem blong" to "rem blong", "DT 901 tadi sudah jalan sekarang rem blong" to "rem blong",
            "DT 901 belum lama ready, BD lagi ban bocor" to "ban bocor", "DT 901 sehabis ready muncul lagi low power" to "low power", "DT 901 masih low power setelah ready" to "low power", "DT 901 kembali rem blong" to "rem blong"
        )
        for ((t, p) in broken) read(t).let { assertEquals(t, Triple(BdVerdict.LAPORAN, BdStatus.BD, p), Triple(it.verdict, it.status, plain(it.problem).removePrefix("masih "))); assertEquals(t, "", it.place) }
        // Jam Ready yang lewat bukan jam mulai BD yang baru.
        read("DT 901 tadi ready jam 10.20, sekarang jam 10.35 rem blong lagi").let { assertEquals(Triple(BdStatus.BD, "10.35", ""), Triple(it.status, it.start, it.finish)) }
        // Tetap Ready.
        for (t in listOf("DT 901 rem blong, sekarang sudah ready", "DT 901 ready sekarang, rem blong sudah diganti hosenya", "DT 901 baru ready jam 10.40 rem blong", "DT 901 ready. BD lagi besok untuk ganti ban", "DT 901 ready skrg, bd jam 08.15 rem blong"))
            assertEquals(t, BdStatus.RFU, read(t).status)
        // Masih rusak sesudah diperbaiki: bukan unit yang masih berjalan.
        assertEquals(BdStatus.BD, read("DT 901 hose bocor sudah diganti tapi masih bocor").status)
    }

    @Test
    fun pekerjaanYangBaruSebagianSelesaiBukanReady() {
        for (t in listOf(
            "sudah selesai ganti ban, lanjut ganti hose", "ban sudah selesai, tinggal hose", "AC sudah normal tinggal ganti belt", "lampu sudah normal, rem masih blong", "ganti ban selesai, sisa pasang spakbor", "selesai las, tunggu dingin",
            "ban sudah dipasang tinggal isi angin", "tinggal isi angin lalu ready", "test drive dulu baru ready", "sudah hampir selesai", "sebentar lagi ready", "mekanik sudah ready di lokasi", "sparepart sudah ready tinggal pasang",
            "ban ready, tunggu mekanik tyre"
        )) assertEquals(t, BdStatus.CONTINUE, read("DT 901 $t").status)
        for (t in listOf(
            "selesai ganti ban dan greasing, ready", "sudah selesai semua, silahkan diambil", "selesai test drive, unit ready", "ready tinggal tunggu operator", "sudah selesai tinggal dibawa", "RFU, sisa ganti kaca spion",
            "selesai ganti ban lanjut greasing, RFU", "ready habis ganti hose"
        )) assertEquals(t, BdStatus.RFU, read("DT 901 $t").status)
    }
}
