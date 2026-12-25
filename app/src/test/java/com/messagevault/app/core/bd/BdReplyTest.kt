package com.messagevault.app.core.bd

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Ready per jam sekarang" yang membalas laporan BD: jamnya jam pesannya dikirim, dan unitnya dari laporan yang dibalas. Notifikasi WhatsApp tidak
 * memuat pesan yang dikutip, jadi laporannya dicari dari pengirim, isi, dan unit yang masih BD. Semua datanya fiktif.
 */
class BdReplyTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private fun at(hour: Int, minute: Int, day: Int = 25) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()
    private val now = at(8, 45)
    private fun clock(ms: Long) = BdNow.clock(ms, zone)
    private fun read(text: String, sentAt: Long = now) = BdFilter.classify(BdInput(text, sentAt, zone))

    private fun report(
        id: Long, unit: String?, time: Long, sender: String, about: String, status: BdStatus = BdStatus.BD, people: List<String> = emptyList(), here: Boolean = true, check: Boolean = false
    ) = Row(id, unit, time, sender, about, status, people, here, check)

    private class Row(val id: Long, val unit: String?, val time: Long, val sender: String, val about: String, val status: BdStatus, val people: List<String>, val here: Boolean, val check: Boolean)

    private val tyre = report(1, "DT-901", at(8, 21), "Tono Uji", "greasing inspeksi+ tayer no 5 SDH kluar kawat")
    private val radio = report(2, "EX-950", at(7, 45), "Budi Uji", "radio TDK bisa melempar")

    private fun answer(text: String, sender: String, vararg reports: Row, sentAt: Long = now): BdReply.Outcome? {
        val r = read(text, sentAt)
        val news = BdReply.newsOf(text, r, sentAt, zone) ?: return null
        val list = reports.map { x -> BdReply.Report(x.id, listOf(x.unit to x.status), x.time, x.sender, x.sender == sender, x.here, x.check) { BdReply.Content(x.about, x.people) } }
        return BdReply.outcome(r, news, BdReply.find(news, sender, sentAt, list), ::clock)
    }

    private fun assertLinked(unit: String, status: BdStatus, o: BdReply.Outcome?) {
        assertEquals(BdVerdict.LAPORAN, o?.result?.verdict)
        assertEquals(status, o?.result?.status)
        assertEquals(unit, o?.link?.unit)
        assertNull(o?.result?.unitAsk)
    }

    // ------------------------------------------------------------------ "per jam sekarang"

    @Test
    fun perJamSekarangAdalahJamPesannya() {
        for (text in listOf("DT 901 ready per jam sekarang", "Dt 901 ready prjam skrg", "DT 901 ready perjam skrng pak", "Per jam sekarang DT 901 sudah ready", "DT 901 ready\nper jam sekarang", "DT 901 ready skrg", "DT 901 ready per jam sekrg", "DT 901 ready per jam saat ini")) {
            val r = read(text)
            assertEquals(text, BdVerdict.LAPORAN, r.verdict)
            assertEquals(text, BdStatus.RFU, r.status)
            assertEquals(text, "08.45", r.units.single().finish)
            assertNull(text, r.units.single().start)
            assertTrue(text, r.reasons.any { "dibaca 08.45, jam pesannya dikirim" in it })
            val s = BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift).single()
            assertEquals(text, "08.45", s.value(BdPart.SELESAI))
            assertTrue(text, s[BdPart.SELESAI]!!.note!!.startsWith("ditulis \""))
            assertNull(text, s.value(BdPart.PROBLEM))
            assertNull(text, s.value(BdPart.TINDAKAN))
        }
        val bd = read("DT 901 BD per jam sekarang rem blong")
        assertEquals("08.45", bd.units.single().start)
        assertNull(bd.units.single().finish)
        assertEquals("rem blong", BdReader.read("DT 901 BD per jam sekarang rem blong", bd.units, bd.job, bd.status, bd.shiftDate, bd.shift).single().value(BdPart.PROBLEM))
    }

    @Test
    fun jamYangTertulisTetapMenang() {
        val r = read("DT 901 BD 08.15 rem blong, ready per jam sekarang")
        assertEquals("08.15" to "08.45", r.units.single().let { it.start to it.finish })
        assertEquals("08.40", read("DT 901 ready per jam 08.40").units.single().finish)
        assertEquals("08.45", read("LAPORAN BD\nUNIT : DT 901\nPROBLEM : rem blong\nSTART : 08.10\nFINISH : sekarang\nSTATUS : RFU").units.single().finish)
    }

    @Test
    fun infoRitaseTetapInfo() {
        for (text in listOf("DT 901 RNI per jam sekarang", "Dt 901 standby per jam sekarang", "Info muatan per jam sekarang 220", "posisi DT 901 jam sekarang di CE 3")) {
            assertTrue(text, BdNow.find(text).isEmpty())
            assertEquals(text, BdVerdict.OBROLAN, read(text).verdict)
        }
    }

    @Test
    fun teksSalinanMenulisJamnya() {
        val c = BdCopy.adjust("Ready per jam sekarang", "DT-901", typed = "", clock = "08.45", source = "dari laporan yang dibalas")
        assertEquals("DT-901 Ready jam 08.45", c.text)
        assertEquals(listOf("kode unit DT-901 (dari laporan yang dibalas) ditambahkan di depan", "\"per jam sekarang\" ditulis jam 08.45, jam pesannya dikirim"), c.adjustments)
        assertEquals("*DT 901* selesai jam 08.45 sudah ready 🙏", BdCopy.adjust("*DT 901* per jam skrg sudah ready 🙏", clock = "08.45").text)
        assertEquals("DT 901 rem blong", BdCopy.adjust("DT 901 rem blong", clock = "08.45").text)
    }

    // ------------------------------------------------------------------ laporan yang dibalas

    @Test
    fun orangYangSamaMembalasLaporannyaSendiri() {
        val o = answer("Ready per jam sekarang", "Tono Uji", tyre, radio)
        assertLinked("DT-901", BdStatus.RFU, o)
        assertEquals("08.45", o!!.result.finish)
        assertEquals(tyre.time, o.link!!.at)
        assertTrue(o.result.reasons.first(), o.result.reasons.first().startsWith("membalas laporan DT-901 dari Tono Uji 08.21: dikirim orang yang sama"))
        assertFalse(o.result.flags.toString(), "unit tidak tertulis" in o.result.flags)
        assertLinked("EX-950", BdStatus.RFU, answer("Ready per jam sekarang", "Budi Uji", tyre, radio))
    }

    @Test
    fun orangLainDikenaliDariIsinya() {
        val o = answer("Ready prjam skrg greasing inspeksi tayer blm di ganti", "Rudi Uji", tyre, radio)
        assertLinked("DT-901", BdStatus.RFU, o)
        assertTrue(o!!.link!!.why, "greasing" in o.link!!.why)
        assertEquals(BdJob.GREASING, o.result.job)
    }

    @Test
    fun orangLainTanpaPetunjukDitanyakan() {
        val o = answer("Ready per jam sekarang", "Rudi Uji", tyre, radio)!!
        assertEquals(BdVerdict.LAPORAN, o.result.verdict)
        assertNull(o.link)
        assertEquals(setOf("DT-901", "EX-950"), o.result.unitAsk!!.options.toSet())
        assertEquals(listOf(1L, 2L), o.options.map { it.itemId })
        assertTrue(o.options.first().quote.startsWith("greasing"))
        // Hanya satu unit yang BD: tetap ditanyakan, tinggal satu ketukan.
        assertEquals(listOf("EX-950"), answer("Ready per jam sekarang", "Rudi Uji", radio)!!.result.unitAsk!!.options)
    }

    @Test
    fun duaLaporanOrangYangSamaDitanyakan() {
        val other = report(3, "DT-905", at(8, 0), "Tono Uji", "rem blong")
        assertNull(answer("Ready per jam sekarang", "Tono Uji", tyre, other)!!.link)
        // Isinya menunjuk salah satunya.
        assertLinked("DT-905", BdStatus.RFU, answer("Ready per jam sekarang, sudah stel rem", "Tono Uji", tyre, other))
        // Yang satu sudah RFU, juga bila RFU-nya dikirim di grup lain.
        assertLinked("DT-901", BdStatus.RFU, answer("Ready per jam sekarang", "Tono Uji", tyre, other, report(4, "DT-905", at(8, 30), "Budi Uji", "stel rem", BdStatus.RFU, here = false)))
    }

    @Test
    fun namaPengirimDiLaporanOrangLain() {
        val byBoss = report(5, "DT-905", at(8, 10), "Pengawas Uji", "rem blong", people = listOf("Muh Rudianto Contoh"))
        assertLinked("DT-905", BdStatus.RFU, answer("Ready per jam sekarang", "~ Rudianto", byBoss, tyre))
        // "Muh" saja bukan petunjuk.
        assertNull(answer("Ready per jam sekarang", "Muh Tono", byBoss, radio)!!.link)
    }

    @Test
    fun masalahYangBerbedaDitanyakan() {
        val o = answer("Ready per jam sekarang sudah ganti ban", "Budi Uji", radio)!!
        assertNull(o.link)
        assertEquals(listOf("EX-950"), o.result.unitAsk!!.options)
    }

    @Test
    fun jenisUnitYangDisebutMembatasiPilihan() {
        assertEquals(listOf("EX-950"), answer("Exa ready per jam sekarang", "Rudi Uji", tyre, radio)!!.result.unitAsk!!.options)
        assertLinked("DT-901", BdStatus.RFU, answer("DT sudah ready", "Tono Uji", tyre, radio))
    }

    @Test
    fun laporanLamaTidakLangsungDipakai() {
        val old = report(6, "DT-901", at(6, 0, day = 24), "Tono Uji", "rem blong")
        assertNull(answer("Ready per jam sekarang", "Tono Uji", old)!!.link)
        assertNull(answer("Ready pak", "Tono Uji", report(7, "DT-901", at(8, 0, day = 10), "Tono Uji", "rem blong")))
    }

    @Test
    fun masihDikerjakan() {
        for (text in listOf("masih proses pak", "Masih menunggu part", "masih di kerjakan mekanik")) assertLinked("DT-901", BdStatus.CONTINUE, answer(text, "Tono Uji", tyre, radio))
        assertNull(answer("Siap pak lanjut", "Tono Uji", tyre))
    }

    @Test
    fun kabarYangBelumPastiDitanyakanDulu() {
        for (text in listOf("Ready pak", "Sudah jalan", "selesai pak", "rem sudah ready")) {
            val o = answer(text, "Tono Uji", report(8, "DT-905", at(8, 10), "Tono Uji", "rem blong"))!!
            assertEquals(text, BdVerdict.CEK, o.result.verdict)
            assertEquals(text, BdStatus.RFU, o.result.status)
            assertNull(text, o.link)
            assertEquals(text, "DT-905", o.options.first().unit)
        }
    }

    @Test
    fun bukanKabarSatuUnitYangSelesai() {
        for (text in listOf(
            "Ok", "Siap", "kapan ready", "sudah ready belum", "ready jam berapa?", "estimasi ready jam 10", "nanti ready jam 10", "semua unit ready", "driver sudah ready", "part sudah ready", "kalau sudah ready kabari", "hampir ready",
            "tunggu ready dulu", "unit pengganti sudah ready", "ready 5 unit", "sudah jalan ke RNI", "SHOLAT JUMAT DI MASJID SAJA", "DT 905 ready"
        )) assertNull(text, answer(text, "Tono Uji", tyre))
    }

    @Test
    fun rfuYangDiulangTidakDihitungDuaKali() {
        val done = report(9, "DT-901", at(8, 40), "Mekanik Uji", "ganti tyre", BdStatus.RFU)
        val o = answer("Ready per jam sekarang", "Tono Uji", tyre, done)!!
        assertEquals(BdVerdict.OBROLAN, o.result.verdict)
        assertEquals("DT-901 sudah dilaporkan RFU 08.40 oleh Mekanik Uji", o.result.reasons.single())
        // Sudah lama RFU: mungkin kabar lain, jadi tetap ditanyakan seperti pesan tanpa unit biasa.
        assertNull(answer("Unit sudah ready ya pak", "Tono Uji", tyre, done, radio, sentAt = at(10, 5)))
        // Rusak lagi sesudah RFU: kejadian baru.
        assertLinked("DT-901", BdStatus.RFU, answer("Ready per jam sekarang", "Tono Uji", tyre, done, report(10, "DT-901", at(8, 42), "Tono Uji", "tyre kempes lagi")))
    }

    @Test
    fun laporanBdYangUnitnyaBelumJelas() {
        val o = answer("Ready per jam sekarang", "Tono Uji", report(11, null, at(8, 21), "Tono Uji", "greasing inspeksi"), radio)!!
        assertEquals(BdVerdict.LAPORAN, o.result.verdict)
        assertEquals(11L, o.link!!.itemId)
        assertNull(o.link!!.unit)
        assertEquals("laporan yang dibalas belum jelas unitnya", o.result.unitAsk!!.note)
    }

    @Test
    fun tanpaLaporanBdTetapMasukPerluCek() {
        assertNull(answer("Ready pak", "Tono Uji"))
        val r = read("Ready per jam sekarang")
        assertEquals(BdVerdict.CEK, r.verdict)
        assertEquals("08.45", r.finish)
        // Laporan di grup lain bukan yang dibalas.
        assertNull(answer("Ready per jam sekarang", "Tono Uji", report(12, "DT-901", at(8, 21), "Tono Uji", "rem blong", here = false)))
    }

    @Test
    fun bdPerJamSekarangDisambungkanKeKeluhannya() {
        val running = report(13, "DT-901", at(8, 21), "Tono Uji", "rem agak lemah", BdStatus.RUNNING)
        assertLinked("DT-901", BdStatus.BD, answer("BD per jam sekarang", "Tono Uji", running, radio))
        // Kerusakan baru dari orang yang tidak ada kaitannya: bukan balasan.
        assertNull(answer("BD per jam sekarang rem blong", "Rudi Uji", radio))
        // Unit yang masih running tidak bisa RFU.
        assertNull(answer("Ready per jam sekarang", "Rudi Uji", running))
    }

    @Test
    fun jawabanPenggunaDiingat() {
        fun taught(text: String, report: Boolean): BdReply.Outcome? {
            val r = BdFilter.classify(BdInput(text, now, zone, lessons = BdLessonBook(listOf(BdLesson(1, report, text, now)))))
            assertEquals(text, report, r.taught)
            val news = BdReply.newsOf(text, r, now, zone) ?: return null
            return BdReply.outcome(r, news, BdReply.find(news, "Tono Uji", now, listOf(BdReply.Report(1, listOf("DT-901" to BdStatus.BD), at(8, 21), "Tono Uji", true, true) { BdReply.Content("rem blong") })), ::clock)
        }
        // Sekali dijawab "laporan", kalimat yang sama berikutnya langsung masuk.
        assertLinked("DT-901", BdStatus.RFU, taught("Ready pak", true))
        // Yang dihapus tidak muncul lagi, kecuali yang jelas menyebut jamnya: itu ditanyakan dulu.
        assertNull(taught("Ready pak", false))
        val o = taught("Ready per jam sekarang", false)!!
        assertEquals(BdVerdict.CEK, o.result.verdict)
        assertNull(o.link)
        assertEquals("DT-901", o.options.single().unit)
    }
}
