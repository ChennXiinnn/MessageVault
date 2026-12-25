package com.messagevault.app.core.bd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Posisi dan HM unit dari pesan grup, juga yang bukan laporan. Semua unit, tempat, dan namanya fiktif. */
class BdUnitNotesTest {
    private val k = BdKnowledge.parse(
        """{"units": {"DT-901": {"hm": 14000, "pos": ["Workshop"], "n": 20}, "DT-904": {"hm": 6097, "pos": ["Parkiran Timur"], "n": 14}, "EX-904": {"hm": 1400, "pos": ["Quarry Barat"], "n": 9},
            "DT-905": {"hm": 6902, "pos": ["Workshop"], "n": 12}, "EX-950": {"hm": 1560, "pos": ["Quarry Barat"], "n": 12}},
            "locations": [["Workshop", 90, "workshop"], ["KM 12", 30, "km12"], ["KM 17", 20, "km17"], ["KM 9,5", 9, "km95"], ["CE 3", 40, "ce3"], ["Parkiran Timur", 30, "parkirantimur"], ["Parkiran Timor", 2, "parkirantimor"],
            ["Quarry Barat", 25, "quarrybarat"], ["kuari barat", 3, "kuaribarat"], ["Quary Barat", 2, "quarybarat"], ["Pit", 12, "pit"], ["Pit Stop Utara", 8, "pitstoputara"], ["Quarry XY", 9, "quarryxy"], ["Quarry XZ", 8, "quarryxz"]],
            "manpower": [["Tono Uji", "REGU", "M1", "Mekanik", true]]}"""
    )
    private val places = BdPlaces(k.places)

    private fun read(text: String, vararg taught: String): List<String> =
        BdUnitNotes.read(text, taught.toList(), k, places, lastHm = { u -> k.units[u]?.hm?.toDouble() }).map { n ->
            n.unit + (n.place?.let { (if (n.heading) " ke " else " @ ") + it } ?: "") + (n.hm?.let { " HM " + BdUnitBook.hmText(it) } ?: "") + (n.hmTyped?.let { " ($it)" } ?: "")
        }

    private fun one(text: String, vararg taught: String): String? = read(text, *taught).singleOrNull()

    // ------------------------------------------------------------------ tempat

    @Test
    fun namaTempatDisamakanTanpaMencampurYangBerbeda() {
        assertEquals("Workshop", places.name("ws"))
        assertEquals("Workshop", places.name("Workshp"))
        assertEquals("ejaan lain memakai nama yang paling sering ditulis", "Parkiran Timur", places.name("parkiran timor"))
        assertEquals("Quarry Barat", places.name("kuari barat"))
        assertEquals("Quarry Barat", places.name("QUARY BARAT"))
        assertEquals("CE 3", places.name("ce3"))
        assertEquals("KM 9,5", places.name("km 9.5"))
        assertNull("angka tidak boleh berbeda", places.name("km 13"))
        assertEquals("singkatan harus sama persis", "Quarry XZ", places.name("quarry xz"))
        assertNull(places.name("quarry xa"))
    }

    @Test
    fun posisiDariPesanBiasa() {
        assertEquals("DT-901 @ Parkiran Timur", one("Dt 901 parkiran timur"))
        assertEquals("DT-901 @ Parkiran Timur", one("DT 901 standby di parkiran timor pak"))
        assertEquals("DT-901 @ KM 12", one("posisi DT 901 km 12"))
        assertEquals("EX-950 @ Quarry Barat", one("exa 950 kerja di kuari barat"))
        assertEquals("DT-901 @ KM 17", one("DT 901 mogok di KM 17 pak"))
        assertEquals("DT-901 @ Pit", one("DT 901 di pit"))
        assertEquals("tidak diringkas menjadi Pit", "DT-901 @ Pit Utara", one("DT 901 di pit utara"))
        assertEquals("DT-901 @ Pit 3", one("DT 901 kerja di pit 3 pak"))
        assertEquals("lamanya, bukan nomor pitnya", "DT-901 @ Pit", one("DT 901 berhenti di pit 10 menit"))
        assertEquals("DT-901 @ Pit Stop Utara", one("DT 901 antri pit stop utara"))
        assertEquals("DT-901 @ Pit Stop Utara", one("DT 901 antri pitstop utara"))
        assertEquals("DT-901 @ Pit Rantau", one("DT 901 mogok di pit rantau"))
        assertEquals("nomornya saja, daftar unit memastikannya", "DT-905 @ Workshop", one("NO UNIT : 905\nLOKASI : ws"))
        assertEquals("kata yang diajarkan pengguna", "EX-950 @ CE 3", one("merah 950 di CE 3", "merah=ex"))
        assertEquals("tempat yang belum pernah ditulis di Base Control", "DT-901 @ Simpang Rantau Utara", one("DT 901 mogok di simpang rantau utara"))
        assertEquals("DT-901 @ Jetty", one("DT 901 bongkar di jetty"))
        assertEquals("DT-901 ke Jetty", one("DT 901 hauling ke jetty"))
        assertEquals("tempat baru sesudah label yang jelas", "DT-901 @ Lapangan Baru", one("posisi DT 901 : posisi lapangan baru"))
    }

    @Test
    fun beberapaUnitDanDaftar() {
        assertEquals(listOf("DT-901 @ Workshop", "DT-904 @ Workshop", "DT-905 @ Workshop"), read("DT 901, 904, 905 di workshop"))
        assertEquals(listOf("DT-901 @ Quarry Barat", "DT-905 @ KM 12"), read("DT 901 quarry barat, DT 905 km 12"))
        assertEquals(listOf("DT-901 @ Parkiran Timur", "DT-904 @ Parkiran Timur", "EX-950 @ Quarry Barat"), read("Parkiran timur :\n- DT 901\n- DT 904\n\nQuarry barat :\n- EX 950"))
        assertEquals(listOf("DT-901 @ Workshop", "DT-904 @ KM 12"), read("Posisi DT :\n901 workshop\n904 km 12"))
        assertEquals(listOf("DT-901 @ Workshop", "EX-950 @ Workshop"), read("Unit standby di workshop DT 901 dan EX 950"))
        assertEquals("yang tidak disebut tempatnya tidak ikut", listOf("DT-905 @ Workshop"), read("DT 901 RNI, DT 905 di workshop"))
        assertTrue("jalannya yang licin, bukan posisi unitnya", read("km 12 licin, DT 901 hati hati").isEmpty())
        assertEquals(listOf("DT-901 @ Parkiran Baru", "DT-904 @ Parkiran Baru"), read("Parkiran baru:\nDT 901, 904"))
        assertEquals("tempatnya ditulis di bawah unitnya", listOf("DT-901 @ CE 3", "DT-905 @ CE 3"), read("DT 901\nDT 905\ndi CE 3"))
    }

    @Test
    fun menujuDanBerangkat() {
        assertEquals("DT-901 ke Quarry Barat", one("DT 901 otw quarry barat"))
        assertEquals("DT-901 ke Workshop", one("DT 901 dari km 12 ke workshop"))
        assertEquals("EX-950 ke CE 3", one("Exa 950 geser ke CE 3"))
        assertTrue("berangkat dari suatu tempat bukan posisinya sekarang", read("DT 901 dari km 12").isEmpty())
    }

    @Test
    fun permintaanDanPertanyaanBukanKeterangan() {
        for (text in listOf("tolong DT 901 geser ke quarry barat", "mohon DT 901 merapat ke ws", "DT 901 di mana?", "DT 901 di workshop?", "jangan parkir DT 901 di km 12", "besok DT 901 ke workshop", "Siapa di workshop", "siap pak", "DT 901 perdana RNI", "Info muatan 220")) {
            assertTrue(text + " → " + read(text), read(text).isEmpty())
        }
        // Permintaan yang menyebut HM tetap memberi tahu HM-nya.
        assertEquals("DT-901 HM 14.020", one("tolong DT 901 HM 14020 dijadwalkan service"))
    }

    /** Permintaan pengguna: posisi dan HM dibaca walaupun bukan laporan. Pesannya juga tidak ditanyakan "Ini laporan?". */
    @Test
    fun posisiSajaBukanLaporan() {
        fun verdict(text: String) = BdFilter.classify(BdInput(text, 1_766_500_000_000L)).verdict
        for (text in listOf("DT 902 di workshop", "DT 903 di ws", "DT 901 di parkiran timur", "posisi DT 902 workshop", "DT 902, 903 di bengkel pak", "DT 905 HM 6097.5", "EX 950 standby di km 12"))
            assertEquals(text, BdVerdict.OBROLAN, verdict(text))
        for (text in listOf("DT 902 BD di workshop", "DT 902 di workshop ganti ban", "DT 902 rem blong di workshop")) assertEquals(text, BdVerdict.LAPORAN, verdict(text))
        val taught = BdLessonBook(listOf(BdLesson(1, true, "DT 902 di workshop", 1)))
        assertEquals("diajarkan pengguna", BdVerdict.LAPORAN, BdFilter.classify(BdInput("DT 903 di workshop", 1_766_500_000_000L, lessons = taught)).verdict)
    }

    /** Laporan yang lokasinya belum pasti terbaca di lembarnya tetap memberi tahu posisinya. */
    @Test
    fun posisiDariLaporanDilengkapiKalimatnya() {
        val text = "DT 902 di workshop ganti ban, dibantu DT 905"
        val r = BdFilter.classify(BdInput(text, 1_766_500_000_000L))
        val sheets = BdReader.read(text, r.units.take(1), r.job, r.status, r.shiftDate, r.shift)
        assertEquals(listOf("DT-902" to "Workshop"), BdUnitNotes.read(text, sheets = sheets, places = places).map { it.unit to it.place })
    }

    // ------------------------------------------------------------------ HM

    @Test
    fun hmDariPesanTanpaKeteranganRusak() {
        assertEquals("EX-950 HM 1.574", one("EX 950 HM 1574.0"))
        assertEquals("EX-950 HM 1.574,5", one("HM 1574,5 EX 950"))
        assertEquals("DT-901 HM 14.023", one("DT 901 hm : 14.023"))
        assertEquals("DT-904 @ Parkiran Timur HM 6.150,01 (615001)", one("NO UNIT <=> 904\nHOUR METER (HM) <=> 615001\nLOKASI <=> parkiran timur"))
        assertEquals("DT-901 @ KM 12 HM 14.023", one("DT 901 HM 14023 posisi km 12"))
        assertEquals(listOf("DT-901 HM 14.023", "DT-905 HM 6.950,5"), read("DT 901 HM 14023, DT 905 HM 6950.5"))
        assertEquals(listOf("DT-901 HM 14.023", "DT-905 HM 6.950,5", "EX-950 HM 1.580"), read("Update HM unit shift 1\nDT 901 : 14023\nDT 905 = 6950.5\nexa 950 1580"))
        assertEquals("tanpa kata HM, angka lain bukan HM", null, one("DT 901 muatan 220 ton"))
        assertTrue(read("DT 901 service jam 08.15").isEmpty())
    }

    @Test
    fun isianLaporanDipakaiBilaPesannyaLaporan() {
        val text = "LAPORAN BD\nNO UNIT : DT 901\nHM : 14.023\nLOKASI : kuari barat\nPROBLEM : rem blong"
        val r = BdFilter.classify(BdInput(text, 1_766_620_800_000, java.time.ZoneId.of("Asia/Makassar"), knowledge = k))
        val sheets = BdReader.read(text, r.units, r.job, r.status)
        assertEquals(listOf(BdUnitNote("DT-901", "Quarry Barat", hm = 14023.0)), BdUnitNotes.read(text, knowledge = k, places = places, sheets = sheets))
    }

    @Test
    fun angkaHm() {
        for ((s, v) in mapOf("1574.0" to 1574.0, "14.023" to 14023.0, "7.004,5" to 7004.5, "6150.01" to 6150.01, "615001" to 615001.0, "12.345.678" to 12345678.0)) assertEquals(s, v.takeIf { it <= 9_999_999 }, BdUnitNotes.hmValue(s))
        assertNull(BdUnitNotes.hmValue("-"))
        assertNull(BdUnitNotes.hmValue("0"))
        assertEquals("6.150,01", BdUnitBook.hmText(6150.01))
        assertEquals("1.574", BdUnitBook.hmText(1574.0))
        assertEquals("950,5", BdUnitBook.hmText(950.5))
    }

    // ------------------------------------------------------------------ catatan

    private val hour = 3_600_000L
    private fun BdUnitBook.tell(text: String, at: Long, id: Long, sender: String = "Tono", group: Long = 1) =
        with(BdUnitNotes.read(text, emptyList(), k, places, lastHm = ::lastHm), at, sender, "Grup Uji", group, id)

    @Test
    fun yangTerbaruMenangDanJamnyaDiingat() {
        val t = 1_000 * hour
        var b = BdUnitBook.EMPTY.tell("DT 901 di workshop", t, 1).tell("DT 901 parkiran timur", t + 2 * hour, 2, "Budi").tell("DT 901 masih di parkiran timur", t + 5 * hour, 3, "Sari")
        val here = b.page("DT-901")!!.place!!
        assertEquals("Parkiran Timur", here.text)
        assertEquals("sejak disebut pertama", t + 2 * hour to t + 5 * hour, here.since to here.at)
        assertEquals("Sari", here.sender)
        assertEquals(listOf("Parkiran Timur", "Workshop"), b.page("DT-901")!!.places.map { it.text })
        // Pesan lama yang baru terbaca tidak mengubah posisi terakhir.
        b = b.tell("DT 901 di CE 3", t + hour, 4)
        assertEquals(listOf("Parkiran Timur", "CE 3", "Workshop"), b.page("DT-901")!!.places.map { it.text })
        // Pesan yang diedit menggantikan catatan lamanya; grup yang dilepas dilupakan.
        assertEquals("Quarry Barat", b.tell("DT 901 di quarry barat", t + 5 * hour, 3).page("DT-901")!!.place!!.text)
        assertTrue(b.withoutGroup(1).isEmpty)
        assertEquals(b.encode(), BdUnitBook.decode(b.encode()).encode())
        assertEquals(b.page("DT-901"), BdUnitBook.decode(b.encode()).page("DT-901"))
    }

    @Test
    fun unitDiSatuTempat() {
        val t = 1_000 * hour
        val b = BdUnitBook.EMPTY.tell("DT 901, 904 di workshop", t, 1).tell("DT 905 di bengkel", t + hour, 2).tell("DT 904 otw km 12", t + 2 * hour, 3).tell("DT 901 di quarry barat", t + 3 * hour, 4)
        assertEquals(listOf("DT-905"), b.at("ws", places).map { it.unit })
        assertEquals(listOf("DT-901"), b.at("kuari barat", places).map { it.unit })
        assertTrue("baru menuju, belum di sana", b.at("km 12", places).isEmpty())
    }

    @Test
    fun hmYangTidakMasukAkal() {
        val t = 1_000 * hour
        val b = BdUnitBook.EMPTY.tell("DT 904 HM 6100", t, 1)
        assertNull(b.hmProblem("DT-904", 6110.0, t + 12 * hour))
        assertEquals("HM turun, sebelumnya 6.100", b.hmProblem("DT-904", 6000.0, t + 12 * hour))
        assertEquals("HM naik 900 dalam 12 jam, sebelumnya 6.100", b.hmProblem("DT-904", 7000.0, t + 12 * hour))
        assertNull("belum ada pembandingnya", b.hmProblem("DT-901", 1.0, t))
        // Titik yang tertinggal dibetulkan dari HM sebelumnya, dan tulisan aslinya diingat.
        val fixed = b.tell("DT 904 HM 61055", t + 6 * hour, 2)
        assertEquals("61055 belum cukup besar untuk dianggap tanpa titik", 61055.0, fixed.lastHm("DT-904")!!, 0.0)
        assertEquals("6.105,5" to "610550", b.tell("DT 904 HM 610550", t + 6 * hour, 2).page("DT-904")!!.hm!!.let { it.text to it.typed })
    }

    @Test
    fun daftarUnitDiperbaruiDariCatatan() {
        val t = 1_000 * hour
        val b = BdUnitBook.EMPTY.tell("DT 904 HM 6500 di ce 3", t, 1).tell("EX 977 di km 12", t, 2).tell("EX 977 di km 17", t + hour, 3).tell("EX 977 di ce 3", t + 2 * hour, 4).tell("EX 978 di ce 3", t, 5)
        val k2 = b.improve(k)!!
        assertEquals(6500, k2.units["DT-904"]!!.hm)
        assertEquals(listOf("CE 3", "Parkiran Timur"), k2.units["DT-904"]!!.places)
        assertTrue("sudah tiga kali disebut", k2.checkUnit("EX-977").known)
        assertTrue("baru sekali", !k2.checkUnit("EX-978").known)
        // Nomor saja: HM terbaru dari grup membuat pilihannya pasti.
        val text = "NO UNIT : 904\nHM : 6510\nPROBLEM : tidak bisa start\nSTATUS : BD"
        assertEquals("DT-904", BdFilter.classify(BdInput(text, 0, java.time.ZoneId.of("UTC"), knowledge = k2)).units.single().code)
    }
}
