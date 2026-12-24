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
        // Sesudah setelannya dibetulkan, pesan berikutnya terbaca lagi.
        assertNull(issue(hidden.copy(lastReadAt = now - 60_000, read24h = 40)))
        assertEquals(ReaderIssue.HIDDEN, issue(good.copy(testHidden = true)))
        assertNull("sudah lebih dari sehari", issue(hidden.copy(hidden24h = 0, lastHiddenAt = now - 30 * hour)))
    }

    @Test fun sepi() {
        assertEquals(ReaderIssue.NO_NOTIFICATION, issue(good.copy(lastNotificationAt = now - 9 * hour, lastReadAt = now - 10 * hour)))
        assertEquals(ReaderIssue.GROUP_SILENT, issue(good.copy(lastReadAt = now - 30 * hour)))
        assertNull("baru dipasang sejam lalu", issue(good.copy(lastNotificationAt = 0, lastReadAt = 0, listeningSince = now - hour)))
    }
}
