package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdInput
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdReader
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdVerdict
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pertanyaan harian Base Control yang ada batas angkanya: BD 2x, BD di atas 2 jam, total jam, dan sejenisnya. Semua data fiktif. */
class ChatDailyTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private fun at(d: Int, h: Int, m: Int) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private val now = at(25, 14, 20)
    private var id = 0L

    private fun report(t: Long, sender: String, text: String): List<BdRecord> {
        val r = BdFilter.classify(BdInput(text, t, zone))
        id++
        return BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift).map { s ->
            BdRecord(
                id, s.value(BdPart.UNIT), s.status, s.job, t, r.shiftDate, r.shift, s.value(BdPart.MULAI), s.value(BdPart.SELESAI), s.value(BdPart.PROBLEM), s.value(BdPart.TINDAKAN), s.value(BdPart.TUNGGU), s.value(BdPart.LOKASI),
                s.value(BdPart.MEKANIK), s.value(BdPart.HM), sender, "Grup BD Uji", text, r.verdict == BdVerdict.CEK, s.missing
            )
        }
    }

    private val records = listOf(
        report(at(24, 9, 5), "Tono Uji", "DT 905 BD ban pecah jam 09.00 di km 7"), report(at(24, 9, 50), "Tono Uji", "DT 905 RFU jam 09.45 ganti ban"),
        report(at(24, 21, 15), "Rudi Uji", "DT 903 BD kopling slip jam 21.00 di workshop"),
        report(at(25, 7, 35), "Tono Uji", "DT 901 BD rem blong jam 07.30 di km 12"), report(at(25, 9, 0), "Tono Uji", "DT 901 RFU jam 08.50 ganti kampas rem"),
        report(at(25, 10, 5), "Budi Uji", "DT 905 BD radiator bocor jam 10.00"), report(at(25, 13, 10), "Tono Uji", "DT 901 BD hose bocor jam 13.00 di km 3"),
        report(at(25, 13, 30), "Seno Uji", "EX 950 RFU jam 13.20 ganti seal boom")
    ).flatten()
    private val engine = ChatEngine { t ->
        val r = BdFilter.classify(BdInput(t, now, zone))
        ChatJudged(t, r.verdict, r.units.map { it.code }, BdCategory.of(r.job, r.status).label, null, r.reasons)
    }

    private fun ask(q: String, list: List<BdRecord> = records) = engine.reply(q, ChatMemory(), ChatFacts(list, now, zone))
    private fun units(q: String) = ask(q).lines.map { it.title }

    /** BD 2x = unit yang BD dua kali atau lebih di hari itu, dan semua kejadiannya ditulis. */
    @Test
    fun bdDuaKaliDihitungPerHari() {
        for (q in listOf("unit yang bd 2x hari ini", "bd 2 kali hari ini", "unit apa saja yang BD dua kali", "unit yang bd lebih dari sekali hari ini")) ask(q).let { r ->
            assertEquals(q, listOf("DT-901"), r.lines.map { it.title })
            assertTrue(r.lines.single().detail, "2 kali" in r.lines.single().detail && "rem blong 07.30–08.50" in r.lines.single().detail && "hose bocor 13.00, belum RFU" in r.lines.single().detail)
        }
        // DT 905 BD di dua hari yang berbeda: bukan BD 2x, tetapi disebut berulang.
        assertTrue(ask("unit yang bd 2x kemarin").text.startsWith("Tidak ada unit yang BD 2 kali atau lebih (kemarin)"))
        assertEquals(listOf("DT-901"), units("unit bd 2x minggu ini"))
        ask("unit bd 2x minggu ini", records.filter { it.unit != "DT-901" }).let { r ->
            assertTrue(r.text, "Yang berulang di hari berbeda" in r.text)
            assertEquals(listOf("DT-905"), r.lines.map { it.title })
        }
        assertTrue(ask("unit bd 3x hari ini").lines.isEmpty())
        // "berapa kali" menanyakan jumlahnya, dan laporan yang ditempel bukan pertanyaan.
        assertFalse("BD 2 kali atau lebih" in ask("dt 901 sudah berapa kali bd").text)
    }

    @Test
    fun bdDiAtasBatasJam() {
        for (q in listOf("unit yang bd di atas 2 jam", "bd diatas 2 jam", "unit apa saja yang bd lebih dari dua jam", "rekap unit bd di atas 2 jam")) assertEquals(q, listOf("DT-903", "DT-905"), units(q))
        assertEquals("yang mulainya kemarin tetapi masih BD ikut", "DT-903", units("bd lebih dari 10 jam hari ini").single())
        assertEquals(listOf("DT-905"), units("bd di bawah 1 jam kemarin"))
        assertEquals(setOf("DT-901"), units("bd kurang dari 90 menit hari ini").toSet())
        assertTrue(ask("exa yang bd lebih dari 3 jam").text.startsWith("Tidak ada BD di atas 3 jam"))
    }

    @Test
    fun disusunkanUntukDikirim() {
        ask("buatkan laporan bd 2x hari ini").memory.draft!!.let { assertTrue(it, it.startsWith("Izin melaporkan 1 unit BD 2 kali atau lebih (hari ini):") && "- DT 901: 2 kali" in it) }
        assertTrue("- DT 903: kopling slip" in ask("buatkan laporan bd di atas 2 jam").memory.draft!!)
        ask("tolong laporkan unit bd diatas 2 jam ke pengawas").let { r -> assertTrue(r.text, "- DT 903" in r.memory.draft!! && "- DT 905" in r.memory.draft!! && "tidak bisa mengirim sendiri" in r.after!!) }
        assertTrue("pesan orang tetap dibalas", ask("balas pesan ini: pak unit yang bd di atas 2 jam apa saja?").text.startsWith("Balasannya"))
        assertNull("tidak ada isinya, tidak ada yang disusun", ask("buatkan laporan bd 3x").memory.draft)
    }

    @Test
    fun totalPerbandinganDanJam() {
        assertTrue(ask("berapa total jam bd dt 901").text.startsWith("DT-901 berhenti total 2 j 40 m dari 2 kejadian BD"))
        assertTrue(ask("dt 903 sama dt 901 mana yang lebih sering rusak").text.startsWith("DT-901 lebih sering, 2 kali BD"))
        assertEquals(listOf("EX-950"), units("rfu yang tidak ada bd nya"))
        assertEquals(listOf("DT-905", "DT-901"), units("laporan jam 8 sampai jam 11"))
        assertEquals(listOf("DT-903"), units("laporan bd jam 20.00 sampai 23.00 kemarin"))
        assertEquals("menampilkan, bukan mengirim", setOf("DT-903", "DT-905", "DT-901"), units("kirimkan data unit bd ke saya").toSet())
    }

    /** Laporan grup yang menyebut angka serupa tetap dibaca sebagai laporan. */
    @Test
    fun laporanTidakTertukar() {
        for (t in listOf("DT 907 BD ban bocor 2x jam 10.00 di km 3", "DT 908 bd sudah lebih dari 2 jam menunggu part")) assertFalse(t, "kali atau lebih" in ask(t).text || "di atas 2 jam (" in ask(t).text)
        assertEquals("Dari 08.00 sampai 10.30 lamanya 2 j 30 m, atau 150 menit.", ask("dari jam 08.00 sampai jam 10.30 berapa lama").text)
    }
}
