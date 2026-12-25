package com.messagevault.app.data.net

import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.send.InboxReply
import com.messagevault.app.core.send.Outgoing
import com.messagevault.app.core.send.SendTrouble
import com.messagevault.app.core.send.SignInReply
import com.messagevault.app.send.KotakTiruan
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sambungan sungguhan ke server tiruan di komputer ini. Semua datanya fiktif. */
class BaseControlClientTest {
    private val server = KotakTiruan()
    private val base = server.alamat
    private val client = BaseControlClient("MessageVault 2.3.0")
    private val report = Outgoing.Report("mv-a", 1_798_160_400_000, "Tono Uji", "Grup BD Contoh", "DT 901 BD rem blong — “segera”", null, true, BdStatus.BD, listOf("DT-901"), listOf("unit DT-901"))

    @After
    fun tearDown() = server.close()

    private fun trouble(status: Int, body: String): SendTrouble {
        server.paksa = { status to body }
        return (runBlocking { client.send(base, "token", listOf(report)) } as InboxReply.Failed).trouble
    }

    @Test
    fun masukLaluKirimLaluKeluar() = runBlocking {
        val a = "a".repeat(32)
        val salah = client.signIn(base, "BC01", "bukan ini", a) { "" } as SignInReply.Refused
        assertEquals("ID karyawan, nomor HP, atau password salah.", salah.message)
        val ok = client.signIn(base, " BC01 ", KotakTiruan.SANDI, a) { "" } as SignInReply.Ok
        assertEquals("Base Control Uji" to "basecontrol", ok.name to ok.role)
        val login = server.permintaan.last()
        assertEquals(mapOf("id" to "BC01", "password" to KotakTiruan.SANDI, "perangkat" to a), login.json)
        assertNull(login.token)

        assertEquals(1, (client.send(base, ok.token, listOf(report)) as InboxReply.Ok).accepted)
        val sent = server.permintaan.last()
        assertEquals("POST" to ok.token, sent.metode to sent.token)
        assertEquals("huruf khusus tetap utuh", "DT 901 BD rem blong — “segera”", sent.pesan.single()["teks"])
        assertTrue("cookie" !in sent.kepala)
        assertEquals("kiriman ulang aman", 1, (client.send(base, ok.token, listOf(report)) as InboxReply.Ok).known)

        client.signOut(base, ok.token)
        assertEquals(SendTrouble.EXPIRED, (client.send(base, ok.token, listOf(report)) as InboxReply.Failed).trouble)
    }

    @Test
    fun jawabanBukanDariServerBaseControl() {
        assertEquals(SendTrouble.EXPIRED, trouble(401, """{"galat":"Sesi habis"}"""))
        assertEquals(SendTrouble.FORBIDDEN, trouble(403, """{"galat":"x"}"""))
        assertEquals(SendTrouble.NOT_READY, trouble(404, """{"galat":"Tidak ada"}"""))
        assertEquals(SendTrouble.SERVER, trouble(500, "aduh"))
        assertEquals(SendTrouble.NOT_SERVER, trouble(200, "<html></html>"))
        assertEquals("terlalu besar", SendTrouble.NOT_SERVER, trouble(200, "x".repeat(600 * 1024)))
        // Pengalihan tidak diikuti: laporan tidak pernah sampai ke alamat lain.
        val before = server.permintaan.size
        assertEquals(SendTrouble.NOT_SERVER, trouble(302, ""))
        assertEquals(before + 1, server.permintaan.size)
    }

    @Test
    fun tanpaServerMenungguInternet() = runBlocking {
        server.close()
        assertEquals(SendTrouble.OFFLINE, (client.send(base, "t", emptyList()) as InboxReply.Failed).trouble)
        assertTrue("tidak bisa dihubungi" in (client.signIn(base, "BC01", "x", "a") { "" } as SignInReply.Refused).message)
        client.signOut(base, "t")
    }

    @Test
    fun tanpaHttpsTidakAdaYangDikirim() = runBlocking {
        assertEquals(SendTrouble.INSECURE, (client.send("http://server.contoh.dev", "t", listOf(report)) as InboxReply.Failed).trouble)
        assertTrue(server.permintaan.isEmpty())
    }
}
