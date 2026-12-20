package com.messagevault.app.core.media

import com.messagevault.app.core.MessageClassifier
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.stats.StatsMath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class MediaPathClassifierTest {
    private val zone = ZoneId.of("Asia/Makassar")

    @Test
    fun kategoriDariFolderWhatsApp() {
        assertEquals(MediaCategory.IMAGE, MediaPathClassifier.category("WhatsApp Images/IMG-20261220-WA0012.jpg", "image/jpeg", "IMG-20261220-WA0012.jpg"))
        assertEquals(MediaCategory.VIDEO, MediaPathClassifier.category("WhatsApp Video/Sent/VID-20261220-WA0001.mp4", "video/mp4", "VID-20261220-WA0001.mp4"))
        assertEquals(MediaCategory.VOICE, MediaPathClassifier.category("WhatsApp Voice Notes/202651/PTT-20261220-WA0003.opus", "audio/ogg", "PTT-20261220-WA0003.opus"))
        assertEquals(MediaCategory.DOCUMENT, MediaPathClassifier.category("WhatsApp Documents/Laporan Desember.pdf", "application/pdf", "Laporan Desember.pdf"))
        assertEquals(MediaCategory.GIF, MediaPathClassifier.category("WhatsApp Animated Gifs/VID-20261220-WA0004.mp4", "video/mp4", "VID-20261220-WA0004.mp4"))
        assertEquals(MediaCategory.STICKER, MediaPathClassifier.category("WhatsApp Stickers/STK-20261220-WA0005.webp", "image/webp", "STK-20261220-WA0005.webp"))
        // WhatsApp Business memakai awalan nama folder berbeda.
        assertEquals(MediaCategory.IMAGE, MediaPathClassifier.category("WhatsApp Business Images/IMG-1.jpg", "image/jpeg", "IMG-1.jpg"))
        // Pengguna memilih folder induk "WhatsApp" alih-alih "Media".
        assertEquals(MediaCategory.AUDIO, MediaPathClassifier.category("Media/WhatsApp Audio/AUD-20261220-WA0001.mp3", "audio/mpeg", "AUD-20261220-WA0001.mp3"))
        // Folder tak dikenal: jatuh ke jenis MIME.
        assertEquals(MediaCategory.IMAGE, MediaPathClassifier.category("Lain/foto.png", "image/png", "foto.png"))
    }

    @Test
    fun arahFile() {
        assertEquals(MediaDirection.SENT, MediaPathClassifier.direction("WhatsApp Images/Sent/IMG-1.jpg"))
        assertEquals(MediaDirection.RECEIVED, MediaPathClassifier.direction("WhatsApp Images/IMG-1.jpg"))
        assertEquals(MediaDirection.RECEIVED, MediaPathClassifier.direction("WhatsApp Images/Private/IMG-1.jpg"))
        assertEquals(MediaDirection.UNKNOWN, MediaPathClassifier.direction("WhatsApp Voice Notes/202651/PTT-1.opus"))
    }

    @Test
    fun tanggalDanUrutanDariNamaFile() {
        val expected = LocalDate.of(2026, 12, 20).atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals(expected, MediaPathClassifier.dateFromName("IMG-20261220-WA0012.jpg", zone))
        assertEquals(12, MediaPathClassifier.sequence("IMG-20261220-WA0012.jpg"))
        assertNull(MediaPathClassifier.dateFromName("Laporan.pdf", zone))
        assertNull(MediaPathClassifier.dateFromName("IMG-20261340-WA0001.jpg", zone)) // bulan 13 tidak valid
        assertTrue(MediaPathClassifier.isHidden(".Statuses"))
        assertTrue(MediaPathClassifier.isHidden(".nomedia"))
    }
}

class SenderMatcherTest {
    private val base = LocalDateTime.of(2026, 12, 21, 10, 0).atZone(ZoneId.of("Asia/Makassar")).toInstant().toEpochMilli()
    private fun file(id: Long, at: Long, cat: MediaCategory = MediaCategory.IMAGE, dir: MediaDirection = MediaDirection.RECEIVED) =
        SenderMatcher.FileCandidate(id, cat, dir, "com.whatsapp", at)
    private fun notif(id: Long, at: Long, type: MessageType = MessageType.IMAGE, out: Boolean = false, once: Boolean = false) =
        SenderMatcher.NotificationCandidate(id, type, "com.whatsapp", at, out, once)

    @Test
    fun cocokJikaSalingSatuSatunya() {
        val m = SenderMatcher.match(listOf(file(1, base + 20_000)), listOf(notif(100, base)), emptySet())
        assertEquals(listOf(SenderMatcher.Match(1, 100)), m)
    }

    @Test
    fun tidakCocokJikaAmbigu() {
        // Dua foto masuk berdekatan dari dua orang: tidak bisa dipastikan → tidak ada pengirim yang dicocokkan.
        val m = SenderMatcher.match(
            listOf(file(1, base + 20_000), file(2, base + 25_000)),
            listOf(notif(100, base), notif(101, base + 5_000)),
            emptySet()
        )
        assertTrue(m.isEmpty())
    }

    @Test
    fun aturanJenisWaktuArahDanSekaliLihat() {
        assertTrue(SenderMatcher.match(listOf(file(1, base)), listOf(notif(100, base, MessageType.VIDEO)), emptySet()).isEmpty())
        assertTrue(SenderMatcher.match(listOf(file(1, base + 20 * 60_000L)), listOf(notif(100, base)), emptySet()).isEmpty())
        assertTrue(SenderMatcher.match(listOf(file(1, base, dir = MediaDirection.SENT)), listOf(notif(100, base)), emptySet()).isEmpty())
        assertTrue(SenderMatcher.match(listOf(file(1, base)), listOf(notif(100, base, out = true)), emptySet()).isEmpty())
        assertTrue(SenderMatcher.match(listOf(file(1, base)), listOf(notif(100, base, once = true)), emptySet()).isEmpty())
        // Notifikasi yang sudah dipakai file lain tidak dipakai ulang.
        assertTrue(SenderMatcher.match(listOf(file(1, base)), listOf(notif(100, base)), setOf(100L)).isEmpty())
        // GIF WhatsApp berupa video: cocok dengan notifikasi GIF.
        assertEquals(1, SenderMatcher.match(listOf(file(1, base, MediaCategory.GIF)), listOf(notif(100, base, MessageType.GIF)), emptySet()).size)
    }
}

class StatsAndViewOnceTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private fun at(day: Int, h: Int, m: Int) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun histogramJamDanHarian() {
        val times = listOf(at(21, 9, 5), at(21, 9, 50), at(20, 22, 10))
        val h = StatsMath.hourHistogram(times, zone)
        assertEquals(2, h[9])
        assertEquals(1, h[22])
        assertEquals(9, StatsMath.peakHour(h))
        val daily = StatsMath.dailyCounts(times, zone, 3, at(21, 12, 0))
        assertEquals(listOf(0, 1, 2), daily.map { it.second })
        assertEquals(LocalDate.of(2026, 12, 21), daily.last().first)
        assertNull(StatsMath.peakHour(IntArray(24)))
    }

    @Test
    fun kumulatifSejakUnggahDanMedian() {
        val posted = at(21, 9, 0)
        val views = listOf(at(21, 9, 10), at(21, 9, 40), at(21, 11, 0), at(21, 8, 0))
        val c = StatsMath.cumulativeSincePost(posted, views, listOf(15, 60, 180))
        assertArrayEquals(intArrayOf(1, 2, 3), c.map { it.second }.toIntArray())
        assertEquals(25L, StatsMath.median(listOf(10L, 40L)))
        assertEquals(40L, StatsMath.median(listOf(120L, 10L, 40L)))
        assertNull(StatsMath.median(emptyList()))
    }

    @Test
    fun mediaSekaliLihatDikenali() {
        assertTrue(MessageClassifier.isViewOnce("📷 Foto sekali lihat"))
        assertTrue(MessageClassifier.isViewOnce("View once photo"))
        assertEquals(MessageType.VIDEO, MessageClassifier.viewOnceType("🎥 Video sekali lihat"))
        assertEquals(MessageType.VOICE, MessageClassifier.viewOnceType("Pesan suara sekali putar"))
        assertEquals(MessageType.IMAGE, MessageClassifier.viewOnceType("Foto sekali lihat"))
        assertFalse(MessageClassifier.isViewOnce("📷 Foto"))
        assertFalse(MessageClassifier.isViewOnce("Sekali-sekali lihat ke sini ya"))
    }
}
