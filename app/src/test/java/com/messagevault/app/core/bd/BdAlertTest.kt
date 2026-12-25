package com.messagevault.app.core.bd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BdAlertTest {
    private fun item(unit: String?, label: String, headline: String?, at: Long, sender: String = "Budi") = BdAlertItem(unit, label, headline, sender, at)

    @Test fun satuLaporan() {
        val t = BdAlert.text(listOf(item("DT 901", "BD", "Rem blong", 10)), locked = false)!!
        assertEquals("DT 901 BD", t.title)
        assertEquals("Rem blong, dari Budi", t.text)
        assertEquals("Salin", t.copy)
        assertTrue(t.lines.isEmpty())
    }

    @Test fun beberapaLaporanYangTerbaruDiJudul() {
        val t = BdAlert.text(listOf(item("DT 901", "BD", "Rem blong", 10), item("EX 777", "RFU", null, 30), item(null, "BD", "Tidak bisa start", 20)), locked = false)!!
        assertEquals("EX 777 RFU", t.title)
        assertEquals("problem tidak tertulis. 3 laporan belum disalin", t.text)
        assertEquals("Salin 3 laporan", t.copy)
        assertEquals(listOf("EX 777 RFU: problem tidak tertulis", "Unit belum jelas BD: Tidak bisa start", "DT 901 BD: Rem blong"), t.lines)
    }

    @Test fun daftarPanjangDiringkas() {
        val t = BdAlert.text((1..9).map { item("DT 90$it", "BD", "Ban bocor", it.toLong()) }, locked = false)!!
        assertEquals(7, t.lines.size)
        assertEquals("dan 3 lagi", t.lines.last())
        assertEquals("DT 909 BD: Ban bocor", t.lines.first())
    }

    @Test fun kunciAplikasiMenyalaIsinyaTidakDitulis() {
        val t = BdAlert.text(listOf(item("DT 901", "BD", "Rem blong", 10), item("EX 777", "RFU", "Hose bocor", 30)), locked = true)!!
        assertNull(t.copy)
        for (word in listOf("901", "777", "Rem", "Hose", "Budi")) assertFalse(word, (t.title + t.text + t.lines).contains(word))
        assertEquals("2 laporan belum disalin", t.text)
    }

    @Test fun yangSudahTerkirimTidakPerluDisalin() {
        val sent = item("DT 901", "BD", "Rem blong", 10).copy(sent = true)
        val one = BdAlert.text(listOf(sent), locked = false)!!
        assertEquals("Rem blong, dari Budi. Sudah terkirim ke Base Control", one.text)
        assertNull(one.copy)
        assertEquals("Sudah terkirim ke Base Control", BdAlert.text(listOf(sent), locked = true)!!.text)
        val mixed = BdAlert.text(listOf(sent, item("EX 777", "RFU", "Hose bocor", 5)), locked = false)!!
        assertEquals("Rem blong. Sudah terkirim ke Base Control, 1 laporan lain belum", mixed.text)
        assertEquals("hanya yang belum terkirim", "Salin", mixed.copy)
        assertEquals("Hose bocor. 1 laporan belum disalin", BdAlert.text(listOf(sent, item("EX 777", "RFU", "Hose bocor", 15)), locked = false)!!.text)
    }

    @Test fun unitYangBelumPastiDitanyakan() {
        val ask = BdAlertItem(null, "BD", "Tidak bisa start", "Budi", 40, ask = "Merah 950", options = listOf("EX-950", "DT-950"), id = 7)
        val one = BdAlert.text(listOf(ask), locked = false)!!
        assertEquals("Unit \"Merah 950\" yang mana?", one.title)
        assertEquals("BD: Tidak bisa start, dari Budi", one.text)
        assertNull("belum bisa disalin", one.copy)
        assertEquals(7L, one.ask?.id)
        val more = BdAlert.text(listOf(ask, item("DT 901", "BD", "Rem blong", 10)), locked = false)!!
        assertEquals("BD: Tidak bisa start. 2 laporan belum disalin", more.text)
        assertEquals("hanya yang unitnya sudah pasti", "Salin", more.copy)
        assertEquals(listOf("\"Merah 950\" (unit?) BD: Tidak bisa start", "DT 901 BD: Rem blong"), more.lines)
        val locked = BdAlert.text(listOf(ask), locked = true)!!
        assertNull(locked.ask)
        assertFalse((locked.title + locked.text).contains("950"))
        // Yang ditanyakan lebih lama daripada laporan terbaru: judulnya tetap laporan terbaru.
        assertNull(BdAlert.text(listOf(ask.copy(sentAt = 5), item("DT 901", "BD", "Rem blong", 10)), locked = false)!!.ask)
    }

    @Test fun readyTanpaUnitMenanyakanUnitnya() {
        val ask = BdAlertItem(null, "RFU", "Ready per jam sekarang", "Rudi", 200, ask = "", options = listOf("DT-901", "EX-950"), id = 7)
        val t = BdAlert.text(listOf(ask, item("DT-905", "BD", "rem blong", 100)), locked = false)!!
        assertEquals("RFU untuk unit yang mana?", t.title)
        assertEquals("RFU: Ready per jam sekarang. 2 laporan belum disalin", t.text)
        assertEquals("Unit belum jelas RFU: Ready per jam sekarang", t.lines.first())
        assertEquals(7L, t.ask!!.id)
    }

    @Test fun tanpaLaporanTanpaKabar() = assertNull(BdAlert.text(emptyList(), locked = false))
}
