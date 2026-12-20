package com.messagevault.app.core.status

import com.messagevault.app.core.status.ScreenTree.Companion.FRAME
import com.messagevault.app.core.status.ScreenTree.Companion.GROUP
import com.messagevault.app.core.status.ScreenTree.Companion.IMAGE
import com.messagevault.app.core.status.ScreenTree.Companion.LIST
import com.messagevault.app.core.status.ScreenTree.Companion.TEXT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TimeExpressionParserTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private val now = LocalDateTime.of(2026, 12, 21, 11, 30).atZone(zone).toInstant().toEpochMilli()
    private fun at(day: Int, h: Int, m: Int) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant().toEpochMilli()
    private fun parse(s: String) = TimeExpressionParser.parse(s, now, zone)?.epochMillis

    @Test
    fun formatIndonesia() {
        assertEquals(at(21, 10, 23), parse("Hari ini 10.23"))
        assertEquals(at(21, 10, 23), parse("Hari ini, 10.23"))
        assertEquals(at(21, 10, 23), parse("hari ini pukul 10.23"))
        assertEquals(at(20, 22, 10), parse("Kemarin 22.10"))
        assertEquals(at(20, 22, 10), parse("Kemarin, pukul 22.10"))
    }

    @Test
    fun formatInggrisDenganAmPmDanSpasiSempit() {
        assertEquals(at(21, 10, 5), parse("Today, 10:05 AM"))
        assertEquals(at(21, 10, 5), parse("Today, 10:05\u202FAM"))
        assertEquals(at(20, 23, 10), parse("Yesterday at 11:10 PM"))
        assertEquals(at(21, 0, 15), parse("Today, 12:15 AM"))
        assertEquals(at(21, 12, 15), parse("Today, 12:15 PM"))
    }

    @Test
    fun jamTanpaHariDiMasaDepanDianggapKemarin() {
        assertEquals(at(21, 9, 40), parse("09.40"))
        assertEquals(at(20, 23, 55), parse("23.55"))
        assertEquals(at(21, 11, 33), parse("11:33")) // dalam toleransi 5 menit
    }

    @Test
    fun waktuRelatif() {
        assertEquals(now, parse("Baru saja"))
        assertEquals(now - 5 * 60_000L, parse("5 menit yang lalu"))
        assertEquals(now - 5 * 60_000L, parse("5 mnt lalu"))
        assertEquals(now - 2 * 3_600_000L, parse("2 hours ago"))
        assertEquals(TimeExpressionParser.Precision.RELATIVE, TimeExpressionParser.parse("3 minutes ago", now, zone)?.precision)
    }

    @Test
    fun tanggalLengkap() {
        assertEquals(at(19, 8, 0), parse("19/12/26 08.00"))
        assertEquals(at(19, 20, 0), parse("12/19/2026, 8:00 PM"))
    }

    @Test
    fun bukanWaktuDitolak() {
        for (s in listOf("Budi Santoso", "Dilihat oleh 12", "25.70", "Hari ini", "12345", "Status saya", "", "Kemarin malam")) {
            assertFalse("\"$s\" bukan waktu", TimeExpressionParser.isTimeLike(s))
            assertNull(parse(s))
        }
    }
}

class StatusScreenParserTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private val now = LocalDateTime.of(2026, 12, 21, 11, 30).atZone(zone).toInstant().toEpochMilli()
    private fun at(day: Int, h: Int, m: Int) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant().toEpochMilli()

    /** Layar Status saya + lembar "Dilihat oleh" (jendela terpisah), meniru susunan umum aplikasi Android. */
    private fun viewerSheet(
        header: String = "Dilihat oleh 3",
        rows: List<Triple<String, String, Boolean>> = listOf(
            Triple("Budi Santoso", "Hari ini 10.05", false),
            Triple("Ani", "Hari ini 09.40", true),
            Triple("+62 812-3456-7890", "Kemarin 23.10", false)
        ),
        posted: String = "Hari ini 09.12",
        selfLabel: String = "Status saya"
    ): ScreenSnapshot {
        val tree = ScreenTree(capturedAt = now)
        val root = tree.add(-1, FRAME, 0, 0, 1080, 2400, window = 0)
        val top = tree.add(root, GROUP, 0, 80, 1080, 240)
        tree.add(top, IMAGE, 40, 100, 160, 220, desc = "Foto profil")
        tree.add(top, TEXT, 180, 100, 600, 150, text = selfLabel)
        tree.add(top, TEXT, 180, 160, 600, 210, text = posted)
        tree.add(root, TEXT, 100, 900, 980, 1200, text = "Selamat pagi semuanya")
        tree.add(root, IMAGE, 500, 2200, 580, 2280, desc = header) // ikon mata

        val sheet = tree.add(-1, GROUP, 0, 1300, 1080, 2400, window = 1)
        tree.add(sheet, TEXT, 40, 1320, 600, 1380, text = header)
        val list = tree.add(sheet, LIST, 0, 1400, 1080, 2400)
        rows.forEachIndexed { i, (name, time, liked) ->
            val y = 1410 + i * 160
            val row = tree.add(list, GROUP, 0, y, 1080, y + 150, click = true)
            tree.add(row, IMAGE, 40, y + 15, 160, y + 135, desc = null)
            val texts = tree.add(row, GROUP, 180, y + 15, 900, y + 135)
            tree.add(texts, TEXT, 180, y + 15, 900, y + 70, text = name)
            tree.add(texts, TEXT, 180, y + 80, 900, y + 130, text = time)
            if (liked) tree.add(row, IMAGE, 960, y + 50, 1020, y + 110, desc = "Disukai")
        }
        return tree.build()
    }

    @Test
    fun membacaDaftarPenontonLengkap() {
        val r = StatusScreenParser.parse(viewerSheet(), zone) as StatusScreenParser.Result.ViewerList
        assertTrue(r.headerFound)
        assertEquals(3, r.reportedTotal)
        assertEquals(listOf("Budi Santoso", "Ani", "+62 812-3456-7890"), r.viewers.map { it.name })
        assertEquals(at(21, 10, 5), r.viewers[0].viewedAt)
        assertEquals(at(20, 23, 10), r.viewers[2].viewedAt)
        assertEquals("Hari ini 09.12", r.postedText)
        assertEquals(at(21, 9, 12), r.postedAt)
        assertNotNull(r.viewers[0].avatar)
        // Ada tanda suka di layar → baris lain dianggap tidak menyukai (bukan "tidak diketahui").
        assertTrue(r.likeSignalSeen)
        assertEquals(listOf(false, true, false), r.viewers.map { it.liked })
        assertFalse("isi Status tidak boleh jadi nama", r.viewers.any { it.name.contains("Selamat") })
    }

    @Test
    fun tanpaTandaSukaNilainyaTidakDiketahui() {
        val r = StatusScreenParser.parse(
            viewerSheet(rows = listOf(Triple("Budi", "Hari ini 10.05", false))), zone
        ) as StatusScreenParser.Result.ViewerList
        assertFalse(r.likeSignalSeen)
        assertNull(r.viewers.single().liked)
    }

    @Test
    fun versiInggris() {
        val r = StatusScreenParser.parse(
            viewerSheet(
                header = "Viewed by 2",
                rows = listOf(Triple("Budi", "Today, 10:05 AM", false), Triple("Ani", "Yesterday, 11:10 PM", false)),
                posted = "Today, 9:12 AM",
                selfLabel = "My status"
            ),
            zone
        ) as StatusScreenParser.Result.ViewerList
        assertEquals(2, r.reportedTotal)
        assertEquals(at(20, 23, 10), r.viewers[1].viewedAt)
        assertEquals(at(21, 9, 12), r.postedAt)
    }

    @Test
    fun daftarChatBukanDaftarPenonton() {
        val tree = ScreenTree(capturedAt = now)
        val root = tree.add(-1, FRAME, 0, 0, 1080, 2400)
        val list = tree.add(root, LIST, 0, 200, 1080, 2400)
        listOf("Budi" to "10.05", "Keluarga" to "Kemarin").forEachIndexed { i, (name, time) ->
            val y = 210 + i * 170
            val row = tree.add(list, GROUP, 0, y, 1080, y + 160, click = true)
            tree.add(row, TEXT, 180, y + 10, 800, y + 60, text = name)
            tree.add(row, TEXT, 180, y + 80, 800, y + 140, text = "Oke, nanti kukabari")
            tree.add(row, TEXT, 850, y + 10, 1050, y + 60, text = time)
        }
        assertEquals(StatusScreenParser.Result.NotStatusScreen, StatusScreenParser.parse(tree.build(), zone))
    }

    @Test
    fun lanjutanSesiHanyaMembacaJendelaYangSama() {
        val tree = ScreenTree(capturedAt = now)
        val chat = tree.add(-1, FRAME, 0, 0, 1080, 1200, window = 0)
        val chatRow = tree.add(chat, GROUP, 0, 100, 1080, 260)
        tree.add(chatRow, TEXT, 180, 110, 800, 160, text = "Orang Lain")
        tree.add(chatRow, TEXT, 850, 110, 1050, 160, text = "10.00")
        val sheet = tree.add(-1, GROUP, 0, 1300, 1080, 2400, window = 1)
        val row = tree.add(sheet, GROUP, 0, 1310, 1080, 1460)
        tree.add(row, TEXT, 180, 1320, 800, 1370, text = "Citra")
        tree.add(row, TEXT, 180, 1380, 800, 1430, text = "Hari ini 08.00")

        val r = StatusScreenParser.parse(tree.build(), zone, continuingWindow = 1) as StatusScreenParser.Result.ViewerList
        assertFalse(r.headerFound)
        assertEquals(listOf("Citra"), r.viewers.map { it.name })
    }

    @Test
    fun jumlahPenontonDiNodeTerpisah() {
        val tree = ScreenTree(capturedAt = now)
        val sheet = tree.add(-1, GROUP, 0, 1300, 1080, 2400)
        val head = tree.add(sheet, GROUP, 0, 1300, 1080, 1380)
        tree.add(head, TEXT, 40, 1310, 400, 1370, text = "Dilihat oleh")
        tree.add(head, TEXT, 420, 1310, 520, 1370, text = "12")
        val r = StatusScreenParser.parse(tree.build(), zone) as StatusScreenParser.Result.ViewerList
        assertEquals(12, r.reportedTotal)
        assertTrue(r.viewers.isEmpty())
    }

    @Test
    fun deskripsiGabunganSebagaiCadangan() {
        val tree = ScreenTree(capturedAt = now)
        val sheet = tree.add(-1, GROUP, 0, 1300, 1080, 2400)
        tree.add(sheet, TEXT, 40, 1310, 400, 1370, text = "Dilihat oleh 1")
        tree.add(sheet, GROUP, 0, 1400, 1080, 1550, desc = "Budi Santoso, Hari ini 10.05", click = true)
        val r = StatusScreenParser.parse(tree.build(), zone) as StatusScreenParser.Result.ViewerList
        assertEquals("Budi Santoso", r.viewers.single().name)
        assertEquals(at(21, 10, 5), r.viewers.single().viewedAt)
    }

    @Test
    fun daftarStatusSayaDenganJumlahDilihat() {
        val tree = ScreenTree(capturedAt = now)
        val list = tree.add(-1, LIST, 0, 0, 1080, 2400)
        listOf("Hari ini 09.12" to "15 kali dilihat", "Hari ini 07.30" to "42 views").forEachIndexed { i, (time, views) ->
            val y = 100 + i * 170
            val row = tree.add(list, GROUP, 0, y, 1080, y + 160)
            tree.add(row, TEXT, 180, y + 10, 800, y + 60, text = views)
            tree.add(row, TEXT, 180, y + 80, 800, y + 140, text = time)
        }
        val r = StatusScreenParser.parse(tree.build(), zone) as StatusScreenParser.Result.MyStatusList
        assertEquals(listOf(15, 42), r.items.map { it.views })
        assertEquals(at(21, 9, 12), r.items[0].postedAt)
    }

    @Test
    fun rekamanKalibrasiMenyamarkanNama() {
        val dump = CalibrationDump.render(viewerSheet(), zone, "uji")
        assertTrue(dump.contains("Dilihat oleh 3"))
        assertTrue(dump.contains("Hari ini 10.05"))
        assertTrue(dump.contains("Status saya"))
        for (secret in listOf("Budi Santoso", "Ani\"", "+62 812-3456-7890", "Selamat pagi")) {
            assertFalse("bocor: $secret", dump.contains(secret))
        }
        assertTrue(dump.contains("‹teks 12›")) // "Budi Santoso"
        assertTrue(dump.contains("daftar penonton (judul=true, total=3, baris=3"))
    }
}

class StatusIdentityTest {
    @Test
    fun toleransiMengikutiPresisi() {
        val now = 1_700_000_000_000L
        assertEquals(60_000L, StatusIdentity.tolerance(TimeExpressionParser.Precision.CLOCK, now - 5 * 60_000L, now))
        assertEquals(2 * 60_000L, StatusIdentity.tolerance(TimeExpressionParser.Precision.RELATIVE, now - 5 * 60_000L, now))
        assertEquals(30 * 60_000L, StatusIdentity.tolerance(TimeExpressionParser.Precision.RELATIVE, now - 2 * 3_600_000L, now))
        assertEquals(0L, StatusIdentity.tolerance(null, now, now))
    }

    @Test
    fun namaDinormalisasiUntukKunciPenonton() {
        assertEquals(
            StatusIdentity.viewerKeySource("com.whatsapp", "  Budi   Santoso "),
            StatusIdentity.viewerKeySource("com.whatsapp", "\u200Ebudi santoso")
        )
        assertTrue(StatusIdentity.viewerKeySource("com.whatsapp", "Budi") != StatusIdentity.viewerKeySource("com.whatsapp.w4b", "Budi"))
    }

    @Test
    fun identitasWaktuUnggahPerMenit() {
        val t = 1_700_000_040_000L
        assertEquals(StatusIdentity.postedIdentity(t), StatusIdentity.postedIdentity(t + 10_000L))
        assertTrue(StatusIdentity.isSession(StatusIdentity.sessionIdentity(t)))
    }

    @Test
    fun nomorTeleponDikenali() {
        assertTrue(StatusIdentity.looksLikePhoneNumber("+62 812-3456-7890"))
        assertTrue(StatusIdentity.looksLikePhoneNumber("0812 3456 7890"))
        assertFalse(StatusIdentity.looksLikePhoneNumber("Budi 2"))
        assertFalse(StatusIdentity.looksLikePhoneNumber("Kantor"))
    }
}
