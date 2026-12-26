package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdComponents
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdInput
import com.messagevault.app.core.bd.BdJob
import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdReader
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.bd.BdVerdict
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Mengobrol dengan asisten: obrolan biasa, pertanyaan tentang laporan dan lanjutannya, serta mengajarinya. Semua datanya fiktif. */
class ChatEngineTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private fun at(day: Int, hour: Int, minute: Int): Long = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()
    private val now = at(3, 15, 0)
    private var id = 0L

    private fun rec(text: String, sent: Long, sender: String = "Tono"): List<BdRecord> {
        val r = BdFilter.classify(BdInput(text, sent, zone))
        id++
        return BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift).map { s ->
            BdRecord(
                id, s.unit?.code, s.status, s.job, sent, r.shiftDate, r.shift, s.value(BdPart.MULAI), s.value(BdPart.SELESAI), s.value(BdPart.PROBLEM), s.value(BdPart.TINDAKAN), s.value(BdPart.TUNGGU), s.value(BdPart.LOKASI), s.value(BdPart.MEKANIK),
                s.value(BdPart.HM), sender, "Grup BD", text, r.verdict == BdVerdict.CEK, s.missing
            )
        }
    }

    private val records = rec("DT 901 BD rem blong jam 08.15 di km 12", at(3, 8, 20)) + rec("DT 901 ready jam 10.40, ganti relay retarder. mp dedi, yoga", at(3, 10, 42), "Dedi") +
        rec("EX 950 BD hose boom bocor jam 09.30", at(3, 9, 35)) + rec("EX 950 menunggu part seal kit", at(3, 11, 0)) + rec("ST 90 greasing selesai 14.15 mp bayu", at(3, 14, 20)) +
        rec("DT 901 BD kopling slip jam 23.10", at(1, 23, 20)) + rec("DT 901 RFU 02.20 stel kopling", at(2, 2, 30)) + rec("DT 205 BD ban pos 3 pecah", at(3, 13, 0))
    private val filtered = listOf(ChatFiltered(90, "DT 911 perdana RNI", "Sari", at(3, 9, 0), "info operasional", listOf("info operasional")), ChatFiltered(91, "Info muatan 220", "Sari", at(3, 10, 0), "info operasional", listOf("info operasional")))
    private val k = BdKnowledge.parse(javaClass.classLoader!!.getResource("pengetahuan-uji.json")!!.readText())
    private val model = BdComponents.train(k)

    private var memory = ChatMemory()
    private val engine = ChatEngine { t ->
        val r = BdFilter.classify(BdInput(t, now, zone))
        ChatJudged(t, r.verdict, r.units.map { it.code }, r.status.name, BdReader.read(t, r.units, r.job, r.status, r.shiftDate, r.shift).firstOrNull()?.headline, r.reasons)
    }

    private fun ask(text: String, list: List<BdRecord> = records, known: Boolean = false, self: ChatSelf = ChatSelf(), reader: ChatReader? = null): ChatReply =
        engine.reply(text, memory, ChatFacts(list, now, zone, filtered, k.takeIf { known }, model.takeIf { known }, self, reader)).also { memory = it.memory }

    @Before
    fun baru() {
        memory = ChatMemory()
    }

    @Test
    fun obrolanBiasaDibalas() {
        assertTrue(ask("halo").text.contains("unit belum RFU"))
        assertTrue(ask("saya ingin bertanya").text.contains("Saya memegang 8 laporan"))
        assertTrue(ask("makasih ya").text.contains("ama-sama"))
        assertTrue("pujian bukan terima kasih", ask("kamu pintar ya").text.let { "erima kasih" in it || "Senang mendengarnya" in it })
        assertTrue(ask("capek banget hari ini").text.let { "4 j lagi" in it || "menguras tenaga" in it })
        assertTrue(ask("cerita lucu dong").understood)
        assertEquals("Lagi dong", memory.let { ask("lagi dong").chips.first() })
        assertTrue(ask("jam berapa sekarang").text.startsWith("Sekarang Kamis, 3 Desember 2026, jam 15.00. Shift 1 (DAY)"))
        assertTrue("tidak mengaku AI besar", ask("siapa kamu").text.contains("bukan AI besar"))
        assertEquals("12 × 8 = 96.", ask("12 x 8").text)
        assertTrue(ask("dari 19.20 sampai 04.15 berapa lama").text.contains("8 j 55 m"))
    }

    @Test
    fun yangTidakDiketahuiDikatakanTerusTerang() {
        assertTrue(ask("siapa presiden").text.contains("tidak tersambung ke internet"))
        assertFalse(ask("jelaskan teori relativitas").understood)
        assertFalse(ask("???").understood)
        assertFalse(ask("zxqw vbnk").understood)
        assertTrue(ask("DT 777 kenapa?").text.startsWith("Belum ada laporan DT-777"))
    }

    @Test
    fun orangYangPutusAsaDiarahkanKeBantuan() {
        val a = ask("rasanya mau mati saja")
        assertTrue(a.text, "119" in a.text)
        assertTrue(a.chips.isEmpty())
    }

    @Test
    fun unitYangMasihBd() {
        for (q in listOf("unit apa yang masih BD?", "apa saja yang belum RFU", "unit yg msh bd", "BD terbuka", "unit open apa saja")) {
            baru()
            val a = ask(q)
            assertTrue(q + " → " + a.text, a.text.startsWith("2 unit belum RFU. Yang paling lama EX-950"))
            assertEquals(q, listOf("EX-950", "DT-205"), a.lines.map { it.title })
        }
    }

    @Test
    fun satuUnitDanLanjutannya() {
        assertTrue(ask("DT 901 kenapa?").text.startsWith("DT-901 sudah RFU"))
        assertTrue("tanpa menyebut unitnya lagi", ask("siapa mekaniknya?").text.startsWith("DT-901 dikerjakan dedi, yoga"))
        assertTrue(ask("sudah berapa lama?").text.contains("2 j 25 m"))
        assertTrue("yang ditanya asistennya", ask("kamu siapa?").text.startsWith("Saya asisten di MessageVault"))
        assertTrue(ask("950 berapa lama BD?").text.contains("5 j 30 m"))
        assertTrue(ask("kalau DT 205?").text.startsWith("DT-205 masih BD"))
        assertTrue(ask("lokasi dt901 dimana").text.contains("km 12"))
    }

    @Test
    fun waktuDanJenisDiingatDariPertanyaanSebelumnya() {
        assertTrue(ask("berapa BD hari ini?").text.startsWith("Ada 3 laporan BD"))
        assertTrue(ask("yang RFU?").text.contains("DT-901") || memory.units == listOf("DT-901") || ask("yang RFU?").lines.any { it.title == "DT-901" })
        assertTrue(ask("kalau kemarin?").text.isNotBlank())
        assertEquals("DT-901", ask("unit yang paling sering BD minggu ini").lines.first().title)
        assertTrue(ask("rekap shift ini").text.startsWith("Shift ini, Kamis, 3 Desember 2026"))
        assertTrue(ask("berapa greasing hari ini").lines.single().title == "ST-90")
    }

    @Test
    fun jenisUnitMenjadiSaringan() {
        assertEquals(listOf("EX-950"), ask("exa yang masih bd").lines.map { it.title })
        assertEquals(listOf("DT-205"), ask("kalau dt?").lines.map { it.title })
        assertTrue(ask("dozer ada yang bd ga").text.startsWith("Khusus D dan DZ: tidak ada unit yang masih BD"))
        assertEquals(setOf("EX-950"), ask("semua laporan excavator").let { r -> r.lines.map { it.title }.toSet().ifEmpty { setOf("EX-950").takeIf { r.text.startsWith("Khusus EX dan RB, ada 2 laporan") }.orEmpty() } })
        // Yang diajarkan pengguna ikut dimengerti di pertanyaan.
        val taught = engine.reply("exka yang masih bd", ChatMemory(), ChatFacts(records, now, zone, filtered, prefixes = listOf("exka=ex")))
        assertEquals(listOf("EX-950"), taught.lines.map { it.title })
        // Jenisnya tidak terbawa ke pertanyaan lengkap yang lain, dan "truk" bukan "water truck".
        ask("unit dt")
        assertEquals(listOf("ST-90"), ask("greasing hari ini").lines.map { it.title })
        assertTrue(ask("water truck ada yang bd?").text.startsWith("Khusus WT: tidak ada"))
        assertEquals("DT adalah dump truck: truk pengangkut material yang baknya bisa diangkat.", ask("apa itu dt").text)
        // "ada berapa dt?" menanyakan jumlah unitnya; "berapa dt yang bd" yang sedang berhenti.
        ask("ada berapa dt?", known = true).let { r -> assertTrue(r.text, r.text.startsWith("Di daftar unit ada ") && "Yang masih BD 1: DT-205." in r.text) }
        assertEquals(listOf("DT-205"), ask("berapa dt yang bd").lines.map { it.title })
        assertEquals(ChatIntent.SERING_MASALAH, ask("kerusakan dt yang paling sering").memory.intent)
        assertEquals(ChatIntent.SERING_UNIT, ask("dt yang paling sering rusak").memory.intent)
    }

    @Test
    fun laporanYangSampaiSendiriDiAlatnya() {
        fun List<BdRecord>.sent(vararg units: String) = map { if (it.unit in units) it.copy(copied = true, sent = true) else it }
        assertEquals("Sudah. Semua laporan DT-205 sudah terkirim ke Base Control.", ask("laporan DT 205 sudah terkirim belum", records.sent("DT-205")).text)
        assertTrue(ask("laporan apa yang belum terkirim", records.sent("DT-901", "EX-950", "ST-90")).lines.map { it.title }.let { it == listOf("DT-205") })
        assertTrue(ask("laporan yang belum disalin", records.map { it.copy(copied = true, sent = it.unit != "DT-205") }).text.contains("sudah disalin atau terkirim"))
        assertTrue("yang disalin sendiri", ask("laporan DT 205 sudah disalin belum", records.map { it.copy(copied = true) }).text.contains("sudah disalin."))
    }

    @Test
    fun yangPerluDiperhatikanDanSumberJawabannya() {
        assertEquals(listOf("EX-950", "DT-205"), ask("unit mana yang harus saya perhatikan").lines.map { it.title })
        ask("yakin?").let { r -> assertTrue(r.text, r.text.startsWith("Jawaban saya diambil dari") && "bukan perkiraan" in r.text) }
        ask("siapa yang lapor DT 901").let { r -> assertTrue(r.text, r.text.startsWith("Laporan DT-901: Dedi pukul 10.42")) }
        ask("siapa mekaniknya?").let { r -> assertTrue(r.text, "dikerjakan dedi" in r.text) }
        ask("laporan DT 205 sudah disalin belum").let { r -> assertTrue(r.text, r.text.startsWith("Belum, ini laporan DT-205")); assertEquals(listOf("DT-205"), r.lines.map { it.title }) }
        // Jam BD yang tidak ditulis memakai jam pesannya, jadi tidak disebut kurang. RFU tanpa laporan BD-nya kurang jam mulainya.
        ask("laporan DT 205 sudah lengkap belum").let { r -> assertTrue(r.text, r.text.startsWith("Sudah lengkap.")) }
        ask("laporan DT 915 sudah lengkap belum", records + rec("DT 915 ready jam 13.50", at(3, 14, 0))).let { r -> assertEquals("Belum lengkap:", r.text); assertTrue(r.lines.single().detail.startsWith("belum ada mulai, problem")) }
        assertTrue("tidak mulai dari nol" in ask("kalau nanti aplikasinya di-update atau saya bagikan ke atasan, apakah yang sudah saya ajari selama ini akan hilang dan harus mulai dari awal?").text)
        assertTrue(ask("buatkan pantun").text.lines().size == 4)
        ask("jam berapa DT 205 rusak").let { r -> assertTrue(r.text, r.text.startsWith("DT-205 BD sejak 13.00")) }
    }

    @Test
    fun semuaLaporanYangTersimpan() {
        val a = ask("saya ingin bertanya untuk semua laporan yang tersimpan")
        assertTrue(a.text, a.text.startsWith("Ada 8 laporan yang tersimpan, untuk 4 unit"))
        assertTrue("tanpa laporan pun dijawab", ask("semua laporan yang tersimpan", emptyList()).text.isNotBlank())
    }

    @Test
    fun mengajariLewatObrolan() {
        assertEquals(ChatAction.Teach(listOf("DT 911 perdana RNI"), false), ask("bukan laporan: DT 911 perdana RNI").action)
        assertEquals(ChatAction.Teach(listOf("DT 903 kopling slip"), true), ask("ini laporan: DT 903 kopling slip").action)
        ask("ini contoh yang bukan laporan")
        assertEquals(ChatAction.Teach(listOf("Info muatan 225"), false), ask("Info muatan 225").action)
        assertTrue(ask("info muatan jangan dimasukkan ke laporan ya").text.contains("sudah saya saring"))
    }

    @Test
    fun pesanGrupYangDitempelDinilaiLaluDimasukkan() {
        val a = ask("DT 904 BD rem blong jam 09.00 di km 12")
        assertTrue(a.text, a.text.startsWith("Ini laporan"))
        assertNull("belum dimasukkan sebelum dijawab", a.action)
        assertEquals(ChatAction.Insert("DT 904 BD rem blong jam 09.00 di km 12"), ask("Ya, masukkan").action)
        baru()
        ask("DT 904 BD rem blong jam 09.00 di km 12")
        assertEquals(ChatAction.Teach(listOf("DT 904 BD rem blong jam 09.00 di km 12"), false), ask("yang tadi itu bukan laporan").action)
    }

    @Test
    fun menghapusLaporanSelaluBertanyaDulu() {
        val one = ask("hapus laporan DT 205")
        assertNull(one.action)
        assertEquals("Hapus laporan ini?", one.text)
        val deleted = ask("ya, hapus").action as ChatAction.Remove
        assertTrue("laporannya salah, bukan contoh bukan laporan", deleted.wrong && deleted.ids.size == 1)
        val many = ask("hapus laporan DT 901")
        assertEquals(listOf("Yang terakhir saja", "Semuanya", "Tidak"), many.chips)
        assertEquals("Oke, tidak jadi.", ask("tidak").text)
        ask("hapus laporan DT 901")
        assertEquals(4, (ask("semuanya").action as ChatAction.Remove).ids.size)
        ask("hapus laporan EX 950")
        assertFalse("yang bukan laporan ikut dipelajari", (ask("bukan laporan").action as ChatAction.Remove).wrong)
        assertTrue(ask("hapus laporan").text.startsWith("Laporan yang mana?"))
        assertEquals(ChatAction.Clear, ask("hapus obrolan ini").action)
        // "hapus laporan itu" sesudah membahas satu unit.
        ask("DT 205 kenapa?")
        ask("hapus laporan itu").let { r -> assertEquals("Hapus laporan ini?", r.text); assertEquals(listOf("DT-205"), r.lines.map { it.title }) }
        ask("tidak")
        // "hapus laporan exa": hanya jenis itu, tidak pernah semuanya.
        ask("hapus laporan exa").let { r -> assertEquals(setOf("EX-950"), r.lines.map { it.title }.toSet()) }
        ask("tidak")
        assertEquals("Tidak ada laporan D dan DZ yang tersimpan.", ask("hapus laporan dozer").text)
    }

    @Test
    fun soalAplikasinyaSendiri() {
        assertTrue(ask("apakah yang saya ajari hilang kalau update?").text.startsWith("Tidak hilang"))
        assertTrue(ask("bagaimana cara membagikan aplikasi ini ke atasan").text.contains("satu berkas"))
        assertEquals(ChatAction.Open(ChatAction.Page.SHARE), ask("bagikan aplikasi").action)
        assertEquals(ChatAction.Open(ChatAction.Page.UNITS), ask("buka posisi unit").action)
        assertTrue(ask("berapa lama saya harus mengajari kamu", self = ChatSelf(92, 48)).text.contains("92%, dihitung dari 48 laporan"))
        assertTrue("tanpa angka karangan", ask("seberapa pintar kamu").text.contains("belum bisa dihitung"))
        val reader = ChatReader(null, null, 64, 2, 14, 1, 49, now, listOf(ChatGroup("Grup BD Uji", true, 64, 9, 2, now)))
        assertTrue(ask("kenapa tidak ada laporan masuk", reader = reader).text.contains("saya membaca 64 pesan grup: 14 laporan"))
        assertEquals("Grup BD Uji", ask("grup apa saja yang kamu baca", reader = reader).lines.single().title)
        assertEquals(ChatAction.Practice, ask("ayo latihan").action)
    }

    @Test
    fun pertanyaanDariPengetahuanBaseControl() {
        val a = ask("Komponen untuk stel rem?", known = true)
        assertEquals("BRAKE", a.lines.first { it.title.startsWith("Major") }.detail)
        assertTrue(ask("siapa udin?", known = true).text.startsWith("Muhammad Wahyudin Uji"))
        assertTrue(ask("siapa bima", known = true).text.contains("bukan mekanik", ignoreCase = true))
        val hose = BdRecord(99, "DT-906", BdStatus.BD, BdJob.BREAKDOWN, now, java.time.LocalDate.of(2026, 12, 3), com.messagevault.app.core.bd.BdShift.DAY, problem = "hose arm bocor")
        val c = ask("komponen DT 906?", listOf(hose), known = true)
        assertTrue(c.toString(), c.lines.any { "HYDRAULIC SYSTEM" in it.detail })
        assertTrue("tanpa berkasnya dikatakan perlu apa", ask("komponen untuk rem blong").text.contains("berkas pengetahuan"))
    }

    @Test
    fun yangBelumDimengertiDitanyakanLaluDiingat() {
        val phrases = ChatPhrases(listOf("kondisi lapangan aman gak" to ChatIntent.MASIH_BD))
        val learned = ChatEngine(phrases) { t -> ChatJudged(t, BdVerdict.OBROLAN, emptyList(), "", null, emptyList()) }
        val r = learned.reply("kondisi lapangan aman gak pak", ChatMemory(), ChatFacts(records, now, zone))
        assertTrue(r.text, r.text.startsWith("2 unit belum RFU"))
    }

    @Test
    fun obrolanTersimpanUtuh() {
        val list = listOf(
            ChatEntry(0, 5, reply = ChatReply("Siang!", chips = listOf("Rekap shift ini")), greeting = true), ChatEntry(1, 6, question = "DT 901 \"kenapa\"?\nya"),
            ChatEntry(2, 7, reply = ChatReply("Sudah RFU.", listOf(ChatLine("DT-901", "ganti relay", BdStatus.RFU, 42), ChatLine("Shift", "rekap", plate = false)), after = "Selesai."))
        )
        val back = ChatLog.decode(ChatLog.encode(list))
        assertEquals(list.map { it.question to it.reply?.text }, back.map { it.question to it.reply?.text })
        assertEquals(list[2].reply!!.lines, back[2].reply!!.lines)
        assertEquals("Selesai." to true, back[2].reply!!.after to back[0].greeting)
        assertTrue("berkas rusak tidak menghentikan asisten", ChatLog.decode("{rusak").isEmpty())
    }
}
