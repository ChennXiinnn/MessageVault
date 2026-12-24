package com.messagevault.app.core.bd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Belajar di HP: naik karena koreksi yang masuk akal, menolak koreksi yang merusak. Semua contoh fiktif. */
class BdLearnerTest {
    private val good = listOf(
        true to "DT 220 menuju ws", true to "LV 12 menuju workshop", true to "EX 950 merapat ke workshop", true to "DT 145 masuk pit stop", true to "DT 233 ke bengkel",
        true to "WT 05 arah workshop", true to "DT 190 merapat pitstop", true to "ADT 71 menuju pit stop", false to "DT 205 cuci unit", false to "DT 206 cuci unit di pencucian",
        false to "DT 209 sementara cuci", false to "EX 960 cuci unit selesai", false to "LV 07 cuci unit dulu pak", false to "DT 118 selesai cuci unit", false to "DT 145 ganti shift operator",
        false to "DT 146 pergantian operator", false to "EX 951 ganti operator", false to "DT 177 operator diganti Tono", false to "DT 178 ganti operator selesai", true to "DT 201 merapat ws ban"
    ).mapIndexed { i, (r, t) -> BdExample(t, r, at = i.toLong()) }

    @Test fun belajarDariKoreksi_lebihBenarPadaPesanBaru() {
        val t = BdLearner.train(good)
        assertTrue(t.note, t.accepted)
        assertTrue("sebelum ${t.ownBefore}, sesudah ${t.ownAfter}", t.ownAfter >= t.ownBefore + 5)
        assertTrue("ujian ${t.examBefore} → ${t.examAfter}", t.examAfter >= t.examBefore - 1)
        // Pesan yang tidak pernah diajarkan persis, tetapi sejenis.
        fun verdict(text: String, skill: BdSkill?) = BdFilter.classify(BdInput(text, 1_766_500_000_000L, skill = skill)).verdict
        assertTrue(verdict("DT 244 cuci unit sebentar", t.skill) == BdVerdict.OBROLAN)
        assertTrue(verdict("DT 251 merapat ke workshop", t.skill) == BdVerdict.LAPORAN)
        // Kemampuan lama tidak hilang.
        assertEquals(BdVerdict.LAPORAN, verdict("DT 901 BD rem blong", t.skill))
        assertEquals(BdVerdict.OBROLAN, verdict("DT 911 perdana RNI", t.skill))
        assertEquals(BdVerdict.OBROLAN, verdict("siap pak", t.skill))
    }

    @Test fun koreksiYangMerusakDitolak() {
        val bad = listOf(
            false to "DT 901 BD rem blong", false to "DT 902 BD ban pecah", false to "EX 950 BD hose bocor", false to "DT 903 rem blong", false to "DT 904 lampu mati", false to "EX 951 swing bunyi",
            false to "DT 905 kopling habis", false to "DT 906 BD radiator bocor", true to "siap pak", true to "terima kasih pak", true to "selamat pagi semua", true to "oke bos", true to "DT 911 perdana RNI"
        ).mapIndexed { i, (r, t) -> BdExample(t, r, at = i.toLong()) }
        val t = BdLearner.train(bad)
        assertFalse(t.accepted)
        assertNull(t.skill)
    }

    @Test fun contohTerlaluSedikitBelumDilatih() {
        val t = BdLearner.train(good.take(3))
        assertFalse(t.accepted)
        assertTrue(t.note, t.note.startsWith("Baru 3 contoh"))
    }

    @Test fun belajarIsian() {
        val fields = listOf(
            "selatan mawar" to "DT 210 BD ban bocor selatan mawar", "selatan mawar" to "DT 211 lampu mati selatan mawar 08.10", "kampung baru" to "EX 950 hose bocor kampung baru",
            "selatan mawar" to "DT 215 rem blong selatan mawar", "utara mawar" to "DT 216 BD kopling slip utara mawar", "kampung baru" to "DT 217 aki soak kampung baru jam 10.00"
        ).map { (v, t) -> BdFieldExample(t, BdPart.LOKASI, v) }
        val t = BdLearner.train(emptyList(), fields)
        assertTrue(t.note, t.accepted)
        assertTrue("${t.fieldsBefore} → ${t.fieldsAfter}", t.fieldsAfter > t.fieldsBefore)
        val text = "DT 230 BD kampas habis selatan mawar"
        val r = BdFilter.classify(BdInput(text, 1_766_500_000_000L))
        val s = BdReader.read(text, r.units, r.job, r.status, skill = t.skill).single()
        assertEquals("selatan mawar", s.value(BdPart.LOKASI))
        assertEquals("kampas habis", s.value(BdPart.PROBLEM))
        assertTrue(BdLearner.canTeach(text, BdPart.LOKASI, "selatan mawar"))
        assertFalse("nilai yang tidak ada di pesan tidak bisa diajarkan", BdLearner.canTeach(text, BdPart.LOKASI, "utara melati"))
    }

    @Test fun kemampuanBisaDisimpanDanDibukaLagi() {
        val skill = BdSkill(mapOf(5 to FloatArray(BdIntent.entries.size) { it * 0.1f }, 32767 to FloatArray(BdIntent.entries.size)), mapOf(9 to FloatArray(BdTagger.TAGS) { -it.toFloat() }))
        val back = BdSkill.decode(skill.encode())
        assertNotNull(back)
        assertEquals(0.3f, back!!.intentRow(5)!![3], 1e-6f)
        assertNotNull(back.intentRow(32767))
        assertEquals(-2f, back.tagRow(9)!![2], 1e-6f)
        assertNull(BdSkill.decode(byteArrayOf(1, 2, 3)))
    }

    @Test fun tingkatDariKeputusanYangDiperiksa() {
        assertEquals(BdLevel.BARU, BdLevel.of(0, 0))
        assertEquals(BdLevel.BELAJAR, BdLevel.of(30, 20))
        assertEquals(BdLevel.TERAMPIL, BdLevel.of(60, 55))
        assertEquals(BdLevel.MAHIR, BdLevel.of(100, 96))
        assertEquals(BdLevel.AHLI, BdLevel.of(200, 198))
        assertEquals("ketepatan rendah tidak pernah Ahli walaupun banyak", BdLevel.BELAJAR, BdLevel.of(500, 400))
        assertEquals("99 bukan 100 selama masih ada yang salah", 99, BdLevel.percent(1000, 999))
        assertNull(BdLevel.percent(0, 0))
        assertNull(BdLevel.next(200, 200))
    }
}
