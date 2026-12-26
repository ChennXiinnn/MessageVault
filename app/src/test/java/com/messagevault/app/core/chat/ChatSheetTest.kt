package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.sheet.SheetCheck
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Menanyakan isi Google Sheet Base Control lewat obrolan. Hasil ceknya jawaban server yang sebenarnya atas sheet karangan. */
class ChatSheetTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private val check = SheetCheck.parse(javaClass.getResourceAsStream("/sheet/cek.json")!!.use { it.readBytes().toString(Charsets.UTF_8) })!!
    private val now = check.at + 60_000
    private val engine = ChatEngine(ChatPhrases()) { t -> error(t) }
    private val records = listOf("DT-909" to "Lampu depan mati", "DT-903" to "Rem blong").mapIndexed { i, (unit, problem) ->
        val (shift, date) = BdFilter.currentShift(now, zone).let { it.second to it.first }
        BdRecord(i + 1L, unit, BdStatus.BD, BdJob.BREAKDOWN, now - 3_600_000, date, shift, problem = problem, text = "$unit $problem")
    }

    private fun ask(text: String, sheet: SheetCheck? = check): ChatReply = engine.reply(text, ChatMemory(), ChatFacts(records, now, zone, sheet = sheet))
    private fun plates(r: ChatReply) = r.lines.map { it.title }

    @Test
    fun yangBelumDiinput() {
        for (q in listOf("apa yang belum diinput?", "unit yg blm di input di sheet", "ada laporan yang belum ke input tidak?", "yang belum diinput di google speedsheet apa saja")) {
            val r = ask(q)
            assertTrue("$q -> ${r.text}", r.text.startsWith("Ada 3 yang belum diinput."))
            assertEquals(q, listOf("DT-910", "DT-904", "DT-911"), plates(r))
            assertTrue(q, "Buka Cek sheet" in r.chips)
        }
    }

    @Test
    fun yangSalahAtauBelumReady() {
        for (q in listOf("siapa yang salah di ready kan?", "unit apa yang salah ready", "ada yang salah me-ready-kan di sheet?")) assertEquals(q, listOf("DT-903"), plates(ask(q)))
        for (q in listOf("yang belum di-ready-kan di sheet apa?", "di sheet yang belum rfu unit mana")) assertEquals(q, listOf("DT-908"), plates(ask(q)))
        assertEquals(listOf("DT-903", "DT-905"), plates(ask("yang HM atau lokasinya kosong di sheet")))
    }

    @Test
    fun semuanyaDanSatuUnit() {
        val all = ask("cek sheet dong, ada yang salah?")
        assertTrue(all.text, all.text.startsWith("Ada 11 yang perlu dibereskan di sheet: 1 salah Ready, 1 belum di-Ready-kan, 3 belum diinput"))
        assertEquals(6, all.lines.size)
        assertEquals("Masih ada 5 lagi.", all.after)
        assertEquals(5, all.memory.rest.size)
        assertTrue(ask("DT 904 sudah diinput belum?").text.startsWith("DT-904 di sheet: belum diinput"))
        assertTrue(ask("DT 903 di sheet bagaimana?").text.contains("salah Ready, baris 6"))
        assertTrue(ask("DT 909 sudah diinput?").text.contains("sudah cocok"))
    }

    @Test
    fun tidakDikarang() {
        assertTrue(ask("apa yang belum diinput?", sheet = null).text.startsWith("Saya belum bisa melihat Google Sheet"))
        val never = check.copy(setup = check.setup.copy(bridgeReadAt = 0))
        assertTrue(ask("cek sheet", never).text.contains("belum pernah terbaca"))
        assertTrue(ask("apa yang belum diinput?", check.copy(findings = emptyList())).text.startsWith("Tidak ada yang belum diinput."))
    }

    @Test
    fun pertanyaanLainTidakTerganggu() {
        for (q in listOf("unit apa yang masih BD?", "DT 903 sudah ready belum?", "salin laporan ke sheet", "siapa mekaniknya DT 903")) assertFalse(q, "Cek sheet" in ask(q).chips.joinToString() && "Sheet terakhir" in ask(q).text)
        assertEquals(ChatAction.Open(ChatAction.Page.SHEET), ask("Buka Cek sheet").action)
    }
}
