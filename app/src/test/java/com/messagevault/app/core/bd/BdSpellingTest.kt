package com.messagevault.app.core.bd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class BdSpellingTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private val now = ZonedDateTime.of(2026, 12, 30, 9, 20, 0, 0, zone).toInstant().toEpochMilli()

    private val list = BdKnowledge.parse(
        """{"built":"2026-12-30T00:00:00Z","source":"uji","units":{"DT-917":{"hm":6590,"pos":["Kawasan"],"n":9},"EX-917":{"hm":2100,"pos":["CE 3"],"n":4},
        "DT-919":{"hm":5000,"n":3},"EX-919":{"hm":900,"n":5},"EX-930":{"hm":800,"n":2},"DT-921":{"hm":7000,"n":8}},"manpower":[["Surya Uji Radiatorr","REGU","M1","Mekanik",1]]}"""
    )

    private fun judge(text: String, knowledge: BdKnowledge? = list, extra: List<String> = emptyList()) = BdFilter.classify(BdInput(text, now, zone, knowledge = knowledge, extraUnitPrefixes = extra))
    private fun sheet(text: String, r: BdResult = judge(text)) = BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift).first()

    private val form = """
        🚨 LAPORAN KERUSAKAN UNIT / BREAKDOWN REPORT 🚨

        📅 Hari / Tanggal: 30/12/2026
        👷‍♂️OPERATOR :Surya Uji
        🚜 Unit No. :917
        ⏱️ Hour Meter (HM): 6600.2
        📍 Lokasi / Posis: KAWASAN
        👨‍💼 Pengawas Lapangan: pak UJI
        ❌ PROBLEM / KENDA: BB POS 8 NO 12
    """.trimIndent()

    @Test
    fun formulirBanBocorDariDriver() {
        val r = judge(form)
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(BdStatus.BD, r.status)
        // hanya nomornya yang ditulis; bannya bocor, jadi bukan EX-917
        assertEquals(listOf("DT-917"), r.units.map { it.code })
        assertNull(r.unitAsk)
        assertTrue(r.reasons.toString(), r.reasons.any { it == "\"BB\" dibaca ban bocor" })
        val s = sheet(form, r)
        val p = s[BdPart.PROBLEM]!!
        assertEquals("Tyre Pos 8 No 12 Leak", p.value)
        assertEquals("ditulis \"BB POS 8 NO 12\", BB artinya ban bocor", p.note)
        assertEquals("BB POS 8 NO 12", form.substring(p.range!!))
        assertEquals("KAWASAN", s.value(BdPart.LOKASI))
        assertEquals("Surya Uji", s.value(BdPart.OPERATOR))
        assertEquals("6600.2", s.value(BdPart.HM))
    }

    @Test
    fun singkatanDiKalimatBiasa() {
        for (t in listOf("DT 917 BB pos 8 no 12 di kawasan", "917 bb pos 8 no 12", "BB DT 917 pos 8 no 12", "BB 917 pos 8 no 12")) {
            val r = judge(t)
            assertEquals(t, BdVerdict.LAPORAN, r.verdict)
            assertEquals(t, listOf("DT-917"), r.units.map { it.code })
            assertEquals(t, "Tyre Pos 8 No 12 Leak", sheet(t, r).value(BdPart.PROBLEM))
        }
        // nama tempat dan bahan bakar bukan ban bocor
        assertEquals(BdVerdict.OBROLAN, judge("Muat di BB pos 3 DT 917 aman").verdict)
        assertNull(BdSpelling.read("solar bb 200 liter"))
        // yang ditulis lengkap tetap seperti tulisannya
        assertEquals("ban bocor pos 5", sheet("DT 917 ban bocor pos 5").value(BdPart.PROBLEM))
    }

    @Test
    fun istilahSalahKetikDibacaDanDisebut() {
        val t = "DT 921 over hit di CE 4"
        val r = judge(t)
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertTrue(r.reasons.toString(), "\"over hit\" dibaca over heat" in r.reasons)
        val p = sheet(t, r)[BdPart.PROBLEM]!!
        assertEquals("over heat", p.value)
        assertEquals("ditulis \"over hit\"", p.note)
        assertEquals("over hit", t.substring(p.range!!))

        val f = "LAPORAN KERUSAKAN\nUNIT : DT 921\nOPERATOR : Sprocet Uji\nPROBLEM : Baut *TogRoad* Kiri Longgar\nACTION : Retorque Baut Toqrut\nSTATUS : CONTINUE"
        val s = sheet(f)
        assertEquals("Baut Torque Rod Kiri Longgar", s.value(BdPart.PROBLEM))
        assertEquals("ditulis \"Baut TogRoad Kiri Longgar\"", s[BdPart.PROBLEM]!!.note)
        assertEquals("Retorque Baut Torque Rod", s.value(BdPart.TINDAKAN))
        // nama operator bukan istilah, walaupun mirip
        assertEquals("Sprocet Uji", s.value(BdPart.OPERATOR))
        // isian yang dibetulkan pengguna tidak diubah lagi
        val r2 = judge(f)
        assertEquals("togroad", BdReader.read(f, r2.units, r2.job, r2.status, edits = mapOf(BdPart.PROBLEM to "togroad")).first().value(BdPart.PROBLEM))
        // tanda petik saja tidak perlu disebut
        assertNull(sheet("DT 921 cant start")[BdPart.PROBLEM]!!.note)
        assertFalse(judge("DT 921 cant start").reasons.any { "dibaca" in it })
    }

    @Test
    fun namaOrangDiDaftarTidakDibetulkan() {
        assertTrue(list.isName("radiatorr"))
        assertNull(BdSpelling.read("DT 921 dikerjakan radiatorr", isName = list::isName))
        assertNotNull(BdSpelling.read("DT 921 radiatorr bocor"))
    }

    @Test
    fun banDiUnitYangMemakaiTrackDitanyakan() {
        val r = judge("EX 919 ban bocor pos 5")
        assertEquals(BdVerdict.LAPORAN, r.verdict)
        assertEquals(listOf("EX-919"), r.units.map { it.code })
        val ask = r.unitAsk!!
        assertEquals(listOf("DT-919", "EX-919"), ask.options)
        assertEquals("EX-919 excavator, memakai track, jadi tidak punya ban. Mungkin maksudnya DT-919", ask.note)
        assertTrue(ask.note in r.flags)
        // singkatannya juga, dan yang tidak punya kembaran beroda
        assertEquals(listOf("DT-919", "EX-919"), judge("EX 919 BB pos 5").unitAsk?.options)
        assertEquals(listOf("EX-930"), judge("EX 930 ganti ban pos 2").unitAsk?.options)
        assertTrue(judge("EX 930 ganti ban pos 2").unitAsk!!.note.endsWith("Cek nomor unitnya"))
        // salah tulis kali itu saja: tidak diingat sebagai arti tulisannya
        for (code in listOf("DT-919", "EX-919")) assertNull(BdUnitSense.lesson(ask, code, setOf("EX-919")).entry)
        // yang memang milik excavator, dan ban milik truk, tidak ditanyakan
        assertNull(judge("EX 919 bucket patah").unitAsk)
        assertNull(judge("DT 919 ban bocor pos 5").unitAsk)
        // tanpa daftar unit tetap ditanyakan
        assertEquals(listOf("DT-919", "EX-919"), judge("EX 919 ban bocor pos 5", knowledge = null).unitAsk?.options)
    }

    @Test
    fun jawabannyaSamaDenganWebsite() {
        val wrong = EjaanBersama.wrong()
        assertTrue(wrong.take(20).joinToString("\n") + "\n(${wrong.size} berbeda)", wrong.isEmpty())
    }

    @Test
    fun contohLaporanTorqueRod() {
        val p = BdSpelling.fix("Baut TogRoad Kiri Longgar")
        assertEquals("Baut Torque Rod Kiri Longgar", p.text)
        assertEquals(listOf(BdSpelling.Change("TogRoad", "Torque Rod")), p.changes)
        assertEquals("Retorque Baut Torque Rod", BdSpelling.fix("Retorque Baut Toqrut").text)
        assertEquals("Tyre Pos 8 No 12 Leak", BdSpelling.tyre("BB POS 8 NO 12").text)
    }

    @Test
    fun yangBenarTidakDisentuh() {
        for (s in listOf("Rem blong di tanjakan", "Lampu kabin mati", "Ganti filter solar", "Tidak bisa start", "Unit normal kembali", "Bearing hub kiri aus", "Operasi kembali jam 10.20", "KM20A", "12"))
            assertEquals(s, BdSpelling.fix(s).text)
        // nama orang yang dikenal tidak pernah diganti
        assertEquals("Radiatorr", BdSpelling.fix("Radiatorr") { it == "radiatorr" }.text)
    }
}
