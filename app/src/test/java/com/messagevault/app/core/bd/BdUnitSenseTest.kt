package com.messagevault.app.core.bd

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit yang salah ketik atau hanya ditulis nomornya: dibaca bila pasti, ditanyakan bila tidak, dan jawabannya diingat. Semua datanya fiktif. */
class BdUnitSenseTest {
    private val zone: ZoneId = ZoneId.of("Asia/Makassar")
    private val sentAt = ZonedDateTime.of(2026, 12, 25, 8, 20, 0, 0, zone).toInstant().toEpochMilli()

    /** Nomor 904 milik tiga jenis, 950 milik dua jenis, 905 hanya satu. */
    private val list = BdKnowledge.parse(
        """{"units": {
            "DT-901": {"hm": 14000, "pos": ["Workshop"], "n": 20}, "DT-904": {"hm": 6097, "pos": ["Parkiran Timur", "CE 3"], "n": 14},
            "EX-904": {"hm": 1400, "pos": ["Quarry"], "n": 9}, "D-904": {"hm": 10100, "pos": ["Disposal"], "n": 4}, "DT-905": {"hm": 6902, "pos": ["Workshop"], "n": 12},
            "EX-950": {"hm": 1560, "pos": ["Quarry"], "n": 12}, "DT-950": {"hm": 8800, "pos": ["KM 12"], "n": 6}, "MG-12": {"hm": 5000, "pos": [], "n": 5},
            "D-7": {"hm": 4100, "pos": [], "n": 3}, "EX-7": {"hm": 9100, "pos": [], "n": 3}, "ABC-LV-93": {"hm": 120000, "pos": [], "n": 2}},
            "manpower": [["Tono Uji", "REGU", "M1", "Mekanik", true]]}"""
    )

    private fun read(text: String, vararg taught: String, knowledge: BdKnowledge? = list): BdResult =
        BdFilter.classify(BdInput(text, sentAt, zone, extraUnitPrefixes = taught.toList(), knowledge = knowledge))

    private fun code(text: String, vararg taught: String, knowledge: BdKnowledge? = list): String? = read(text, *taught, knowledge = knowledge).units.singleOrNull()?.code

    private fun sheet(text: String, vararg taught: String): BdSheet = read(text, *taught).let { r -> BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift, extraUnitPrefixes = taught.toList()).single() }

    private val form = "🚨 LAPORAN KERUSAKAN UNIT / BREAKDOWN REPORT 🚨\n📅 TANGGAL/WAKTU<=> 25,12,2026\n👷‍♂️ Operator<=> budi uji\n🚜 NO UNIT <=> %s\n" +
        "⏱️ HOUR METER (HM) <=> %s\n📍 LOKASI / POSISI <=> %s\n👨‍💼 PENGAWAS LAPANGAN <=> pak @Tono Uji\n❌ PROBLEM / KENDALA <=> %s"

    private fun form(unit: String, hm: String, place: String, problem: String) = form.format(unit, hm, place, problem)

    // ------------------------------------------------------------------ dibaca

    @Test
    fun formulirDenganPemisahBerhiasDanUnitSalahKetik() {
        val text = form("Exa 950", "1574.0", "kuwari", "radio TDK bisa melempar")
        for (k in listOf(list, null)) {
            val r = read(text, knowledge = k)
            assertEquals(BdVerdict.LAPORAN, r.verdict)
            assertEquals("EX-950", r.units.single().code)
            assertTrue(r.reasons.toString(), r.reasons.any { it.startsWith("unit ditulis \"Exa 950\", dibaca EX-950") })
            assertNull(r.unitAsk)
        }
        val s = sheet(text)
        assertEquals("EX-950", s.value(BdPart.UNIT))
        assertEquals("ditulis \"Exa 950\"", s[BdPart.UNIT]?.note)
        assertEquals("1574.0", s.value(BdPart.HM))
        assertEquals("kuwari", s.value(BdPart.LOKASI))
        assertEquals("budi uji", s.value(BdPart.OPERATOR))
        assertEquals("pak @Tono Uji", s.value(BdPart.PENGAWAS))
        assertEquals("radio TDK bisa melempar", s.value(BdPart.PROBLEM))
    }

    @Test
    fun ejaanLainDibacaTanpaDaftarUnit() {
        val cases = mapOf(
            "exa 950" to "EX-950", "exca 950" to "EX-950", "exka 950" to "EX-950", "eksavator 950" to "EX-950", "excavator no 950" to "EX-950", "ex.950" to "EX-950", "exca-950" to "EX-950",
            "dumtruk 901" to "DT-901", "dump truck 901" to "DT-901", "damtruk 901" to "DT-901", "DT.901" to "DT-901", "dt no 901" to "DT-901", "dt no. 901" to "DT-901",
            "grader 12" to "MG-12", "motor grader 12" to "MG-12", "vibro 93" to "VB-93", "manhaul 93" to "MH-93", "genset 93" to "GS-93"
        )
        for ((typed, expected) in cases) {
            val r = read("$typed rem blong jam 08.15", knowledge = null)
            // Vibro bisa VB atau CP: tanpa daftar unit ditanyakan.
            if (typed.startsWith("vibro")) assertEquals(listOf("VB-93", "CP-93"), r.unitAsk?.options) else {
                assertEquals(typed, expected, r.units.singleOrNull()?.code)
                assertEquals(typed, BdVerdict.LAPORAN, r.verdict)
            }
        }
        // Dengan daftar unit, D atau DZ langsung pasti.
        assertEquals("D-7", code("dozer 7 rem blong jam 08.15"))
        assertEquals(listOf("D-7", "DZ-7"), read("dozer 7 rem blong jam 08.15", knowledge = null).unitAsk?.options)
    }

    @Test
    fun hanyaNomorDipilihDariIsiLaporannya() {
        // HM tanpa titik (615001 = 6150.01), tempat yang biasa, dan ban: tidak mungkin excavator atau dozer.
        val r = read(form("904", "615001", "parkiran timor", "greasing inspeksi+ tayer no 5 SDH kluar kawat"))
        assertEquals("DT-904", r.units.single().code)
        val why = r.reasons.first { it.startsWith("unit ditulis \"904\"") }
        assertTrue(why, "HM 6.150 cocok" in why && "titiknya tidak ditulis" in why && "Parkiran Timur" in why && "bukan EX-904 atau D-904" in why)
        assertEquals("ban saja sudah cukup", "DT-904", code("904 ban bocor di quarry"))
        assertEquals("HM saja sudah cukup", "EX-904", code("NO UNIT : 904\nHM : 1420\nPROBLEM : tidak bisa start\nSTATUS : BD"))
        assertEquals("hanya satu unit bernomor itu", "DT-905", code("NO UNIT : 905\nPROBLEM : tidak bisa start\nSTATUS : BD"))
        assertEquals("DT-905", code("905 rem blong jam 08.15"))
        assertTrue(read("905 rem blong jam 08.15").reasons.any { it.contains("nomor 905 hanya milik DT-905") })
    }

    @Test
    fun kataYangSamaBunyinyaTetapiBukanUnitTidakDibaca() {
        for (text in listOf("eka 2 orang datang, rem blong", "exa 3 unit standby di quarry", "exp 901 rem blong", "manual 93 dibuka", "shift 2 rem blong", "jam 10 rem blong", "km 12 ban bocor", "di pit 7 lampu mati", "tekanan 905 psi")) {
            assertTrue(text, read(text).units.isEmpty())
        }
        // Rekap jumlah bukan unit.
        assertTrue(read("DT : 45\nEX : 12\nDozer : 7").units.isEmpty())
    }

    // ------------------------------------------------------------------ ditanyakan

    @Test
    fun yangBelumPastiDitanyakanDenganPilihannya() {
        val start = read("NO UNIT : 904\nPROBLEM : tidak bisa start\nSTATUS : BD")
        assertEquals(BdVerdict.LAPORAN, start.verdict)
        assertTrue(start.units.isEmpty())
        assertEquals(listOf("DT-904", "EX-904", "D-904"), start.unitAsk?.options)
        assertTrue(start.flags.toString(), "unitnya tertulis \"904\", bisa DT-904, EX-904 atau D-904" in start.flags)
        assertEquals("boom: bukan truk", listOf("EX-904", "D-904"), read("NO UNIT : 904\nPROBLEM : boom bocor\nSTATUS : BD").unitAsk?.options)
        assertEquals("EX-950", read("NO UNIT : Merah 950\nPROBLEM : tidak bisa start\nSTATUS : BD").unitAsk?.options?.first())
        assertEquals(listOf("DT-901"), read("td 901 rem blong jam 08.15").unitAsk?.options)
        val unknown = read("hjp 905 bd rem blong", knowledge = null)
        assertEquals(BdVerdict.CEK, unknown.verdict)
        assertEquals("hjp", unknown.unitAsk?.word)
        assertEquals(listOf("unitnya tertulis \"hjp 905\", belum dikenal"), unknown.flags)
    }

    @Test
    fun petunjukYangBertentanganDitanyakanDenganSemuaPilihannya() {
        // Ada ban, tetapi HM-nya cocok dengan excavator.
        val r = read("NO UNIT : 904\nHM : 1420\nPROBLEM : ban pecah\nSTATUS : BD")
        assertTrue(r.units.isEmpty())
        assertEquals(setOf("EX-904", "DT-904", "D-904"), r.unitAsk?.options?.toSet())
    }

    @Test
    fun nomorYangTidakAdaDiDaftarDitanyakanBilaHmnyaCocokDenganUnitLain() {
        val r = read("DT 940 BD rem blong\nHM : 6950")
        assertEquals("DT-940", r.units.single().code)
        assertEquals(listOf("DT-904", "DT-940"), r.unitAsk?.options)
        assertTrue(r.flags.toString(), r.flags.any { it.startsWith("DT-940 tidak ada di daftar unit") && "DT-904" in it })
        assertNull("tanpa HM tidak ditebak", read("DT 940 BD rem blong").unitAsk)
        assertNull("unit yang dikenal", read("DT 904 BD rem blong\nHM : 6950").unitAsk)
        // Sekali dipastikan, tidak ditanyakan lagi.
        val lesson = BdUnitSense.lesson(r.unitAsk!!, "DT-940", real)
        assertEquals("dt 940=dt-940", lesson.entry)
        assertNull(read("DT-940 BD rem blong\nHM : 6950", lesson.entry!!).unitAsk)
        // Nomornya memang salah ketik, dan DT-940 tidak ada: tulisan itu langsung dibaca DT-904.
        val typo = BdUnitSense.lesson(r.unitAsk!!, "DT-904", real)
        assertEquals("dt 940=dt-904", typo.entry)
        assertEquals("\"DT 940\" berarti DT-904", typo.said)
        val again = read("DT-940 BD kopling slip", typo.entry!!)
        assertEquals("DT-904", again.units.single().code)
        assertNull(again.unitAsk)
        assertTrue(again.reasons.toString(), "unit ditulis \"DT-940\", dibaca DT-904: Anda pernah menggantinya" in again.reasons)
    }

    @Test
    fun kodeYangJelasTidakDigantiHanyaDiberiCatatan() {
        val r = read("DT 904 BD ban bocor\nHM : 1420")
        assertEquals("DT-904", r.units.single().code)
        assertTrue(r.flags.toString(), "HM 1.420 tidak cocok dengan DT-904 (terakhir 6.097), cocok dengan EX-904" in r.flags)
        assertTrue(read("DT 904 BD ban bocor\nHM : 6120").flags.none { it.startsWith("HM") })
        assertTrue(read("DT 904 BD ban bocor HM 1420").flags.any { it.startsWith("HM 1.420") })
    }

    // ------------------------------------------------------------------ diingat

    @Test
    fun jawabanBerlakuUntukNomorLain() {
        val ask = read("NO UNIT : Merah 950\nPROBLEM : tidak bisa start\nSTATUS : BD").unitAsk!!
        assertEquals("Merah 950", ask.written)
        val lesson = BdUnitSense.lesson(ask, "EX-950", real).entry!!
        assertEquals("merah=ex", lesson)
        assertEquals("EX-904", code("NO UNIT : merah 904\nPROBLEM : tidak bisa start\nSTATUS : BD", lesson))
        assertEquals("EX-777", code("NO UNIT : MERAH 777\nPROBLEM : tidak bisa start\nSTATUS : BD", lesson))
        assertTrue(read("NO UNIT : merah 904\nPROBLEM : tidak bisa start\nSTATUS : BD", lesson).reasons.any { it.contains("Anda ajarkan \"merah\" berarti EX") })
        // Nomor yang hanya milik jenis lain tetap ditanyakan, bukan dipaksakan.
        assertEquals(listOf("EX-901", "DT-901"), read("NO UNIT : merah 901\nPROBLEM : tidak bisa start\nSTATUS : BD", lesson).unitAsk?.options)
    }

    @Test
    fun kataUntukDuaJenisMemakaiDaftarUnit() {
        val entries = BdUnitSense.learned(BdUnitSense.learned(listOf("xkz"), "komatsu=ex"), "komatsu=d")
        assertEquals(listOf("xkz", "komatsu=ex/d"), entries)
        assertEquals("sama tidak diulang", entries, BdUnitSense.learned(entries, "komatsu=ex"))
        assertEquals("EX-950", code("komatsu 950 hose pecah jam 08.15", "komatsu=ex/d"))
        assertEquals(setOf("D-7", "EX-7"), read("komatsu 7 rem blong jam 08.15", "komatsu=ex/d").unitAsk?.options?.toSet())
    }

    private val real = setOf("DT-901", "DT-904", "EX-904", "D-904", "DT-905", "EX-950", "DT-950", "MG-12", "D-7", "EX-7", "LV-93")

    private fun ask(word: String, number: Int = 950, typed: String = "$word $number".trim()) = BdUnitGuess(typed, word, number, false, emptyList(), emptyList(), written = typed.uppercase())

    @Test
    fun yangDiingatDariUnitYangDiganti() {
        fun entry(g: BdUnitGuess, code: String) = BdUnitSense.lesson(g, code, real).entry
        assertEquals("sebutannya berlaku untuk semua nomor", "exka=ex", entry(ask("exka"), "EX-950"))
        assertEquals("dozer=d", entry(ask("dozer"), "D-950"))
        assertEquals("hanya nomor", "#950=ex-950", entry(ask(""), "EX-950"))
        assertEquals("kata umum di depan nomornya", "#950=ex-950", entry(ask("unit"), "EX-950"))
        assertEquals("nomornya yang salah", "merah 951=ex-950", entry(ask("merah", 951), "EX-950"))
        assertEquals("unit yang ditulis tidak ada", "ex 905=dt-905", entry(ask("ex", 905), "DT-905"))
        assertEquals("sebutannya jelas, unitnya tidak ada", "exa 905=dt-905", entry(ask("exa", 905), "DT-905"))
        assertEquals("nomor yang tidak dimiliki unit mana pun", "#906=dt-905", entry(ask("", 906), "DT-905"))
    }

    @Test
    fun yangMemangAdaTidakSelaluDiganti() {
        for ((g, code, kept) in listOf(Triple(ask("dt"), "EX-950", "DT-950"), Triple(ask("exa"), "DT-950", "EX-950"), Triple(ask("", 905), "DT-904", "DT-905"))) {
            val l = BdUnitSense.lesson(g, code, real)
            assertNull(g.typed, l.entry)
            assertEquals("\"${g.written}\" tidak diingat, karena $kept memang ada", l.said)
        }
        for ((g, code) in listOf(ask("bucket") to "EX-950", ask("shift", 2) to "DT-904", ask("ex") to "EX-950", ask("", 7) to "EX-7")) assertNull(g.typed, BdUnitSense.lesson(g, code, real).entry)
        // Unit yang sudah terbaca lalu dibetulkan pengguna.
        val g = BdUnitSense.guessOf("Exka 950")!!
        assertEquals("exka" to 950, g.word to g.number)
        assertNull(BdUnitSense.guessOf("tanpa nomor"))
    }

    @Test
    fun nomorYangPernahDijawabLangsungDibaca() {
        val taught = "#904=dt-904"
        assertEquals("tanpa daftar unit", "DT-904", code("NO UNIT <=> 904\nPROBLEM <=> tidak bisa start\nSTATUS : BD", taught, knowledge = null))
        assertEquals("DT-904", code("904 rem blong jam 08.15", taught, knowledge = null))
        assertEquals("DT-904", code("unit 904 rem blong jam 08.15", taught))
        assertEquals("DT-904", code("NO UNIT : 904\nPROBLEM : tidak bisa start\nSTATUS : BD", taught))
        assertTrue(read("904 rem blong jam 08.15", taught).reasons.toString().contains("nomor 904 pernah Anda pastikan DT-904"))
        assertEquals("904 pertama jadi kode, angka lain tetap", listOf("DT-904 rem blong jam 08.15 tekanan 904"), listOf(BdCopy.adjust("904 rem blong jam 08.15 tekanan 904", readings = BdReader.readings(read("904 rem blong jam 08.15 tekanan 904", taught).units)).text))
        // Isi laporannya menunjuk jenis lain, atau HM-nya cocok dengan unit lain: ditanyakan lagi.
        val boom = read("NO UNIT : 904\nPROBLEM : hose boom bocor\nSTATUS : BD", taught)
        assertFalse(boom.units.any { it.code == "DT-904" })
        val hm = read("NO UNIT : 904\nHM : 1420\nPROBLEM : tidak bisa start\nSTATUS : BD", taught)
        assertTrue(hm.units.isEmpty())
        assertEquals(listOf("EX-904", "DT-904"), hm.unitAsk?.options?.take(2))
        // Angka yang bukan unit tetap angka.
        for (text in listOf("DT 901 HM 904 rem blong", "muatan 904 ton", "DT 901 BD rem blong, sisa 904")) assertFalse(text, read(text, taught, knowledge = null).units.any { it.code == "DT-904" })
    }

    @Test
    fun nomorMilikDuaUnitDilihatDariIsinya() {
        val both = BdUnitSense.learned(BdUnitSense.learned(listOf("xkz"), "#904=dt-904"), "#904=ex-904")
        assertEquals(listOf("xkz", "#904=ex-904/dt-904"), both)
        assertEquals("EX-904", code("NO UNIT : 904\nPROBLEM : hose boom bocor\nSTATUS : BD", *both.toTypedArray(), knowledge = null))
        assertEquals("DT-904", code("NO UNIT : 904\nPROBLEM : ban pecah\nSTATUS : BD", *both.toTypedArray(), knowledge = null))
        assertEquals(listOf("EX-904", "DT-904"), read("NO UNIT : 904\nPROBLEM : tidak bisa start\nSTATUS : BD", *both.toTypedArray(), knowledge = null).unitAsk?.options)
    }

    @Test
    fun tulisanYangPernahDigantiLangsungDibaca() {
        val taught = "ex 905=dt-905"
        for (text in listOf("EX 905 BD rem blong jam 08.15", "EX-905 BD rem blong jam 08.15", "ex905 rem blong jam 08.15", "Ex.905 rem blong jam 08.15", "NO UNIT <=> EX - 905\nPROBLEM <=> rem blong\nSTATUS : BD")) assertEquals(text, "DT-905", code(text, taught))
        assertEquals("nomor lain tetap", "EX-950", code("EX 950 BD hose pecah", taught))
        assertEquals("isi laporannya tidak mungkin untuk DT", "EX-905", code("EX 905 BD hose boom pecah", taught))
        assertEquals("diganti lagi: yang terakhir berlaku", listOf("ex 905=ex-905"), BdUnitSense.learned(listOf(taught), "ex 905=ex-905"))
        assertEquals("EX-905", code("EX 905 BD rem blong jam 08.15", "ex 905=ex-905"))
        assertEquals("merah 951 menjadi EX-950", "EX-950", code("NO UNIT : Merah 951\nPROBLEM : hose pecah\nSTATUS : BD", "merah 951=ex-950"))
        // Teks salinannya memakai kode yang benar, dan lembarnya menyebut tulisan aslinya.
        val r = read("EX 905 BD rem blong jam 08.15", taught)
        assertEquals("DT-905 BD rem blong jam 08.15", BdCopy.adjust("EX 905 BD rem blong jam 08.15", readings = BdReader.readings(r.units)).text)
        assertEquals("ditulis \"EX 905\"".lowercase(), sheet("EX 905 BD rem blong jam 08.15", taught)[BdPart.UNIT]?.note?.lowercase())
    }

    /** Tanpa daftar unit, "DT 984" dari orang lain mungkin memang DT-984: tidak langsung diganti, tetapi ditanyakan. */
    @Test
    fun kodeBakuYangDigantiHanyaPastiUntukPengirimnya() {
        fun from(sender: String?, text: String, vararg taught: String) = BdFilter.classify(BdInput(text, sentAt, zone, extraUnitPrefixes = taught.toList(), sender = sender))
        val text = "DT 984 BD rem blong jam 08.15"
        val l = BdUnitSense.lesson(ask("dt", 984), "DT-985", sender = "a1b2")
        assertEquals("dt 984@a1b2=dt-985" to "\"DT 984\" dari pengirim ini berarti DT-985", l.entry to l.said)
        assertEquals("sebutan yang salah ketik tetap untuk semua orang", "exka=ex", BdUnitSense.lesson(ask("exka"), "EX-950", sender = "a1b2").entry)
        assertEquals("merah 951=ex-950", BdUnitSense.lesson(ask("merah", 951), "EX-950", sender = "a1b2").entry)

        val taught = l.entry!!
        assertEquals("DT-985", from("a1b2", text, taught).units.single().code)
        assertNull(from("a1b2", text, taught).unitAsk)
        for (sender in listOf("c3d4", null)) {
            val r = from(sender, text, taught)
            assertEquals("seperti tertulis", "DT-984", r.units.single().code)
            assertEquals(listOf("DT-985", "DT-984"), r.unitAsk?.options)
            assertEquals("DT-984 dari pengirim lain pernah Anda ganti menjadi DT-985", r.unitAsk?.note)
        }
        assertNull("unit lain tidak ikut ditanyakan", from("c3d4", "DT 986 BD rem blong jam 08.15", taught).unitAsk)
        assertEquals("DT 984", BdUnitSense.shown("DT 984@a1b2=dt-985"))

        // Orang kedua menulisnya sama dan artinya sama: berlaku untuk semua orang.
        val asked = from("c3d4", text, taught).unitAsk!!
        val second = BdUnitSense.lesson(asked, "DT-985", sender = "c3d4").entry!!
        assertEquals(listOf("xkz", "dt 984=dt-985"), BdUnitSense.learned(listOf("xkz", taught), second))
        assertEquals("DT-985", from("e5f6", text, "dt 984=dt-985").units.single().code)
        // Orang kedua memang bermaksud DT-984: orang lain tidak ditanyakan lagi, dan yang sudah diganti untuk orang pertama tetap.
        val real = BdUnitSense.lesson(asked, "DT-984", sender = "c3d4")
        assertEquals("DT-984 memang ada", real.said)
        val both = BdUnitSense.learned(listOf(taught), real.entry!!)
        assertEquals(listOf(taught, "dt 984=dt-984"), both)
        for (sender in listOf("c3d4", "e5f6", null)) from(sender, text, *both.toTypedArray()).let { r -> assertEquals("DT-984" to null, r.units.single().code to r.unitAsk) }
        assertEquals("DT-985", from("a1b2", text, *both.toTypedArray()).units.single().code)
        // Dibetulkan lagi menjadi seperti yang tertulis: yang keliru dilupakan.
        assertTrue(BdUnitSense.lesson(ask("dt", 984), "DT-984").asWritten)
        assertEquals(listOf(taught, "dt 984=dt-986"), BdUnitSense.mistaken(listOf("xkz", taught, "dt 984=dt-986", "dt 985=dt-986", "#984=dt-985"), "DT 984", "DT-984"))
        // Pengirim yang sama, artinya diganti: yang terakhir berlaku.
        assertEquals(listOf("dt 984@a1b2=dt-986"), BdUnitSense.learned(listOf(taught), "dt 984@a1b2=dt-986"))
        assertEquals("dua arti untuk dua orang", listOf(taught, "dt 984@c3d4=dt-986"), BdUnitSense.learned(listOf(taught), "dt 984@c3d4=dt-986"))
    }

    @Test
    fun jenisYangDigantiBerlakuUntukLaporanSerupa() {
        fun book(text: String, kind: BdIntent) = BdLessonBook(listOf(BdLesson(1, true, text, 1, intent = kind)))
        fun kind(text: String, lessons: BdLessonBook) = BdFilter.classify(BdInput(text, sentAt, zone, lessons = lessons))
        val lessons = book("DT 901 standby di workshop tunggu operator las", BdIntent.CONT)
        val r = kind("DT 905 standby di workshop tunggu operator las", lessons)
        assertEquals(BdStatus.CONTINUE, r.units.single().status)
        assertEquals(BdStatus.CONTINUE, r.status)
        assertTrue(r.reasons.toString(), r.reasons.any { it.startsWith("jenisnya mengikuti laporan serupa yang Anda ganti") })
        // Status yang tertulis jelas tidak ikut diganti pelajaran dari pesan yang tidak menulisnya.
        assertEquals(BdStatus.RFU, kind("DT 905 RFU standby di workshop tunggu operator las", lessons).units.single().status)
        val rfu = kind("DT 903 rem sudah aman jam 10.15", book("DT 901 rem sudah aman jam 09.00", BdIntent.RFU))
        assertEquals(BdStatus.RFU, rfu.units.single().status)
    }

    // ------------------------------------------------------------------ teks salinan

    @Test
    fun salinanFormulirMemakaiKodeBakuDanTulisanAslinyaTetapAda() {
        val text = form("Exa 950", "1574.0", "kuwari", "radio TDK bisa melempar")
        val r = read(text)
        val a = BdCopy.adjust(text, readings = BdReader.readings(r.units))
        val lines = a.text.lines()
        assertEquals("🚜 NO UNIT : EX-950 (Exa 950)", lines[3])
        assertEquals("⏱️ HOUR METER (HM) : 1574.0", lines[4])
        assertEquals("❌ PROBLEM / KENDALA : radio TDK bisa melempar", lines.last())
        assertEquals(text.lines().size, lines.size)
        assertEquals(listOf("unit \"Exa 950\" ditulis EX-950", "tanda \"<=>\" ditulis \":\" supaya terbaca alat Base Control"), a.adjustments)
        // Sesudah disesuaikan, alat (dan asisten ini) membacanya tanpa bantuan apa pun.
        assertEquals("EX-950", BdFilter.unitCodeOf(BdFilter.labelOf(lines[3].lowercase())!!.second))
    }

    @Test
    fun salinanKalimatBebasDiGantiDiTempatnya() {
        fun copy(text: String, vararg taught: String) = BdCopy.adjust(text, readings = BdReader.readings(read(text, *taught).units)).text
        assertEquals("EX-950 hose bucket pecah", copy("exca 950 hose bucket pecah"))
        assertEquals("LAPORAN BD\nEX-950 hose pecah\ndt 901 rem blong", copy("LAPORAN BD\nexa 950 hose pecah\ndt 901 rem blong"))
        assertEquals("kode yang diajarkan juga dibetulkan untuk alatnya", "EX-950 hose pecah jam 08.15", copy("merah 950 hose pecah jam 08.15", "merah=ex"))
        for (text in listOf("DT 901 BD rem blong", "dt901 rem blong @Tono", "DT 901, 905 greasing selesai 10.20", "LAPORAN BD\nUNIT : DT-901\nPROBLEM : rem blong")) assertEquals(text, copy(text))
    }

    @Test
    fun salinanDenganUnitPilihanPengguna() {
        // Formulir tanpa baris unit: kode di depan judul dibaca alat sebagai dua laporan, jadi ditulis sebagai baris sendiri.
        val a = BdCopy.adjust("LAPORAN BD\nPROBLEM : rem blong\nSTATUS : BD", chosen = "DT-901")
        assertEquals("LAPORAN BD\nPROBLEM : rem blong\nSTATUS : BD\nUNIT : DT-901", a.text)
        assertEquals(listOf("baris \"UNIT : DT-901\" (pilihan Anda) ditambahkan di akhir"), a.adjustments)
        assertEquals("NO UNIT : DT-904 (904)\nPROBLEM : tidak bisa start", BdCopy.adjust("NO UNIT : 904\nPROBLEM : tidak bisa start", chosen = "DT-904", typed = "904").text)
        assertEquals("NO UNIT : DT-904\nPROBLEM : tidak bisa start", BdCopy.adjust("NO UNIT :\nPROBLEM : tidak bisa start", chosen = "DT-904").text)
        assertEquals("DT-901 rem blong", BdCopy.adjust("td 901 rem blong", chosen = "DT-901", typed = "td 901").text)
        assertEquals("DT-901 rem blong pak", BdCopy.adjust("rem blong pak", chosen = "DT-901").text)
        assertEquals("nomornya diganti, bukan ditulis dua kali", "DT-920 ban bocor", BdCopy.adjust("920 ban bocor", chosen = "DT-920").text)
        assertEquals("nomor lain tetap ada", "DT-901 920 ban bocor", BdCopy.adjust("920 ban bocor", chosen = "DT-901").text)
        assertEquals("DT-904 BD rem blong\nHM : 6950", BdCopy.adjust("DT 940 BD rem blong\nHM : 6950", chosen = "DT-904", typed = "dt 940").text)
    }

    // ------------------------------------------------------------------ HM

    @Test
    fun hmDibacaSebagaiAngkaBulat() {
        for ((text, value) in mapOf("1574.0" to 1574, "14.023" to 14023, "7.004,5" to 7004, "615001" to 615001, "6430 jam" to 6430, "HM 1.420" to 1420, "12.345,67" to 12345)) assertEquals(text, value, BdUnitSense.hmOf(text))
        for (text in listOf(null, "", "-", "tidak ada")) assertNull(BdUnitSense.hmOf(text))
    }

    @Test
    fun titikHmYangTertinggalDisebutkan() {
        assertEquals("6150.01", BdKnowledge.missingPoint(615001, 6097))
        assertEquals("14020.5", BdKnowledge.missingPoint(140205, 14000))
        assertNull("kilometer LV memang ratusan ribu", BdKnowledge.missingPoint(120400, 120000))
        assertNull(BdKnowledge.missingPoint(615001, 900))
        assertTrue(list.checkUnit("DT-904", hm = 615001).note!!.contains("6150.01"))
        assertNotNull(list.checkUnit("DT-904", hm = 900).note)
        assertNull(list.checkUnit("LV-93", hm = 120400).note)
        assertFalse(list.checkUnit("DT-940").known)
    }
}
