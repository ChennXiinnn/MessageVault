package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdPlaces
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdUnitBook
import com.messagevault.app.core.bd.BdUnitNotes
import com.messagevault.app.core.bd.BdVerdict
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Menanyakan posisi dan HM unit, dan mengajarkan ejaan unit, lewat obrolan. Semua datanya fiktif. */
class ChatUnitsTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private fun at(day: Int, hour: Int, minute: Int): Long = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()
    private val now = at(25, 14, 20)
    private val k = BdKnowledge.parse(
        """{"units": {"DT-901": {"hm": 14000, "pos": ["Workshop"], "n": 20}, "DT-905": {"hm": 6902, "pos": [], "n": 12}, "DT-907": {"hm": 5000, "pos": [], "n": 5}, "EX-950": {"hm": 1560, "pos": [], "n": 12}},
            "locations": [["Workshop", 90, "workshop"], ["KM 17", 20, "km17"], ["CE 3", 40, "ce3"], ["Parkiran Timur", 30, "parkirantimur"]], "manpower": [["Tono Uji", "REGU", "M1", "Mekanik", true]]}"""
    )
    private val places = BdPlaces(k.places)
    private var id = 0L
    private var book = BdUnitBook.EMPTY

    private fun tell(t: Long, sender: String, text: String) {
        id++
        book = book.with(BdUnitNotes.read(text, emptyList(), k, places, lastHm = book::lastHm), t, sender, "Grup Uji", 1, id)
    }

    init {
        tell(at(22, 8, 0), "Sari", "DT 907 di km 17")
        tell(at(25, 6, 50), "Tono", "Parkiran timur:\nDT 901, 905")
        tell(at(25, 7, 30), "Budi", "Update HM unit\nDT 901 14023\nDT 905 6950.5")
        tell(at(25, 11, 40), "Rudi", "EX 950 geser ke CE 3")
        tell(at(25, 13, 5), "Budi", "DT 905 di workshop")
        tell(at(25, 13, 30), "Budi", "DT 905 HM 6100")
        tell(at(25, 13, 50), "Tono", "DT 901 HM 1402950 posisi ws")
    }

    private var memory = ChatMemory()
    private val engine = ChatEngine { t -> ChatJudged(t, BdVerdict.OBROLAN, emptyList(), "", null, emptyList()) }
    private fun ask(text: String, records: List<BdRecord> = emptyList()): ChatReply = engine.reply(text, memory, ChatFacts(records, now, zone, knowledge = k, book = book)).also { memory = it.memory }

    @Test
    fun posisiSelaluDenganJamDanPengirimnya() {
        for (q in listOf("DT 901 di mana?", "posisi dt 901", "dt901 lokasinya dmn ya", "dt 901 lagi dimana")) {
            memory = ChatMemory()
            assertTrue(q, ask(q).text.startsWith("DT-901 terakhir di Workshop, menurut Tono pukul 13.50 hari ini (30 m lalu)."))
        }
        assertEquals("EX-950 terakhir disebut menuju CE 3, menurut Rudi pukul 11.40 hari ini (2 j 40 m lalu).", ask("exa 950 di mana?").text)
        assertTrue("kabar lama dikatakan lama", ask("DT 907 di mana?").text.endsWith("Kabarnya sudah lebih dari sehari, jadi bisa saja sudah pindah."))
        assertEquals("Belum ada pesan grup yang menyebut posisi DT-999.", ask("DT 999 di mana?").text)
        assertTrue("yang ditanya asistennya", !ask("kamu di mana?").text.contains("terakhir"))
    }

    @Test
    fun hmDanYangPerluDicek() {
        val r = ask("HM DT 901 berapa?")
        assertTrue(r.text, r.text.startsWith("HM DT-901 terakhir 14.029,5, menurut Tono pukul 13.50 hari ini"))
        assertTrue(r.text, "Ditulis 1402950" in r.text && "Naik 6,5 dari 14.023" in r.text)
        assertEquals("Perlu dicek: HM turun, sebelumnya 6.950,5.", ask("hm dt 905?").after)
        assertEquals(listOf("DT-905"), ask("HM yang perlu dicek").lines.map { it.title })
        assertEquals(listOf("DT-901", "DT-905"), ask("hm semua unit").lines.map { it.title })
        assertTrue("dari log bila belum ada di grup", ask("hm dt 907 berapa").text.contains("Di log Base Control terakhir 5.000"))
        // Lanjutan tanpa menyebut unitnya lagi.
        ask("DT 901 di mana?")
        assertTrue(ask("HM-nya berapa?").text.startsWith("HM DT-901"))
        assertTrue(ask("posisinya?").text.startsWith("DT-901 terakhir di"))
        assertEquals("yang ditanyakan artinya", ChatIntent.ISTILAH, ask("hm itu apa").memory.intent)
    }

    @Test
    fun unitDiSatuTempatDanSemuaPosisi() {
        assertEquals(setOf("DT-901", "DT-905"), ask("unit apa saja di workshop?").lines.map { it.title }.toSet())
        assertEquals("2 DT terakhir disebut di Workshop dalam 24 jam:", ask("ada berapa dt di ws?").text)
        assertEquals("Yang disebut menuju ke sana: EX-950.", ask("exa apa saja di ce 3").after)
        assertTrue(ask("di km 17 ada unit apa?").text.startsWith("Dalam 24 jam tidak ada unit yang disebut di KM 17."))
        val all = ask("posisi semua unit")
        assertEquals("Workshop" to "2: DT-901, DT-905", all.lines.first().let { it.title to it.detail })
        assertEquals("Di jalan" to "EX-950 ke CE 3", all.lines.last().let { it.title to it.detail })
        // Pertanyaan tentang laporan tidak ikut dijawab dari posisi.
        assertTrue(ask("unit yang masih BD di workshop").memory.intent == ChatIntent.MASIH_BD)
        // Sebagian nama tempatnya sudah cukup, dan "ada berapa DT" menghitung unitnya.
        tell(at(25, 14, 0), "Sari", "DT 905 di parkiran timur")
        ask("unit apa saja di parkiran").let { r -> assertTrue(r.text, r.text.startsWith("1 unit terakhir disebut di Parkiran")); assertEquals(listOf("DT-905"), r.lines.map { it.title }) }
        assertTrue(ask("ada berapa dt?").text.startsWith("Di daftar unit ada 3 DT."))
    }

    @Test
    fun ejaanUnitDiajarkanLewatObrolan() {
        fun entry(text: String) = (ask(text).action as? ChatAction.Spelling)?.entry
        assertEquals("exka=ex", entry("exka itu EX"))
        assertEquals("komatsu=ex", entry("komatsu = ex"))
        assertEquals("merah=ex", entry("Merah 950 itu EX 950"))
        assertEquals("kuning=dt", entry("kalau \"kuning\" maksudnya dump truck"))
        assertNull("nomornya berbeda", entry("merah 950 itu EX 951"))
        assertNull(entry("dt itu apa?"))
        assertNull(entry("rfu itu apa"))
        assertNull("kode baku tidak diganti artinya", entry("dt itu ex"))
        assertTrue(ask("exa itu EX").text.startsWith("Itu sudah saya mengerti"))
        assertEquals("Saya ingat: \"komatsu\" berarti EX atau D. 2 laporan yang tersimpan ikut terbaca.", ChatEngine.spelled("komatsu=ex/d", 2).text)
    }

    @Test
    fun latihanMenanyakanUnit() {
        val p = ChatEngine.practiceUnit(7, "NO UNIT : Merah 950", "Budi, 08.00", "unitnya tertulis \"Merah 950\", bisa EX-950 atau DT-950", listOf("EX-950", "DT-950"), 2, ChatMemory(), first = true)
        assertEquals(listOf("EX-950", "DT-950", "Tanpa unit", "Lewati", "Cukup"), p.chips)
        fun answer(text: String): ChatAction? {
            memory = p.memory
            return ask(text).action
        }
        assertEquals(ChatAction.ChooseUnit(7, "EX-950"), answer("EX-950"))
        assertEquals(ChatAction.ChooseUnit(7, "exa 950"), answer("exa 950"))
        assertEquals(ChatAction.ChooseUnit(7, null), answer("Tanpa unit"))
        assertEquals(ChatAction.Skip(7), answer("Lewati"))
        assertEquals(ChatAction.Answer(7, false), answer("Bukan laporan"))
        assertNull(answer("Cukup"))
    }
}
