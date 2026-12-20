package com.messagevault.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageClassifierTest {

    @Test
    fun jenisMediaDariEmojiDanKataKunci() {
        assertEquals(MessageType.IMAGE, MessageClassifier.classify("📷 Foto"))
        assertEquals(MessageType.IMAGE, MessageClassifier.classify("📷 Lihat ini"))
        assertEquals(MessageType.VIDEO, MessageClassifier.classify("🎥 Video"))
        assertEquals(MessageType.VOICE, MessageClassifier.classify("🎤 Pesan suara (0:12)"))
        assertEquals(MessageType.VOICE, MessageClassifier.classify("Voice message (1:05)"))
        assertEquals(MessageType.DOCUMENT, MessageClassifier.classify("📄 laporan.pdf"))
        assertEquals(MessageType.CONTACT, MessageClassifier.classify("👤 Kontak"))
        assertEquals(MessageType.LOCATION, MessageClassifier.classify("📍 Lokasi"))
        assertEquals(MessageType.POLL, MessageClassifier.classify("📊 POLING: Makan di mana?"))
        assertEquals(MessageType.STICKER, MessageClassifier.classify("Stiker"))
        assertEquals(MessageType.TEXT, MessageClassifier.classify("Foto-foto kemarin bagus"))
    }

    @Test
    fun placeholderPenarikanDicocokkanUtuh() {
        assertTrue(MessageClassifier.isDeletedPlaceholder("Pesan ini telah dihapus"))
        assertTrue(MessageClassifier.isDeletedPlaceholder("🚫 This message was deleted"))
        assertTrue(MessageClassifier.isDeletedPlaceholder("\u200EPesan ini dihapus."))
        assertFalse(MessageClassifier.isDeletedPlaceholder("Kenapa pesan ini telah dihapus?"))
    }

    @Test
    fun isiTersembunyiDanRingkasan() {
        assertTrue(MessageClassifier.isHiddenContent("1 pesan baru"))
        assertTrue(MessageClassifier.isHiddenContent("New message"))
        assertTrue(MessageClassifier.isHiddenContent("3 new messages"))
        assertFalse(MessageClassifier.isHiddenContent("Ada pesan baru dari kantor"))
        assertTrue(MessageClassifier.isSummary("5 pesan dari 3 chat"))
        assertTrue(MessageClassifier.isSummary("12 messages from 4 chats"))
        assertFalse(MessageClassifier.isSummary("5 pesan dari bos"))
    }

    @Test
    fun lampiranDariNamaFile() {
        assertEquals(MessageType.VOICE, MessageClassifier.classifyAttachment("PTT-20261220-WA0001.opus"))
        assertEquals(MessageType.STICKER, MessageClassifier.classifyAttachment("STK-20261220-WA0002.webp"))
        assertEquals(MessageType.VIDEO, MessageClassifier.classifyAttachment("VID-20261220-WA0003.mp4"))
        assertEquals(MessageType.DOCUMENT, MessageClassifier.classifyAttachment("Laporan Q4.pdf"))
    }

    @Test
    fun inisialDanAkhiranJumlah() {
        assertEquals("BS", TextTools.initials("Budi Santoso"))
        assertEquals("K", TextTools.initials("Keluarga"))
        assertEquals("Keluarga", TextTools.stripCountSuffix("Keluarga (12 pesan)"))
        assertEquals("Reuni (2010 angkatan)", TextTools.stripCountSuffix("Reuni (2010 angkatan)"))
    }
}
