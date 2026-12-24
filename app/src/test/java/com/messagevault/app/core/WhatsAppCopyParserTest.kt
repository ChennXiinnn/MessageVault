package com.messagevault.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class WhatsAppCopyParserTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private fun at(day: Int, hour: Int, minute: Int, month: Int = 12, year: Int = 2026) = LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
    private val now = at(24, 18, 0)

    @Test fun beberapaPesan_keduaBentukTanggal() {
        val p = WhatsAppCopyParser.parse(
            "[17.05, 24/12/2026] Tono: DT 901 BD rem blong\ndi km 12\n[24/12 17.10] ~ Dedi: DT 901 RFU\n[5:15 PM, 12/24/2026] +62 811-0000-0000: EX 950 BD\n[24/12/26, 17.20.11] Rudi: siap", now, zone
        )!!
        assertEquals(listOf(at(24, 17, 5), at(24, 17, 10), at(24, 17, 15), at(24, 17, 20)), p.messages.map { it.timestamp })
        assertEquals(listOf("Tono", "Dedi", "+62 811-0000-0000", "Rudi"), p.messages.map { it.sender })
        assertEquals("DT 901 BD rem blong\ndi km 12", p.messages[0].body)
    }

    @Test fun satuPesanTanpaKepala_dianggapSekarang() {
        val p = WhatsAppCopyParser.parse("*Shift: 1 (day)*\nCode Unit : ST 90\nFINISH : 16.15", now, zone)!!
        assertEquals(1, p.messages.size)
        assertEquals(now, p.messages[0].timestamp)
        assertEquals("*Shift: 1 (day)*\nCode Unit : ST 90\nFINISH : 16.15", p.messages[0].body)
        assertNull(WhatsAppCopyParser.parse("  \n ", now, zone))
    }

    @Test fun tanpaTahun_danPesanKembar() {
        val p = WhatsAppCopyParser.parse("[31/12 23.00] Tono: DT 901 BD\n[31/12 23.00] Tono: DT 901 BD", at(2, 8, 0, 1, 2027), zone)!!
        assertEquals(at(31, 23, 0), p.messages[0].timestamp)
        assertEquals(listOf(0, 1), p.messages.map { it.sequenceIndex })
    }

    @Test fun tanggalMustahilBukanKepala() {
        val p = WhatsAppCopyParser.parse("[99/99 17.10] Dedi: DT 901 RFU", now, zone)!!
        assertEquals(1, p.messages.size)
        assertEquals("[99/99 17.10] Dedi: DT 901 RFU", p.messages[0].body)
    }
}
