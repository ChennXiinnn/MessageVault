package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Menu Laporan. Contohnya jawaban website yang sungguhan (sheet tiruan), dan hasil saringannya dihitung oleh kode websitenya sendiri
 * (laporan-saring.json): HP dan website harus menampilkan baris yang sama untuk saringan yang sama.
 */
class SheetDayTest {
    private fun file(name: String) = javaClass.getResourceAsStream("/sheet/$name.json")!!.use { it.readBytes().toString(Charsets.UTF_8) }
    private val day = SheetDay.parse(file("laporan"))!!
    private val web = Json.parse(file("laporan-saring")) as Map<*, *>
    private val now = (web["kini"] as Double).toLong()

    private fun list(v: Any?) = v as List<*>
    private fun entry(row: Int) = day.entries.first { it.row == row }

    private fun view(saring: Any?): SheetView = (saring as Map<*, *>).entries.fold(SheetView()) { v, (k, p) ->
        val m = p as Map<*, *>
        v.pick(SheetField.of(k as String)!!, SheetPick(m["m"] == "hanya", list(m["v"]).map { it as String }.toSet()))
    }

    @Test fun kolomnyaPersisSepertiDiSheet() {
        assertEquals(
            listOf(
                "SHIFT", "TANGGAL", "UNIT", "HM BD", "BD DATE", "HOURS BD", "BD START", "BD STOP", "TOTAL BD", "STATUS", "CODE", "DESC CODE", "TYPE BD", "POSITION BD", "PROBLEM", "KOMPONENT", "TINDAKAN PERBAIKAN",
                "GREASING", "SERVICE", "INSPECTION", "TYRE", "FREQUENSI BD", "MAN POWER"
            ), SheetField.columns.map { it.title }
        )
        val sent = list((Json.parse(file("laporan")) as Map<*, *>)["kolom"])
        assertEquals("urutan kolom dari server", sent, SheetField.columns.map { it.key })
    }

    @Test fun barisnyaUrutDanUtuh() {
        assertEquals("27/12/2026", day.date)
        assertTrue(day.isNewest)
        assertEquals("urutannya nomor baris di sheet", listOf(14, 15, 16, 17, 18, 20, 21), day.entries.map { it.row })
        val raw = list((Json.parse(file("laporan")) as Map<*, *>)["baris"])
        for (r in raw) {
            val l = list(r)
            assertEquals("isi baris ${l[0]} tidak ada yang berubah", list(l[2]), entry((l[0] as Double).toInt()).cells)
        }
        assertEquals("DT-911", entry(18).unit)
        assertEquals("Replace \"brake lining\" Bleeding rem", entry(18)[SheetField.ACTION])
        assertEquals("DESEMBER", day.source.tab)
        assertEquals("DESEMBER", day.setup.month)
    }

    /** Unit yang BD DATE-nya lama tetap tampil bila barisnya bertanggal baru; baris tanggal lama tidak ikut. */
    @Test fun bdLamaTetapTampilDiTanggalBaru() {
        assertTrue(day.entries.all { it[SheetField.DATE] == "27/12/2026" })
        assertEquals("25/12/2026", entry(14)[SheetField.BD_DATE])
        assertTrue(entry(14).carried)
        assertTrue(entry(16).carried)
        assertFalse(entry(20).carried)
        assertFalse("sudah RFU", entry(18).carried)
        assertEquals(listOf(SheetAside(19, "TANGGAL-nya 27/11/2026, DT-913")), day.aside)
    }

    /** Rumus TOTAL BD di sheet kosong atau minus selama belum ada BD STOP, jadi lamanya dihitung sampai sekarang. */
    @Test fun lamaBdYangMasihBerjalan() {
        val sent = list(web["total"])
        assertEquals("sama dengan yang ditulis website", sent, day.entries.map { it.totalText(now) })
        val e = entry(16)
        assertTrue(e.running)
        assertEquals("3,5", e.totalText(now))
        assertEquals("4,5", e.totalText(now + 3_600_000))
        assertFalse("BD sampai akhir shift memakai angka di sheet", entry(14).running)
        assertEquals("24,0", entry(14).totalText(now + 3_600_000))
        assertEquals("tidak pernah minus", "0,0", e.totalText(e.since!! - 60_000))
    }

    @Test fun nilaiSaringanSamaDenganWebsite() {
        val sent = web["nilai"] as Map<*, *>
        assertEquals("semua kolom bisa disaring", SheetField.entries.map { it.key }.toSet(), sent.keys)
        for (f in SheetField.entries) assertEquals(f.title, list(sent[f.key]).map { list(it).let { x -> x[0] to (x[1] as Double).toInt() } }, SheetView().values(day.entries, f, now).map { it.value to it.count })
    }

    @Test fun hasilSaringanSamaDenganWebsite() {
        val cases = list(web["uji"])
        assertTrue(cases.size >= 10)
        for (c in cases) {
            val m = c as Map<*, *>
            val v = view(m["saring"])
            val name = m["saring"].toString()
            assertEquals(name, list(m["nomor"]).map { (it as Double).toInt() }, day.entries.filter { v.passes(it, now) }.map { it.row })
            assertEquals(name, list(m["ringkas"]), (m["saring"] as Map<*, *>).keys.map { v.summary(SheetField.of(it as String)!!) })
            assertEquals("pilihan lokasi untuk $name", list(m["lokasi"]).map { list(it).let { x -> Triple(x[0], (x[1] as Double).toInt(), x[2]) } }, v.values(day.entries, SheetField.PLACE, now).map { Triple(it.value, it.count, it.on) })
        }
    }

    @Test fun jenisUnitDariKodenya() {
        fun jenis(unit: String) = entry(14).let { e -> e.copy(cells = e.cells.toMutableList().also { it[SheetField.UNIT.ordinal - 1] = unit })[SheetField.KIND] }
        assertEquals(listOf("DT", "ADT", "EX", "LV", "D", ""), listOf("DT-904", "ADT-96", "EX-9001", "PTX-LV-93", "D-93", "").map(::jenis))
    }

    @Test fun pencarianSamaDenganWebsite() {
        for (c in list(web["cari"])) {
            val (q, rows) = list(c)
            assertEquals("cari \"$q\"", list(rows).map { (it as Double).toInt() }, day.entries.filter { it.matches(q as String) }.map { it.row })
        }
    }

    /** Seperti filter di sheet: yang dimatikan tetap mati, dan nilai yang baru muncul tetap tampil. */
    @Test fun mencentangSatuPersatu() {
        val all = SheetView().values(day.entries, SheetField.PLACE, now).map { it.value }
        val without = SheetView().toggle(SheetField.PLACE, "Workshop", false, all)
        assertEquals(SheetPick(false, setOf("Workshop")), without.picks[SheetField.PLACE])
        assertTrue("lokasi yang baru muncul tetap tampil", without.picks[SheetField.PLACE]!!.shows("KM 40"))
        assertEquals("dicentang lagi = tanpa saringan", SheetView(), without.toggle(SheetField.PLACE, "Workshop", true, all))
        val none = SheetView().pick(SheetField.PLACE, SheetPick(true, emptySet()))
        val one = none.toggle(SheetField.PLACE, "KM 9", true, all)
        assertEquals(SheetPick(true, setOf("KM 9")), one.picks[SheetField.PLACE])
        assertFalse("lokasi yang baru muncul tidak ikut", one.picks[SheetField.PLACE]!!.shows("KM 40"))
        assertEquals("semuanya dicentang satu per satu = tanpa saringan", SheetView(), all.fold(none) { v, x -> v.toggle(SheetField.PLACE, x, true, all) })
        // Yang dipilih tetapi sekarang tidak ada barisnya tetap ditulis, supaya bisa dilepas.
        val gone = SheetView().pick(SheetField.PLACE, SheetPick(true, setOf("Pit 9")))
        assertEquals(SheetValue("Pit 9", 0, true), gone.values(day.entries, SheetField.PLACE, now).first { it.value == "Pit 9" })
    }

    @Test fun mencariDiDaftarPilihan() {
        val units = listOf("ADT-96", "ADT-904", "DT-96", "DT-904", "DT-9040", "EX-914").map { SheetValue(it, 1, true) }
        fun cari(q: String) = SheetView.find(units, q).map { it.value }
        assertEquals("ADT tidak ikut", listOf("DT-904", "DT-9040"), cari("dt-90"))
        assertEquals(listOf("DT-904", "DT-9040"), cari("dt904"))
        assertEquals("cukup nomornya", listOf("ADT-904", "DT-904", "DT-9040"), cari("904"))
        assertEquals(units.map { it.value }, cari("  "))
        assertEquals(emptyList<String>(), cari("zz"))
    }

    @Test fun pilihanTersimpanUtuh() {
        val v = SheetView(mapOf(SheetField.PLACE to SheetPick(false, setOf("Workshop", "")), SheetField.PEOPLE to SheetPick(true, setOf("Budi Uji"))), setOf(SheetField.SHIFT, SheetField.TYRE), true)
        assertEquals(v, SheetView.decode(Json.parse(Json.write(v.encode()))))
        assertEquals("simpanan rusak atau kolom yang tidak dikenal tidak membuat halamannya gagal", SheetView(), SheetView.decode(Json.parse("""{"saring":{"lama":{"hanya":true,"v":["x"]},"unit":3},"sembunyi":["lama",5]}""")))
        assertEquals(SheetView(), SheetView.decode(null))
    }

    @Test fun yangBerubahDitandai() {
        val old = day.entries
        val done = entry(16).cells.toMutableList().also { it[SheetField.STOP.ordinal - 1] = "11:20"; it[SheetField.STATUS.ordinal - 1] = "RFU"; it[SheetField.TOTAL.ordinal - 1] = "4,3" }
        val new = old.map { if (it.row == 16) it.copy(cells = done, status = "RFU", since = null, downSince = null) else it } + entry(21).copy(row = 22)
        val c = SheetEntry.changes(old, new)
        assertEquals(setOf(16, 22), c.keys)
        assertEquals(setOf(SheetField.STOP, SheetField.STATUS, SheetField.TOTAL), c[16])
        assertNull("baris baru", c[22])
        assertTrue(SheetEntry.changes(old, old).isEmpty())
        // TOTAL yang berjalan berubah setiap menit di sheet; itu bukan perubahan yang perlu ditandai.
        val ticking = old.map { if (it.row == 16) it.copy(cells = it.cells.toMutableList().also { c -> c[SheetField.TOTAL.ordinal - 1] = "-20,1" }) else it }
        assertTrue(SheetEntry.changes(old, ticking).isEmpty())
    }

    @Test fun jawabanTidakBerubah() {
        val same = SheetDayAnswer.parse(file("laporan-sama"))
        assertTrue(same is SheetDayAnswer.Same)
        assertEquals("DESEMBER", (same as SheetDayAnswer.Same).setup.month)
        assertEquals(day.version, (SheetDayAnswer.parse(file("laporan")) as SheetDayAnswer.Full).day.version)
        for (bad in listOf("", "{}", "[]", "<html>", """{"sama":true}""", """{"v":"1","baris":[]}""")) assertNull(bad, SheetDayAnswer.parse(bad))
    }

    @Test fun tanggalYangBisaDilihat() {
        assertEquals(listOf("27/12/2026" to 7, "26/12/2026" to 8, "25/12/2026" to 2, "27/11/2026" to 1), SheetDay.days(file("laporan-hari")))
        assertNull(SheetDay.days("{}"))
        assertNotNull(SheetDay.days("""{"hari":[]}"""))
    }

    /** Kolom yang ditambahkan server kemudian hari, atau urutannya berubah, tidak menggeser isinya. */
    @Test fun letakKolomMenurutJawabannya() {
        val text = file("laporan").replace("\"kolom\":[\"shift\",", "\"kolom\":[\"baru\",\"shift\",").replace("[\"DAY\",", "[\"?\",\"DAY\",")
        val moved = SheetDay.parse(text)!!
        assertEquals(day.entries.map { it.cells }, moved.entries.map { it.cells })
    }
}
