package com.messagevault.app.core.sheet

import com.messagevault.app.core.bd.BdSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cek laporan, semua unit: "biar cepat mengetahui kalau unit itu sudah ready atau belum, dan disesuaikan juga laporan di sheet base control". Contohnya
 * jawaban server yang sebenarnya atas pesan grup dan isi sheet karangan (resources/sheet/unit.json), sebelum dan sesudah yang kurang diketik di sheet.
 */
class UnitBoardTest {
    private fun file(name: String) = javaClass.getResourceAsStream("/sheet/$name.json")!!.use { it.readBytes().toString(Charsets.UTF_8) }
    private val check = SheetCheck.parse(file("unit"))!!
    private val asked = AskedMessage.list(file("unit-tanya"))!!
    private val board = check.units!!.with(asked)
    private val after = SheetCheck.parse(file("unit-sesudah"))!!.units!!
    private fun clock(at: Long) = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.of("Asia/Makassar")).let { "%02d.%02d".format(it.hour, it.minute) }
    private fun one(unit: String, from: UnitBoard = board) = from.of(unit)!!
    private fun names(l: List<UnitNow>) = l.map { it.unit }
    private val now = check.at

    /** Low power jam 7, ready jam 9, lalu jam 10 ban bocor: di sheet baru kejadian pertamanya. */
    @Test
    fun sudahReadyDiSheetLaluBdLagiDenganMasalahLain() {
        val u = one("DT-920")
        assertEquals(UnitStatus.BD, u.status)
        assertTrue("statusnya dari grup", u.fromGroup)
        assertEquals("Tyre Pos 5 Leak", u.case!!.problem)
        assertFalse("kejadian keduanya belum ada barisnya", u.case!!.entered)
        assertEquals(listOf(UnitStatus.READY, 9, "Low power", "7.00–9.00"), u.before!!.let { listOf(it.status, it.row, it.problem, it.hoursText(board.newest)) })
        assertTrue(UnitFilter.NOT_ENTERED.takes(u))
        val copy = check.findings.single { it.unit == "DT-920" }
        assertEquals(FindingKind.NOT_ENTERED, copy.kind)
        assertTrue("barisnya siap disalin untuk kejadian itu", copy.id in u.case!!.findings && copy.copies.single().cells[0] == "DT-920" && "Tyre Pos 5 Leak" in copy.copies.single().text)
        // Sesudah diketik: mengikuti sheet, dan tidak ada lagi yang harus dikerjakan.
        val done = one("DT-920", after)
        assertEquals(listOf(UnitStatus.CONTINUE, false, false), listOf(done.status, done.fromGroup, done.todo))
        assertEquals(listOf(true, true), done.cases.map { it.entered })
    }

    /** "sudah ready di base control tetapi pas dicek di menu cek laporan … continue atau bd … maka itu salah". */
    @Test
    fun yangReadyDiSheetTidakPernahDisebutBd() {
        for (b in listOf(board, after)) for (u in b.units) {
            val rows = u.cases.filter { it.entered && (it.date == b.newest) }
            if (rows.isNotEmpty() && rows.all { it.status == UnitStatus.READY } && !u.fromGroup) assertEquals(u.unit, UnitStatus.READY, u.status)
            if (rows.any { it.status != UnitStatus.READY }) assertTrue(u.unit, u.status == UnitStatus.BD || u.status == UnitStatus.CONTINUE)
        }
        // Ready-nya tidak pernah ditulis di grup: tetap READY, tanpa tanda apa pun.
        assertEquals(UnitStatus.READY to false, one("DT-922").let { it.status to it.todo })
        // Grup menulis masalah yang sama lagi sesudah RFU: tetap READY menurut sheet, dengan tanda untuk dipastikan.
        val again = one("DT-925")
        assertEquals(UnitStatus.READY, again.status)
        assertEquals("Di sheet sudah RFU, tetapi grup menulis BD lagi 10.20", again.why(board.newest, ::clock))
        assertTrue(UnitFilter.TO_DECIDE.takes(again))
        assertEquals("sesudah dijawab BD lagi", UnitStatus.BD to true, one("DT-925", after).let { it.status to it.fromGroup })
        assertEquals(listOf(SheetAnswer.FOLLOW, SheetAnswer.AGAIN), check.findings.single { it.unit == "DT-925" }.answers.map { it.first })
    }

    @Test
    fun readyDiGrupTetapiBelumDiSheet() {
        val u = one("DT-921")
        assertEquals("statusnya tetap menurut sheet", UnitStatus.CONTINUE, u.status)
        assertEquals("Di grup sudah Ready 09.40, di sheet belum RFU", u.why(board.newest, ::clock))
        assertTrue(UnitFilter.TO_CLOSE.takes(u) && !UnitFilter.NOT_ENTERED.takes(u))
        assertEquals(UnitStatus.READY to false, one("DT-921", after).let { it.status to it.todo })
        assertEquals("Baris yang lebih baru sudah RFU, baris lamanya belum", one("DT-933").why(board.newest, ::clock))
        assertEquals("yang menentukan statusnya baris yang belum RFU", "Aki tekor", one("DT-933").case!!.problem)
    }

    /** "fokus bd ini adalah unit yang beroperasi, jika standby bisa saja tergantung keputusan saya". */
    @Test
    fun unitStandbyBukanBdDanBukanReady() {
        val u = one("DT-931")
        assertEquals(UnitStatus.STANDBY, u.status)
        assertEquals("Di UPDATE UNIT unit ini STANDBY WAITING PLAN. Masuk BD atau tidak, Anda yang memutuskan", u.why(board.newest, ::clock))
        for (f in UnitFilter.entries) assertEquals(f.name, f == UnitFilter.TO_DECIDE, f.takes(u))
    }

    @Test
    fun pesanYangBelumPastiIkutDiUnitnya() {
        assertTrue(check.units!!.of("DT-926")!!.asked.isEmpty())
        val u = one("DT-926")
        assertEquals("DT 926 ban bocor pos 3", u.asked.single().quote.text)
        assertEquals("statusnya tidak berubah karena pesan yang belum pasti", UnitStatus.CONTINUE, u.status)
        assertTrue(UnitFilter.TO_DECIDE.takes(u))
        // Unit yang belum punya kejadian apa pun ditambahkan; pesan yang sudah lama tidak ikut.
        val other = asked.single().let { m -> m.copy(id = "lain", questions = m.questions.map { it.copy(unit = "DT-935") }) }
        val alone = check.units!!.with(listOf(other)).of("DT-935")!!
        assertEquals(listOf(null, true, true), listOf(alone.status, alone.cases.isEmpty(), alone.todo))
        assertNull(check.units!!.with(listOf(other.copy(quote = other.quote.copy(at = other.quote.at - 3 * 86_400_000L)))).of("DT-935"))
    }

    @Test
    fun hitungannyaSamaDenganWebsite() {
        for (name in listOf("unit", "unit-sesudah", "unit-pagi")) {
            val n = (((com.messagevault.app.core.Json.parse(file(name)) as Map<*, *>)["cek"] as Map<*, *>)["hasil"] as Map<*, *>)["unitn"] as Map<*, *>
            fun site(key: String) = (n[key] as Double).toInt()
            val plain = SheetCheck.parse(file(name))!!.units!!
            assertEquals(
                name, listOf("belum", "siap", "pasti", "bd", "cont", "rfu").map(::site),
                listOf(UnitFilter.NOT_ENTERED, UnitFilter.TO_CLOSE, UnitFilter.TO_DECIDE, UnitFilter.BD, UnitFilter.CONTINUE, UnitFilter.READY).map(plain::count)
            )
            assertEquals("angka di Beranda = BD + CONTINUE", site("bd") + site("cont"), plain.down.size)
        }
        assertEquals("pesan yang belum pasti menambah yang perlu dipastikan", check.units!!.count(UnitFilter.TO_DECIDE) + 1, board.count(UnitFilter.TO_DECIDE))
        assertEquals("semua kotak angka", 6, UnitFilter.shown.size)
    }

    /** Yang harus dikerjakan paling atas, lalu CONTINUE, BD, BD lama, dan READY; tiap unit hanya sekali. */
    @Test
    fun urutanBagiannya() {
        val groups = board.groups()
        assertEquals(listOf(UnitGroup.TODO, UnitGroup.CONTINUE, UnitGroup.BD, UnitGroup.OLD, UnitGroup.READY), groups.map { it.first })
        assertEquals(listOf("DT-928", "DT-920", "DT-921", "DT-933", "DT-931", "DT-926", "DT-925", "DT-932"), names(groups[0].second))
        assertEquals(listOf("DT-924", "EX-929"), names(groups[1].second))
        assertEquals(listOf("DT-934"), names(groups[2].second))
        assertEquals("BD dari 21/12 dilipat", listOf("DT-923"), names(groups[3].second))
        assertEquals(listOf("DT-922", "DT-930"), names(groups[4].second))
        assertEquals(board.units.size, groups.sumOf { it.second.size })
        // Beranda: yang harus dikerjakan, lalu BD terbaru; BD lama tidak menutupi yang baru.
        assertEquals(listOf("DT-928", "DT-920", "DT-921", "DT-933"), names(board.first()).take(4).sortedBy { listOf("DT-928", "DT-920", "DT-921", "DT-933").indexOf(it) })
        assertFalse("DT-923" in names(board.first()))
    }

    @Test
    fun mencariSelagiDiketik() {
        assertEquals("nomor yang persis sama paling depan", "DT-920", board.find("920").first().unit)
        assertTrue(names(board.find("92")).containsAll(listOf("DT-920", "DT-921", "EX-929")))
        for (q in listOf("dt 929", "DT-929")) assertTrue(q, board.find(q).isEmpty())
        for (q in listOf("ex 929", "exca 929", "EX-929", "929")) assertEquals(q, listOf("EX-929"), names(board.find(q)))
        assertEquals("kode dengan awalan perusahaan", listOf("DT-921"), names(board.find("ABC-DT-921")))
        assertEquals(listOf("DT-934"), names(board.find("kopling")))
        assertEquals("juga bunyi pesan yang belum pasti", listOf("DT-926"), names(board.find("ban bocor pos 3")))
        assertTrue(board.find("DT 777").isEmpty())
        assertEquals(board.units.size, board.find("  ").size)
    }

    @Test
    fun barisKeterangannya() {
        assertEquals("Ready 9.00, BD 8.00 · Workshop · baris 11", one("DT-922").line(board.newest, now))
        assertEquals("Ready 26/12 14.10, BD 13.00 · Workshop · baris 6", one("DT-930").line(board.newest, now))
        assertEquals("10.02 · 43 m · KM 14", one("DT-920").line(board.newest, one("DT-920").at + 43 * 60_000L))
        assertEquals("laporannya sesudah sheet dibaca", "10.40 · 5 m · KM 24 · menunggu sheet dibaca", one("DT-928").line(board.newest, one("DT-928").at + 5 * 60_000L))
        assertTrue(one("DT-923").line(board.newest, now), one("DT-923").line(board.newest, now).startsWith("BD sejak 21/12 11.00 · 5 hari 23 j"))
        assertTrue(one("DT-920").case!!.detail(board.newest, now).endsWith("KM 14 · BT · jam dari waktu kirim pesan"))
        assertEquals("Ada kabar Ready di grup, tetapi BD-nya tidak ada di grup maupun di sheet", one("DT-932").why(board.newest, ::clock))
    }

    /** Tiap pesan di daftar pesan grup menulis keadaan barisnya di sheet, bukan status pesannya. */
    @Test
    fun pesanGrupMenulisKeadaanDiSheet() {
        val marks = check.watch!!.marks.values.flatten()
        assertEquals(listOf(UnitStatus.READY, 11, true), marks.first { it.unit == "DT-922" }.let { listOf(it.inSheet, it.row, it.readyAt > 0) })
        fun said(unit: String): String {
            val id = check.watch!!.marks.entries.first { (_, l) -> l.any { it.unit == unit } }.key
            return check.about(id).first { it.unit == unit }.text
        }
        assertEquals("READY 9.00 di sheet, baris 11", said("DT-922"))
        assertEquals("CONTINUE di sheet, baris 12", said("DT-924"))
    }

    /** Pagi pertama bulan baru: BD semalam yang di grup sudah Ready langsung disebut, dan baris bulan lalu dibuka di tabnya sendiri. */
    @Test
    fun pagiPertamaBulanBaru() {
        val day = SheetCheck.parse(file("unit-pagi"))!!
        val b = day.units!!
        val u = one("DT-935", b)
        assertEquals("statusnya tetap menurut sheet", UnitStatus.BD, u.status)
        assertEquals("Di grup sudah Ready 07.40, baris hari ini belum ada", u.why(b.newest, ::clock))
        assertTrue(u.overnight && UnitFilter.TO_CLOSE.takes(u) && !UnitFilter.TO_DECIDE.takes(u))
        val f = day.findings.single { it.unit == "DT-935" }
        assertEquals("Di grup sudah Ready jam 7.40. Baris 4 benar sampai 7.00, tinggal baris 01/01 jam 7.00 sampai 7.40. Belum ada: Tindakan mekanik, Man power", f.said)
        assertEquals(listOf(SheetAnswer.FOLLOW to "Belum Ready, masih BD"), f.answers)
        assertEquals("Ready belum di-RFU-kan", f.phrase)
        assertEquals("pesan Ready-nya yang disebut lebih dulu", "DT 935 ready", f.quotes.first().text)
        assertEquals(listOf("DT-935", "31/12/2026", "20:00", "7:00", "7:40"), f.copies.single().cells.let { listOf(it[0], it[2], it[3], it[4], it[5]) })
        // Baris baru masuk ke tab bulan ini, baris yang sudah ada dibuka di tab bulan lalu.
        assertEquals("D5", SheetCopies().cell(f, day))
        assertTrue(day.source.link("D5")!!.endsWith("#gid=88&range=D5"))
        assertTrue(day.source.link(f.row)!!.endsWith("#gid=77&range=D4"))
        assertEquals("baris 4 tab DESEMBER", day.source.title(f.row!!))
        val fix = f.copy(kind = FindingKind.NOT_READY)
        assertEquals("D4 tab DESEMBER", SheetCopies().cell(fix, day))
        assertTrue("nama tabnya tidak ikut di alamat selnya", day.source.link(SheetCopies().cell(fix, day), f.row.tab)!!.endsWith("#gid=77&range=D4"))
        assertEquals(ReportState.Tone.WAIT to "Di sheet belum Ready, baris 4", day.about(f.quotes.first().id).single().let { it.tone to it.text })
        assertEquals("JANUARI", day.update!!.tab)
        // Yang memang masih BD tetap "belum dibawa", tidak ikut "tinggal di-RFU-kan".
        val still = one("DT-937", b)
        assertEquals("Masih BD kemarin, belum ditulis di 01/01", still.why(b.newest, ::clock))
        assertTrue(!still.overnight && UnitFilter.TO_DECIDE.takes(still) && !UnitFilter.TO_CLOSE.takes(still))
        assertEquals(0L, day.findings.single { it.unit == "DT-937" }.readyAt)
        // Baris di tab terbaru disebut tanpa nama tabnya.
        assertEquals("baris 4", one("DT-936", b).case!!.where)
        assertEquals("baris 7 tab DESEMBER", one("DT-938", b).before!!.where)
        assertTrue(one("DT-938", b).fromGroup)
        assertNull("sampel 27/12 hanya punya satu tab", check.source.other("DESEMBER"))
    }

    /** Bulan baru bisa memakai berkas baru, dan tab lamanya bisa dikosongkan atau dihapus: baris lamanya tidak boleh dibuka di tempat yang salah. */
    @Test
    fun barisBulanLaluDibukaDiTempatnya() {
        val text = file("unit-pagi")
        val now = "1ContohContohContohContohContohContohContoh1"
        val old = "2BerkasLamaBerkasLamaBerkasLamaBerkasLama2"
        assertEquals("sampelnya masih berbentuk sama", 1, Regex("\"lain\": \\{\\s*\"DESEMBER\": 77\\s*\\}").findAll(text).count())
        // Berkas baru: baris Desember tetap di berkas lama, yang lain di berkas yang sekarang.
        val moved = SheetCheck.parse(text.replace(Regex("(\"lain\": \\{\\s*\"DESEMBER\": 77\\s*\\})"), "$1, \"berkas\": {\"DESEMBER\": \"$old\"}"))!!
        val row = moved.findings.single { it.unit == "DT-935" }.row!!
        assertEquals("https://docs.google.com/spreadsheets/d/$old/edit#gid=77&range=D4", moved.source.link(row))
        assertEquals("https://docs.google.com/spreadsheets/d/$now/edit#gid=88&range=D5", moved.source.link("D5"))
        val before = one("DT-938", moved.units!!).before!!
        assertEquals("https://docs.google.com/spreadsheets/d/$old/edit#gid=77&range=D7", moved.source.link(before.row, before.tab, before.gone))
        // Tabnya dikosongkan atau dihapus: barisnya tetap disebut, tetapi tidak bisa dibuka.
        val emptied = SheetCheck.parse(text.replace("\"tb\": \"DESEMBER\"", "\"tb\": \"DESEMBER\", \"hl\": 1").replace("\"tab\": \"1ContohC/DESEMBER\"", "\"tab\": \"1ContohC/DESEMBER\", \"h\": 1"))!!
        val gone = one("DT-938", emptied.units!!).before!!
        assertEquals("baris 7 tab DESEMBER", gone.where)
        assertTrue(gone.gone)
        assertNull(emptied.source.link(gone.row, gone.tab, gone.gone))
        assertNull(emptied.source.link(emptied.findings.single { it.unit == "DT-935" }.row))
        assertNotNull("baris tab terbaru tetap bisa dibuka", one("DT-936", emptied.units!!).case!!.let { emptied.source.link(it.row, it.tab, it.gone) })
        // Laporan hanya mencatat nomor barisnya: tabnya dilihat dari kejadian unitnya, dan yang tidak pasti tidak diberi tautan.
        val day = SheetCheck.parse(text)!!
        assertTrue(day.link("DT-935", 4, "31/12/2026")!!.endsWith("#gid=77&range=D4"))
        assertTrue(day.link("DT-936", 4, "01/01/2027")!!.endsWith("#gid=88&range=D4"))
        assertNull("baris bulan lalu yang tidak ada di daftar unit", day.link("DT-901", 9, "30/12/2026"))
        assertTrue(day.link("DT-901", 9, "01/01/2027")!!.endsWith("#gid=88&range=D9"))
        assertNull(day.link("DT-901", 0, "01/01/2027"))
        assertTrue("satu tab saja: semua barisnya pasti", check.link("DT-901", 9, "01/11/2026")!!.endsWith("&range=D9"))
    }

    @Test
    fun websiteSebelumnyaBelumPunyaKeadaanUnit() {
        for (name in listOf("cek", "pantau", "pantauan")) assertNull(name, SheetCheck.parse(file(name))!!.units)
        val old = SheetCheck.parse(file("pantauan"))!!.findings.filter { it.kind == FindingKind.WRONG_READY }
        assertTrue("jawaban BD lagi belum dikenal website lama", old.none { f -> f.answers.any { it.first == SheetAnswer.AGAIN } })
        assertNotNull(check.units)
    }

    @Test
    fun pengingatMemakaiAngkaYangSama() {
        assertEquals("2 unit belum diinput, 2 tinggal di-RFU-kan", BdSchedule.message(0, 0, 9, board.count(UnitFilter.NOT_ENTERED), board.count(UnitFilter.TO_CLOSE)))
        assertNull("sudah cocok dengan sheet, walaupun di grup masih ada yang tidak ditulis Ready", BdSchedule.message(0, 0, 9, 0, 0))
        assertEquals("belum tersambung: seperti dulu", "9 unit BD belum ada RFU", BdSchedule.message(0, 0, 9))
    }
}
