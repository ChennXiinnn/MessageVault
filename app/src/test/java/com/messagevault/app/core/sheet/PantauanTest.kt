package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pantauan versi 30/12 di HP. Contoh jawabannya dibuat server yang sebenarnya dari pesan grup dan isi sheet karangan (resources/sheet/pantauan.json). */
class PantauanTest {
    private fun file(name: String) = javaClass.getResourceAsStream("/sheet/$name.json")!!.use { it.readBytes().toString(Charsets.UTF_8) }
    private val check = SheetCheck.parse(file("pantauan"))!!
    private val zone = ZoneId.of("Asia/Makassar")
    private fun one(kind: FindingKind, unit: String? = null) = check.findings.first { it.kind == kind && (unit == null || it.unit == unit) }
    private fun json(text: String) = Json.parse(text) as Map<*, *>
    private fun units(l: List<Finding>) = l.map { it.kind.key + " " + it.unit }

    /** "yang baru di buat dan kemarin itu saja karena jika sudah lewat itu sudah beda dan tetap harus ada laporannya". */
    @Test
    fun yangDikerjakanHanyaTanggalTerbaruDanKemarin() {
        assertEquals("27/12/2026", check.newest)
        val days = check.days()
        assertEquals(listOf("27/12/2026", "26/12/2026"), days.map { it.first })
        assertEquals(listOf("ganda DT-918", "ready DT-908", "ready DT-902", "belum DT-910", "bawa DT-901", "isi EX-914", "isi DT-907", "kosong DT-905"), units(days[0].second))
        assertTrue("kemarin sudah beres, tetapi tetap ditulis", days[1].second.isEmpty())
        assertEquals(listOf("gantung DT-920"), units(check.at(FindingPlace.OLD)))
        assertEquals(listOf("lanjut DT-901"), units(check.at(FindingPlace.DECIDE)))
        assertEquals(listOf("ejaan DT-909"), units(check.at(FindingPlace.SPELLING)))
        // Sama dengan hitungan di website: yang lama, unit standby, dan salah ketik biasa tidak ikut.
        assertEquals((json(file("pantauan"))["cek"] as Map<*, *>).let { (it["hasil"] as Map<*, *>)["jumlah"] as Map<*, *> }.entries.associate { (k, n) -> FindingKind.of(k as String) to (n as Double).toInt() }, check.counts())
    }

    @Test
    fun websiteSebelumnyaTetapTerbaca() {
        val old = SheetCheck.parse(file("pantau"))!!
        assertEquals("", old.newest)
        assertNull(old.update)
        assertEquals("semuanya jadi satu daftar", listOf(""), old.days().map { it.first })
        assertTrue(old.at(FindingPlace.OLD, FindingPlace.STANDBY, FindingPlace.SPELLING).isEmpty())
        assertEquals(old.findings.size, old.counts().values.sum())
        assertNull("belum bisa tahu mana yang sudah beres", old.standing(old.watch!!.marks.keys.first()))
        assertTrue(SheetCheck.parse(file("cek"))!!.days().single().second.isNotEmpty())
    }

    /** "fokus bd ini adalah unit yang beroperasi, jika standby bisa saja tergantung keputusan saya". */
    @Test
    fun unitStandbyMenungguKeputusan() {
        val f = check.at(FindingPlace.STANDBY).single()
        assertEquals("DT-906", f.unit)
        assertEquals("STANDBY WAITING PLAN", f.standby)
        assertTrue(f.said, f.said.startsWith("Di UPDATE UNIT unit ini STANDBY WAITING PLAN. Anda yang memutuskan masuk BD atau tidak"))
        assertEquals(listOf(SheetAnswer.OPERATING, SheetAnswer.DISMISS), f.answers.map { it.first })
        assertEquals("operasi", json(SheetProtocol.answer(f, SheetAnswer.OPERATING))["jawab"])
    }

    /** "jika saya cuma readykan bd terbaru dan belum readykan bd sebelumnya karena sudah dobel maka itu akan tetap terbaca bd". */
    @Test
    fun bdDobelDanLaporanUpdateUnit() {
        val f = one(FindingKind.TWICE_OPEN)
        assertEquals("DT-918", f.unit)
        assertTrue(f.said, "UPDATE UNIT tetap membaca DT-918 BD" in f.said)
        assertEquals("BD STOP baris lama ditutup", "9:50", f.cell("bd_stop", check.source))
        assertEquals(listOf("Yang lama masih BD"), f.answers.map { it.second })
        val u = check.update!!
        assertEquals("27/12/2026", u.date)
        assertEquals(listOf("DT-918", "DT-902", "EX-914", "DT-908"), u.down.map { it.unit })
        assertEquals(listOf("DT-918", "DT-908", "DT-902", "DT-910", "DT-901", "EX-914"), u.mistakes.map { it.unit })
        assertEquals("terbaca BD, padahal baris yang lebih baru sudah RFU. Baris lamanya belum ditutup", u.mistakes[0].text)
        assertTrue(u.mistakes.all { m -> check.findings.any { it.id == m.finding } })
        assertTrue(u.divided)
        assertEquals(listOf("BC" to "BASE CONTROL"), u.shown.map { it.key to it.label })
        assertEquals(4, u.of("BC").size)
        assertTrue(u.of("").isEmpty())
        assertEquals("27/12 9.20 · Workshop · HAULING UJI · 2 baris", u.down[0].line)
        val said = u.text("BC", "11.08")
        assertTrue(said, said.startsWith("*UNIT BD 27/12/2026 11.08*\n\n*Mulai hari itu: 4*\n- DT-918 9.20 Rem blong, Workshop"))
        val s = check.setup.units!!
        assertEquals(1, s.standby)
        assertFalse(s.oldBridge)
        assertTrue(s.error.isEmpty() && s.readAt > 0)
    }

    @Test
    fun updateUnitDikelompokkanMenurutLamanya() {
        val day = check.update!!.down[0]
        val u = check.update!!.copy(
            down = listOf(day.copy(unit = "DT-931", days = 9, since = "18/12/2026", report = "UJI"), day.copy(unit = "DT-932", days = 2, report = null), day.copy(unit = "DT-933", report = ""), day),
            reports = listOf(UnitReport("BC", "BASE CONTROL"), UnitReport("UJI", "CABANG UJI"), UnitReport("", "Tidak ada di laporan"))
        )
        assertEquals(listOf("BC", "UJI", ""), u.shown.map { it.key })
        assertEquals(listOf("Mulai hari itu" to listOf("DT-918"), "1 sampai 7 hari" to listOf("DT-932")), u.groups("BC").map { (n, l) -> n to l.map { it.unit } })
        assertEquals("yang laporannya belum diketahui ikut di keduanya", listOf("DT-931", "DT-932"), u.of("UJI").map { it.unit })
        assertTrue(u.text("UJI", "11.08").startsWith("*UNIT BD 27/12/2026 11.08* (CABANG UJI)"))
        assertTrue("- DT-931 18/12 " in u.text("UJI", "11.08"))
        val plain = u.copy(down = listOf(day.copy(report = null)))
        assertFalse(plain.divided)
        assertEquals("tanpa pembagian: semuanya", 1, plain.of("UJI").size)
        assertTrue(plain.shown.isEmpty())
    }

    @Test
    fun kalimatTiapTemuanSingkat() {
        assertEquals("Ready jam 10.40 di grup, baris 13 masih CONTINUE. Belum ada: Tindakan mekanik, Man power", one(FindingKind.NOT_READY, "DT-908").said)
        assertEquals("Belum ada: HM", one(FindingKind.NOT_ENTERED, "DT-910").said)
        assertTrue(one(FindingKind.EMPTY).said, one(FindingKind.EMPTY).said.startsWith("Belum diisi: HM belum ada di laporan mana pun; "))
        assertTrue(one(FindingKind.MISFIT, "DT-907").said, "Komponennya jadi SUSPENSION, bukan WHEEL & HUB" in one(FindingKind.MISFIT, "DT-907").said)
        assertTrue("jadi tidak punya ban" in one(FindingKind.MISFIT, "EX-914").said)
    }

    /** "pedahal di spreadsheet base control sudah diinput tetapi masih ada saja laporannya". */
    @Test
    fun tiapKirimanTahuSudahBeresAtauBelum() {
        val marks = check.watch!!.marks
        fun of(unit: String) = marks.entries.first { (_, l) -> l.any { it.unit == unit } }.key
        fun said(unit: String) = check.about(of(unit)).single().text
        assertEquals(Standing.DONE to "Di sheet baris 10", check.standing(of("DT-904")) to said("DT-904"))
        assertEquals(Standing.TO_DO to "Belum ada di sheet", check.standing(of("DT-910")) to said("DT-910"))
        assertEquals(Standing.TO_DO to "Di sheet belum Ready, baris 13", check.standing(of("DT-908")) to said("DT-908"))
        assertEquals("pendingan disebut lebih dulu daripada belum dibawa", "Mungkin pendingan, baris 5", said("DT-901"))
        assertEquals(Standing.WAITING to "Menuju workshop, belum BD", check.standing(of("DT-917")) to said("DT-917"))
        assertEquals(Standing.WAITING to "Temuan awal, tunggu info mekanik", check.standing(of("DT-913")) to said("DT-913"))
        assertEquals(Standing.TO_DO to "Unit standby, tunggu keputusan Anda", check.standing(of("DT-906")) to said("DT-906"))
        val asked = check.watch!!.asked!!.first()
        assertEquals(Standing.TO_DO to "Menunggu jawaban Anda", check.standing(asked) to check.about(asked).single().text)
        assertNull("belum diolah website", check.standing("mv-baru-saja"))
        // Yang dinyatakan tidak perlu atau bukan laporan tidak ditagih lagi.
        val no = marks.getValue(of("DT-910")).single()
        fun with(m: ReportMark) = check.copy(findings = emptyList(), watch = check.watch!!.copy(marks = mapOf("mv-x" to listOf(m)), dropped = setOf("mv-y")))
        assertEquals("Anda nyatakan tidak perlu", with(no.copy(skipped = true)).about("mv-x").single().text)
        assertEquals("Tidak ada yang perlu diinput", with(no).about("mv-x").single().text)
        assertEquals(Standing.DONE, with(no).standing("mv-x"))
        assertEquals(Standing.DONE to "Dinyatakan bukan laporan", with(no).standing("mv-y") to with(no).about("mv-y").single().text)
        // Satu pesan berisi dua unit: satu saja yang belum, pesannya belum beres.
        val two = check.copy(watch = check.watch!!.copy(marks = mapOf("mv-x" to marks.getValue(of("DT-904")) + no)))
        assertEquals(Standing.TO_DO, two.standing("mv-x"))
    }

    @Test
    fun cekLaporanHanyaMenagihYangBelumBeres() {
        assertEquals(ReportView.OPEN, ReportView.of(Standing.TO_DO, closed = true))
        assertEquals("disalin tetapi belum ada di sheet tetap ditagih", "Belum beres", ReportView.of(Standing.TO_DO, closed = true).label)
        assertEquals(ReportView.DONE, ReportView.of(Standing.DONE, closed = false))
        assertEquals(ReportView.WAITING, ReportView.of(Standing.WAITING, closed = false))
        assertEquals("baru masuk, website belum mengolahnya", ReportView.OPEN, ReportView.of(null, closed = false))
        assertEquals(ReportView.DONE, ReportView.of(null, closed = true))
        val newest = SheetDate.of(check.newest)!!
        assertTrue(ReportView.recent(newest, newest) && ReportView.recent(newest.minusDays(1), newest) && ReportView.recent(newest.plusDays(1), newest))
        assertFalse(ReportView.recent(newest.minusDays(2), newest))
        assertTrue(ReportView.recent(newest.minusDays(9), null))
    }

    // ------------------------------------------------------------------ RFU

    /** "bagaimana mau saya verifikasi rfu jika tidak bisa cek langsung di arsip pesan group mana jam berapa dikirim dan lihat pesannya apa". */
    @Test
    fun tiapRfuMembawaGrupPengirimJamDanPesannya() {
        val d = ReadyDay.parse(file("rfu"))!!
        assertEquals("27/12/2026", d.date)
        assertEquals(listOf("27/12/2026" to 9, "26/12/2026" to 1, "25/12/2026" to 0), d.days)
        val r = d.rows.first { it.unit == "DT-904" }
        assertEquals(Proof.MATCH, r.proof)
        assertEquals(listOf("Raja Hauling Uji", "Sari Uji", "904 ready pak"), r.quotes.single().let { listOf(it.group, it.sender, it.text) })
        assertTrue(r.quotes.single().at > 0 && r.quotes.single().id.startsWith("mv-"))
        assertEquals("7.40–9.00 · Workshop · MP Andi Uji", r.line)
        assertEquals(Proof.OFF, d.rows.first { it.unit == "DT-919" }.proof)
        assertEquals(listOf("DT-919", "DT-918", "DT-909", "DT-907", "DT-905", "DT-904", "DT-903", "DT-902"), d.rows.filter { ReadyFilter.WORK.shows(it) }.map { it.unit })
        assertEquals(listOf("DT-918", "DT-909", "DT-907", "DT-905"), d.rows.filter { ReadyFilter.NO_CHAT.shows(it) }.map { it.unit })
        assertEquals("yang ditemukan di arsip HP ini tidak disebut tanpa chat", listOf("DT-918", "DT-907", "DT-905"), d.rows.filter { ReadyFilter.NO_CHAT.shows(it, found = it.unit == "DT-909") }.map { it.unit })
        assertEquals(listOf("DT-915"), d.rows.filter { ReadyFilter.ROUTINE.shows(it) }.map { it.unit })
        assertEquals(listOf("DT-908"), d.waitingUnits.map { it.first })
        assertEquals("DT 908 sudah ready pak", d.waiting.single().quote.text)
        assertEquals("https://docs.google.com/spreadsheets/d/1ContohContohContohContohContohContohContoh1/edit#gid=77&range=D10", d.spot.link(r.row))
        val sent = json(SheetProtocol.decideReady(r.id, r.unit, r.report, -1))
        assertEquals(listOf("DT-904 27/12/2026 7:40 9:00", "rfu", -1.0, "DT-904"), listOf(sent["id"], sent["jawab"], sent["ya"], sent["unit"]))
        assertNull(ReadyDay.parse("<html>"))
        assertNull(ReadyDay.parse("{\"galat\":\"x\"}"))
        assertEquals("/api/bc/rfu?tanggal=26%2F12%2F2026", SheetProtocol.ready("26/12/2026"))
        assertEquals("/api/bc/rfu", SheetProtocol.ready(null))
    }

    @Test
    fun rfuYangDinyatakanBelumBenarBisaDibenarkanLagi() {
        val f = one(FindingKind.TWICE_OPEN).copy(id = "salah|xrfu|1ContohC/DESEMBER|DT-904 27/12/2026 7:40 9:00", kind = FindingKind.WRONG_READY, unit = "DT-904", report = null)
        assertEquals("DT-904 27/12/2026 7:40 9:00", f.rfuKey)
        assertEquals(listOf(SheetAnswer.READY_AFTER_ALL to "Memang sudah Ready"), f.answers)
        val sent = json(SheetProtocol.answer(f, SheetAnswer.READY_AFTER_ALL))
        assertEquals(listOf("DT-904 27/12/2026 7:40 9:00", "rfu", 1.0), listOf(sent["id"], sent["jawab"], sent["ya"]))
        assertNull(one(FindingKind.TWICE_OPEN).rfuKey)
    }

    // ------------------------------------------------------------------ mencari kabar Ready di arsip HP ini

    @Test
    fun kabarReadyDikenaliDariKatanya() {
        for (t in listOf("918 ready", "DT 918 RFU pak", "dt918 sudah jalan ya", "918 sdh aman", "unit 918 siap operasi", "918 udah beres bang", "918 redy")) assertTrue(t, ReadyTalk.says(t) && ReadyTalk.mentions(t, "DT-918"))
        for (t in listOf("918 belum ready", "DT 918 blm bisa jalan", "918 BD rem blong", "DT 918 menuju workshop")) assertFalse(t, ReadyTalk.says(t))
    }

    @Test
    fun nomorUnitTidakTertukarDenganAngkaLain() {
        assertTrue(ReadyTalk.mentions("exca 98 sudah ready", "EX-98"))
        assertTrue(ReadyTalk.mentions("Unit No. :917 ready", "DT-917"))
        assertTrue(ReadyTalk.mentions("info 918 dan 919 ready", "DT-919"))
        assertTrue(ReadyTalk.mentions("UJI LV 941 ready", "UJI-LV-941"))
        assertFalse("nomor dua angka tanpa jenisnya bisa jadi apa saja", ReadyTalk.mentions("98 ready", "EX-98"))
        assertFalse("unit lain yang nomornya sama", ReadyTalk.mentions("EX 917 ready", "DT-917"))
        assertFalse("HM", ReadyTalk.mentions("DT 901 ready HM 917", "DT-917"))
        assertFalse("bagian dari angka lain", ReadyTalk.mentions("DT 901 ready HM 6917", "DT-917"))
        assertFalse("jam", ReadyTalk.mentions("DT 901 ready jam 2.19", "DT-91"))
        assertFalse(ReadyTalk.mentions("DT 9180 ready", "DT-918"))
    }

    @Test
    fun buktiDiArsipDicariDiSekitarBdStop() {
        val row = ReadyDay.parse(file("rfu"))!!.rows.first { it.unit == "DT-909" }
        val stop = ReadyTalk.at("27/12/2026", row.stop, zone)!!
        fun line(id: Long, minutes: Long, text: String) = ArchiveLine(id, 5, "Raja Hauling Uji", "Sari Uji", text, stop + minutes * 60_000)
        val lines = listOf(line(1, -400, "909 ready"), line(2, 25, "909 sudah jalan ya pak"), line(3, 5, "DT 909 belum ready"), line(4, 10, "DT 908 ready"), line(5, 200, "unit 909 rfu"), line(6, 13 * 60, "909 ready lagi"))
        assertEquals(listOf(2L, 5L), ReadyTalk.proof(row, "27/12/2026", lines, zone).map { it.messageId })
        assertTrue(ReadyTalk.proof(row.copy(stop = ""), "27/12/2026", lines, zone).isEmpty())
        // Lewat tengah malam masih TANGGAL yang sama.
        assertEquals(ReadyTalk.at("28/12/2026", "8:00", zone)!! - 6 * 3_600_000L, ReadyTalk.at("27/12/2026", "2:00", zone))
        val w = ReadyTalk.window("27/12/2026", zone)!!
        assertTrue(stop in w && lines.all { it.at in w })
        assertNull(ReadyTalk.window("besok", zone))
    }

    // ------------------------------------------------------------------ semua laporan, cari, dan pesan yang belum pasti

    @Test
    fun semuaLaporanSatuTanggalDanTempatnyaDiSheet() {
        val d = ReportDay.parse(file("semua"))!!
        assertEquals("27/12/2026", d.date)
        val by = d.reports.associateBy { it.unit }
        assertEquals(10, by.getValue("DT-904").row)
        assertTrue(ReportFilter.ENTERED.shows(by.getValue("DT-904")))
        assertEquals(0, by.getValue("DT-910").row)
        assertTrue(ReportFilter.MISSING.shows(by.getValue("DT-910")))
        assertEquals(NotYetDown.ON_THE_WAY, by.getValue("DT-917").notDown)
        assertTrue(ReportFilter.NOT_DOWN.shows(by.getValue("DT-917")) && !ReportFilter.MISSING.shows(by.getValue("DT-917")))
        assertTrue("masalahnya diambil dari baris sheet-nya", by.getValue("DT-904").let { it.fromSheet && it.problem == "Over heat" })
        assertEquals("DT 908 sudah ready pak", by.getValue("DT-908").ready!!.text)
        assertTrue(by.getValue("DT-908").quote.text.startsWith("DT 908 BD transmisi"))
        assertNull(ReportDay.parse("[]"))
        assertEquals("/api/bc/semua", SheetProtocol.reports(""))
    }

    @Test
    fun riwayatSatuUnitDariSheetDanGrup() {
        val r = SearchResult.parse(file("cari"))!!
        assertEquals(listOf("DT-902"), r.units)
        assertTrue(r.found.zipWithNext().all { (a, b) -> a.at >= b.at })
        assertEquals(2, r.found.count { it is Found.InSheet })
        val chat = r.found.filterIsInstance<Found.InChat>()
        assertEquals(listOf("DT 902 ready, ban sudah diganti", "DT 902 BD low power, posisi km 9"), chat.map { it.quote.text })
        val here = listOf(ArchiveLine(9, 5, "Raja Hauling Uji", "Sari Uji", "902 lagi cuci dulu ya", chat[0].at + 600_000), ArchiveLine(8, 5, "Raja Hauling Uji", "Sari Uji", "DT 902 ready, ban sudah diganti", chat[0].at))
        assertEquals("yang sudah ada di website tidak ditulis dua kali", listOf(9L), ReadyTalk.onlyHere(here, r.found).map { it.messageId })
        assertEquals("/api/bc/cari?q=torque+rod", SheetProtocol.search(" torque rod "))
        // Hasilnya bisa dari bulan lalu: tabnya ikut dibaca, dengan atau tanpa tanda berkasnya di depan.
        fun hit(extra: String) = SearchResult.parse("""{"q":"902","unit":["DT-902"],"hasil":[{"j":"sheet","w":1,"u":"DT-902","b":7,"tgl":"31/12/2026"$extra}],"hari":14}""")!!.found.single() as Found.InSheet
        assertEquals(listOf("" to false, "DESEMBER" to false, "DESEMBER" to false, "DESEMBER" to true), listOf("", ""","tab":"DESEMBER"""", ""","tab":"1ContohC/DESEMBER"""", ""","tab":"DESEMBER","h":1""").map { hit(it).let { x -> x.tab to x.gone } })
    }

    @Test
    fun pesanYangBelumPastiDijawabDariHp() {
        val list = AskedMessage.list(file("tanya"))!!
        assertEquals(listOf("DT-903", "EX-914"), list.map { it.unit })
        val tyre = list[1]
        val q = tyre.questions.single()
        assertTrue(q.asksUnit)
        assertTrue(q.text, "memakai track, jadi tidak punya ban. Mungkin maksudnya DT-914" in q.text)
        assertEquals(listOf("DT-914", "EX-914"), q.choices.map { it.label })
        assertEquals("EX 914 ban bocor pos 5", tyre.quote.text)
        val sent = json(SheetProtocol.reply(tyre, q, q.choices[0].answer))
        assertEquals(tyre.id, sent["id"])
        assertEquals(tyre.version.toDouble(), sent["versi"])
        assertEquals(mapOf("unit" to listOf("DT-914")), sent["j"])
        assertEquals(mapOf("unit" to listOf("DT-915")), json(SheetProtocol.reply(tyre, q, SheetProtocol.unitAnswer("DT-915")))["j"])
        assertEquals(true, json(SheetProtocol.drop(tyre.id))["bukan"])
        assertNull(json(SheetProtocol.drop(tyre.id))["versi"])
        assertEquals(mapOf("ulang" to 1.0), json(SheetProtocol.again(tyre.id, 5))["j"])
        // Pertanyaan berikutnya untuk pesan yang sama, atau sudah selesai.
        val next = AskedMessage.left(tyre, "{\"ok\":true,\"tempat\":\"cek\",\"sebab\":[{\"i\":0,\"u\":\"DT-914\",\"st\":\"BD\",\"p\":\"\",\"q\":\"sama\",\"t\":\"Yang sama?\",\"o\":[{\"t\":\"Ya\",\"j\":{\"sama\":1}}]}]}")
        assertEquals("Yang sama?", next!!.questions.single().text)
        assertNull(AskedMessage.left(tyre, "{\"ok\":true,\"tempat\":\"masuk\",\"nomor\":[\"WA-1\"],\"sebab\":[]}"))
        assertNull(AskedMessage.list("{\"galat\":\"x\"}"))
    }

    @Test
    fun tanggalSheet() {
        assertEquals("Minggu 27/12", SheetDate.title("27/12/2026"))
        assertEquals("26/12/2026", SheetDate.plus("27/12/2026", -1))
        assertEquals("01/01/2027", SheetDate.plus("31/12/2026", 1))
        assertEquals("", SheetDate.day("kosong"))
        assertEquals(listOf("01/01/2027", "31/12/2026", "2/12/2026"), listOf("2/12/2026", "01/01/2027", "31/12/2026").sortedWith(SheetDate.NEWEST_FIRST))
        assertNotNull(SheetDate.of("7/1/2027"))
        assertNull(SheetDate.of("31/02/2026"))
    }
}
