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

    @Test fun tanpaLaporanTanpaKabar() = assertNull(BdAlert.text(emptyList(), locked = false))
}
