package com.messagevault.app.core.bd

import com.messagevault.app.core.Json
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Pengetahuan Base Control: berkas, unit, lokasi, nama mekanik, dan saran komponen. Semua datanya fiktif. */
class BdKnowledgeTest {
    private val text = checkNotNull(javaClass.getResourceAsStream("/pengetahuan-uji.json")) { "data uji tidak ada" }.use { it.readBytes().toString(Charsets.UTF_8) }
    private val k = BdKnowledge.parse(text)
    private val model by lazy { BdComponents.train(k) }

    @Test
    fun berkasDibacaDanYangRusakDitolakDenganPesan() {
        assertEquals(6, k.units.size)
        assertEquals(10, k.people.size)
        assertEquals(8, k.mechanics)
        assertEquals("02/12/2026", k.until)
        assertEquals("BRK", k.majors["BRAKE"])
        fun message(s: String): String = try {
            BdKnowledge.parse(s)
            fail("harus ditolak: $s")
            ""
        } catch (e: Json.Invalid) {
            e.message!!
        }
        assertTrue(message("{\"a\": 1").startsWith("Berkas JSON rusak"))
        assertEquals("Ini bukan berkas pengetahuan Base Control.", message("[1, 2]"))
        assertEquals("Berkas ini tidak berisi daftar unit atau man power Base Control.", message("{\"nama\": \"lain\"}"))
        // Berkas data alat tanpa ketentuan tetap bisa dipakai untuk unit dan nama, tanpa saran komponen.
        val plain = BdKnowledge.parse("{\"units\": {\"DT-901\": {\"hm\": 10}}, \"manpower\": [[\"Tono Uji\", \"REGU\", \"M1\", \"Mekanik\", true]]}")
        assertFalse(plain.hasRules)
        assertNull(BdComponents.train(plain).advise("rem blong", null, "DT", BdJob.BREAKDOWN))
    }

    @Test
    fun json() {
        val v = Json.parse("""{"a": [1, -2.5e1, true, null, "x\"\u0041\n"], "b": {}}""") as Map<*, *>
        assertEquals(listOf(1.0, -25.0, true, null, "x\"A\n"), v["a"])
        for (bad in listOf("", "{", "[1,]", "{\"a\" 1}", "nul", "\"abc", "[1] x", "{'a': 1}")) {
            try {
                Json.parse(bad)
                fail("harus ditolak: $bad")
            } catch (_: Json.Invalid) {
            }
        }
    }

    @Test
    fun unitDiperiksaKeDaftar() {
        assertTrue(k.checkUnit("DT-901").known)
        assertTrue("LV 13 = RJS-LV-13", k.checkUnit("LV-13").known)
        val near = k.checkUnit("DT-903")
        assertFalse(near.known)
        assertEquals(setOf("DT-901", "DT-902"), near.options.toSet())
        assertEquals("excavator dengan breaker", listOf("RB-955"), k.checkUnit("EX-955").options)
        assertEquals(listOf("DT-920"), k.unitsNumbered(920))
        assertTrue(k.checkUnit("DT-901", hm = 9000).note!!.contains("14000"))
        assertNull(k.checkUnit("DT-901", hm = 14020).note)
    }

    @Test
    fun lokasiDitulisSepertiDiBaseControl() {
        assertEquals("CE 3", k.place("ce3")?.name)
        assertEquals("Workshop", k.place("ws")?.name)
        assertEquals("Workshop", k.place("workshp")?.name)
        assertEquals("Parkiran DTH", k.place("parkiran dth dekat mess")?.name)
        assertNull("km 13 bukan km 12", k.place("km 13"))
    }

    @Test
    fun namaPanggilanDicocokkanTanpaMenebakDiamDiam() {
        fun one(s: String, type: String? = null) = k.name(s, type)
        assertEquals("Tono Uji", one("tono").person?.name)
        assertEquals(BkName.State.EJAAN, one("udin").state)
        assertEquals("Muhammad Wahyudin Uji", one("udin").person?.name)
        // Nama kembar: tidak dipilihkan, kecuali regunya hanya punya satu.
        val twins = one("budi", "DT")
        assertEquals(BkName.State.PILIH, twins.state)
        assertEquals(2, twins.options.size)
        assertEquals("Dedi Kurnia Uji", one("dedi", "DT").person?.name)
        assertEquals("Dedi Pranata Uji", one("dedi", "EX").person?.name)
        assertEquals(BkName.State.PASTI, one("dedi", "EX").state)
        // Pengawas dan admin tidak boleh masuk kolom MAN POWER.
        assertEquals(BkName.State.BUKAN_MEKANIK, one("bima").state)
        assertEquals(BkName.State.BUKAN_MEKANIK, one("pak sari").state)
        assertEquals(BkName.State.TIDAK_ADA, one("zulkarnaen").state)
        assertEquals("ejaan", "Muhammad Wahyudin Uji", one("wahyudn").person?.name)
        val list = k.names("Tono, dedi & bima", "DT")
        assertEquals(listOf("Tono Uji", "Dedi Kurnia Uji", "Bima Sakti Uji"), list.map { it.person?.name })
        assertEquals("dua nama tanpa koma", 2, k.names("tono yoga", "DT").size)
        // Pilihan pengguna diingat.
        assertEquals("Budi Hartono Uji", k.name("Budi", "DT", mapOf("budi" to "Budi Hartono Uji")).person?.name)
        // Kata terpendek yang oleh rumus sheet dibaca sebagai orang itu: "Budi" selalu dibaca sebagai yang paling atas di daftar.
        assertEquals("Budi", k.sheetName(k.people.first { it.name == "Budi Santoso Uji" }))
        assertEquals("Hartono", k.sheetName(k.people.first { it.name == "Budi Hartono Uji" }))
    }

    private fun advise(problem: String?, action: String? = null, type: String = "DT", job: BdJob = BdJob.BREAKDOWN, waiting: String? = null) = model.advise(problem, action, type, job, waiting)!!

    @Test
    fun saranMemakaiEjaanKetentuan() {
        for (p in listOf("rem blong", "ban bocor pos 4", "hose arm bocor", "lampu mati", "low power", "ac tidak dingin", "sesuatu yang belum pernah ada")) {
            val a = advise(p)
            assertTrue("$p → ${a.major}", a.major in k.majors)
            assertTrue("$p → ${a.sub}", a.sub in k.subs.values.flatten() || a.sub == "OTHER")
            assertTrue("$p → ${a.reason}", a.reason in k.reasons)
            assertNotNull(a.code)
        }
        assertEquals(listOf("BRAKE", "NEED ADJUST", "B0"), advise("stel rem").let { listOf(it.major, it.reason, it.code?.code) })
        assertEquals(listOf("TYRE", "LEAK", "BT"), advise("tyre pos 6 bocor", "ganti tyre pos 6").let { listOf(it.major, it.reason, it.code?.code) })
        assertEquals("LINING BRAKE", advise("kampas rem tipis").sub)
        assertEquals("BRAKE", advise("stel rem").sub)
    }

    @Test
    fun aturanPengguna() {
        // Yang sudah ditentukan pengguna selalu menang.
        advise("Oil Brake Bocor").let { assertEquals(listOf("BRAKE", "OIL", "LEAK"), listOf(it.major, it.sub, it.reason)); assertEquals(BkConfidence.TINGGI, it.confidence) }
        // Kebanyakan penambahan cairan → TOP UP; satu penambahan cairan di antara pekerjaan lain tidak.
        assertEquals("TOP UP", advise("ac hot, add oil retarder, add oil engine").major)
        assertEquals("BRAKE", advise("stel rem, cek chamber, oil retarder low").major)
        // AC hanya bila laporannya cuma AC.
        assertEquals("AIR CONDITIONING", advise("ac tidak dingin").major)
        assertEquals("BRAKE", advise("ac tidak dingin, stel rem").major)
        assertEquals("pintu vessel bukan pintu kabin", "VESSEL", advise("pintu vessel lepas").major)
        // Pekerjaan terjadwal dari jenis laporannya.
        advise("Greasing", job = BdJob.GREASING).let { assertEquals(listOf("PREVENTIVE MAINTENANCE", "GREASING", "PREVENTIVE MAINTENANCE", "B13"), listOf(it.major, it.sub, it.reason, it.code?.code)) }
        assertFalse("kerusakan tidak disarankan sebagai pekerjaan terjadwal", advise("bunyi aneh").let { a -> a.major == "PREVENTIVE MAINTENANCE" || a.options.any { it.major == "PREVENTIVE MAINTENANCE" } })
        assertEquals("B1", advise("hose boom bocor", waiting = "hose").code?.code)
        assertEquals("B2", advise("DT nabrak tanggul").code?.code)
    }

    @Test
    fun pilihanPenggunaDipelajariUntukLaporanSerupa() {
        val before = advise("rotary mati").major
        assertEquals("WORK EQUIPMENT", before)
        val lessons = listOf(
            BkLesson("rotary mati", "", "DT", BkPart.MAJOR, "ELECTRICAL SYSTEM", 1), BkLesson("rotary mati", "", "DT", BkPart.SUB, "ROTARY", 1),
            BkLesson("lampu rotary mati sebelah kiri", "", "DT", BkPart.MAJOR, "ELECTRICAL SYSTEM", 2)
        )
        val after = BdComponents.train(k, lessons).advise("Rotary mati", null, "DT", BdJob.BREAKDOWN)!!
        assertEquals(listOf("ELECTRICAL SYSTEM", "ROTARY"), listOf(after.major, after.sub))
        assertEquals(setOf(BkPart.MAJOR, BkPart.SUB), after.yours)
        // Laporan lain tidak ikut bergeser.
        assertEquals("BRAKE", BdComponents.train(k, lessons).advise("stel rem", null, "DT", BdJob.BREAKDOWN)!!.major)
    }

    @Test
    fun hasilLatihanSelaluSama() {
        val a = BdComponents.train(k).advise("hose boom pecah", null, "EX", BdJob.BREAKDOWN)
        val b = BdComponents.train(k).advise("hose boom pecah", null, "EX", BdJob.BREAKDOWN)
        assertEquals(a, b)
        assertEquals("HYDRAULIC SYSTEM", a?.major)
    }

    @Test
    fun tanyaJawabDariPengetahuan() {
        fun ask(q: String, records: List<BdRecord> = emptyList()) = BkAsk.answer(q, k, model, records)
        val a = ask("Komponen untuk stel rem?")!!
        assertTrue(a.text, "Major Component: BRAKE" in a.text)
        assertTrue(ask("siapa udin?")!!.text.startsWith("Muhammad Wahyudin Uji"))
        assertTrue(ask("siapa bima")!!.text.contains("bukan mekanik"))
        assertNull("pertanyaan tentang laporan diteruskan", ask("siapa mekanik DT 901?"))
        assertNull(ask("unit apa yang masih BD?"))
        val now = LocalDate.of(2026, 12, 3).atTime(9, 0).atZone(ZoneId.of("Asia/Makassar")).toInstant().toEpochMilli()
        val r = BdRecord(1, "DT-901", BdStatus.BD, BdJob.BREAKDOWN, now, LocalDate.of(2026, 12, 3), BdShift.DAY, problem = "hose arm bocor")
        assertTrue(ask("komponen DT 901?", listOf(r))!!.text.contains("HYDRAULIC SYSTEM"))
        assertTrue(ask("komponen DT 902?", listOf(r))!!.text.startsWith("Belum ada laporan DT-902"))
    }
}
