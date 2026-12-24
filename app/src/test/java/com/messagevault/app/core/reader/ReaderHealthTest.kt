package com.messagevault.app.core.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderHealthTest {
    private val hour = 3_600_000L
    private val now = 1_766_500_000_000L
    private val good = ReaderFacts(
        now = now, permission = true, connected = true, groupsSelected = 2, groupsKnown = 5, lastNotificationAt = now - 60_000, listeningSince = now - 90 * hour, lastReadAt = now - 120_000, read24h = 40
    )

    private fun issue(f: ReaderFacts) = ReaderHealth.diagnose(f).issue

    @Test fun baikBilaSemuaBeres() {
        val r = ReaderHealth.diagnose(good)
        assertTrue(r.ok)
        assertEquals("Membaca 2 grup. Pesan terakhir 2 menit lalu.", r.message)
        assertNull(r.fix)
    }

    @Test fun urutanMasalah() {
        assertEquals(ReaderIssue.PERMISSION, issue(good.copy(permission = false, groupsSelected = 0)))
        assertEquals(ReaderIssue.PAUSED, issue(good.copy(archiving = false)))
        assertEquals(ReaderIssue.DISCONNECTED, issue(good.copy(connected = false)))
        assertEquals(ReaderIssue.NO_GROUP, issue(good.copy(groupsSelected = 0)))
        assertNull("Semua grup menyala tetapi belum ada grup dikenal: tidak salah", issue(good.copy(groupsSelected = 0, allGroups = true)))
        assertEquals(ReaderIssue.BATTERY, issue(good.copy(batteryUnrestricted = false)))
        assertNull("baru dibuka: sambungan belum bisa dipastikan", issue(good.copy(connected = null)))
    }

    @Test fun disembunyikanAndroid() {
        val hidden = good.copy(hidden24h = 12, lastHiddenAt = now - 10 * 60_000, read24h = 3, lastReadAt = now - 2 * hour)
        val r = ReaderHealth.diagnose(hidden)
        assertEquals(ReaderIssue.HIDDEN, r.issue)
        assertEquals("Android menyembunyikan 12 pesan", r.title)
        assertFalse("sebagian masih terbaca", r.blocking)
        assertTrue(ReaderHealth.diagnose(hidden.copy(read24h = 0)).blocking)
        // Sesudah setelannya dibetulkan: tes baca lolos, atau pesan yang terbaca sesudahnya sudah jauh lebih banyak.
        assertNull(issue(hidden.copy(testPassedAt = now - 60_000)))
        assertNull(issue(hidden.copy(lastReadAt = now - 60_000, read24h = 43, readSinceHidden = 40)))
        assertEquals("tes lama tidak membuktikan apa-apa", ReaderIssue.HIDDEN, issue(hidden.copy(testPassedAt = now - hour)))
        assertEquals(ReaderIssue.HIDDEN, issue(good.copy(testHidden = true)))
        assertNull("sudah lebih dari sehari", issue(hidden.copy(hidden24h = 0, lastHiddenAt = now - 30 * hour)))
    }

    /** Grup ramai: obrolan tetap terbaca di sela laporan yang tertutup, jadi keadaannya tidak boleh ditulis baik. */
    @Test fun disembunyikanSebagianDiGrupRamai() {
        val busy = good.copy(hidden24h = 40, read24h = 460, lastHiddenAt = now - 4 * 60_000, lastReadAt = now - 10_000, readSinceHidden = 5)
        assertEquals(ReaderIssue.HIDDEN, issue(busy))
        assertEquals(ReaderIssue.HIDDEN, issue(busy.copy(readSinceHidden = 40, read24h = 495)))
        assertNull("71 pesan berturut-turut tanpa satu pun tertutup", issue(busy.copy(readSinceHidden = 71, read24h = 526)))
    }

    @Test fun grupBelumDisetelSemua() {
        val r = ReaderHealth.diagnose(good.copy(groupsSetToAll = false))
        assertEquals(ReaderIssue.NOTIFY_ALL, r.issue)
        assertEquals(ReaderFix.NOTIFY_ALL, r.fix)
        assertFalse("pesan dari kontak tetap masuk", r.blocking)
        assertNull("belum ada izin: itu dulu yang ditulis", ReaderHealth.problems(good.copy(groupsSetToAll = false, permission = false)).find { it.issue == ReaderIssue.NOTIFY_ALL })
        assertEquals("belum memilih grup: itu dulu yang ditulis", listOf(ReaderIssue.NO_GROUP), ReaderHealth.problems(good.copy(groupsSetToAll = false, groupsSelected = 0)).map { it.issue })
    }

    @Test fun grupYangMenungguPesanPertamanya() {
        val waiting = good.copy(groupsSelected = 0, groupsWaiting = 1, lastReadAt = 0, read24h = 0)
        val r = ReaderHealth.diagnose(waiting)
        assertTrue("sudah memilih grup, jadi bukan 'belum ada grup'", r.ok)
        assertEquals("Siap membaca 1 grup begitu ada pesan baru. WhatsApp tidak perlu dibuka.", r.message)
        assertEquals("grup yang menunggu tidak ikut dihitung sebagai grup yang diam", emptyList<ReaderReport>(), ReaderHealth.problems(waiting))
    }

    @Test fun kabarBelumDiizinkanHanyaSaran() {
        val r = ReaderHealth.diagnose(good.copy(alertsBlocked = true))
        assertEquals(ReaderIssue.ALERTS, r.issue)
        assertTrue(r.issue!!.advice)
        assertEquals("yang menghalangi laporan ditulis lebih dulu", ReaderIssue.HIDDEN, issue(good.copy(alertsBlocked = true, testHidden = true)))
        assertEquals(listOf(ReaderIssue.BATTERY, ReaderIssue.ALERTS), ReaderHealth.problems(good.copy(alertsBlocked = true, batteryUnrestricted = false)).map { it.issue })
    }

    @Test fun sepi() {
        assertEquals(ReaderIssue.NO_NOTIFICATION, issue(good.copy(lastNotificationAt = now - 9 * hour, lastReadAt = now - 10 * hour)))
        assertEquals(ReaderIssue.GROUP_SILENT, issue(good.copy(lastReadAt = now - 30 * hour)))
        assertNull("baru dipasang sejam lalu", issue(good.copy(lastNotificationAt = 0, lastReadAt = 0, listeningSince = now - hour)))
    }
}
