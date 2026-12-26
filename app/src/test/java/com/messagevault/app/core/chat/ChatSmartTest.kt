package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdInput
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdReader
import com.messagevault.app.core.bd.BdRecord
import com.messagevault.app.core.bd.BdVerdict
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Balasan yang sesuai pesannya, membetulkan laporan lewat obrolan, menyusun pesan, dan yang diajarkan pengguna. Semua data fiktif. */
class ChatSmartTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private fun at(d: Int, h: Int, m: Int) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private val now = at(3, 15, 0)
    private var id = 0L

    private fun report(t: Long, sender: String, text: String): List<BdRecord> {
        val r = BdFilter.classify(BdInput(text, t, zone))
        id++
        return BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift).map { s ->
            BdRecord(
                id, s.value(BdPart.UNIT), s.status, s.job, t, r.shiftDate, r.shift, s.value(BdPart.MULAI), s.value(BdPart.SELESAI), s.value(BdPart.PROBLEM), s.value(BdPart.TINDAKAN), s.value(BdPart.TUNGGU), s.value(BdPart.LOKASI),
                s.value(BdPart.MEKANIK), s.value(BdPart.HM), sender, "Grup BD Uji", text, r.verdict == BdVerdict.CEK, s.missing
            )
        }
    }

    private val records = listOf(
        report(at(3, 8, 5), "Tono Uji", "DT 901 BD rem blong jam 08.00 di km 12"), report(at(3, 10, 30), "Tono Uji", "DT 901 RFU jam 10.25 ganti kampas rem mp dedi, yoga"),
        report(at(3, 9, 10), "Budi Uji", "DT 907 BD engine overheat jam 09.00 di jalan hauling"), report(at(3, 13, 10), "Rudi Uji", "EX 950 BD hose boom bocor jam 13.00, menunggu hose")
    ).flatten()
    private var memory = ChatMemory()
    private fun facts(me: ChatMe = ChatMe(), taught: ChatTaught = ChatTaught()) = ChatFacts(records, now, zone, me = me, taught = taught)
    private val engine = ChatEngine { t ->
        val r = BdFilter.classify(BdInput(t, now, zone))
        ChatJudged(t, r.verdict, r.units.map { it.code }, com.messagevault.app.core.bd.BdCategory.of(r.job, r.status).label, null, r.reasons)
    }

    private fun ask(q: String, f: ChatFacts = facts()): ChatReply = engine.reply(q, memory, f).also { memory = it.memory }
    private fun fresh(q: String, f: ChatFacts = facts()): ChatReply {
        memory = ChatMemory()
        return ask(q, f)
    }

    private fun id(unit: String, status: String) = records.first { it.unit == unit && it.status.name == status }.itemId

    // ------------------------------------------------------------------ pengetahuan membalas

    @Test
    fun kalimatBaruDikenaliTopiknya() {
        val rows = checkNotNull(javaClass.getResourceAsStream("/obrolan_balasan.tsv")).bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        val names = ChatBank.topics.map { it.name }.toSet()
        var right = 0
        var sureButWrong = 0
        val talk = rows.filter { it[0] != "-" }
        for ((want, sentence) in talk) {
            assertTrue("topik $want tidak ada", want in names)
            val hit = ChatBank.find(ChatWords.read(sentence))
            if (hit?.topic?.name == want) right++ else if (hit != null && hit.score >= ChatBank.LIKELY) sureButWrong++
        }
        assertTrue("$right dari ${talk.size} benar", right >= talk.size * 0.97)
        assertEquals("tidak pernah yakin tetapi salah", 0, sureButWrong)
        val stolen = rows.filter { it[0] == "-" }.filter { (_, s) -> (ChatBank.find(ChatWords.read(s))?.score ?: 0.0) >= ChatBank.STRONG }
        assertEquals("pertanyaan laporan tidak diambil", emptyList<List<String>>(), stolen)
    }

    @Test
    fun isiPengetahuanMembalasLengkap() {
        for (t in ChatBank.topics) {
            assertTrue(t.name, t.examples.isNotEmpty())
            assertTrue(t.name, t.replies.isNotEmpty() || t.live != null)
            if (t.parent != null) assertTrue(t.name, ChatBank.topic(t.parent!!) != null)
            for (r in t.replies) assertFalse("${t.name}: isian tidak dikenal di \"$r\"", Regex("\\{[^}]*}").findAll(r).any { it.value !in setOf("{,nama}", "{Waktu}", "{waktu}", "{keadaan}", "{sisa}", "{shift}", "{jam}", "{bd}", "{bot}") })
        }
        assertEquals(ChatBank.topics.size, ChatBank.topics.map { it.name }.toSet().size)
    }

    @Test
    fun balasannyaSesuaiPesannya() {
        assertTrue(fresh("selamat natal ya").text.contains("Natal"))
        assertTrue(fresh("maaf ya tadi saya salah ketik").text.let { "tidak masalah" in it || "Tidak apa-apa" in it })
        assertNull("tidak membatalkan apa pun", fresh("maaf ya tadi saya salah ketik").action)
        assertNull("tidak menyalin apa pun", fresh("saya kerja di base control").action)
        assertTrue(fresh("saya dimarahi atasan tadi").text.let { "tegur" in it })
        assertTrue(fresh("doakan saya ya").text.contains("Semoga"))
        assertTrue(fresh("😂").text.startsWith("Hehe"))
        // Jawaban atas pertanyaan balik hanya berlaku tepat sesudahnya.
        assertTrue(fresh("kamu sudah makan belum").text.contains("sudah makan"))
        assertTrue(ask("belum nih").text.contains("akan dulu"))
        memory = ChatMemory()
        assertFalse(ask("belum").text.contains("akan dulu"))
    }

    /** Perintah dan ucapan yang paling sering ditulis tidak boleh tertukar dengan topik lain di pengetahuannya. */
    @Test
    fun perintahSehariHariTidakTertukar() {
        for (q in listOf("salin semua laporan", "salin semuanya", "tolong salin laporan ke base control", "copy semua laporan", "salin laporan yang belum disalin ya")) assertTrue(q, fresh(q).let { it.action is ChatAction.CopyReports || it.lines.size == 4 })
        val rfu = fresh("salin laporan rfu").action as ChatAction.CopyReports
        assertEquals(listOf(id("DT-901", "RFU")), rfu.ids)
        for (q in listOf("makasih ya", "terima kasih", "thanks", "makasih banyak pak", "oke makasih")) repeat(6) { turn ->
            memory = ChatMemory(turn = turn)
            ask(q).text.let { assertTrue("$q: $it", "ama-sama" in it) }
        }
        assertTrue(fresh("thank you").text.let { "welcome" in it || "Sama-sama" in it })
        for (q in listOf("cara menyalin laporan gimana", "gimana cara salin laporan", "bagaimana cara menyalin semua laporan")) fresh(q).let { assertTrue(q + it.text, it.action == null && "tombol Salin" in it.text) }
        for (q in listOf("Kamu bisa apa saja?", "kamu bisa apa", "fungsi kamu apa", "bisa apa aja kamu")) assertTrue(q + fresh(q).text, fresh(q).lines.any { "Betulkan" in it.title })
        assertTrue("bahasa Indonesia" in fresh("kamu bisa bahasa jawa").text)
        for (q in listOf("kamu sudah pintar belum", "seberapa pintar kamu sekarang")) assertTrue(q, "etepatan" in fresh(q).text || "Belum" in fresh(q).text)
    }

    @Test
    fun namanyaDipakaiBilaDiketahui() {
        assertTrue(fresh("saya pulang ke kampung, selamat natal ya", facts(ChatMe("Budi"))).text.isNotEmpty())
        assertTrue(fresh("assalamualaikum", facts(ChatMe("Budi"))).text.startsWith("Waalaikumsalam"))
        assertEquals("Nama Anda Budi.", fresh("siapa nama saya", facts(ChatMe("Budi"))).text)
        val a = fresh("nama saya budi contoh").action as ChatAction.Remember
        assertEquals("Budi Contoh", a.me.name)
        assertEquals("Raka", (fresh("nama kamu Raka").action as ChatAction.Remember).me.bot)
        // Ditanya namanya, tetapi menjawab hal lain: bukan nama.
        assertTrue(fresh("boleh kenalan").text.contains("Nama Anda siapa?"))
        assertNull(ask("selamat natal ya").action)
        ask("boleh kenalan")
        assertEquals("Wira", (ask("wira").action as ChatAction.Remember).me.name)
        assertNull("pertanyaan bukan nama", fresh("nama saya siapa").action)
    }

    @Test
    fun yangHarusDikerjakanDisusunDariLaporan() {
        val a = fresh("apa yang harus saya kerjakan sekarang")
        assertTrue(a.lines.toString(), a.lines.any { it.title.startsWith("Salin 4 laporan") })
        assertTrue(a.lines.any { "DT-907" in it.title })
        assertTrue(fresh("unit mana yang paling parah").text.startsWith("Kalau dilihat dari lamanya, DT-907"))
        assertTrue(fresh("bacakan laporan terakhir").text.startsWith("Yang terbaru EX-950 BD, dikirim Rudi Uji jam 13.10"))
    }

    // ------------------------------------------------------------------ membetulkan laporan lewat obrolan

    private fun edit(q: String): Triple<Long, String?, ChatChange>? = (fresh(q).action as? ChatAction.Edit)?.let { Triple(it.itemId, it.unit, it.change) }

    @Test
    fun unitDigantiLewatObrolan() {
        val want = Triple(id("DT-907", "BD"), "DT-907", ChatChange.Unit("DT-910"))
        for (q in listOf(
            "dt 907 seharusnya dt 910", "DT 907 harusnya DT-910", "ganti unit laporan dt 907 jadi dt 910", "ubah dt 907 menjadi 910", "bukan dt 907 tapi dt 910", "yang benar dt 910 bukan dt 907", "tolong ganti dt 907 ke dt 910 ya", "dt 907 maksudnya dt 910"
        )) assertEquals(q, want, edit(q))
        fresh("dt 907 kenapa?")
        assertEquals(want, (ask("unitnya salah, harusnya dt 910").action as ChatAction.Edit).let { Triple(it.itemId, it.unit, it.change) })
        assertTrue(fresh("unitnya salah").text.contains("yang mana"))
        assertTrue("ditanya kode yang benar", ask("DT-907").text.contains("seharusnya apa"))
        assertEquals(ChatChange.Unit("DT-910"), (ask("910").action as ChatAction.Edit).change)
        assertTrue(fresh("dt 933 seharusnya dt 910").text.startsWith("Belum ada laporan DT-933"))
    }

    @Test
    fun jenisDanIsianDigantiLewatObrolan() {
        val bd = id("DT-907", "BD")
        for (q in listOf("ubah dt 907 jadi rfu", "jadikan dt 907 rfu", "dt 907 seharusnya rfu", "tandai dt 907 sudah ready", "dt 907 bukan bd tapi rfu", "ganti status dt 907 jadi ready")) assertEquals(q, Triple(bd, "DT-907", ChatChange.Kind(BdIntent.RFU)), edit(q))
        assertEquals(Triple(bd, "DT-907", ChatChange.Field(BdPart.PROBLEM, "low power")), edit("problem dt 907 bukan overheat tapi low power"))
        assertEquals(Triple(bd, "DT-907", ChatChange.Field(BdPart.LOKASI, "Workshop timur")), edit("ganti lokasi DT 907 jadi Workshop timur"))
        assertEquals(Triple(bd, "DT-907", ChatChange.Field(BdPart.MULAI, "08.30")), edit("jam mulai dt 907 harusnya 8.30"))
        assertEquals(Triple(bd, "DT-907", ChatChange.Field(BdPart.MEKANIK, "Seno Uji")), edit("tambahkan mekanik dt 907 Seno Uji"))
        // Jam selesai ada di laporan RFU-nya, bukan di laporan BD-nya.
        assertEquals(Triple(id("DT-901", "RFU"), "DT-901", ChatChange.Field(BdPart.SELESAI, "10.40")), edit("jam selesai dt 901 harusnya 10.40"))
        assertTrue(fresh("jam mulai dt 907 harusnya sore").text.contains("jamnya"))
    }

    @Test
    fun pertanyaanTidakPernahMengubahLaporan() {
        for (q in listOf(
            "dt 907 kenapa?", "dt 907 sudah rfu belum", "kapan dt 907 rfu", "siapa mekanik dt 907", "lokasi dt 907", "jam mulai dt 907", "problem dt 907 apa", "cara ganti unit yang salah", "kenapa dt 907 bukan rfu", "unit apa yang masih bd", "dt 907 bd", "berapa lama dt 907 bd",
            "bukan laporan: DT 907 perdana RNI", "apakah dt 907 seharusnya rfu"
        )) assertFalse(q, fresh(q).action is ChatAction.Edit)
        // Kalimat biasa yang kebetulan menyebut unit dan mekanik tidak mengubah isian apa pun.
        for (q in listOf(
            "tolong koreksi: hari ini dt 907 bd lagi karena rem blong, mekanik blm datang", "catat besok pagi dt 907 masuk workshop, mekanik dedi yang pegang", "tambahkan mekanik dt 907 belum ada", "mekanik dt 907 harusnya belum datang"
        )) assertFalse(q, fresh(q).action is ChatAction.Edit)
        assertTrue(fresh("mekanik dt 907 harusnya belum datang").text.startsWith("Nama mekaniknya siapa"))
        assertEquals(ChatChange.Field(BdPart.MEKANIK, "Dedi"), (fresh("koreksi: mekanik dt 907 Dedi").action as ChatAction.Edit).change)
        assertTrue("kabar baru bukan pembetulan", fresh("DT 907 itu sudah ready").let { it.action !is ChatAction.Edit && it.after!!.contains("DT-907 tercatat BD sejak 09.00") })
    }

    // ------------------------------------------------------------------ menyusun pesan

    @Test
    fun pesanDisusunDariLaporan() {
        val a = fresh("balas pesan ini \"izin pak ex 950 gimana statusnya\"")
        assertTrue(a.text, "Izin info pak, EX 950 masih BD sejak jam 13.00, problem hose boom bocor, menunggu hose." in a.text)
        assertEquals(ChatAction.CopyText(a.memory.draft!!), ask("Salin balasannya").action)
        assertTrue(fresh("buatkan balasan untuk pesan ini: dt 901 sudah ready belum?").text.contains("DT 901 sudah RFU jam 10.25"))
        // RFU yang laporan BD-nya ada tidak kekurangan jam mulai maupun problem; yang laporan BD-nya tidak pernah masuk, iya.
        assertEquals("Semua laporan yang belum disalin sudah lengkap, jadi tidak ada yang perlu diminta.", fresh("buatkan pesan minta laporan dilengkapi").text)
        val kurang = ChatFacts(records + report(at(3, 14, 0), "Tono Uji", "DT 915 ready jam 13.50"), now, zone)
        fresh("buatkan pesan minta laporan dilengkapi", kurang).let { r -> assertTrue(r.text, "Mohon rekan-rekan melengkapi laporan berikut:\n- DT 915: jam mulai, problem" in r.text) }
        assertTrue(fresh("buatkan laporan shift untuk atasan").text.contains("REKAP SHIFT 1"))
        // Titipan kalimat tidak tersimpan sebagai pelajaran dan tidak dinilai sebagai laporan.
        for (q in listOf("buatkan pesan untuk grup: mulai besok laporan wajib tulis jam mulai dan jam selesai", "rapikan kalimat ini: unit tadi sdh di cek mekanik tp blm bs jalan krn nunggu part")) fresh(q).let { r ->
            assertTrue(q, r.action == null && r.memory.pending == null && "belum bisa saya susunkan" in r.text)
        }
        assertFalse("menegur jawaban, bukan minta dibuatkan", fresh("jawab yang benar dong").text.contains("Balasan"))
        assertTrue("laporan baru tetap laporan", fresh("tolong buatkan laporan bd dt 912 ban pecah di km 5 jam 13.20").memory.pending is ChatPending.Insert)
    }

    // ------------------------------------------------------------------ mengajari balasan

    @Test
    fun balasanBisaDiajarkan() {
        assertEquals(ChatAction.TeachReply("oke gas", "siap komandan"), fresh("kalau saya tulis \"oke gas\" jawab \"siap komandan\"").action)
        assertEquals(ChatAction.TeachReply("halo bos", "siap komandan"), fresh("kalau saya tulis halo bos jawab siap komandan").action)
        fresh("mana kopinya")
        assertEquals(ChatAction.TeachReply("mana kopinya", "di dapur bos"), ask("harusnya jawab \"di dapur bos\"").action)
        val taught = facts(taught = ChatTaught(listOf("oke gas" to "siap komandan")))
        assertEquals("siap komandan", fresh("Oke gas ya", taught).text)
        assertFalse(fresh("oke makasih", taught).text == "siap komandan")
        assertNull("soal unit tetap dari laporannya", fresh("kalau saya tulis dt 907 kenapa jawab aman").action)
    }

    @Test
    fun jawabanYangDikeluhkanBisaDibetulkan() {
        fresh("hahaha lucu")
        val a = ask("gak nyambung")
        assertTrue(a.text, "hahaha lucu" in a.text)
        assertTrue(ask("Ajari jawabannya").text.contains("saya sebaiknya jawab apa"))
        assertEquals(ChatAction.TeachReply("hahaha lucu", "syukurlah bos"), ask("syukurlah bos").action)
        // Keluhan tentang jawaban laporan: arti lain ditawarkan, dan pilihannya diingat.
        fresh("yang rusak karena ban")
        val b = ask("bukan itu maksud saya")
        assertTrue(b.chips.size >= 3)
        assertTrue(ask(b.chips.first()).action is ChatAction.Phrase)
    }

    @Test
    fun ingatanTersimpanUtuh() {
        val me = ChatMe("Budi", "Raka", listOf(ChatNote("besok masuk malam", now)))
        assertEquals(me, ChatMe.decode(me.encode()))
        assertEquals(ChatMe(), ChatMe.decode("rusak"))
        assertEquals("besok saya masuk malam", (fresh("ingat ya besok saya masuk malam").action as ChatAction.Remember).me.notes.single().text)
    }
}
