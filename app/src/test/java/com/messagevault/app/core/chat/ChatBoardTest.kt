package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.sheet.SheetCheck
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Asisten menjawab keadaan unit dari hitungan yang sama dengan Cek laporan: "jangan sampai sudah ready di base control tetapi pas dicek … continue atau bd".
 * Contohnya jawaban server yang sebenarnya atas pesan grup dan isi sheet karangan (resources/sheet/unit.json).
 */
class ChatBoardTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private val check = SheetCheck.parse(javaClass.getResourceAsStream("/sheet/unit.json")!!.use { it.readBytes().toString(Charsets.UTF_8) })!!
    private val now = check.at + 60_000
    private val engine = ChatEngine(ChatPhrases()) { t -> error(t) }
    private fun at(h: Int, m: Int, day: Int = 27) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private fun report(id: Long, h: Int, m: Int, unit: String, status: BdStatus, problem: String?, day: Int = 27, place: String? = null): BdRecord {
        val (date, shift) = BdFilter.currentShift(at(h, m, day), zone)
        return BdRecord(id, unit, status, BdJob.BREAKDOWN, at(h, m, day), date, shift, problem = problem, location = place, sender = "Rudi Uji", group = "Grup Driver Uji", text = "$unit ${problem ?: "ready"}")
    }

    /** Yang dibaca HP ini dari grup. DT-922 dan DT-925 tidak pernah ditulis Ready di grup; DT-923, DT-930, DT-933, dan DT-934 tidak pernah dilaporkan. */
    private val records = listOf(
        report(1, 23, 15, "EX-929", BdStatus.BD, "swing motor bocor", day = 26, place = "CE 3"), report(2, 7, 2, "DT-920", BdStatus.BD, "low power", place = "KM 14"), report(3, 7, 25, "DT-921", BdStatus.BD, "rem blong", place = "KM 9"),
        report(4, 7, 42, "DT-925", BdStatus.BD, "over heat"), report(5, 8, 2, "DT-922", BdStatus.BD, "lampu mati"), report(6, 8, 25, "DT-926", BdStatus.BD, "hub roda panas", place = "KM 24"), report(7, 9, 5, "DT-920", BdStatus.RFU, null),
        report(8, 9, 32, "DT-924", BdStatus.BD, "patah spring", place = "KM 14"), report(9, 9, 40, "DT-921", BdStatus.RFU, null), report(10, 10, 2, "DT-920", BdStatus.BD, "ban bocor pos 5", place = "KM 14"), report(11, 10, 40, "DT-928", BdStatus.BD, "oli hydraulic bocor", place = "KM 24")
    )

    private fun ask(q: String, sheet: SheetCheck? = check, list: List<BdRecord> = records, memory: ChatMemory = ChatMemory()): ChatReply = engine.reply(q, memory, ChatFacts(list, now, zone, sheet = sheet))
    private fun plates(r: ChatReply) = (r.lines + r.memory.rest).map { it.title }

    /** Low power jam 7 sudah ready jam 9 di sheet, lalu jam 10 ban bocor yang belum diinput. */
    @Test
    fun readyLaluBdLagiDenganMasalahLain() {
        val r = ask("DT 920 sudah ready belum?")
        assertTrue(r.text, r.text.startsWith("Belum. DT-920 BD lagi menurut grup, belum diinput di sheet: \"Tyre Pos 5 Leak\" di KM 14, sejak 10.02 hari ini"))
        assertTrue(r.text, r.text.endsWith("Sebelumnya \"Low power\" 7.00–9.00 sudah RFU (baris 9)."))
        assertEquals("tidak disebut dua kali", null, r.after)
        assertEquals("Buka Cek laporan DT-920", r.chips.first())
        val all = ask("ceritakan DT 920").lines
        assertEquals(listOf(BdStatus.BD to "Tyre Pos 5 Leak · 10.02 · belum diinput", BdStatus.RFU to "Low power · 7.00–9.00 · baris 9"), all.map { it.status to it.detail })
        assertEquals("bisa diketuk ke laporannya di HP ini", listOf<Long?>(10, 2), all.map { it.itemId })
    }

    @Test
    fun yangReadyDiSheetTidakDisebutBd() {
        for (q in listOf("DT 922 sudah ready belum?", "DT 922 sudah rfu?", "apakah DT 922 sudah bisa jalan")) assertTrue("$q -> ${ask(q).text}", ask(q).text.startsWith("Sudah. DT-922 sudah RFU jam 9.00 di sheet (baris 11): \"Lampu mati\""))
        for (q in listOf("unit apa yang masih BD?", "berapa unit bd sekarang", "unit yang belum ready apa saja", "unit bd hari ini apa saja")) {
            val r = ask(q)
            assertTrue("$q -> ${r.text}", r.text.startsWith("9 unit belum RFU: 4 BD dan 5 CONTINUE. 2 di antaranya belum diinput di sheet."))
            assertFalse(q, "DT-922" in plates(r) || "DT-925" in plates(r))
            assertEquals("$q: angkanya sama dengan Cek laporan", check.units!!.down.map { it.unit }.sorted(), plates(r).sorted())
        }
        assertTrue(ask("unit bd hari ini apa saja").after.orEmpty().startsWith("Yang sudah RFU hari ini: "))
        // Belum tersambung ke website: hanya dari laporan grup, seperti dulu.
        assertTrue("DT-922" in plates(ask("unit apa yang masih BD?", sheet = null)))
    }

    @Test
    fun readyDiGrupTetapiBelumDiSheet() {
        val r = ask("DT 921 sudah ready belum?")
        assertTrue(r.text, r.text.startsWith("Belum. DT-921 masih CONTINUE di sheet (baris 10): \"Rem blong\""))
        assertTrue(r.text, r.text.endsWith("Di grup sudah ditulis Ready jam 09.40 hari ini, jadi barisnya tinggal di-RFU-kan."))
    }

    @Test
    fun daftarRfuDariSheet() {
        val r = ask("apa saja yang RFU hari ini?")
        assertEquals("Ada 4 RFU di sheet (hari ini):", r.text)
        assertEquals(listOf("DT-933", "DT-920", "DT-922", "DT-925"), plates(r))
        assertTrue(r.after.orEmpty(), r.after.orEmpty().startsWith("Di grup juga sudah Ready, tetapi barisnya belum di-RFU-kan: DT-921."))
        assertEquals(listOf("DT-930"), plates(ask("yang rfu kemarin")))
        // Yang ditanyakan laporannya: tetap laporan grup.
        assertTrue(ask("laporan bd hari ini").text.startsWith("Ada 8 laporan BD (hari ini)"))
    }

    @Test
    fun unitYangHanyaAdaDiSheet() {
        assertTrue(ask("DT 934 kenapa?").text.startsWith("DT-934 masih BD di sheet (baris 17): \"Kopling rusak\""))
        assertTrue(ask("siapa mekaniknya DT 934").text.startsWith("Nama mekanik DT-934 tidak ada di laporan grup."))
        val long = ask("DT 923 sudah berapa lama BD?").text
        assertTrue(long, long.startsWith("DT-923 sudah berhenti 5 hari 23 j, sejak 11.00 21/12. DT-923 masih BD di sheet (baris 7): \"Transmisi noise\""))
        assertEquals("lamanya ditulis sekali", 1, Regex("5 hari 23 j").findAll(long).count())
        assertNull("tidak ada lembarnya di HP ini", ask("DT 934 kenapa?").lines.first().itemId)
    }

    @Test
    fun unitYangTidakTercatat() {
        assertEquals("DT-935 tidak tercatat BD di sheet maupun di grup pada 26/12 dan 27/12.", ask("DT 935 sudah ready belum?").text)
        // Dilaporkan BD lima hari lalu, Ready-nya tidak pernah ditulis, dan tidak ada lagi di sheet: bukan BD.
        val old = report(90, 8, 0, "DT-935", BdStatus.BD, "alternator lemah", day = 22)
        val r = ask("DT 935 sudah ready belum?", list = records + old)
        assertTrue(r.text, r.text.startsWith("DT-935 tidak tercatat BD di sheet maupun di grup") && "alternator lemah" in r.text)
        // Baru dilaporkan sesudah hasil terakhir dari website: dijawab dari laporannya.
        val fresh = report(91, 10, 0, "DT-935", BdStatus.BD, "alternator lemah").copy(sentAt = check.at + 30_000)
        assertTrue(ask("DT 935 kenapa?", list = records + fresh).text.startsWith("DT-935 masih BD. Problemnya alternator lemah"))
    }

    @Test
    fun unitStandbyMenungguKeputusan() {
        val r = ask("DT 931 sudah ready belum?")
        assertTrue(r.text, "DT-931 STANDBY WAITING PLAN di UPDATE UNIT. Di grup dilaporkan BD, belum diinput: \"Aki tekor\"" in r.text && r.text.endsWith("Masuk BD atau tidak, Anda yang memutuskan."))
        assertNull(r.after)
        for (q in listOf("unit apa yang masih BD?", "bd di atas 10 menit hari ini")) assertFalse(q, "DT-931" in plates(ask(q)))
    }

    /** Satu baris sheet satu kejadian, dan yang tidak pernah ditulis di grup tetap terhitung. */
    @Test
    fun hitunganHarianMemakaiSheet() {
        val twice = ask("unit BD 2x hari ini")
        assertEquals(listOf("DT-920", "DT-933"), plates(twice))
        assertTrue(twice.lines[0].detail, twice.lines[0].detail == "2 kali · low power 07.00–09.00; ban bocor pos 5 10.02, belum RFU")
        val long = ask("bd di atas 2 jam hari ini")
        assertEquals(listOf("EX-929", "DT-934", "DT-933", "DT-921", "DT-926"), plates(long))
        assertEquals("belum RFU di sheet walaupun di grup sudah Ready", BdStatus.CONTINUE, long.lines.first { it.title == "DT-921" }.status)
        // Dua kali dilaporkan di grup untuk satu baris di sheet: tetap satu kejadian.
        val more = records + listOf(report(80, 8, 20, "DT-922", BdStatus.RFU, null), report(81, 8, 40, "DT-922", BdStatus.BD, "lampu mati"))
        assertFalse("DT-922" in plates(ask("unit BD 2x hari ini", list = more)))
    }

    @Test
    fun rekapMenyebutAngkaYangSama() {
        val r = ask("rekap shift ini")
        assertTrue(r.text, "Sekarang 9 unit belum RFU menurut sheet dan grup." in r.text)
        assertEquals("RFU menurut sheet", BdStatus.RFU, r.lines.first { it.title == "DT-922" }.status)
        assertFalse("yang sudah RFU di sheet tidak ditulis masih BD", r.lines.any { it.title == "DT-922" && it.status == BdStatus.BD })
        assertTrue(ask("unit yang continue").text.startsWith("5 unit CONTINUE dari 9 yang belum RFU"))
    }

    /** BD semalam yang di grup sudah Ready pagi ini, di hari pertama bulan baru. */
    @Test
    fun bdSemalamYangSudahReadyPagiIni() {
        val day = SheetCheck.parse(javaClass.getResourceAsStream("/sheet/unit-pagi.json")!!.use { it.readBytes().toString(Charsets.UTF_8) })!!
        fun said(q: String) = engine.reply(q, ChatMemory(), ChatFacts(emptyList(), day.at + 60_000, zone, sheet = day))
        val r = said("DT 935 sudah ready belum?").text
        assertTrue(r, r.startsWith("Belum. DT-935 masih BD di sheet (baris 4 tab DESEMBER): \"Low power\" di KM 14, sejak 20.00 kemarin"))
        assertTrue(r, r.endsWith("Di grup sudah ditulis Ready jam 07.40 hari ini, jadi tinggal dibuat baris hari ininya."))
        val list = said("apa yang belum di-ready-kan di sheet?")
        assertEquals(list.text, listOf("DT-935"), list.lines.map { it.title })
    }
}
