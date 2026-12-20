package com.messagevault.app.core

import com.messagevault.app.core.SimulatedNotifications.MONITORED
import com.messagevault.app.core.SimulatedNotifications.groupChat
import com.messagevault.app.core.SimulatedNotifications.msg
import com.messagevault.app.core.SimulatedNotifications.privateChat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RevocationDetectorTest {

    private fun capture(s: NotificationSnapshot) =
        NotificationInterpreter.interpret(s, MONITORED) as Interpretation.Capture

    @Test
    fun pengirimMenarikPesanSetelahDiarsipkan_terdeteksiKuat() {
        val detector = RevocationDetector()
        detector.update(capture(privateChat(msg("Budi", "Pinjam uang 500 ribu", 0), msg("Budi", "Besok kuganti", 5))))
        // WhatsApp memperbarui notifikasi: pesan pertama berganti menjadi placeholder.
        val result = detector.update(
            capture(privateChat(msg("Budi", "Pesan ini telah dihapus", 0), msg("Budi", "Besok kuganti", 5)))
        )
        assertEquals(1, result.paired.size)
        val (placeholder, original) = result.paired.single()
        assertEquals(SimulatedNotifications.T0, placeholder.timestamp)
        assertTrue(original.fingerprintSource.endsWith("|Pinjam uang 500 ribu"))
        assertTrue(result.vanished.isEmpty())
    }

    @Test
    fun placeholderDenganWaktuBerbeda_tetapDipasangkanLewatPengirim() {
        val detector = RevocationDetector()
        detector.update(capture(privateChat(msg("Budi", "Rahasia", 0), msg("Budi", "Lainnya", 5))))
        val result = detector.update(
            capture(privateChat(msg("Budi", "Lainnya", 5), msg("Budi", "This message was deleted", 9)))
        )
        assertEquals(1, result.paired.size)
        assertTrue(result.paired.single().second.fingerprintSource.endsWith("|Rahasia"))
    }

    @Test
    fun pesanHilangDariTengahTanpaPlaceholder_hanyaKemungkinan() {
        val detector = RevocationDetector()
        detector.update(
            capture(groupChat(msg("Ani", "Satu", 0), msg("Rudi", "Dua", 10), msg("Ani", "Tiga", 20)))
        )
        val result = detector.update(capture(groupChat(msg("Ani", "Satu", 0), msg("Ani", "Tiga", 20))))
        assertTrue(result.paired.isEmpty())
        assertEquals(1, result.vanished.size)
        assertTrue(result.vanished.single().fingerprintSource.endsWith("|Dua"))
    }

    @Test
    fun pesanTerlamaTergeserBatasNotifikasi_tidakDianggapDitarik() {
        val detector = RevocationDetector()
        detector.update(capture(groupChat(msg("Ani", "Satu", 0), msg("Rudi", "Dua", 10), msg("Ani", "Tiga", 20))))
        val result = detector.update(
            capture(groupChat(msg("Rudi", "Dua", 10), msg("Ani", "Tiga", 20), msg("Rudi", "Empat", 30)))
        )
        assertTrue(result.isEmpty)
    }

    @Test
    fun notifikasiPertamaKali_placeholderTidakBerpasangan() {
        val detector = RevocationDetector()
        val result = detector.update(capture(privateChat(msg("Budi", "Pesan ini telah dihapus", 0))))
        assertTrue(result.paired.isEmpty())
        assertEquals(1, result.unpairedPlaceholders.size)
    }

    @Test
    fun pembaruanIdentik_tidakMenghasilkanApaPun() {
        val detector = RevocationDetector()
        val s = privateChat(msg("Budi", "Halo", 0))
        detector.update(capture(s))
        assertTrue(detector.update(capture(s)).isEmpty)
    }
}
