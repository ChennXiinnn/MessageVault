package com.messagevault.app.core.send

import com.messagevault.app.core.Json
import com.messagevault.app.core.bd.BdStatus
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pengiriman ke kotak masuk Base Control: alamat, bentuk kiriman, jawaban server, dan apa yang perlu dikirim. Semua datanya fiktif. */
class SendTest {
    private val now = 1_798_160_400_000L
    private val link = SendLink("https://server.contoh.dev", "token-kirim", now + 7 * 86_400_000L, "BC01", "Base Control Uji", now, since = now - 12 * 3_600_000L)

    private fun item(
        id: Long, text: String = "DT 901 BD rem blong", state: SendItem.State = SendItem.State.READY, at: Long = now - 60_000L * (100 - id), copied: Boolean = false, original: String = text,
        sender: String = "Tono Uji", status: BdStatus = BdStatus.BD
    ) = SendItem(id, at, "Grup BD Contoh", sender, text, original, status, listOf("DT-901"), listOf("unit DT-901"), state, copied)

    private fun ok(accepted: Int = 0, refused: Map<String, String> = emptyMap(), taken: Set<String> = emptySet()) = InboxReply.Ok(accepted, 0, 0, 0, refused, taken, null)

    /** Mengirim semuanya, seperti server yang selalu menerima. */
    private fun sent(items: List<SendItem>, marks: Map<Long, SentMark> = emptyMap(), l: SendLink = link): Map<Long, SentMark> = SendPlan.of(items, marks, l, now).let { SendPlan.applied(marks, it, ok(it.size), now) }

    // ------------------------------------------------------------------ alamat

    @Test
    fun alamatYangDitempelDirapikan() {
        for (typed in listOf("https://server.contoh.dev", " server.contoh.dev ", "HTTPS://Server.Contoh.dev/", "http://server.contoh.dev", "https://server.contoh.dev/kantor/?a=1#b", "server.contoh.dev/kantor", "server .contoh. dev", "\u200Bserver.contoh.dev")) {
            assertEquals(typed, ServerAddress.Result.Ok("https://server.contoh.dev"), ServerAddress.parse(typed))
        }
        assertEquals("server.contoh.dev:8443", (ServerAddress.parse("https://server.contoh.dev:8443/x") as ServerAddress.Result.Ok).host)
    }

    @Test
    fun hanyaKomputerSendiriYangBolehTanpaHttps() {
        assertEquals(ServerAddress.Result.Ok("http://127.0.0.1:8787"), ServerAddress.parse("127.0.0.1:8787"))
        assertEquals(ServerAddress.Result.Ok("http://localhost:8787"), ServerAddress.parse("https://localhost:8787/kantor/"))
        assertTrue(ServerAddress.isLocal("http://127.0.0.1:8787"))
        assertFalse(ServerAddress.isLocal("https://server.contoh.dev"))
        assertFalse(ServerAddress.isLocal("http://127.0.0.1.contoh.dev"))
    }

    @Test
    fun alamatYangSalahDitolakDenganPenjelasan() {
        for (typed in listOf("", "   ", "server", "192.168.1.5:8787", "ftp://server.contoh.dev", "javascript:alert(1)", "orang@server.contoh.dev", "server.contoh.dev:99999", "https://", "-server.contoh.dev", "server..dev")) {
            assertTrue(typed, ServerAddress.parse(typed) is ServerAddress.Result.Bad)
        }
    }

    // ------------------------------------------------------------------ bentuk kiriman

    @Test
    fun kirimanSesuaiKontrak() {
        val body = InboxProtocol.inbox(
            "MessageVault 2.3.0",
            listOf(
                Outgoing.Report("mv-a", now, "Tono Uji", "Grup BD Contoh", "EX-950 BD\nradio \"mati\"", "Exa 950 BD\nradio \"mati\"", true, BdStatus.BD, listOf("EX-950"), listOf("unit EX-950", "x".repeat(300))),
                Outgoing.Report("mv-b", now, "Tono Uji", "Grup BD Contoh", "sama", "sama", false, BdStatus.BELUM_TERTULIS, emptyList(), emptyList()),
                Outgoing.Cancel("mv-c")
            )
        )
        val o = Json.parse(body) as Map<*, *>
        assertEquals(1.0, o["versi"])
        assertEquals("MessageVault 2.3.0", o["aplikasi"])
        val (a, b, c) = (o["pesan"] as List<*>).map { it as Map<*, *> }
        assertEquals(setOf("id", "waktu", "pengirim", "grup", "teks", "asli", "hasil", "status", "unit", "alasan"), a.keys)
        assertEquals(now.toDouble(), a["waktu"])
        assertEquals("EX-950 BD\nradio \"mati\"", a["teks"])
        assertEquals("laporan" to "BD", a["hasil"] to a["status"])
        assertEquals(160, ((a["alasan"] as List<*>)[1] as String).length)
        assertEquals("cek" to "", b["hasil"] to b["status"])
        assertFalse("asli hanya bila berbeda", "asli" in b)
        assertEquals(mapOf("id" to "mv-c", "hasil" to "batal"), c)
    }

    @Test
    fun jawabanMasukDibaca() {
        fun read(status: Int, body: String) = InboxProtocol.readSignIn(status, body) { "14.35" }
        val good = """{"token":"sesi","habis":1,"perangkat":"K7","akun":{"id":"BC01","nama":"Base Control Uji","peran":"basecontrol"},"wajib_ganti":false,"alasan":"","kirim":{"token":"kirim","habis":1798765200000}}"""
        assertEquals(SignInReply.Ok("kirim", 1_798_765_200_000L, "Base Control Uji", "basecontrol", "sesi"), read(200, good))
        fun refused(status: Int, body: String) = read(status, body) as SignInReply.Refused
        assertEquals("ID atau password salah. Sisa 3 kali mencoba sebelum akunnya terkunci.", refused(401, """{"galat":"ID atau password salah","sisa":3}""").message)
        assertTrue("14.35" in refused(423, """{"galat":"terkunci","sampai":1798160400000}""").message)
        // Akunnya benar tetapi tidak boleh dipakai di sini: sesinya ditutup lagi.
        refused(200, good.replace("basecontrol", "mekanik")).let { assertTrue(it.message, "mekanik" in it.message); assertEquals("sesi", it.session) }
        assertEquals("sesi", refused(200, good.replace("\"wajib_ganti\":false", "\"wajib_ganti\":true")).session)
        assertTrue("versi server" in refused(200, good.substringBefore(",\"kirim\"") + "}").message)
        for ((status, body) in listOf(200 to "<html>halo</html>", 404 to "<html>", 200 to "{}", 302 to "")) assertTrue("$status $body", "server Base Control" in refused(status, body).message)
        assertTrue("500" in refused(500, "").message)
    }

    @Test
    fun jawabanKirimanDibaca() {
        val r = InboxProtocol.readInbox(200, """{"diterima":2,"sudah_ada":1,"diperbarui":0,"dibatalkan":1,"ditolak":[{"id":"mv-x","galat":"teks kosong"}],"diambil":["mv-y"],"sekarang":1,"habis":1798765200000}""") as InboxReply.Ok
        assertEquals(listOf(2, 1, 0, 1), listOf(r.accepted, r.known, r.updated, r.cancelled))
        assertEquals(mapOf("mv-x" to "teks kosong"), r.refused)
        assertEquals(setOf("mv-y"), r.taken)
        assertEquals(1_798_765_200_000L, r.expiresAt)
        fun trouble(status: Int, body: String = "{\"galat\":\"x\"}") = (InboxProtocol.readInbox(status, body) as InboxReply.Failed).trouble
        assertEquals(SendTrouble.EXPIRED, trouble(401))
        assertEquals(SendTrouble.FORBIDDEN, trouble(403))
        assertEquals(SendTrouble.NOT_READY, trouble(404))
        assertEquals(SendTrouble.NOT_SERVER, trouble(404, "<html>"))
        assertEquals(SendTrouble.NOT_SERVER, trouble(200, "<html>"))
        assertEquals(SendTrouble.NOT_SERVER, trouble(301, ""))
        assertEquals(SendTrouble.REJECTED, trouble(400))
        assertEquals(SendTrouble.SERVER, trouble(429))
        assertEquals(SendTrouble.SERVER, trouble(503, ""))
        // Hanya yang memang perlu masuk lagi yang berhenti mencoba.
        assertEquals(listOf(SendTrouble.EXPIRED, SendTrouble.FORBIDDEN), SendTrouble.entries.filter { it.retry == SendRetry.SIGN_IN })
    }

    // ------------------------------------------------------------------ apa yang dikirim

    @Test
    fun laporanBaruDikirimSekali() {
        val items = listOf(item(1), item(2, "EX 950 BD hose bocor"))
        val steps = SendPlan.of(items, emptyMap(), link, now)
        assertEquals(listOf(1L, 2L), steps.map { it.mark.itemId })
        assertTrue(steps.all { it.out.id.matches(Regex("mv-[0-9a-f]{32}")) })
        assertEquals(2, steps.map { it.out.id }.toSet().size)
        assertEquals(setOf(1L, 2L), SendPlan.waiting(items, emptyMap(), link, now))
        val marks = sent(items)
        assertTrue(marks.values.all { it.delivered })
        assertTrue("yang sudah diterima tidak dikirim lagi", SendPlan.of(items, marks, link, now).isEmpty())
        // HP lain yang membaca pesan yang sama menghasilkan pengenal yang sama.
        assertEquals(steps[0].out.id, SendPlan.of(listOf(item(77, at = items[0].messageAt)), emptyMap(), link, now).single().out.id)
    }

    @Test
    fun yangTidakPernahDikirim() {
        val none = listOf(
            item(1, state = SendItem.State.DROPPED), item(2, state = SendItem.State.MERGED), item(3, state = SendItem.State.CHECK),
            item(4, copied = true), item(5, at = link.since - 1), item(6, text = "x".repeat(4_001))
        )
        assertTrue(SendPlan.of(none, emptyMap(), link.copy(includeCheck = false), now).isEmpty())
        // "Perlu cek" ikut dengan tandanya, kecuali pengguna mematikannya.
        val step = SendPlan.of(none, emptyMap(), link, now).single()
        assertEquals(3L, step.mark.itemId)
        assertFalse((step.out as Outgoing.Report).sure)
        // Sudah ada di sana lalu diedit pengirimnya sampai meragukan: tetap diperbarui, dengan tanda "perlu dicek".
        val edited = SendPlan.of(listOf(item(1, "DT 901 rem", SendItem.State.CHECK)), sent(listOf(item(1))), link, now).single().out as Outgoing.Report
        assertFalse(edited.sure)
    }

    @Test
    fun yangSudahDisalinTetapDikirimSejakVersiIni() {
        // Sambungan dari versi lama: tersimpan tanpa "allSince", dan yang perlu dicek dulu bawaannya tidak dikirim.
        val old = SendLink.decode(link.copy(includeCheck = false).encode().replace(",\"allSince\":0", ""))!!
        assertEquals(0L to false, old.allSince to old.includeCheck)
        val new = old.upgraded(now - 30 * 60_000L)
        assertEquals(now - 30 * 60_000L to true, new.allSince to new.includeCheck)
        assertEquals("sekali saja, jadi pilihan pengguna sesudahnya dihormati", new.copy(includeCheck = false), new.copy(includeCheck = false).upgraded(now))
        assertEquals(new, SendLink.decode(new.encode()))
        val before = item(1, at = now - 40 * 60_000L, copied = true)
        val after = item(2, "EX 950 BD hose bocor", at = now - 20 * 60_000L, copied = true)
        assertTrue(SendPlan.of(listOf(before, after), emptyMap(), old, now).isEmpty())
        assertEquals(listOf(2L), SendPlan.of(listOf(before, after), emptyMap(), new, now).map { it.mark.itemId })
    }

    @Test
    fun hanyaDuaShiftTerakhirYangDikirim() {
        val zone = ZoneId.of("Asia/Makassar")
        fun at(day: Int, hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(at(24, 19), SendPlan.firstSince(at(25, 7), zone))
        assertEquals(at(24, 19), SendPlan.firstSince(at(25, 18, 59), zone))
        assertEquals(at(25, 7), SendPlan.firstSince(at(25, 19), zone))
        assertEquals(at(25, 7), SendPlan.firstSince(at(26, 6, 59), zone))
        // Server baru siap sesudah seminggu: tumpukan lamanya tidak ikut membanjiri alatnya.
        val old = link.copy(since = now - 7 * 86_400_000L)
        val items = listOf(item(1, at = now - SendPlan.MAX_AGE_MS - 1), item(2, "EX 950 BD hose bocor", at = now - SendPlan.MAX_AGE_MS + 1))
        assertEquals(listOf(2L), SendPlan.of(items, emptyMap(), old, now).map { it.mark.itemId })
        assertEquals(now - SendPlan.MAX_AGE_MS, SendPlan.from(old, now))
        assertEquals(link.since, SendPlan.from(link, now))
        val marks = sent(listOf(item(2), item(3)), l = old) + (4L to SentMark(4, now - SendPlan.FOLLOW_MS - 1, "mv-x", "x.y", now)) + (5L to SentMark(5, now, "mv-y", "x.y", now, cancelled = true))
        assertEquals("yang masih diikuti perubahannya", listOf(2L, 3L), SendPlan.followed(marks, now))
    }

    @Test
    fun kapanBolehMencoba() {
        assertTrue(link.active)
        assertFalse(link.copy(paused = true).active)
        assertFalse(link.copy(trouble = SendTrouble.EXPIRED).active)
        assertTrue(link.copy(trouble = SendTrouble.OFFLINE).active)
        assertFalse(link.expired(link.expiresAt - 1))
        assertTrue(link.expired(link.expiresAt))
        assertFalse("server tidak menyebut masa berlakunya", link.copy(expiresAt = 0).expired(now))
    }

    @Test
    fun perubahanDanPembatalanMemakaiPengenalYangSama() {
        val first = item(1, "EX-950 BD radio mati", original = "Exa 950 BD radio mati")
        val marks = sent(listOf(first))
        val id = marks.getValue(1).sendId
        // Dibetulkan di HP.
        val fixed = item(1, "EX-960 BD radio mati", original = "Exa 950 BD radio mati")
        val update = SendPlan.of(listOf(fixed), marks, link, now).single()
        assertEquals(id, update.out.id)
        assertEquals("EX-960 BD radio mati" to "Exa 950 BD radio mati", (update.out as Outgoing.Report).let { it.text to it.original })
        val after = sent(listOf(fixed), marks)
        // Dihapus, lalu diurungkan.
        val dropped = item(1, "EX-960 BD radio mati", SendItem.State.DROPPED)
        assertEquals(Outgoing.Cancel(id), SendPlan.of(listOf(dropped), after, link, now).single().out)
        val cancelled = sent(listOf(dropped), after)
        assertTrue(cancelled.getValue(1).cancelled && !cancelled.getValue(1).delivered)
        assertTrue("sekali batal cukup", SendPlan.of(listOf(dropped), cancelled, link, now).isEmpty())
        assertEquals(id, SendPlan.of(listOf(fixed), cancelled, link, now).single().out.id)
    }

    @Test
    fun yangSudahMasukSheet() {
        val a = item(1)
        val marks = sent(listOf(a))
        val taken = SendPlan.applied(marks, emptyList(), ok(taken = setOf(marks.getValue(1).sendId)), now)
        assertTrue(taken.getValue(1).taken)
        // Hanya statusnya yang dibaca lain: tidak penting lagi. Teksnya berubah: tetap dikabarkan.
        assertTrue(SendPlan.of(listOf(item(1, status = BdStatus.CONTINUE)), taken, link, now).isEmpty())
        assertEquals(1, SendPlan.of(listOf(item(1, "DT 902 BD rem blong")), taken, link, now).size)
        // Digabung ke laporan lain sesudah disalin: kartunya tidak ditarik.
        assertTrue(SendPlan.of(listOf(item(1, state = SendItem.State.MERGED)), taken, link, now).isEmpty())
        assertEquals(1, SendPlan.of(listOf(item(1, state = SendItem.State.DROPPED)), taken, link, now).size)
    }

    @Test
    fun yangDitolakTidakDiulangSampaiIsinyaBerubah() {
        val a = item(1)
        val steps = SendPlan.of(listOf(a), emptyMap(), link, now)
        val marks = SendPlan.applied(emptyMap(), steps, ok(refused = mapOf(steps[0].out.id to "waktu tidak sah")), now)
        assertEquals("waktu tidak sah", marks.getValue(1).refused)
        assertFalse(marks.getValue(1).delivered)
        assertTrue(SendPlan.of(listOf(a), marks, link, now).isEmpty())
        assertEquals(1, SendPlan.of(listOf(item(1, "DT 901 BD rem blong sekali")), marks, link, now).size)
        // Tidak pernah sampai, jadi tidak ada yang perlu dibatalkan.
        assertTrue(SendPlan.of(listOf(item(1, state = SendItem.State.DROPPED)), marks, link, now).isEmpty())
    }

    @Test
    fun kalimatSamaDariOrangBerbedaTidakBertabrakan() {
        val a = item(1, "DT-901 Ready jam 08.45", at = now - 60_000, original = "Ready per jam sekarang")
        val b = item(2, "EX-950 Ready jam 08.45", at = now - 60_000, original = "Ready per jam sekarang", sender = "Budi Uji")
        val c = item(3, "DT-905 Ready jam 08.45", at = now - 60_000, original = "Ready per jam sekarang")
        assertEquals(3, SendPlan.of(listOf(a, b, c), emptyMap(), link, now).map { it.out.id }.toSet().size)
    }

    @Test
    fun nomorLaporanYangDipakaiUlangTidakTertukar() {
        val marks = sent(listOf(item(1)))
        val other = item(1, "DT 905 BD kopling slip", at = now - 1_000)
        val step = SendPlan.of(listOf(other), marks, link, now).single()
        assertNotEquals(marks.getValue(1).sendId, step.out.id)
        assertTrue("laporan lain tidak dibatalkan", SendPlan.of(listOf(item(1, state = SendItem.State.DROPPED, at = now - 1_000)), marks, link, now).isEmpty())
    }

    @Test
    fun catatanTersimpanUtuhDanYangLamaDibuang() {
        val marks = listOf(SentMark(1, now, "mv-a", "x.y", now), SentMark(2, now, "mv-b", "x.y", now, cancelled = true), SentMark(3, now, "mv-c", "x.y", now, taken = true, refused = "teks \"kosong\""))
        assertEquals(marks, SentMark.decode(SentMark.encode(marks)))
        for (l in listOf(link, link.copy(paused = true, includeCheck = true, trouble = SendTrouble.SERVER, detail = "sedang diperbaiki", lastOkAt = now))) assertEquals(l, SendLink.decode(l.encode()))
        assertNull(SendLink.decode("{}"))
        assertTrue(SentMark.decode("rusak").isEmpty())
        val old = mapOf(9L to SentMark(9, now - SendPlan.KEEP_MS - 1, "mv-d", "x.y", now))
        assertTrue(SendPlan.applied(old, emptyList(), ok(), now).isEmpty())
    }

    // ------------------------------------------------------------------ baris di Beranda

    private fun line(l: SendLink?, waiting: Int = 0, delivered: Int = 0, refused: Int = 0, groups: Int = 1, hidden: Boolean = false) = SendLine.of(l, waiting, delivered, refused, groups, hidden) { "23.41" }

    @Test
    fun berandaMenulisKenapaLaporanBelumAdaDiWebsite() {
        val belum = line(null)!!
        assertEquals(SendLine.Kind.NOT_LINKED to SendLine.Tone.WAIT, belum.kind to belum.tone)
        assertTrue(belum.canHide && "belum muncul di website" in belum.text)
        assertNull("belum ada grup yang dibaca", line(null, groups = 0))
        assertNull("disembunyikan", line(null, hidden = true))

        // Yang sudah tersambung selalu ditulis, walaupun ajakannya pernah disembunyikan.
        val baik = line(link.copy(lastOkAt = now), delivered = 12, hidden = true)!!
        assertEquals(SendLine.Kind.FINE to SendLine.Tone.GOOD, baik.kind to baik.tone)
        assertEquals("12 laporan sampai dalam 24 jam. Terakhir tersambung 23.41.", baik.text)
        assertEquals("3 laporan sedang dikirim.", line(link, waiting = 3)!!.text)
        assertEquals("Laporan baru langsung dikirim.", line(link)!!.text)
        assertEquals(SendLine.Tone.WAIT, line(link, delivered = 4, refused = 1)!!.tone)

        val dijeda = line(link.copy(paused = true), waiting = 2)!!
        assertTrue(dijeda.kind == SendLine.Kind.PAUSED && "2 laporan belum sampai" in dijeda.text)
    }

    @Test
    fun berandaTidakMencemaskanSinyalPutusSebentar() {
        val putus = link.copy(trouble = SendTrouble.OFFLINE, lastOkAt = now)
        assertEquals(SendLine.Kind.FINE to SendLine.Tone.OFF, line(putus)!!.let { it.kind to it.tone })
        assertEquals(SendLine.Kind.TROUBLE to SendLine.Tone.WAIT, line(putus, waiting = 2)!!.let { it.kind to it.tone })
        val habis = line(link.copy(trouble = SendTrouble.EXPIRED))!!
        assertEquals("Kirim ke Base Control: perlu masuk lagi" to SendLine.Tone.BAD, habis.title to habis.tone)
    }
}
