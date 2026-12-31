package com.messagevault.app.data.net

import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.send.InboxReply
import com.messagevault.app.core.send.Outgoing
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.send.SignInReply
import com.messagevault.app.core.sheet.EarlyEnd
import com.messagevault.app.core.sheet.EarlyForm
import com.messagevault.app.core.sheet.EarlyReply
import com.messagevault.app.core.sheet.EarlyWait
import com.messagevault.app.core.sheet.FindingKind
import com.messagevault.app.core.sheet.Proof
import com.messagevault.app.core.sheet.SheetAnswer
import com.messagevault.app.core.sheet.SheetDayAnswer
import com.messagevault.app.core.sheet.SheetField
import com.messagevault.app.core.sheet.SheetProtocol
import com.messagevault.app.core.sheet.SheetReply
import com.messagevault.app.core.sheet.UnitStatus
import com.messagevault.app.send.KotakTiruan
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sambungan sungguhan ke server tiruan di komputer ini. Semua datanya fiktif. */
class BaseControlClientTest {
    private val server = KotakTiruan()
    private val base = server.alamat
    private val client = BaseControlClient("MessageVault 2.3.0")
    private val report = Outgoing.Report("mv-a", 1_798_160_400_000, "Tono Uji", "Grup BD Contoh", "DT 901 BD rem blong — “segera”", null, true, BdStatus.BD, listOf("DT-901"), listOf("unit DT-901"))

    @After
    fun tearDown() = server.close()

    private fun trouble(status: Int, body: String): SendTrouble {
        server.paksa = { status to body }
        return (runBlocking { client.send(base, "token", listOf(report)) } as InboxReply.Failed).trouble
    }

    @Test
    fun masukLaluKirimLaluKeluar() = runBlocking {
        val a = "a".repeat(32)
        val salah = client.signIn(base, "BC01", "bukan ini", a) { "" } as SignInReply.Refused
        assertEquals("ID karyawan, nomor HP, atau password salah.", salah.message)
        val ok = client.signIn(base, " BC01 ", KotakTiruan.SANDI, a) { "" } as SignInReply.Ok
        assertEquals("Base Control Uji" to "basecontrol", ok.name to ok.role)
        val login = server.permintaan.last { it.jalur == "/api/login" }
        assertEquals(mapOf("id" to "BC01", "password" to KotakTiruan.SANDI, "perangkat" to a), login.json)
        assertNull(login.token)

        assertEquals(1, (client.send(base, ok.token, listOf(report)) as InboxReply.Ok).accepted)
        val sent = server.permintaan.last()
        assertEquals("POST" to ok.token, sent.metode to sent.token)
        assertEquals("huruf khusus tetap utuh", "DT 901 BD rem blong — “segera”", sent.pesan.single()["teks"])
        assertTrue("cookie" !in sent.kepala)
        assertEquals("kiriman ulang aman", 1, (client.send(base, ok.token, listOf(report)) as InboxReply.Ok).known)

        client.signOut(base, ok.token)
        assertEquals(SendTrouble.EXPIRED, (client.send(base, ok.token, listOf(report)) as InboxReply.Failed).trouble)
    }

    @Test
    fun jawabanBukanDariServerBaseControl() {
        assertEquals(SendTrouble.EXPIRED, trouble(401, """{"galat":"Sesi habis"}"""))
        assertEquals(SendTrouble.FORBIDDEN, trouble(403, """{"galat":"x"}"""))
        assertEquals(SendTrouble.NOT_READY, trouble(404, """{"galat":"Tidak ada"}"""))
        assertEquals(SendTrouble.SERVER, trouble(500, "aduh"))
        assertEquals(SendTrouble.NOT_SERVER, trouble(200, "<html></html>"))
        assertEquals("terlalu besar", SendTrouble.NOT_SERVER, trouble(200, "x".repeat(1_100 * 1024)))
        // Pengalihan tidak diikuti: laporan tidak pernah sampai ke alamat lain.
        val before = server.permintaan.size
        assertEquals(SendTrouble.NOT_SERVER, trouble(302, ""))
        assertEquals(before + 1, server.permintaan.size)
    }

    @Test
    fun tanpaServerMenungguInternet() = runBlocking {
        server.close()
        assertEquals(SendTrouble.OFFLINE, (client.send(base, "t", emptyList()) as InboxReply.Failed).trouble)
        assertTrue("tidak bisa dihubungi" in (client.signIn(base, "BC01", "x", "a") { "" } as SignInReply.Refused).message)
        client.signOut(base, "t")
    }

    @Test
    fun tanpaHttpsTidakAdaYangDikirim() = runBlocking {
        assertEquals(SendTrouble.INSECURE, (client.send("http://server.contoh.dev", "t", listOf(report)) as InboxReply.Failed).trouble)
        assertTrue(server.permintaan.isEmpty())
    }

    // ------------------------------------------------------------------ Cek sheet

    private suspend fun masuk() = client.signIn(base, "BC01", KotakTiruan.SANDI, "a".repeat(32)) { "" } as SignInReply.Ok

    @Test
    fun masukSekaliMembukaCekSheet() = runBlocking {
        val ok = masuk()
        assertTrue(ok.sheet)
        // Token yang disimpan bukan sesi biasa, dan token kirim yang pertama sudah digantikan.
        assertEquals("sesi-1", server.permintaan.last().token)
        val check = (client.check(base, ok.token) as SheetReply.Ok).value.check
        val asked = server.permintaan.last()
        assertEquals("GET" to "", asked.metode to asked.isi)
        assertEquals(FindingKind.WRONG_READY, check.findings.first().kind)
        val sent = (client.send(base, ok.token, listOf(report)) as InboxReply.Ok).sheet!!
        assertEquals(check.counts(), sent.counts)

        val wrong = check.findings.first()
        assertEquals(listOf("RFU jam 10.15"), (client.answer(base, ok.token, SheetProtocol.answer(wrong, SheetAnswer.FOLLOW)) as SheetReply.Ok).value)
        assertTrue((client.check(base, ok.token) as SheetReply.Ok).value.check.findings.none { it.id == wrong.id })
        // Dijawab dua kali: temuannya sudah tidak ada, dan alasannya sampai ke pengguna.
        assertEquals(SheetReply.Failed(SendTrouble.REJECTED, "Barisnya di sheet sudah berubah. Muat ulang halamannya"), client.answer(base, ok.token, SheetProtocol.answer(wrong, SheetAnswer.FOLLOW)))

        val saved = (client.setup(base, ok.token, SheetProtocol.setup("https://docs.google.com/spreadsheets/d/abc/edit", false, "LOG UJI")) as SheetReply.Ok).value
        assertEquals(false to "LOG UJI", saved.byMonth to saved.tab)
        assertEquals("Link Google Sheet tidak dikenal", (client.setup(base, ok.token, SheetProtocol.setup("https://contoh.com", true, "")) as SheetReply.Failed).detail)
        assertTrue(client.readAgain(base, ok.token) is SheetReply.Ok && client.pick(base, ok.token, SheetProtocol.pick("WA-1", "komponen", "ENGINE")) is SheetReply.Ok)

        val page = (client.lessons(base, ok.token, null, 0) as SheetReply.Ok).value
        assertEquals(10, page.rows.size)
        assertEquals(0, (client.lessons(base, ok.token, page.next, page.peopleAt) as SheetReply.Ok).value.rows.size)
        assertEquals("/api/bc/sheet/pelajaran?orang=${page.peopleAt}&sesudah=${page.next}", server.permintaan.last().jalur)
    }

    /** Website yang sudah punya Pantauan: Temuan awal, chat asli, dan keputusan yang bisa diurungkan. */
    @Test
    fun pantauanDanTemuanAwal() = runBlocking {
        server.adaPantau = true
        val ok = masuk()
        suspend fun check() = (client.check(base, ok.token) as SheetReply.Ok).value.check
        val first = check()
        assertEquals("GET" to "/api/bc/pantau?hp=1", server.permintaan.last().let { it.metode to it.jalur })
        assertEquals(listOf("DT-911", "DT-913"), first.early.map { it.unit })
        assertEquals(2, (client.send(base, ok.token, listOf(report)) as InboxReply.Ok).sheet!!.early)

        // Belum bisa diinput: masuk Temuan awal, keluar dari "Belum diinput", dan bisa diurungkan.
        val missing = first.findings.first { it.unit == "DT-910" }
        assertTrue(client.answer(base, ok.token, SheetProtocol.answer(missing, SheetAnswer.EARLY, "Tunggu info GL", EarlyForm(EarlyWait.GL, "Dodi Uji"))) is SheetReply.Ok)
        val second = check()
        assertTrue(second.findings.none { it.unit == "DT-910" })
        assertEquals(EarlyWait.GL to "Dodi Uji", second.early.first { it.unit == "DT-910" }.let { it.wait to it.asked })
        assertTrue(client.undoDecision(base, ok.token, second.watch!!.lastDecision("DT-910")!!.id) is SheetReply.Ok)
        assertTrue(check().let { c -> c.findings.any { it.unit == "DT-910" } && c.early.none { it.unit == "DT-910" } })

        // Dijadikan BD; bila unitnya masih punya BD yang sejalan, ditanyakan dulu.
        val waiting = first.early.first { it.unit == "DT-913" }
        server.kembar = "WA-7"
        val same = (client.early(base, ok.token, SheetProtocol.end(waiting.no, EarlyEnd.BD)) as SheetReply.Ok).value as EarlyReply.Same
        assertEquals("WA-7", same.no)
        assertTrue(same.question, "Kejadian yang sama?" in same.question)
        assertEquals(EarlyReply.Done("Jadi BD mulai 27/12 jam 9.55"), (client.early(base, ok.token, SheetProtocol.end(waiting.no, EarlyEnd.BD, force = true)) as SheetReply.Ok).value)
        assertEquals(listOf("DT-911"), check().early.map { it.unit })

        assertTrue(client.writeEarly(base, ok.token, SheetProtocol.write("DT-920", "Asap hitam", "KM 9", "10:30", EarlyForm(EarlyWait.INFO))) is SheetReply.Ok)
        assertEquals("Unit DT-20 tidak ada di master", (client.writeEarly(base, ok.token, SheetProtocol.write("DT-20", "Asap", "", "", EarlyForm())) as SheetReply.Failed).detail)
        assertTrue(check().early.any { it.unit == "DT-920" })

        val chat = (client.chat(base, ok.token, "DT-901", "WA-20261226-HP-01") as SheetReply.Ok).value
        assertEquals("/api/bc/chat?unit=DT-901&no=WA-20261226-HP-01", server.permintaan.last().jalur)
        assertEquals(listOf("Grup Driver Uji", "Grup Workshop Uji"), chat.map { it.group })
    }

    /** Website 30 Desember: RFU per tanggal dengan pesannya, semua laporan, pencarian, dan pesan yang belum pasti dijawab dari HP. */
    @Test
    fun pantauanPerTanggal() = runBlocking {
        server.adaPerTanggal = true
        val ok = masuk()
        suspend fun check() = (client.check(base, ok.token) as SheetReply.Ok).value.check
        val first = check()
        assertEquals("27/12/2026", first.newest)
        assertEquals(2, first.watch!!.fresh!!.toCheck)
        assertEquals(listOf("27/12/2026", "26/12/2026"), first.days().map { it.first })

        // Baris RFU dengan pesan yang mengatakannya; keputusannya tersimpan di website.
        val day = (client.ready(base, ok.token, null) as SheetReply.Ok).value
        assertEquals("/api/bc/rfu", server.permintaan.last().jalur)
        assertEquals(listOf("DT-908"), day.waitingUnits.map { it.first })
        val row = day.rows.first { it.unit == "DT-919" }
        assertEquals(Proof.OFF, row.proof)
        assertEquals("DT 919 ready", row.quotes.single().text)
        assertTrue(client.answer(base, ok.token, SheetProtocol.decideReady(row.id, row.unit, row.report, 1)) is SheetReply.Ok)
        assertEquals(1, (client.ready(base, ok.token, "27/12/2026") as SheetReply.Ok).value.rows.first { it.unit == "DT-919" }.decided)
        assertEquals("/api/bc/rfu?tanggal=27%2F12%2F2026", server.permintaan.last().jalur)

        assertEquals(9, (client.reports(base, ok.token, null) as SheetReply.Ok).value.reports.size)
        assertEquals(listOf("DT-902"), (client.search(base, ok.token, "dt 902") as SheetReply.Ok).value.units)
        assertEquals("/api/bc/cari?q=dt+902", server.permintaan.last().jalur)

        // "EX 914 ban bocor": dijawab DT-914, lalu pesannya tidak ditanyakan lagi.
        val asked = (client.asked(base, ok.token) as SheetReply.Ok).value
        assertEquals(listOf("DT-903", "EX-914"), asked.map { it.unit })
        val question = asked[1].questions.single()
        assertEquals(listOf("DT-914", "EX-914"), question.choices.map { it.label })
        assertTrue(client.reply(base, ok.token, SheetProtocol.reply(asked[1], question, question.choices[0].answer)) is SheetReply.Ok)
        assertEquals(mapOf("unit" to listOf("DT-914")), server.permintaan.last().json["j"])
        assertEquals(1, check().watch!!.fresh!!.toCheck)

        // Pesan "ready" yang ternyata cuma obrolan: dikeluarkan, dan bisa dimasukkan lagi.
        val chat = day.waitingUnits.single().second.single().quote
        assertTrue(client.reply(base, ok.token, SheetProtocol.drop(chat.id)) is SheetReply.Ok)
        assertEquals(0, (client.ready(base, ok.token, null) as SheetReply.Ok).value.waitingUnits.size)
        val dropped = (client.reports(base, ok.token, null) as SheetReply.Ok).value.dropped.single()
        assertEquals(chat.id to listOf("DT-908"), dropped.id to dropped.units)
        assertTrue(client.reply(base, ok.token, SheetProtocol.again(dropped.id, dropped.version)) is SheetReply.Ok)
        assertEquals(1, (client.ready(base, ok.token, null) as SheetReply.Ok).value.waitingUnits.size)
    }

    /** Website 31 Desember: keadaan semua unit ikut di jawabannya, dan "BD lagi" menjadikan pesan sesudah RFU-nya kejadian baru. */
    @Test
    fun keadaanSemuaUnit() = runBlocking {
        server.adaUnit = true
        val ok = masuk()
        val check = (client.check(base, ok.token) as SheetReply.Ok).value.check
        val board = check.units!!.with((client.asked(base, ok.token) as SheetReply.Ok).value)
        assertEquals(UnitStatus.READY to true, board.of("DT-925")!!.let { it.status to it.has(FindingKind.WRONG_READY) })
        assertEquals(1, board.of("DT-926")!!.asked.size)
        val again = check.findings.first { it.unit == "DT-925" }
        assertTrue(client.answer(base, ok.token, SheetProtocol.answer(again, SheetAnswer.AGAIN)) is SheetReply.Ok)
        assertEquals("lagi", server.permintaan.last().json["jawab"])
        val after = (client.check(base, ok.token) as SheetReply.Ok).value.check
        assertEquals(UnitStatus.BD to true, after.units!!.of("DT-925")!!.let { it.status to it.fromGroup })
        assertEquals("barisnya siap disalin", FindingKind.NOT_ENTERED, after.findings.first { it.unit == "DT-925" }.kind)
        // Bisa diurungkan, dan sesudah semuanya diketik di sheet keadaannya mengikuti sheet.
        assertTrue(client.undoDecision(base, ok.token, after.watch!!.lastDecision("DT-925")!!.id) is SheetReply.Ok)
        assertEquals(UnitStatus.READY, (client.check(base, ok.token) as SheetReply.Ok).value.check.units!!.of("DT-925")!!.status)
        server.sudahDiketik = true
        val typed = (client.check(base, ok.token) as SheetReply.Ok).value.check.units!!
        assertEquals(listOf(UnitStatus.CONTINUE, UnitStatus.READY, UnitStatus.READY), listOf("DT-920", "DT-921", "DT-933").map { typed.of(it)!!.status })
    }

    /** MessageVault baru dengan website yang belum diperbarui: hasil Cek sheet-nya dipakai, dan tokennya tidak dianggap habis. */
    @Test
    fun websiteSebelumPantauanTetapJalan() = runBlocking {
        val ok = masuk()
        val check = (client.check(base, ok.token) as SheetReply.Ok).value.check
        assertEquals(listOf("/api/bc/pantau?hp=1", "/api/bc/sheet/cek"), server.permintaan.takeLast(2).map { it.jalur })
        assertNull(check.watch)
        assertEquals(11, check.findings.size)
        assertEquals(SheetReply.Failed(SendTrouble.NOT_READY), client.chat(base, ok.token, "DT-901", null))
        assertEquals(SheetReply.Failed(SendTrouble.NOT_READY), client.ready(base, ok.token, null))
        assertEquals(SheetReply.Failed(SendTrouble.NOT_READY), client.asked(base, ok.token))
        // Sesi yang benar-benar habis tetap diketahui, bukan disangka website lama.
        server.token.clear()
        assertEquals(SheetReply.Failed(SendTrouble.EXPIRED), client.check(base, ok.token))
    }

    /** Menu Laporan: isi sheet untuk tanggal terbaru, dan jawaban pendek selama tidak ada yang berubah. */
    @Test
    fun isiSheetUntukTanggalTerbaru() = runBlocking {
        val ok = masuk()
        val first = ((client.day(base, ok.token, null, null) as SheetReply.Ok).value as SheetDayAnswer.Full).day
        assertEquals("GET" to "/api/bc/sheet/laporan?v=", server.permintaan.last().let { it.metode to it.jalur })
        assertEquals("27/12/2026" to listOf(14, 15, 16, 17, 18, 20, 21), first.date to first.entries.map { it.row })
        assertTrue((client.day(base, ok.token, first.version, null) as SheetReply.Ok).value is SheetDayAnswer.Same)

        // Mengetik di sheet: isinya datang di permintaan berikutnya.
        server.tulis(16, "bd_stop" to "11:20", "status" to "RFU")
        val second = ((client.day(base, ok.token, first.version, null) as SheetReply.Ok).value as SheetDayAnswer.Full).day
        assertEquals("RFU", second.entries.first { it.row == 16 }.status)

        // Tanggal baru dibuat: yang tampil hanya baris bertanggal itu, termasuk yang BD DATE-nya lama.
        server.tulis(22, "tanggal" to "28/12/2026", "bd_date" to "25/12/2026", "unit" to "DT-902", "status" to "BD", "bd_start" to "7:00", "bd_stop" to "7:00")
        val third = ((client.day(base, ok.token, second.version, null) as SheetReply.Ok).value as SheetDayAnswer.Full).day
        assertEquals("28/12/2026" to listOf(22), third.date to third.entries.map { it.row })
        assertEquals("25/12/2026", third.entries.single()[SheetField.BD_DATE])
        assertTrue(third.entries.single().carried)
        assertEquals(listOf("28/12/2026" to 1, "27/12/2026" to 7), (client.days(base, ok.token) as SheetReply.Ok).value)
        val old = ((client.day(base, ok.token, null, "27/12/2026") as SheetReply.Ok).value as SheetDayAnswer.Full).day
        assertEquals("/api/bc/sheet/laporan?v=&tanggal=27/12/2026", server.permintaan.last().jalur)
        assertEquals(false to 7, old.isNewest to old.entries.size)

        server.adaLaporan = false
        assertEquals(SheetReply.Failed(SendTrouble.NOT_READY), client.day(base, ok.token, null, null))
        server.token.clear()
        assertEquals(SendTrouble.EXPIRED, (client.day(base, ok.token, null, null) as SheetReply.Failed).trouble)
    }

    @Test
    fun serverLamaTetapBisaDikirimi() = runBlocking {
        server.adaSheet = false
        val ok = masuk()
        assertEquals(false, ok.sheet)
        // Token kirimnya diganti juga di server lama; yang dipakai harus yang baru.
        assertEquals(1, (client.send(base, ok.token, listOf(report)) as InboxReply.Ok).accepted)
        assertNull((client.send(base, ok.token, emptyList()) as InboxReply.Ok).sheet)
        assertEquals(SheetReply.Failed(SendTrouble.NOT_READY), client.check(base, ok.token))
    }

    @Test
    fun tokenLamaBelumBolehMembukaCekSheet() = runBlocking {
        server.token += "kirim-lama"
        assertTrue(client.send(base, "kirim-lama", emptyList()) is InboxReply.Ok)
        assertEquals(SheetReply.Failed(SendTrouble.EXPIRED), client.check(base, "kirim-lama"))
    }
}
