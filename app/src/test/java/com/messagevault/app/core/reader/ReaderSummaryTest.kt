package com.messagevault.app.core.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSummaryTest {
    private val hour = 3_600_000L
    private val now = 1_766_500_000_000L
    private val facts = ReaderFacts(
        now = now, permission = true, connected = true, groupsSelected = 1, groupsWaiting = 1, groupsKnown = 3, lastNotificationAt = now - 60_000, listeningSince = now - 90 * hour,
        lastReadAt = now - 5 * 60_000, read24h = 12, hidden24h = 2, readSinceHidden = 4, lastHiddenAt = now - 2 * hour, groupsSetToAll = false
    )

    @Test fun angkaSaja() {
        val text = ReaderSummary.text(
            "MessageVault 2.1.0 (14), samsung SM-S731B, Android 16", facts,
            listOf(SummaryGroup(false, false, 40, 0, 11, 7, now - hour), SummaryGroup(true, false, 12, 2, 4, 1, now - 5 * 60_000), SummaryGroup(true, true, 0, 0, 0, 0, 0)),
            mapOf("LAPORAN" to 3, "OBROLAN" to 8), testAt = now - 3 * hour, skipped = "Notifikasi ringkasan grup", errors = 1, lastError = "NumberFormatException: For input string: \"DT 901 Budi\""
        )
        val lines = text.lines()
        assertEquals("MessageVault 2.1.0 (14), samsung SM-S731B, Android 16", lines[0])
        assertTrue(text, lines[1].startsWith("Masalah: Android menyembunyikan 2 pesan; Setel grup laporannya ke Semua"))
        assertTrue(text, text.contains("Grup dikenali: 3, dipilih: 1, menunggu: 1, semua grup: tidak, disetel Semua: tidak"))
        assertTrue(text, text.contains("24 jam: terbaca 12, disembunyikan 2 (sesudahnya terbaca 4), laporan 3, perlu cek 0, bukan laporan 8"))
        // Yang dibaca ditulis lebih dulu.
        assertTrue(text, text.contains("Grup 1 (dibaca): 12 pesan dari 4 orang (1 bukan kontak), 2 disembunyikan, terakhir 5 menit lalu"))
        assertTrue(text, text.contains("Grup 2 (menunggu): 0 pesan dari 0 orang (0 bukan kontak), 0 disembunyikan, terakhir belum pernah"))
        assertTrue(text, text.contains("Grup 3 (tidak dibaca): 40 pesan"))
        assertTrue(text, text.endsWith("Error: 1, terakhir: NumberFormatException"))
        assertFalse("keterangan kesalahan bisa mengutip isi pesan", text.contains("Budi"))
    }

    @Test fun belumPernahApaApa() {
        val text = ReaderSummary.text("MessageVault", ReaderFacts(now = now), emptyList(), emptyMap(), testAt = 0, skipped = null, errors = 0, lastError = null)
        assertTrue(text, text.contains("Izin baca: tidak, pembaca menyala: ya, tersambung: belum pasti"))
        assertTrue(text, text.contains("Notifikasi WhatsApp terakhir: belum pernah"))
        assertTrue(text, text.contains("Tes baca: belum pernah"))
        assertTrue(text, text.endsWith("Error: 0"))
    }
}
