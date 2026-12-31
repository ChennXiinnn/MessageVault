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
            assertTrue(q, "Buka Cek laporan" in r.chips)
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
        assertTrue(all.text, all.text.startsWith("Ada 11 yang perlu dibereskan di sheet: 3 belum diinput, 1 Ready belum di-RFU-kan, 1 salah Ready"))
        assertEquals(6, all.lines.size)
        assertEquals("Masih ada 5 lagi.", all.after)
        assertEquals(5, all.memory.rest.size)
        assertTrue(ask("DT 904 sudah diinput belum?").text.startsWith("DT-904 di sheet: belum diinput"))
        assertTrue(ask("DT 903 di sheet bagaimana?").text.contains("salah Ready, baris 6"))
        assertTrue(ask("DT 909 sudah diinput?").text.contains("sudah cocok"))
    }

    @Test
    fun tidakDikarang() {
        val unlinked = ask("apa yang belum diinput?", sheet = null)
        assertTrue(unlinked.text.startsWith("Saya belum bisa melihat Google Sheet"))
        assertEquals("halamannya berisi cara menyambungkannya", ChatAction.Open(ChatAction.Page.SHEET), ask(unlinked.chips.single(), sheet = null).action)
        val never = check.copy(setup = check.setup.copy(bridgeReadAt = 0))
        assertTrue(ask("cek sheet", never).text.contains("belum pernah terbaca"))
        assertTrue(ask("apa yang belum diinput?", check.copy(findings = emptyList())).text.startsWith("Tidak ada yang belum diinput."))
    }

    @Test
    fun pertanyaanLainTidakTerganggu() {
        for (q in listOf("unit apa yang masih BD?", "DT 903 sudah ready belum?", "salin laporan ke sheet", "siapa mekaniknya DT 903")) assertFalse(q, "Sheet terakhir" in ask(q).text)
        assertEquals(ChatAction.Open(ChatAction.Page.SHEET), ask("Buka Pantauan").action)
    }

    // ------------------------------------------------------------------ Pantauan: chat, laporan, dan sheet dalam satu jawaban

    private val watch = SheetCheck.parse(javaClass.getResourceAsStream("/sheet/pantau.json")!!.use { it.readBytes().toString(Charsets.UTF_8) })!!
    private fun watching(text: String, extra: List<BdRecord> = emptyList()): ChatReply = engine.reply(text, ChatMemory(), ChatFacts(extra, watch.at + 60_000, zone, sheet = watch))

    /** "apa gunanya asisten kalau tidak dapat saling menghubungkan laporan antara cek laporan, cek sheet, dan data sheet". */
    @Test
    fun satuUnitDihubungkanDariTigaSumber() {
        val ready = watching("DT 908 di sheet sudah ready belum?")
        assertTrue(ready.text, "Ready belum di-RFU-kan, baris 8" in ready.text && "Sari Uji di Raja Hauling Uji jam 10.40 menulis \"DT 908 sudah ready pak\"" in ready.text && "barisnya masih CONTINUE" in ready.text)
        assertTrue(ready.text, "belum pasti" in ready.text)
        assertEquals("Buka Cek laporan DT-908", ready.chips.first())
        val wrong = watching("DT 903 di sheet bagaimana?")
        assertTrue(wrong.text, "Di sheet sudah RFU jam 10.15, tetapi Budi Uji di Grup Workshop Uji jam 11.00 menulis \"DT 903 masih dikerjakan\"" in wrong.text)
        val missing = watching("DT 910 sudah diinput belum?")
        assertTrue(missing.text, "belum diinput" in missing.text && "dari Tono Uji di Grup Driver Uji belum punya baris" in missing.text)
        assertTrue(watching("DT 904 sudah diinput?").text.contains("Mungkin sama dengan baris 6"))
    }

    /** "dapat mengetahui jika ini pendingan tadi malam atau bukan tanpa harus cek manual". */
    @Test
    fun pendinganTadiMalamAtauBukan() {
        for (q in listOf("DT 901 ini pendingan tadi malam atau bukan?", "apakah DT 901 pendingan semalam")) {
            val r = watching(q)
            assertTrue("$q -> ${r.text}", "masih pendingan: BD-nya mulai 26/12 jam 23.15 di KM 24 (\"Tidak bisa start\") dan belum pernah Ready, lalu kabar terakhirnya 10.00 di Workshop \"Aki tidak mau mengisi\"" in r.text)
        }
        val list = watching("pendingan tadi malam apa saja?")
        assertEquals(listOf("DT-901", "DT-901"), plates(list))
        assertTrue(watching("DT 950 pendingan bukan?").text.startsWith("Tidak ada catatan tentang DT-950"))
        val clean = watch.copy(findings = emptyList())
        assertTrue(engine.reply("pendingan tadi malam apa saja?", ChatMemory(), ChatFacts(emptyList(), watch.at, zone, sheet = clean)).text.startsWith("Tidak ada pendingan yang perlu dibereskan"))
    }

    @Test
    fun temuanAwalLewatObrolan() {
        for (q in listOf("temuan awal apa saja?", "unit yang tunggu info mekanik", "ada yang menunggu info dari GL?")) {
            val r = watching(q)
            assertTrue("$q -> ${r.text}", r.text.startsWith("Ada 2 temuan awal yang masih menunggu info, belum dihitung BD"))
            assertEquals(q, listOf("DT-911", "DT-913"), plates(r))
        }
        assertTrue(watching("DT 913 sudah diinput belum?").text.startsWith("DT-913 ada di Temuan awal, belum dihitung BD: menunggu info mekanik"))
        assertTrue(ask("temuan awal apa saja?").text.startsWith("Temuan awal baru ada di website versi baru"))
        assertTrue(watching("cek sheet dong, ada yang salah?").text.contains("Ada juga 2 temuan awal"))
    }

    /** Pertanyaan biasa tentang satu unit: bila sheetnya berkata lain, disebut juga. */
    @Test
    fun jawabanBiasaMenyebutBedanyaDenganSheet() {
        val record = records.last().copy(sentAt = watch.at - 3_600_000)
        val r = watching("DT 903 sudah ready belum?", listOf(record))
        assertTrue(r.text + " | " + r.after, "Di Cek laporan: salah Ready, baris 5" in r.after.orEmpty())
        assertEquals("Buka Cek laporan DT-903", r.chips.first())
        for (q in listOf("Buka Cek laporan DT-903", "buka pantauan DT-903")) assertEquals(ChatAction.Open(ChatAction.Page.SHEET, "DT-903"), watching(q).action)
        // Yang cocok tidak ditambah apa-apa, dan tanpa sambungan ke website jawabannya tetap seperti dulu.
        assertFalse("Cek laporan" in watching("DT 906 sudah ready belum?", listOf(record.copy(unit = "DT-906"))).after.orEmpty())
        assertFalse("Cek laporan" in ask("DT 903 sudah ready belum?", sheet = null).after.orEmpty())
    }

    /** Menu Laporan berisi Google Sheet, Cek laporan berisi laporan dari grup: asistennya tidak boleh menukar keduanya. */
    @Test
    fun membukaMenuYangBenar() {
        for ((q, page) in listOf(
            "buka laporan" to ChatAction.Page.SHEET_BOOK, "tolong buka laporan" to ChatAction.Page.SHEET_BOOK, "Buka sheet" to ChatAction.Page.SHEET_BOOK, "Buka Cek laporan" to ChatAction.Page.SHEET, "buka pesan grup" to ChatAction.Page.REPORTS,
            "buka cek sheet" to ChatAction.Page.SHEET, "buka pantauan" to ChatAction.Page.SHEET, "buka temuan awal" to ChatAction.Page.SHEET, "buka pesan" to ChatAction.Page.MESSAGES
        )) assertEquals(q, ChatAction.Open(page), ask(q).action)
        assertEquals("belum tersambung: isinya daftar pesan grup", ChatAction.Open(ChatAction.Page.REPORTS), ask("Buka Cek laporan", sheet = null).action)
        val beda = ask("apa bedanya laporan dan cek laporan").text
        assertTrue(beda, beda.startsWith("Laporan berisi baris Google Sheet") && "Cek laporan berisi keadaan tiap unit" in beda)
        for (q in listOf("menu pesan di mana?", "kenapa menu pesan hilang", "menu cek sheet dimana", "menu pantauan di mana")) assertTrue(q, ask(q).text.startsWith("Pesan ada di Lainnya, paling atas"))
        val menu = ask("menunya apa saja").text
        for (x in listOf("Beranda", "Laporan: isi Google Sheet", "Asisten", "Cek laporan: semua unit", "Lainnya: pesan WhatsApp, pembaca grup")) assertTrue(x, x in menu)
        assertTrue(ask("cara edit laporan").chips.contains("Buka Cek laporan"))
    }
}
