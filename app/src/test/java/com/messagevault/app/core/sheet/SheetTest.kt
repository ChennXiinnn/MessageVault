package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.send.InboxProtocol
import com.messagevault.app.core.send.InboxReply
import com.messagevault.app.core.send.SendLink
import com.messagevault.app.core.send.SendTrouble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cek sheet di HP. Contoh jawabannya dibuat server Base Control yang sebenarnya dari isi sheet karangan (resources/sheet). */
class SheetTest {
    private fun file(name: String) = javaClass.getResourceAsStream("/sheet/$name.json")!!.use { it.readBytes().toString(Charsets.UTF_8) }
    private val check = SheetCheck.parse(file("cek"))!!
    private fun one(kind: FindingKind, unit: String? = null) = check.findings.first { it.kind == kind && (unit == null || it.unit == unit) }

    @Test
    fun semuaTemuanTerbacaDenganUrutanServer() {
        assertEquals(11, check.findings.size)
        assertEquals(mapOf(FindingKind.WRONG_READY to 1, FindingKind.NOT_READY to 1, FindingKind.NOT_ENTERED to 3, FindingKind.EMPTY to 2), check.counts().filterKeys { it in setOf(FindingKind.WRONG_READY, FindingKind.NOT_READY, FindingKind.NOT_ENTERED, FindingKind.EMPTY) })
        assertEquals(FindingKind.WRONG_READY, check.findings.first().kind)
        val wrong = one(FindingKind.WRONG_READY)
        assertEquals("DT-903", wrong.unit)
        assertEquals(6, wrong.row!!.row)
        assertEquals("BD", wrong.status)
        assertEquals(mapOf("bd_stop" to ""), wrong.changes)
        assertTrue(wrong.notes.single().contains("belum ready"))
        assertEquals("Rem blong", wrong.problem)
        assertEquals("DESEMBER", check.source.tab)
        assertEquals("D", check.source.letter)
        assertEquals(13, check.source.last)
        assertTrue(check.setup.byMonth)
        assertEquals(listOf("DESEMBER"), check.setup.reading)
        assertEquals("", check.setup.error)
        assertTrue(check.setup.readAt > 0)
        assertEquals(3, check.still.size)
        assertTrue(check.majors.contains("ENGINE"))
    }

    @Test
    fun barisSalinanMelewatiKolomRumus() {
        val f = one(FindingKind.NOT_ENTERED, "DT-910")
        val cells = f.copies.single().cells
        assertEquals(21, cells.size)
        assertEquals("DT-910", cells[0])
        assertEquals("9:40", cells[4])
        assertEquals("KM 24", cells[11])
        check.source.columns.forEachIndexed { i, k -> if (k.isEmpty()) assertEquals("kolom rumus ke-$i", "", cells[i]) }
        assertEquals(9, check.source.columns.count { it.isEmpty() })
        assertNull(f.copies.single().row)
        assertEquals("HYDRAULIC SYSTEM", f.cell("komponen", check.source))
        assertTrue(f.kind.newRow)
        assertFalse(one(FindingKind.NOT_READY).kind.newRow)
        assertEquals(12, one(FindingKind.NOT_READY).copies.single().row)
    }

    @Test
    fun komponenYangDipilihMengubahSalinannyaSaja() {
        val f = one(FindingKind.NOT_ENTERED, "DT-910")
        val g = f.with("komponen", "ENGINE", check.source)
        assertEquals("ENGINE", g.cell("komponen", check.source))
        assertEquals("ENGINE", g.report!!.major)
        assertEquals(f.copies.single().cells.filterIndexed { i, _ -> i != check.source.columns.indexOf("komponen") }, g.copies.single().cells.filterIndexed { i, _ -> i != check.source.columns.indexOf("komponen") })
        assertEquals(f, f.with("tidak ada", "x", check.source))
    }

    @Test
    fun barisBerisiRumusDitempelPerBagian() {
        val f = one(FindingKind.NOT_ENTERED, "DT-910")
        val parts = check.source.parts(f.copies.single(), 4)
        assertEquals(listOf("D4", "L4", "O4", "X4"), parts.map { it.cell })
        assertEquals("DT-910\t\t26/12/2026\t\t9:40\t", parts[0].text)
        assertEquals("B0", parts[1].text)
        assertEquals("KM 24\tOli hydraulic bocor\tHYDRAULIC SYSTEM\tOli hydraulic bocor", parts[2].text)
        assertEquals(listOf("MAN POWER"), parts[3].columns)
    }

    @Test
    fun selTujuanBergeserSesudahDisalin() {
        val a = one(FindingKind.NOT_ENTERED, "DT-910")
        val b = one(FindingKind.NOT_ENTERED, "DT-911")
        val old = one(FindingKind.NOT_READY)
        val now = check.setup.readAt + 30_000
        var copies = SheetCopies()
        assertEquals("D14", copies.cell(a, check))
        assertEquals("D12", copies.cell(old, check))
        copies = copies.with(listOf(a), check, now)
        assertEquals("D14", copies.shown(a, check))
        assertEquals("D15", copies.cell(b, check))
        // Menimpa baris lama tidak menggeser baris kosongnya.
        copies = copies.with(listOf(old), check, now)
        assertEquals("D15", copies.cell(b, check))
        copies = copies.with(listOf(b), check, now)
        assertEquals("D15", copies.marks[b.id]!!.cell)
        assertEquals("D16", copies.cell(one(FindingKind.NOT_CARRIED), check))
        // Sheetnya sudah terbaca lagi sesudah ditempel: yang dihitung baris terakhir yang sebenarnya.
        val later = check.copy(setup = check.setup.copy(bridgeReadAt = now + 120_000), source = check.source.copy(last = 15))
        assertEquals("D16", copies.cell(one(FindingKind.NOT_CARRIED), later))
        assertEquals(copies.marks, SheetCopies.decode(copies.encode()).marks)
        assertTrue(copies.fresh(now + 4 * 3_600_000L).marks.isEmpty())
        assertTrue(SheetCopies.decode("rusak").marks.isEmpty())
        // Dua sekaligus: berurutan di bawahnya.
        assertEquals(listOf("D14", "D15"), SheetCopies().with(listOf(b, a), check, now).marks.values.map { it.cell })
        assertNull(SheetCopies().cell(a, check.copy(source = check.source.copy(last = 0))))
    }

    @Test
    fun beberapaBarisSekaligus() {
        val batch = SheetCopies.batches(check, SheetCopies()).single()
        // DT-904 mungkin BD yang sama dengan baris lain, jadi tidak ikut; urut menurut jam mulainya.
        assertEquals(listOf("DT-911", "DT-910"), batch.map { it.unit })
        assertEquals(2, SheetCopies.text(batch).lines().size)
        assertTrue(SheetCopies.text(batch).lines().all { it.split('\t').size == 21 })
        assertTrue(SheetCopies.batches(check, SheetCopies().with(listOf(batch[0]), check, 1)).isEmpty())
        val empty = check.copy(findings = check.findings.map { if (it.unit == "DT-910") it.with("komponen", "", check.source) else it })
        assertTrue(SheetCopies.batches(empty, SheetCopies()).isEmpty())
    }

    @Test
    fun alamatSelnya() {
        assertEquals("https://docs.google.com/spreadsheets/d/${check.source.id}/edit#gid=77&range=D6", check.source.copy(gid = 77).link("D6"))
        assertEquals("https://docs.google.com/spreadsheets/d/${check.source.id}/edit", check.source.copy(gid = null).link("D6"))
        assertNull(check.source.copy(id = "").link())
        assertEquals(listOf("A", "Z", "AA", "AZ", "BA"), listOf(0, 25, 26, 51, 52).map(SheetSource::letterAt))
        for (i in listOf(0, 3, 25, 26, 700, 702)) assertEquals(i, SheetSource.numberOf(SheetSource.letterAt(i)))
    }

    @Test
    fun jawabannyaSesuaiJenisTemuan() {
        val other = one(FindingKind.NOT_ENTERED, "DT-904")
        assertEquals(listOf("Sama dengan baris 7", "Tidak perlu"), other.answers.map { it.second })
        assertEquals(listOf("Tidak perlu diinput"), one(FindingKind.NOT_ENTERED, "DT-910").answers.map { it.second })
        val same = Json.parse(SheetProtocol.answer(other, SheetAnswer.SAME)) as Map<*, *>
        assertEquals("sama", same["jawab"])
        assertEquals(other.report!!.no, same["no"])
        assertEquals(other.maybe!!.key, same["kunci"])
        assertNull(same["ikut"])
        assertEquals("sama|${other.report!!.no}|${other.maybe!!.key}", other.undoId(SheetAnswer.SAME))
        assertEquals(other.id, other.undoId(SheetAnswer.DISMISS))
        val wrong = one(FindingKind.WRONG_READY)
        assertEquals(SheetAnswer.FOLLOW, wrong.answers.single().first)
        assertNull(wrong.undoId(SheetAnswer.FOLLOW))
        assertEquals(true, (Json.parse(SheetProtocol.answer(wrong, SheetAnswer.SAME_FOLLOW)) as Map<*, *>)["ikut"])
        assertEquals(listOf("RFU jam 10.15"), SheetProtocol.changed(file("jawab-ikut")).take(1))
        for (k in FindingKind.entries) assertTrue(k.name, wrong.copy(kind = k).answers.isNotEmpty())
    }

    @Test
    fun belumDisambungkan() {
        val none = SheetCheck.parse(file("cek-kosong"))!!
        assertEquals("", none.setup.id)
        assertTrue(none.findings.isEmpty())
        assertEquals(0L, none.setup.readAt)
        val waiting = SheetCheck.parse(file("cek-belum-tersambung"))!!
        assertTrue(waiting.setup.id.isNotEmpty())
        assertEquals(0L, waiting.setup.readAt)
        assertNull(SheetCheck.parse("<html>masuk Wi-Fi</html>"))
        assertNull(SheetCheck.parse("{\"galat\":\"Sesi habis\"}"))
        // Jenis temuan yang belum dikenal versi ini dilewati.
        assertEquals(0, SheetCheck.parse(file("cek").replace("\"k\": \"", "\"k\": \"baru-"))!!.findings.size)
    }

    @Test
    fun galatServerDijelaskan() {
        assertEquals(SendTrouble.EXPIRED, (SheetProtocol.read(401, "{\"galat\":\"Sesi habis. Masuk lagi\"}", SheetCheck::parse) as SheetReply.Failed).trouble)
        assertEquals(SendTrouble.NOT_READY, (SheetProtocol.read(404, "{\"galat\":\"Alamat tidak dikenal\"}", SheetCheck::parse) as SheetReply.Failed).trouble)
        assertEquals(SheetReply.Failed(SendTrouble.REJECTED, "Laporannya tidak ada lagi"), SheetProtocol.read(404, "{\"galat\":\"Laporannya tidak ada lagi\"}", SheetCheck::parse))
        assertEquals(SendTrouble.NOT_SERVER, (SheetProtocol.read(404, "<html>", SheetCheck::parse) as SheetReply.Failed).trouble)
        assertEquals(SendTrouble.NOT_SERVER, (SheetProtocol.read(200, "<html>", SheetCheck::parse) as SheetReply.Failed).trouble)
        assertEquals(SheetReply.Failed(SendTrouble.REJECTED, "Link Google Sheet tidak dikenal"), SheetProtocol.read(400, "{\"galat\":\"Link Google Sheet tidak dikenal\"}", SheetCheck::parseSetup))
        assertEquals(SendTrouble.SERVER, (SheetProtocol.read(500, "", SheetCheck::parse) as SheetReply.Failed).trouble)
    }

    @Test
    fun tokenDanJumlahDariJawabanKiriman() {
        val token = SheetProtocol.readToken(200, file("kirim-token"))!!
        assertTrue(token.value.length > 20 && token.expiresAt > 0 && token.sheet)
        // Server lama tidak menyebut "sheet", tetapi token lamanya tetap sudah digantikan yang ini.
        assertEquals(SheetProtocol.Token("abcabcabcabcabcabcabc", 1, false), SheetProtocol.readToken(200, "{\"token\":\"abcabcabcabcabcabcabc\",\"habis\":1}"))
        assertNull(SheetProtocol.readToken(401, "{\"galat\":\"Sesi habis\"}"))
        val reply = InboxProtocol.readInbox(200, file("kotak")) as InboxReply.Ok
        val pulse = reply.sheet!!
        assertEquals(3, pulse.counts!![FindingKind.NOT_ENTERED])
        assertEquals("DESEMBER", pulse.tab)
        assertEquals(1, pulse.wrong.size)
        assertTrue(pulse.version > 0)
        assertEquals(check.findings.size, pulse.total)
        assertNull((InboxProtocol.readInbox(200, "{\"diterima\":0}") as InboxReply.Ok).sheet)
        assertEquals(pulse.counts, SheetPulse.of(check).counts)
    }

    @Test
    fun sambunganMengingatIzinSheet() {
        val link = SendLink("https://server.contoh.dev", "t", 1, "BC01", "Uji", 1, 1, sheet = true, sheetAsked = true)
        assertEquals(link, SendLink.decode(link.encode()))
        // Sambungan dari versi lama: belum boleh, sampai pengguna masuk sekali lagi.
        val old = SendLink.decode(link.encode().replace(Regex(",\"sheet(Asked)?\":(true|false)"), ""))!!
        assertFalse(old.sheet || old.sheetAsked)
    }

    @Test
    fun satuBarisUntukBeranda() {
        val now = 10_000_000L
        fun line(counts: Map<FindingKind, Int>?, readAt: Long = now - 60_000, error: String = "") = SheetLine.of(counts, "DESEMBER", readAt, error, now) { "03.47" }
        assertEquals(SheetLine("Sheet sudah cocok", "Tab DESEMBER terbaca 03.47.", SheetLine.Tone.GOOD), line(emptyMap()))
        assertEquals("Cek laporan: 3 belum diinput", line(mapOf(FindingKind.NOT_ENTERED to 3))!!.title)
        val all = line(check.counts())!!
        assertEquals("Cek laporan: 1 salah Ready, 1 Ready belum di-RFU-kan, dan 9 lagi" to SheetLine.Tone.BAD, all.title to all.tone)
        assertEquals("Cek laporan: 2 lainnya", line(mapOf(FindingKind.DOUBLE to 1, FindingKind.DATE to 1))!!.title)
        assertEquals("Sheet belum terbaca lagi", line(emptyMap(), readAt = now - 40 * 60_000)!!.title)
        assertEquals("Tab JANUARI belum ada. Terakhir 03.47.", line(emptyMap(), error = "Tab JANUARI belum ada")!!.text)
        assertNull(line(emptyMap(), readAt = 0))
        assertNull(line(null))
    }

    @Test
    fun setelanLinkDanTab() {
        assertEquals("{\"link\":\"https://contoh\",\"mode\":\"bulan\"}", SheetProtocol.setup(" https://contoh ", true, "DESEMBER"))
        assertEquals("{\"link\":\"https://contoh\",\"mode\":\"tetap\",\"tab\":\"LOG UJI\"}", SheetProtocol.setup("https://contoh", false, " LOG UJI "))
        assertEquals("/api/bc/sheet/pelajaran?orang=5", SheetProtocol.lessons(null, 5))
        assertEquals("/api/bc/sheet/pelajaran?orang=0&sesudah=12.3", SheetProtocol.lessons("12.3", 0))
        val setup = SheetCheck.parseSetup(Json.write((Json.parse(file("cek")) as Map<*, *>)["atur"]))!!
        assertEquals(check.setup, setup)
        assertNull(SheetCheck.parseSetup("{\"ok\":true}"))
    }

    // ------------------------------------------------------------------ belajar

    private val lessons = SheetLessons.parse(file("pelajaran"))!!
    private val base = BdKnowledge.parse(javaClass.getResourceAsStream("/pengetahuan-uji.json")!!.use { it.readBytes().toString(Charsets.UTF_8) })

    @Test
    fun barisSheetDigabungKePengetahuan() {
        assertFalse(lessons.more)
        assertEquals(10, lessons.rows.size)
        assertEquals("Lampu \"depan\" mati", lessons.rows.first { it.unit == "DT-909" }.problem)
        val log = SheetLog().plus(lessons)
        val k = log.improve(base)!!
        assertEquals(6647, k.units["DT-908"]!!.hm)
        assertTrue("CE 3" in k.units["DT-908"]!!.places)
        // Unit yang hanya ada di daftar unit, belum ada barisnya.
        assertNotNull(k.units["DT-920"])
        assertTrue(k.cases.any { it.problem == "Transmisi rusak" && it.major == "TRANSMISSION SYSTEM" })
        // Dua baris kembar dihitung dua kali, bukan dua kasus.
        assertEquals(1, k.cases.count { it.problem == "Oli bocor" && it.unit == "DT-906" })
        assertEquals(listOf("Andi Uji", "Budi Uji", "Citra Uji"), k.people.map { it.name })
        assertEquals(2, k.mechanics)
        assertTrue(k.majors.isEmpty() || "KOMPONEN BARU UJI" in k.majors)
        assertEquals("26/12/2026", k.until)
        // Yang diimpor tidak hilang.
        base.units.keys.forEach { assertTrue(it, it in k.units) }
        assertTrue(k.cases.containsAll(base.cases))
        assertEquals(base.rules.size, k.rules.size)
    }

    @Test
    fun tanpaBerkasPengetahuanTetapBelajar() {
        val k = SheetLog().plus(lessons).improve(null)!!
        assertEquals(20, k.units.size)
        assertTrue(k.checkUnit("DT-908").known)
        assertEquals("Workshop", k.place("workshop")!!.name)
        assertNull(SheetLog().improve(null))
        assertEquals(base, SheetLog().improve(base))
    }

    @Test
    fun barisYangDiubahMenggantikanYangLama() {
        val log = SheetLog().plus(lessons)
        val row = lessons.rows.first { it.unit == "DT-908" }
        fun page(rows: List<SheetLogRow>, last: Map<String, Int>) = SheetLessons("9.9", false, rows, last, null, null, 0, emptyList(), emptyList())
        val fixed = log.plus(page(listOf(row.copy(major = "ENGINE")), mapOf("DESEMBER" to 13)))
        assertEquals(10, fixed.rows.size)
        assertEquals("ENGINE", fixed.rows.first { it.unit == "DT-908" }.major)
        assertEquals("9.9", fixed.next)
        // Karyawan dan unit yang tidak ikut dikirim tetap yang lama.
        assertEquals(3, fixed.people.size)
        assertEquals(20, fixed.units.size)
        // Dua baris terakhir dihapus dari sheet.
        assertEquals(8, log.plus(page(emptyList(), mapOf("DESEMBER" to 11))).rows.size)
        // Tab lain tidak ikut terpotong.
        assertEquals(10, log.plus(page(emptyList(), mapOf("NOVEMBER" to 5))).rows.size)
    }

    @Test
    fun tanggalYangSudahAdaTidakDihitungDuaKali() {
        val log = SheetLog().plus(lessons)
        val text = javaClass.getResourceAsStream("/pengetahuan-uji.json")!!.use { it.readBytes().toString(Charsets.UTF_8) }
        val root = (Json.parse(text) as Map<*, *>).toMutableMap()
        root["days"] = listOf("25/12/2026", "26/12/2026")
        root["mpTs"] = 1_998_116_420_000.0
        val k = log.improve(BdKnowledge.parse(Json.write(root)))!!
        assertEquals(base.cases.size, k.cases.size)
        // Daftar karyawan di berkasnya lebih baru daripada yang dari sheet.
        assertEquals(base.people.size, k.people.size)
    }

    @Test
    fun tersimpanUtuh() {
        val log = SheetLog().plus(lessons)
        val again = SheetLog.decode(log.encode())!!
        assertEquals(log.rows, again.rows)
        assertEquals(log.people.map { it.toString() }, again.people.map { it.toString() })
        assertEquals(log.units, again.units)
        assertEquals(log.next, again.next)
        assertEquals(log.peopleAt, again.peopleAt)
        assertEquals(log.majors, again.majors)
        assertNull(SheetLog.decode("rusak"))
        assertEquals(listOf(6647, 6647, 6443, null, null), listOf("6.647", "6647", "6.443,6", "", "-").map(SheetLog::hourMeter))
    }

    @Test
    fun statusnyaDikenalAplikasi() {
        check.findings.forEach { f -> assertNotNull(f.status, BdStatus.entries.firstOrNull { it.name == f.status }) }
    }

    // ------------------------------------------------------------------ pesan yang terbukti laporan

    private val zone = java.time.ZoneId.of("Asia/Makassar")
    private fun at(hour: Int, minute: Int, day: Int = 26) = java.time.LocalDate.of(2026, 12, day).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    private fun row(unit: String, start: String, stop: String, problem: String, action: String = "", code: String = "B0", date: String = "26/12/2026") =
        SheetLogRow("x/DESEMBER", (unit + start).hashCode(), date, unit, "", start, stop, code, "", problem, "", action, "")

    private fun message(text: String, at: Long, unit: String? = null, options: List<String> = emptyList(), status: BdStatus = BdStatus.BELUM_TERTULIS, asked: Boolean = true) =
        SheetProof.Message(1, text, at, listOfNotNull(unit), options, status, asked)

    private fun proof(m: SheetProof.Message, vararg rows: SheetLogRow) = SheetProof.find(rows.toList(), listOf(m), mapOf("bocor" to "leak", "rembes" to "leak"), zone).singleOrNull()

    @Test
    fun pesanYangTerbuktiDariSheet() {
        val row = row("DT-901", "9:35", "11:20", "Hose radiator leak", "Replace hose radiator")
        assertEquals(BdIntent.BD, proof(message("DT 901 radiator bocor", at(9, 40), "DT-901", asked = false), row)!!.kind)
        // Statusnya sudah tertulis: jenisnya tidak diubah.
        assertNull(proof(message("DT 901 BD radiator bocor", at(9, 40), "DT-901", status = BdStatus.BD), row)!!.kind)
        // Ready cukup dari jam selesainya.
        assertEquals(BdIntent.RFU, proof(message("DT 901 sudah bisa jalan", at(11, 25), "DT-901", asked = false), row)!!.kind)
        // Greasing mengikuti CODE-nya.
        assertEquals(BdIntent.GREAS, proof(message("DT 901 greasing", at(9, 36), "DT-901"), row("DT-901", "9:35", "9:55", "Greasing", code = "B13"))!!.kind)
        // Lewat tengah malam tanggalnya tetap tanggal shift.
        assertNotNull(proof(message("DT 901 lampu depan mati", at(1, 10, 27), "DT-901"), row("DT-901", "1:05", "", "Lampu depan mati")))
        // Menjelang ganti shift: baris shift DAY jam 6.34 terjadi pagi tanggal itu, baris shift NIGHT pagi berikutnya. Shiftnya tidak ikut, jadi dua-duanya diterima.
        val early = row("EX-901", "6:34", "6:44", "General Greasing", code = "B13")
        assertEquals(BdIntent.GREAS, proof(message("EX 901 greasing", at(6, 36), "EX-901"), early)!!.kind)
        assertEquals(BdIntent.RFU, proof(message("EX 901 sudah bisa jalan", at(6, 46), "EX-901", asked = false), early)!!.kind)
        assertEquals(BdIntent.GREAS, proof(message("EX 901 greasing", at(6, 36, 27), "EX-901"), early)!!.kind)
        assertNull(proof(message("EX 901 greasing", at(12, 0), "EX-901"), early))
    }

    @Test
    fun yangTidakTerbuktiDibiarkan() {
        val row = row("DT-901", "9:35", "11:20", "Hose radiator leak")
        fun none(m: SheetProof.Message, vararg r: SheetLogRow) = assertNull(m.text, proof(m, *r.ifEmpty { arrayOf(row) }))
        none(message("DT 902 radiator bocor", at(9, 40), "DT-902"))
        none(message("DT 901 radiator bocor", at(14, 0), "DT-901"))
        none(message("DT 901 muatan sudah penuh", at(9, 40), "DT-901", asked = false))
        none(message("DT 901 radiator bocor?", at(9, 40), "DT-901"))
        none(message("tolong cek radiator DT 901", at(9, 40), "DT-901"))
        none(message("DT 901 ready", at(9, 40), "DT-901"))
        // Lanjutan BD kemarin mulai 7:00: bukan bukti untuk pesan jam 7.
        none(message("DT 901 radiator bocor", at(7, 3), "DT-901"), row("DT-901", "7:00", "7:00", "Hose radiator leak"))
        assertTrue(SheetProof.find(emptyList(), listOf(message("x", 1)), emptyMap(), zone).isEmpty())
    }

    @Test
    fun unitYangDitanyakanDijawabSheet() {
        val a = row("DT-901", "9:35", "", "Tyre pos 8 leak")
        val b = row("EX-901", "9:40", "", "Bucket crack")
        val m = message("901 ban bocor pos 8", at(9, 38), options = listOf("EX-901", "DT-901"))
        assertEquals("DT-901", SheetProof.find(listOf(a, b), listOf(m), mapOf("bocor" to "leak", "ban" to "tyre"), zone).single().unit)
        // Dua-duanya cocok: tetap ditanyakan.
        val c = row("EX-901", "9:40", "", "Tyre leak")
        assertTrue(SheetProof.find(listOf(a, c), listOf(m), mapOf("bocor" to "leak", "ban" to "tyre"), zone).isEmpty())
    }
}
