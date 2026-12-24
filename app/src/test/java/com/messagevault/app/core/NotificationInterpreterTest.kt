package com.messagevault.app.core

import com.messagevault.app.core.SimulatedNotifications.MONITORED
import com.messagevault.app.core.SimulatedNotifications.groupChat
import com.messagevault.app.core.SimulatedNotifications.msg
import com.messagevault.app.core.SimulatedNotifications.privateChat
import com.messagevault.app.core.SimulatedNotifications.snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationInterpreterTest {

    private fun capture(s: NotificationSnapshot): Interpretation.Capture {
        val result = NotificationInterpreter.interpret(s, MONITORED)
        assertTrue("Harus menghasilkan Capture, didapat: $result", result is Interpretation.Capture)
        return result as Interpretation.Capture
    }

    private fun skipReason(s: NotificationSnapshot): SkipReason {
        val result = NotificationInterpreter.interpret(s, MONITORED)
        assertTrue("Harus dilewati, didapat: $result", result is Interpretation.Skip)
        return (result as Interpretation.Skip).reason
    }

    @Test
    fun pesanPribadiTunggal_tersimpanDenganPengirimDanWaktu() {
        val c = capture(privateChat(msg("Budi", "Halo, besok jadi rapat?", 0)))
        assertEquals("Budi", c.conversation.title)
        assertFalse(c.conversation.isGroup)
        assertEquals(1, c.messages.size)
        val m = c.messages.single()
        assertEquals("Budi", m.senderName)
        assertEquals("Halo, besok jadi rapat?", m.body)
        assertEquals(MessageType.TEXT, m.type)
        assertEquals(SimulatedNotifications.T0, m.originalTimestamp)
        assertFalse(m.isOutgoing)
        assertTrue(m.contentAvailable)
        assertEquals("com.whatsapp|sc:6281234567890@s.whatsapp.net", c.conversation.keySource)
    }

    @Test
    fun grupDenganBeberapaPesan_semuaPesanTertangkapDanAkhiranJumlahDibuang() {
        val c = capture(
            groupChat(
                msg("Ani", "Selamat pagi semua", 0),
                msg("Rudi", "Pagi!", 30),
                msg("Ani", "📷 Foto arisan kemarin", 60)
            )
        )
        assertTrue(c.conversation.isGroup)
        assertEquals("Keluarga Besar", c.conversation.title)
        assertEquals(3, c.messages.size)
        assertEquals(listOf("Ani", "Rudi", "Ani"), c.messages.map { it.senderName })
        assertEquals(MessageType.IMAGE, c.messages[2].type)
    }

    @Test
    fun grupTerdeteksiDariJudulPercakapanMeskiFlagTidakAda() {
        val s = snapshot(
            title = "Tim Proyek",
            conversationTitle = "Tim Proyek",
            messages = listOf(msg("Sari", "Deadline Jumat", 0), msg("Dodi", "Siap", 5))
        )
        val c = capture(s)
        assertTrue(c.conversation.isGroup)
    }

    @Test
    fun balasanPenggunaLewatNotifikasi_ditandaiSebagaiPesanKeluar() {
        val c = capture(
            privateChat(
                msg("Budi", "Sudah sampai?", 0),
                msg(null, "Sudah, di lobi", 20, self = true)
            )
        )
        val out = c.messages.last()
        assertTrue(out.isOutgoing)
        assertEquals("Anda", out.senderName)
        assertEquals(Fingerprints.SELF_KEY, out.senderKey)
    }

    @Test
    fun ringkasanGrupDanNotifikasiBerjalan_dilewati() {
        assertEquals(SkipReason.GROUP_SUMMARY, skipReason(snapshot(isGroupSummary = true, text = "5 pesan dari 3 chat")))
        assertEquals(SkipReason.ONGOING, skipReason(snapshot(isOngoing = true, title = "WhatsApp", text = "Mencadangkan pesan")))
        assertEquals(SkipReason.CALL, skipReason(snapshot(category = "call", text = "Panggilan suara masuk")))
        assertEquals(SkipReason.SUMMARY_TEXT, skipReason(snapshot(title = "WhatsApp", text = "12 messages from 4 chats")))
        assertEquals(SkipReason.SYSTEM_NOISE, skipReason(snapshot(title = "WhatsApp", text = "Checking for new messages")))
    }

    @Test
    fun aplikasiLain_diabaikan() {
        assertEquals(
            SkipReason.PACKAGE_NOT_MONITORED,
            skipReason(snapshot(packageName = "com.instagram.android", text = "Halo"))
        )
    }

    @Test
    fun whatsappBusiness_didukung() {
        val c = capture(
            snapshot(
                packageName = MonitoredApps.WHATSAPP_BUSINESS,
                messages = listOf(msg("Pelanggan A", "Apakah stok masih ada?", 0))
            )
        )
        assertEquals(MonitoredApps.WHATSAPP_BUSINESS, c.conversation.sourcePackage)
    }

    @Test
    fun notifikasiTanpaIsi_dicatatSebagaiTidakTersedia() {
        val c = capture(snapshot(title = "WhatsApp", text = "1 pesan baru"))
        val m = c.messages.single()
        assertEquals(MessageType.HIDDEN, m.type)
        assertFalse(m.contentAvailable)
        assertEquals("", m.body)
        assertEquals(NotificationInterpreter.HIDDEN_CONVERSATION_TITLE, c.conversation.title)
    }

    @Test
    fun placeholderPenarikan_dipisahkanDariPesanBiasa() {
        val c = capture(
            privateChat(
                msg("Budi", "Pesan pertama", 0),
                msg("Budi", "Pesan ini telah dihapus", 10)
            )
        )
        assertEquals(1, c.messages.size)
        assertEquals(1, c.placeholders.size)
        assertEquals(SimulatedNotifications.T0 + 10_000, c.placeholders.single().timestamp)
    }

    @Test
    fun notifikasiLamaTanpaMessagingStyle_tetapDitangkap() {
        val c = capture(snapshot(title = "Citra", text = "Nanti aku telepon ya", shortcutId = null))
        val m = c.messages.single()
        assertEquals("Citra", m.senderName)
        assertEquals("whatsapp|t:citra", c.conversation.keySource.removePrefix("com."))
    }

    @Test
    fun formatLamaPengirimAtGrup_dipecahDenganBenar() {
        val c = capture(snapshot(title = "Dewi @ Alumni SMA", text = "Reuni tanggal 5", shortcutId = null))
        assertTrue(c.conversation.isGroup)
        assertEquals("Alumni SMA", c.conversation.title)
        assertEquals("Dewi", c.messages.single().senderName)
    }

    @Test
    fun fingerprintStabil_untukPesanYangSamaDiPembaruanBerikutnya() {
        val first = capture(privateChat(msg("Budi", "Halo", 0)))
        val second = capture(privateChat(msg("Budi", "Halo", 0), msg("Budi", "Kamu di mana?", 15)))
        assertEquals(first.messages[0].fingerprintSource, second.messages[0].fingerprintSource)
        assertNotEquals(second.messages[0].fingerprintSource, second.messages[1].fingerprintSource)
    }

    @Test
    fun pesanIdentikDenganWaktuBerbeda_tidakDianggapDuplikat() {
        val c = capture(privateChat(msg("Budi", "ok", 0), msg("Budi", "ok", 1)))
        assertEquals(2, c.messages.map { it.fingerprintSource }.toSet().size)
    }

    @Test
    fun mediaTanpaKeterangan_tetapDicatatSesuaiJenis() {
        val c = capture(privateChat(msg("Budi", null, 0, mime = "image/jpeg")))
        assertEquals(MessageType.IMAGE, c.messages.single().type)
    }

    /**
     * Sidik jari harus bisa dihitung ulang dari data tersimpan (dipakai saat restore backup di HP lain).
     * Jika test ini gagal, backup yang dipulihkan bisa menghasilkan duplikat.
     */
    @Test
    fun fingerprintBisaDihitungUlangDariDataTersimpan() {
        val samples = listOf(
            privateChat(msg("Budi", "Halo", 0), msg(null, "Hai juga", 5, self = true), msg("Budi", "Pesan ini telah dihapus", 9)),
            groupChat(msg("Ani", "📷 Foto", 0), msg("Rudi", null, 3, mime = "image/png")),
            snapshot(title = "WhatsApp", text = "2 new messages")
        )
        for (s in samples) {
            val c = capture(s)
            for (m in c.messages) {
                val recomputed = Fingerprints.forStored(
                    c.conversation.keySource, SourceType.NOTIFICATION, m.type, m.senderName, m.isOutgoing,
                    m.body.ifEmpty { null }, null, 0, m.originalTimestamp
                )
                assertEquals(m.fingerprintSource, recomputed)
            }
            for (p in c.placeholders) {
                val recomputed = Fingerprints.forStored(
                    c.conversation.keySource, SourceType.NOTIFICATION, MessageType.DELETED_PLACEHOLDER,
                    p.senderName, p.isOutgoing, null, null, 0, p.timestamp
                )
                assertEquals(p.fingerprintSource, recomputed)
            }
        }
    }

    @Test
    fun judulBerubahTetapiShortcutSama_kunciPercakapanTetap() {
        val a = capture(privateChat(msg("Budi", "a", 0)))
        val renamed = snapshot(
            title = "Budi Santoso",
            shortcutId = "6281234567890@s.whatsapp.net",
            messages = listOf(msg("Budi Santoso", "b", 5))
        )
        assertEquals(a.conversation.keySource, capture(renamed).conversation.keySource)
    }

    // ---------------------------------------------------------------- isi disembunyikan Android 15+

    /** Bentuk persis yang diterima pendengar biasa di Android 15 saat laporan dikira kode OTP (lihat .github/uji-notif). */
    private fun redacted(text: String, conversation: String? = "Grup BD (3 pesan)", shortcut: String? = "120363000000000001@g.us", system: String? = null) = NotificationSnapshot(
        packageName = MonitoredApps.WHATSAPP, notificationKey = "k", postTime = 5_000, whenTime = 4_000, title = "", text = text, bigText = null, subText = null,
        conversationTitle = conversation, shortcutId = shortcut, isGroupConversation = false, isGroupSummary = false, isOngoing = false, category = "msg", selfDisplayName = "",
        messages = listOf(SnapshotMessage("", text, 4_500, false)), systemHiddenText = system
    )

    @Test fun disembunyikanAndroid_dicatatTanpaIsi() {
        val r = NotificationInterpreter.interpret(redacted("Sensitive notification content hidden"), setOf(MonitoredApps.WHATSAPP)) as Interpretation.Capture
        assertEquals("Grup BD", r.conversation.title)
        assertTrue("grup tetap dikenali walaupun tanda grupnya hilang", r.conversation.isGroup)
        val m = r.messages.single()
        assertEquals(MessageType.REDACTED, m.type)
        assertEquals("", m.body)
        assertFalse(m.contentAvailable)
        assertEquals(4_500, m.originalTimestamp)
    }

    @Test fun disembunyikanAndroid_bahasaLain() {
        // Kalimat HP sendiri dikenali persis; bila kalimatnya tidak dikenal, bentuknya (tanpa nama sama sekali) yang dikenali.
        for (s in listOf(redacted("Konten notifikasi sensitif disembunyikan"), redacted("Kalimat bahasa apa pun"), redacted("Isi rahasia", system = "Isi rahasia"))) {
            val r = NotificationInterpreter.interpret(s, setOf(MonitoredApps.WHATSAPP)) as Interpretation.Capture
            assertEquals(MessageType.REDACTED, r.messages.single().type)
        }
    }

    @Test fun pesanBiasaTidakDianggapDisembunyikan() {
        val s = redacted("DT 901 BD rem blong").copy(selfDisplayName = "Anda", messages = listOf(SnapshotMessage("Tono", "DT 901 BD rem blong", 4_500, false)))
        val r = NotificationInterpreter.interpret(s, setOf(MonitoredApps.WHATSAPP)) as Interpretation.Capture
        assertEquals("DT 901 BD rem blong", r.messages.single().body)
        assertFalse(MessageClassifier.isHiddenBySystem("notifikasi sensitif jangan disembunyikan ya pak"))
    }
}
