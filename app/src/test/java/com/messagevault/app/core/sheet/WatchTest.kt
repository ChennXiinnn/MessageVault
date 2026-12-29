package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pantauan di HP. Contoh jawabannya dibuat server yang sebenarnya dari pesan grup dan isi sheet karangan (resources/sheet/pantau.json). */
class WatchTest {
    private fun file(name: String) = javaClass.getResourceAsStream("/sheet/$name.json")!!.use { it.readBytes().toString(Charsets.UTF_8) }
    private val check = SheetCheck.parse(file("pantau"))!!
    private val watch = check.watch!!
    private fun one(kind: FindingKind, unit: String? = null) = check.findings.first { it.kind == kind && (unit == null || it.unit == unit) }
    private fun json(text: String) = Json.parse(text) as Map<*, *>

    @Test
    fun jawabanBaruDanLamaSamaSamaTerbaca() {
        assertEquals(9, check.findings.size)
        assertEquals(
            mapOf(FindingKind.WRONG_READY to 1, FindingKind.NOT_READY to 1, FindingKind.CARRY to 1, FindingKind.NOT_ENTERED to 2, FindingKind.NOT_CARRIED to 1, FindingKind.MISFIT to 1, FindingKind.EMPTY to 2), check.counts()
        )
        assertEquals("DESEMBER", check.source.tab)
        // Website sebelumnya: hasilnya tetap terbaca, hanya tanpa chat asli dan Temuan awal.
        val old = SheetCheck.parse(file("cek"))!!
        assertNull(old.watch)
        assertTrue(old.early.isEmpty())
        assertTrue(old.findings.all { it.quotes.isEmpty() && it.trust == null && it.why.isEmpty })
        assertTrue(old.about("mv-apa-saja").isEmpty())
    }

    /** "harusnya dapat dicek langsung chat aslinya, dari grup mana dan siapa yang chat". */
    @Test
    fun tiapTemuanMembawaChatAslinya() {
        val f = one(FindingKind.NOT_READY)
        assertEquals("DT-908", f.unit)
        val q = f.quotes.first()
        assertEquals(listOf("Sari Uji", "Raja Hauling Uji", "DT 908 sudah ready pak", "RFU"), listOf(q.sender, q.group, q.text, q.status))
        assertTrue(q.at > 0 && q.id.startsWith("mv-"))
        assertEquals(2, f.messages)
        assertEquals(Trust.MID, f.trust)
        assertTrue(f.why.support.isNotEmpty())
        assertTrue(f.why.ask.single(), "laporan mekaniknya belum ada" in f.why.ask.single())
        val all = ChatQuote.list(file("chat"))!!
        assertEquals(listOf("Tono Uji", "Budi Uji"), all.map { it.sender })
        assertTrue(all.zipWithNext().all { (a, b) -> a.at <= b.at } && all.all { it.used && !it.gone })
        assertNull(ChatQuote.list("<html>"))
        assertNull(ChatQuote.list("{\"galat\":\"x\"}"))
    }

    /** BD semalam di jalan, paginya dilaporkan di workshop dengan masalah lain: satu kejadian, bukan dua. */
    @Test
    fun pendinganSemalamDigabungDanBisaDipisah() {
        val f = one(FindingKind.CARRY)
        assertEquals("DT-901", f.unit)
        assertTrue(f.joined)
        assertEquals(Trust.HIGH, f.trust)
        assertEquals("26/12/2026", f.report!!.date)
        assertEquals("23:15", f.report!!.start)
        assertEquals("KM 24", f.report!!.place)
        assertEquals("Tidak bisa start", f.report!!.problem)
        assertEquals("Workshop", f.report!!.latest!!.place)
        assertEquals("Aki tidak mau mengisi", f.report!!.latest!!.problem)
        assertEquals(listOf(SheetAnswer.YES to "Ya, kejadian yang sama", SheetAnswer.SPLIT to "Bukan, BD baru"), f.answers)
        assertEquals(f.id, f.undoId(SheetAnswer.YES))
        assertNull(f.undoId(SheetAnswer.SPLIT))
        // Pendingan yang barisnya sudah ada tidak bisa dipisah dari sini.
        val row = f.copy(id = "lanjut|baris|x")
        assertFalse(row.joined)
        assertEquals(listOf(SheetAnswer.DISMISS to "Bukan, kejadian baru"), row.answers)
    }

    @Test
    fun temuanAwalTerpisahDariTemuan() {
        assertEquals(listOf("DT-911", "DT-913"), check.early.map { it.unit })
        assertTrue(check.findings.none { it.unit == "DT-911" || it.unit == "DT-913" })
        val e = check.early.last()
        assertEquals(EarlyWait.MECHANIC, e.wait)
        assertEquals("Menunggu info mekanik", e.title)
        assertEquals("Andi Uji", e.asked)
        assertEquals("9:55", e.start)
        assertEquals(30, e.remind)
        assertEquals("DT 913 BD lampu kabin mati di CE 4", e.quote!!.text)
        assertEquals("Grup Driver Uji", e.quote!!.group)
        assertEquals("mv-fef358dd5e0ed13fa77c7d32e6c156bd", e.quote!!.id)
        assertEquals(EarlyForm(EarlyWait.MECHANIC, "Andi Uji", "Lampu diganti sambil jalan", 30), e.form)
        // Yang sudah diputuskan masih dikirim dua hari, tetapi tidak lagi menunggu.
        val done = check.copy(watch = watch.copy(early = watch.early.map { if (it.unit == "DT-913") it.copy(open = false) else it }))
        assertEquals(listOf("DT-911"), done.early.map { it.unit })
    }

    @Test
    fun yangBisaDisimpanSebagaiTemuanAwal() {
        assertTrue(one(FindingKind.NOT_ENTERED).canWait)
        for (k in listOf(FindingKind.WRONG_READY, FindingKind.NOT_READY, FindingKind.CARRY, FindingKind.EMPTY, FindingKind.MISFIT)) assertFalse(k.name, one(k).canWait)
        assertFalse(one(FindingKind.NOT_ENTERED).let { it.copy(report = it.report!!.copy(status = "RFU")) }.canWait)
    }

    /** Cek laporan menulis laporannya sudah ada di baris berapa. */
    @Test
    fun laporanDiHpTahuBarisnya() {
        fun about(id: String) = check.about(id).single().let { Triple(it.unit, it.text, it.tone) }
        assertEquals(Triple("DT-903", "Di sheet sudah RFU, baris 5", ReportState.Tone.BAD), about("mv-bd74da82396313cd348486394dbe4a36"))
        assertEquals(Triple("DT-908", "Di sheet belum Ready, baris 8", ReportState.Tone.WAIT), about("mv-bda1046b7270fb6f665ecb1165bae628"))
        assertEquals(Triple("DT-901", "Mungkin pendingan, baris 4", ReportState.Tone.WAIT), about("mv-bd9d18f691157fc53fbfa0fec6c400d9"))
        assertEquals(Triple("DT-910", "Belum ada di sheet", ReportState.Tone.BAD), about("mv-09aab4009ac0e374a5268ed0dc6a4566"))
        assertEquals(Triple("DT-913", "Temuan awal, tunggu info mekanik", ReportState.Tone.WAIT), about("mv-fef358dd5e0ed13fa77c7d32e6c156bd"))
        assertEquals(Triple("DT-911", "Temuan awal", ReportState.Tone.WAIT), about("mv-b7c24c90537140e52b5645f235b48995"))
        assertTrue(check.about("mv-tidak-dikenal").isEmpty())
        // Sudah cocok: cukup nomor barisnya. Tanpa baris dan tanpa temuan: tidak ada yang dikatakan.
        val clean = check.copy(findings = emptyList())
        assertEquals("Di sheet baris 8", clean.about("mv-bda1046b7270fb6f665ecb1165bae628").single().text)
        assertEquals(ReportState.Tone.GOOD, clean.about("mv-bda1046b7270fb6f665ecb1165bae628").single().tone)
        assertTrue(clean.about("mv-09aab4009ac0e374a5268ed0dc6a4566").isEmpty())
        assertEquals(8, clean.about("mv-bda1046b7270fb6f665ecb1165bae628").single().row)
        // Di Pantauan hanya ada yang perlu dilihat: temuan dan Temuan awal.
        assertEquals(listOf(true, true, false), listOf("DT-908", "DT-913", "DT-906").map(check::concerns))
        assertFalse(clean.concerns("DT-908"))
    }

    /** Satu pesan yang menyebut beberapa unit punya beberapa laporan. */
    @Test
    fun satuPesanBeberapaUnit() {
        val root = json(file("pantau"))
        val many = Json.write(root + mapOf("laporan" to listOf(listOf("WA-1", "DT-921", "BD", 12, "", listOf("mv-x")), listOf("WA-2", "DT-922", "BD", 0, "GL", listOf("mv-x")), listOf("WA-3", "DT-923", "BD", 0, "", listOf("mv-x")), "rusak", listOf(null))))
        val c = SheetCheck.parse(many)!!
        assertEquals(listOf("DT-921" to "Di sheet baris 12", "DT-922" to "Temuan awal, tunggu info GL"), c.about("mv-x").map { it.unit to it.text })
    }

    @Test
    fun keputusanTerakhirYangBisaDiurungkan() {
        assertEquals(1L, watch.lastDecision("DT-913")!!.id)
        assertNull(watch.lastDecision("DT-903"))
        val d = watch.decisions.single()
        val more = watch.copy(decisions = listOf(d.copy(id = 7, at = d.at + 5), d, d.copy(id = 9, at = d.at + 9, canUndo = false)))
        assertEquals(7L, more.lastDecision("DT-913")!!.id)
    }

    @Test
    fun jenisYangBelumDikenalTidakMerusak() {
        val root = json(file("pantau"))
        val cek = root["cek"] as Map<*, *>
        val hasil = cek["hasil"] as Map<*, *>
        val odd = mapOf("id" to "baru|1", "k" to "jenis_baru", "unit" to "DT-999", "l" to 5, "r" to "x", "chat" to "bukan daftar")
        val c = SheetCheck.parse(Json.write(root + mapOf("awal" to listOf(mapOf("no" to "WA-9", "unit" to "DT-999", "status" to "KELAK", "buka" to true), 3), "segar" to 4, "cek" to cek + mapOf("hasil" to hasil + mapOf("temuan" to listOf(odd) + (hasil["temuan"] as List<*>))))))!!
        assertEquals(9, c.findings.size)
        assertTrue(c.early.isEmpty())
        assertNull(c.watch!!.fresh)
    }

    // ------------------------------------------------------------------ yang dikirim ke server

    @Test
    fun yangDikirimSaatMemutuskan() {
        val f = one(FindingKind.NOT_ENTERED, "DT-910")
        val a = json(SheetProtocol.answer(f, SheetAnswer.EARLY, "Tunggu info mekanik", EarlyForm(EarlyWait.MECHANIC, " Andi Uji ", "cek dulu", 120)))
        assertEquals(listOf<Any?>("awal", "MEKANIK", "Andi Uji", "cek dulu", 120.0, "Tunggu info mekanik", "DT-910", f.report!!.no), listOf("jawab", "jadi", "ditanya", "alasan", "ingat", "kata", "unit", "no").map { a[it] })
        assertEquals("Belum diinput · TINGGI: HM belum ada", a["usul"])
        val end = json(SheetProtocol.end("WA-1", EarlyEnd.BD, start = "9:55", force = true))
        assertEquals(mapOf<Any?, Any?>("no" to "WA-1", "jadi" to "BD", "jam" to "9:55", "paksa" to true), end)
        assertEquals(mapOf<Any?, Any?>("no" to "WA-1", "jadi" to "ADA", "ke" to "WA-2"), json(SheetProtocol.end("WA-1", EarlyEnd.KNOWN, into = "WA-2")))
        val not = json(SheetProtocol.end(f.report!!.no, EarlyEnd.NOT_BD, finding = f))
        assertEquals("BUKAN" to "belum", not["jadi"] to not["k"])
        assertEquals("/api/bc/chat?unit=DT-901&no=WA-20261226-HP-01", SheetProtocol.chat("DT-901", "WA-20261226-HP-01"))
        assertEquals("/api/bc/chat?unit=DT-901", SheetProtocol.chat("DT-901", ""))
        // Jawaban untuk website lama tidak berubah: hanya ditambah yang tidak dikenalinya.
        val same = json(SheetProtocol.answer(one(FindingKind.NOT_ENTERED, "DT-904"), SheetAnswer.SAME))
        assertEquals("sama" to "DT-904 27/12/2026 8:00", same["jawab"] to same["kunci"])
        assertNull(same["jadi"])
    }

    @Test
    fun jawabanSesudahMemutuskan() {
        assertEquals(SheetReply.Ok(EarlyReply.Done("Menunggu info mekanik: Andi Uji · Lampu diganti sambil jalan")), SheetProtocol.readEarly(200, file("temuan")))
        val same = SheetProtocol.readEarly(409, "{\"galat\":\"DT-913 sudah punya BD yang masih terbuka. Kejadian yang sama?\",\"ada\":{\"no\":\"WA-7\",\"problem\":\"Lampu\"}}")
        assertEquals(SheetReply.Ok(EarlyReply.Same("WA-7", "DT-913 sudah punya BD yang masih terbuka. Kejadian yang sama?")), same)
        assertEquals("Temuan ini sudah diputuskan", (SheetProtocol.readEarly(409, "{\"galat\":\"Temuan ini sudah diputuskan\"}") as SheetReply.Failed).detail)
    }

    @Test
    fun jumlahDariJawabanKiriman() {
        val pulse = SheetPulse.of(json(file("kotak-pantau"))["sheet"])!!
        assertEquals(2, pulse.early)
        assertEquals(check.counts(), pulse.counts)
        assertEquals(SheetPulse.of(check).copy(version = pulse.version), pulse)
        val line = SheetLine.of(pulse.counts, pulse.tab, pulse.readAt, "", pulse.readAt + 60_000, pulse.early) { "11.05" }!!
        assertTrue(line.title, line.title.startsWith(SheetLine.PREFIX) && "salah Ready" in line.title)
        // Hanya temuan awal yang tersisa: tetap disebut, supaya tidak terlupa.
        assertTrue("temuan awal" in SheetLine.of(emptyMap(), "DESEMBER", pulse.readAt, "", pulse.readAt, 2) { "11.05" }!!.title)
    }

    // ------------------------------------------------------------------ pemberitahuan

    @Test
    fun ringkasanSebelumGantiShift() {
        val s = WatchText.shift(check)!!
        assertEquals(11, s.count)
        assertEquals("Sebelum ganti shift: 11 perlu dibereskan", s.title)
        assertEquals("1 salah Ready: DT-903", s.lines.first())
        assertTrue(s.lines.toString(), "2 belum diinput: DT-910, DT-904" in s.lines && "2 temuan awal menunggu info: DT-911, DT-913" in s.lines && "1 mungkin pendingan: DT-901" in s.lines)
        // Di layar kunci hanya jumlahnya.
        assertFalse(s.title.contains("DT-"))
        val nothing = check.copy(findings = emptyList(), watch = watch.copy(early = emptyList()))
        assertNull(WatchText.shift(nothing))
        // Yang datang sesudah sheet terakhir dibaca belum tentu belum diinput.
        assertNull(WatchText.shift(nothing.copy(findings = listOf(one(FindingKind.NOT_ENTERED).copy(waiting = true)))))
        val many = check.copy(findings = (1..6).map { one(FindingKind.NOT_ENTERED).copy(id = "x$it", unit = "DT-92$it") }, watch = null)
        assertEquals("6 belum diinput: DT-921, DT-922, DT-923, DT-924, dan 2 lagi", WatchText.shift(many)!!.lines.single())
    }

    @Test
    fun pengingatTemuanAwal() {
        val e = check.early.last()
        assertEquals("Menunggu info mekanik: DT-913" to "Lampu kabin mati, sudah 2 jam. Tanya Andi Uji.", WatchText.reminder(e, e.since + 2 * 3_600_000L))
        assertEquals(listOf("0 menit", "59 menit", "1 jam", "1 jam 20 menit", "3 jam", "26 jam"), listOf(-5L, 59L, 60L, 80L, 190L, 1_600L).map { WatchText.waited(it * 60_000) })
        val (at, list) = WatchText.next(check.early, 0)!!
        assertEquals(check.early.minOf { it.remindAt }, at)
        assertEquals(listOf("WA-20261227-HP-05"), list)
        // Yang sudah lewat jatuh temponya diingatkan sekarang, bersama yang berdekatan.
        val now = check.early.maxOf { it.remindAt } + 1
        assertEquals(now to listOf("WA-20261227-HP-05", "WA-20261227-HP-06"), WatchText.next(check.early, now))
        assertNull(WatchText.next(check.early.map { it.copy(remindAt = 0) }, now))
    }
}
