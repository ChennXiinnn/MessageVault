package com.messagevault.app.core.bd

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kabar yang mengubah keadaan unit: jalan ke workshop (belum BD), tiba di sana (BD mulai), dan ready dari operatornya. Kalimatnya pendek dan mirip
 * info operasional, tetapi tidak boleh hilang ke Disaring. Semua unit dan nama fiktif.
 */
class BdMoveTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private fun at(hour: Int, minute: Int, day: Int = 26) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()
    private val now = at(10, 15)
    private fun clock(ms: Long) = BdNow.clock(ms, zone)
    private fun read(text: String) = BdFilter.classify(BdInput(text, now, zone))

    private fun check(verdict: BdVerdict, status: BdStatus, vararg texts: String) = texts.forEach { t ->
        val r = read(t)
        assertEquals(t, verdict to status, r.verdict to r.status)
        assertEquals(t, "DT-901", r.units.first().code)
    }

    @Test
    fun menujuWorkshopBelumBd() {
        check(
            BdVerdict.LAPORAN, BdStatus.RUNNING, "DT 901 temuan rem kurang pakem, unit move ke workshop", "DT 901 rem blong otw ws", "DT 901 lampu mati, izin ke workshop pak", "DT 901 per patah mau ke workshop dulu",
            "DT 901 BD rem blong, unit menuju workshop", "DT 901 lanjut jalan ke workshop", "DT 901\nRem kurang pakem\nOtw workshop", "Unit : DT 901\nProblem : rem kurang pakem\nPosisi : otw workshop"
        )
        val r = read("DT 901 rem blong otw ws")
        assertTrue(r.flags.toString(), "DT-901 menuju workshop: belum BD, BD mulai saat unitnya tiba" in r.flags)
        // Sudah dikerjakan, sudah selesai, atau mulainya sudah ditulis: bukan "belum BD".
        assertEquals(BdStatus.RFU, read("Unit : DT 901\nProblem : rem blong, move ke workshop\nStart : 08.10\nFinish : 09.20\nStatus : RFU").status)
        assertEquals(BdStatus.CONTINUE, read("DT 901 tunggu part, unit sudah di workshop").status)
    }

    @Test
    fun tibaDanDitarikBerartiBd() {
        check(
            BdVerdict.LAPORAN, BdStatus.BD, "DT 901 sudah tiba di workshop", "DT 901 sudah di workshop", "DT 901 masuk workshop jam 09.10", "Unit DT 901 sudah di ws pak", "DT 901 antri di workshop", "DT 901 sudah sampai ws jam 09.10",
            "DT 901 towing ke workshop", "DT 901 cant running, ditarik ke bengkel", "DT 901 rem blong otw workshop jam 08.15, tiba jam 08.40"
        )
    }

    @Test
    fun readyDariOperatorLangsungLaporan() {
        check(
            BdVerdict.LAPORAN, BdStatus.RFU, "Ready DT 901", "DT 901 ready di parkiran", "DT 901\nReady\nHM 12345", "Ready DT 901 & DT 905", "Unit ready:\n- DT 901\n- DT 905", "*Unit Ready*\nDT 901\n09.30", "DT 901 RFU menunggu operator",
            "DT 901 sudah ready sekitar jam 10"
        )
        check(BdVerdict.LAPORAN, BdStatus.RFU, "DT 901 sudah bisa dipakai", "DT 901 sudah bisa dibawa", "DT 901 redy perjam sekarang", "DT 901 r.f.u jm 10.05")
        check(BdVerdict.LAPORAN, BdStatus.CONTINUE, "DT 901 estimasi ready jam 15.00", "DT 901 ready besok", "DT 901 nanti sore ready", "DT 901 target rfu jam 17.00", "DT 901 batal ready")
    }

    @Test
    fun yangBukanKabarUnitTetapDisaring() {
        listOf(
            "Unit ready malam ini DT 34 EX 11 ADT 9", "unit ready DT 88 BD 21", "besok DT 901 sama DT 905 masuk jadwal service, tolong diarahkan ke workshop pagi", "dt 912 bawa ke workshop ya habis dumping",
            "nanti kalau dt 908 lewat suruh singgah di pit stop", "DT 933 ready di front menunggu ex", "DT 933 sudah ready belum bang", "DT 933 ready loading CE 3", "DT 933 lanjut produksi", "DT 933 aman", "DT 933 sudah tiba",
            "DT 933 balik dari workshop", "otw workshop pak", "sudah tiba di workshop"
        ).forEach { t -> assertNotEquals(t, BdVerdict.LAPORAN, read(t).verdict) }
        // Yang bergerak mekaniknya.
        assertNull(BdMove.of("dt 901 mekanik otw workshop", "mekanik otw workshop"))
        assertNull(BdMove.of("dt 901 ban sudah di workshop?", "ban sudah di workshop?"))
    }

    // ------------------------------------------------------------------ menurut laporan sebelumnya

    private fun report(id: Long, unit: String, time: Long, status: BdStatus, sender: String = "Tono Uji", about: String = "rem kurang pakem", here: Boolean = true, me: String = "Tono Uji") =
        BdReply.Report(id, listOf(unit to status), time, sender, sender == me, here) { BdReply.Content(about) }

    private fun after(text: String, vararg reports: BdReply.Report): BdResult? {
        val r = read(text)
        return BdReply.afterOpen(r, r.verdict, BdReply.openCase(r.units.single().code, now, reports.toList()), ::clock)
    }

    @Test
    fun kabarPendekBerartiHanyaBilaUnitnyaSedangBd() {
        val bd = report(1, "DT-901", at(8, 20), BdStatus.BD, sender = "Budi Uji", here = false)
        for (t in listOf(
            "DT 901 lanjut produksi", "DT 901 aman lanjut jalan", "DT 901 aman", "DT 901 balik dari workshop", "DT 901 ok", "DT 901 siap jalan", "DT 901 siap jalan per jam sekarang", "DT 901 ready menuju front", "DT 901 ready otw hauling",
            "DT 901 ready muat", "DT 901 lanjut hauling ke crusher", "DT 901 siap produksi", "DT 901 sudah siap digunakan", "DT 901 kembali produksi", "DT 901 sudah produksi", "DT 901 sudah bisa loading", "DT 901 jalan lagi",
            "DT 901 operasi lagi", "DT 901 running normal", "DT 901 aman bisa jalan", "DT 901 sudah baik"
        )) {
            val r = after(t, bd)
            assertEquals(t, BdVerdict.LAPORAN to BdStatus.RFU, r?.verdict to r?.status)
            assertEquals(t, BdStatus.RFU, r!!.units.single().status)
            assertTrue(t, r.reasons.first().contains("DT-901 masih tercatat BD dari laporan 08.20"))
            assertNull("tidak pernah BD: $t", after(t))
            assertNull("sudah RFU: $t", after(t, bd, report(2, "DT-901", at(9, 0), BdStatus.RFU)))
            assertNull("unit lain: $t", after(t, report(1, "DT-905", at(8, 20), BdStatus.BD)))
            assertNull("sudah terlalu lama: $t", after(t, report(1, "DT-901", at(8, 20, day = 22), BdStatus.BD)))
        }
        // Jam yang ditulis di kabarnya adalah jam siapnya.
        assertEquals("10.05", after("DT 901 lanjut produksi jam 10.05", bd)?.units?.single()?.finish)
        assertEquals("10.05", after("DT 901 lanjut hauling per jam 10.05", bd)?.units?.single()?.finish)
        for (t in listOf("DT 901 siap jalan jm 10,05", "DT 901 siap jalan per jam 10.05")) assertEquals(t, BdStatus.RFU to "10.05", read(t).units.single().let { it.status to it.finish })
        // "sudah tiba" saja: hanya bila unitnya tadi menuju workshop.
        assertEquals(BdStatus.BD, after("DT 901 sudah tiba", report(1, "DT-901", at(9, 40), BdStatus.RUNNING))?.status)
        assertNull(after("DT 901 sudah tiba", bd))
        // Belum bekerja lagi, atau hanya kabar produksi.
        for (t in listOf(
            "DT 901 belum siap jalan", "DT 901 tidak jalan lagi", "DT 901 belum kembali normal", "DT 901 nanti jalan lagi kalau part datang", "DT 901 mau jalan lagi rem blong", "DT 901 belum bisa loading", "DT 901 masih bisa jalan",
            "DT 901 sudah muat", "DT 901 hauling", "DT 901 antri loading di front"
        )) assertNotEquals(t, BdStatus.RFU, after(t, bd)?.status)
        // AI ragu, tetapi unitnya memang masih dikerjakan.
        assertEquals(BdVerdict.LAPORAN to BdStatus.CONTINUE, after("DT 901 belum bisa jalan", bd).let { it?.verdict to it?.status })
    }

    @Test
    fun tanpaKodeUnitHanyaUntukLaporanPengirimnyaSendiri() {
        fun reply(text: String, vararg reports: BdReply.Report): BdReply.Outcome? {
            val r = read(text)
            val news = BdReply.newsOf(text, r, now, zone) ?: return null
            return BdReply.outcome(r, news, BdReply.find(news, "Tono Uji", now, reports.toList()), ::clock)
        }
        val mine = report(1, "DT-901", at(9, 50), BdStatus.BD)
        val going = report(2, "DT-901", at(9, 55), BdStatus.RUNNING)
        val other = report(3, "DT-905", at(9, 50), BdStatus.BD, sender = "Budi Uji")
        reply("otw workshop pak", mine, other).let { assertEquals("DT-901" to BdStatus.RUNNING, it?.link?.unit to it?.result?.status); assertEquals(BdVerdict.LAPORAN, it?.result?.verdict) }
        for (t in listOf("sudah tiba di workshop", "sudah sampai pak")) reply(t, going, other).let { assertEquals(t, "DT-901" to BdStatus.BD, it?.link?.unit to it?.result?.status) }
        assertNull(reply("otw workshop pak", other))
        assertNull(reply("sudah sampai pak", mine))
        assertNull(reply("sudah tiba di workshop", other))
    }

    @Test
    fun jenisUnitDanLabelYangDulunyaTidakDikenal() {
        assertEquals("TH-91", read("TH 91 hose bocor").units.single().code)
        assertTrue(read("target th 2026 rem blong").units.isEmpty())
        val r = read("CN : DT 901\nProblem : rem blong\nPenanganan : ganti brake chamber\nJam BD : 08.15\nJam Ready : 09.30")
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals("08.15" to "09.30", r.start to r.finish)
    }
}
