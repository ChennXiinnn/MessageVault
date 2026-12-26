package com.messagevault.app.core.bd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Cerita unit dan rekap shift. Semua data fiktif. */
class BdStoryTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private fun at(day: Int, hour: Int, minute: Int) = LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
    private var id = 0L

    private fun rec(text: String, sent: Long, sender: String = "Tono"): List<BdRecord> {
        val r = BdFilter.classify(BdInput(text, sent, zone))
        return BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift).map { s ->
            BdRecord(++id, s.unit?.code, s.status, s.job, sent, r.shiftDate, r.shift, s.value(BdPart.MULAI), s.value(BdPart.SELESAI), s.value(BdPart.PROBLEM), s.value(BdPart.TINDAKAN),
                s.value(BdPart.TUNGGU), s.value(BdPart.LOKASI), s.value(BdPart.MEKANIK), s.value(BdPart.HM), sender, "Grup BD", text, r.verdict == BdVerdict.CEK, s.missing)
        }
    }

    private val now = at(3, 15, 0)
    private val records = rec("DT 901 BD rem blong jam 08.15 di km 12", at(3, 8, 20)) + rec("DT 901 ready jam 10.40, ganti relay retarder. mp dedi, yoga", at(3, 10, 42), "Dedi") +
        rec("EX 950 BD hose boom bocor jam 09.30", at(3, 9, 35)) + rec("EX 950 menunggu part seal kit", at(3, 11, 0)) + rec("ST 90 greasing selesai 14.15 mp bayu", at(3, 14, 20)) +
        rec("DT 901 BD kopling slip jam 23.10", at(1, 23, 20)) + rec("DT 901 RFU 02.20 stel kopling", at(2, 2, 30)) + rec("DT 205 BD ban pos 3 pecah", at(3, 13, 0))

    @Test fun kejadianDariBdSampaiRfu() {
        val e = BdStory.episodes(records, zone)
        val dt = e.filter { it.unit == "DT-901" }
        assertEquals(2, dt.size)
        assertEquals("2 j 25 m", BdStory.duration(dt[0].duration(now)))
        assertEquals("rem blong", dt[0].problem)
        assertEquals("ganti relay retarder", dt[0].action)
        assertEquals("lewat tengah malam", "3 j 10 m", BdStory.duration(dt[1].duration(now)))
        val ex = e.single { it.unit == "EX-950" }
        assertTrue(ex.open)
        assertEquals(BdStatus.CONTINUE, ex.status)
        assertEquals("seal kit", ex.waiting)
        assertEquals("5 j 30 m", BdStory.duration(ex.duration(now)))
        assertTrue("greasing bukan kejadian BD", e.none { it.unit == "ST-90" })
        assertFalse("jam mulai tidak tertulis", e.single { it.unit == "DT-205" }.startWritten)
    }

    @Test fun serviceMembuatUnitBerhenti_greasingTidakMenutupBd() {
        val list = rec("DT 910 BD rem blong jam 08.00", at(3, 8, 5)) + rec("DT 910 greasing selesai 10.00", at(3, 10, 5)) +
            rec("EX 960 BD service PS 3 mulai 08.30", at(3, 8, 35)) + rec("EX 970 BD service PS 2 mulai 08.30", at(3, 8, 36)) + rec("EX 970 service PS 2 selesai 11.00", at(3, 11, 5))
        val open = BdStory.openNow(list, now, zone)
        assertEquals("greasing tidak berarti rem blongnya selesai", listOf("DT-910", "EX-960"), open.map { it.unit })
        assertEquals("rem blong", open[0].why)
        assertEquals(BdJob.SERVICE, open[1].job)
        val recap = BdRecap.of(list, java.time.LocalDate.of(2026, 12, 3), BdShift.DAY, zone)
        assertTrue("service selesai bukan RFU kerusakan", recap.closed.isEmpty())
    }

    @Test fun belumRfuMenurutDuaShiftTerakhir() {
        val list = rec("DT 910 BD rem blong jam 08.00", at(1, 8, 5)) + rec("DT 920 BD kopling slip jam 20.00", at(2, 20, 5))
        assertEquals(listOf("DT-920"), BdStory.openNow(list, now, zone).map { it.unit })
    }

    @Test fun menujuWorkshopBelumBd_masalahnyaDiingatSaatTiba() {
        val jalan = rec("DT 930 rem kurang pakem, unit otw workshop", at(3, 8, 0))
        assertEquals(BdStatus.RUNNING, jalan.single().status)
        assertTrue("belum BD selama masih jalan", BdStory.episodes(jalan, zone).isEmpty())
        val tiba = BdStory.episodes(jalan + rec("DT 930 sudah tiba di workshop", at(3, 9, 10)), zone).single()
        assertEquals("BD mulai saat tiba", at(3, 9, 10), tiba.startedAt)
        assertEquals("rem kurang pakem", tiba.why)
        // Temuan kemarin bukan sebab BD hari ini.
        val lama = BdStory.episodes(rec("DT 930 rem kurang pakem, unit otw workshop", at(2, 8, 0)) + rec("DT 930 sudah tiba di workshop", at(3, 9, 10)), zone).single()
        assertEquals("problem tidak tertulis", lama.why)
    }

    @Test fun jamMulaiHanyaKurangBilaLaporanBdNyaTidakAda() {
        fun kurang(list: List<BdRecord>): List<BdPart> {
            val e = BdStory.episodes(list, zone).single()
            return e.last.let { BdStory.lacking(it.missing, it.status, e) }
        }
        val bd = rec("DT 940 BD rem blong", at(3, 8, 20))
        assertEquals("jam pesannya dipakai sebagai mulai BD", emptyList<BdPart>(), kurang(bd))
        assertEquals(emptyList<BdPart>(), kurang(bd + rec("DT 940 ready jam 10.40", at(3, 10, 42))))
        assertEquals(listOf(BdPart.MULAI, BdPart.PROBLEM), kurang(rec("DT 940 ready jam 10.40", at(3, 10, 42))))
    }

    /** Kebiasaan di grup: operatornya menulis ready dulu, laporan mekaniknya menyusul. Tetap satu kejadian, bukan BD 2x. */
    @Test fun readyOperatorDanLaporanMekanikSatuKejadian() {
        val bd = rec("DT 950 rem blong", at(3, 8, 20))
        val ready = rec("DT 950 ready", at(3, 10, 42), "Tono")
        val mekanik = rec("Code Unit : DT 950\nHM/KM : 5141\nSTART : 08.45\nFINISH : 10.35\nLocation : Workshop\nProblem : Rem blong\nTindakan : Ganti brake chamber\nMP : Dedi, Yoga\nStatus : RFU", at(3, 11, 30), "Dedi")
        for (list in listOf(bd + ready + mekanik, bd + mekanik.map { it.copy(sentAt = at(3, 10, 40)) } + ready)) {
            val e = BdStory.episodes(list, zone).single()
            assertEquals("jam BD memakai laporan pertama", at(3, 8, 20), e.startedAt)
            assertEquals("jam selesai memakai jam mekanik", at(3, 10, 35), e.endedAt)
            assertEquals("Ganti brake chamber", e.action)
            assertEquals("Dedi, Yoga", e.mechanic)
            assertEquals(3, e.events.size)
        }
        // Laporan BD-nya tidak pernah masuk: jam mulainya dari mekanik.
        BdStory.episodes(ready + mekanik, zone).single().let { assertEquals(at(3, 8, 45) to at(3, 10, 35), it.startedAt to it.endedAt); assertTrue(it.startWritten) }
        // BD kedua hari itu tetap kejadian lain, dengan atau tanpa laporan BD-nya.
        val lagi = rec("Code Unit : DT 950\nSTART : 13.10\nFINISH : 14.00\nProblem : Kopling slip\nTindakan : Stel kopling\nStatus : RFU", at(3, 14, 10), "Dedi")
        assertEquals(2, BdStory.episodes(bd + ready + mekanik + lagi, zone).size)
        assertEquals(2, BdStory.episodes(bd + ready + rec("DT 950 BD kopling slip", at(3, 13, 0)) + lagi, zone).size)
        assertEquals("ready keesokan harinya", 2, BdStory.episodes(bd + ready + rec("DT 950 ready", at(4, 9, 0)), zone).size)
    }

    @Test fun masalahYangDilaporkanSebelumTibaMulaiSaatTiba() {
        val lapor = rec("DT 960 rem kurang pakem", at(3, 8, 0))
        val tiba = rec("DT 960 sudah tiba di workshop", at(3, 8, 50))
        assertEquals(at(3, 8, 50), BdStory.episodes(lapor + tiba, zone).single().startedAt)
        // Yang ditulis BD memang sudah BD, dan yang jamnya tertulis tidak digeser.
        assertEquals(at(3, 8, 0), BdStory.episodes(rec("DT 960 BD rem blong", at(3, 8, 0)) + tiba, zone).single().startedAt)
        assertEquals(at(3, 7, 40), BdStory.episodes(rec("DT 960 rem kurang pakem jam 07.40", at(3, 8, 0)) + tiba, zone).single().startedAt)
        assertEquals("sesudah lama dikerjakan", at(3, 8, 0), BdStory.episodes(lapor + rec("DT 960 sudah tiba di workshop", at(3, 12, 0)), zone).single().startedAt)
    }

    @Test fun waktuKejadian() {
        assertEquals(at(3, 8, 15), BdStory.at("08.15", at(3, 8, 20), zone))
        assertEquals("jam semalam", at(2, 23, 50), BdStory.at("23.50", at(3, 0, 30), zone))
        assertNull(BdStory.at("tidak ada", at(3, 8, 0), zone))
    }

    @Test fun rekapShift() {
        val r = BdRecap.of(records, java.time.LocalDate.of(2026, 12, 3), BdShift.DAY, zone)
        assertEquals(3, r.counts[BdCategory.BD])
        assertEquals(1, r.counts[BdCategory.RFU])
        assertEquals(1, r.counts[BdCategory.CONTINUE])
        assertEquals(1, r.counts[BdCategory.GREASING])
        assertEquals(setOf("EX-950", "DT-205"), r.open.map { it.unit }.toSet())
        assertEquals("hanya yang kedua jamnya tertulis", 145 * 60_000L, r.averageRepairMs)
        val text = r.text(now, zone)
        assertTrue(text, text.contains("*Belum RFU (2)*") && text.contains("- DT-901 10.40: ganti relay retarder"))
    }
}
