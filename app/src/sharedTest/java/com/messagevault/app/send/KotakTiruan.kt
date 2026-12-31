package com.messagevault.app.send

import com.messagevault.app.core.Json
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.TreeMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Server Base Control tiruan di dalam proses pengujian, sesuai kontrak di docs/KIRIM_BASE_CONTROL.md: masuk, kotak masuk, Pantauan, isi sheet untuk menu
 * Laporan, dan keluar. Hanya untuk tes; semua akunnya fiktif. Isi sheetnya jawaban server yang sebenarnya atas sheet karangan (resources/sheet).
 */
class KotakTiruan : AutoCloseable {
    class Permintaan(val jalur: String, val metode: String, val kepala: Map<String, String>, val isi: String) {
        val token: String? get() = kepala["authorization"]?.removePrefix("Bearer ")
        val json: Map<*, *> get() = Json.parse(isi) as Map<*, *>
        val pesan: List<Map<*, *>> get() = (json["pesan"] as List<*>).map { it as Map<*, *> }
    }

    val permintaan = CopyOnWriteArrayList<Permintaan>()

    /** id → isi terakhir; yang dibatalkan ada di [batal]. */
    val isi = LinkedHashMap<String, Map<*, *>>()
    val batal = LinkedHashSet<String>()

    /** Id yang kartunya "sudah disalin ke sheet". */
    val diambil = LinkedHashSet<String>()

    /** Token yang masih berlaku. */
    val token = CopyOnWriteArrayList<String>()

    /** False = rute kotak masuknya belum dipasang (404), seperti server lama. */
    @Volatile var terpasang = true

    /** False = server lama yang belum punya Cek sheet. */
    @Volatile var adaSheet = true

    /** Token yang boleh membuka Cek sheet. */
    val tokenSheet = CopyOnWriteArrayList<String>()

    /** Temuan yang sedang ada: id → isinya. */
    val temuan = LinkedHashMap<String, Map<*, *>>()
    private val dibiarkan = LinkedHashMap<String, Map<*, *>>()
    private val cek: Map<*, *> by lazy { Json.parse(berkas("cek")) as Map<*, *> }

    /** Temuan awal yang masih menunggu: nomor laporan → isinya. */
    val awal = LinkedHashMap<String, Map<*, *>>()

    /** Nomor BD lain dengan masalah yang sejalan: "Jadikan BD" ditanyakan dulu. */
    @Volatile var kembar: String? = null

    /** Baris sheet yang ditempati laporan sebuah unit: "DT-908" → 8. */
    val diBaris = HashMap<String, Int>()
    private val pantau: Map<*, *> by lazy { Json.parse(berkas("pantau")) as Map<*, *> }
    private val keputusan = ArrayList<Map<String, Any?>>()
    private val pengurung = HashMap<Long, () -> Unit>()

    /** True = website yang sudah punya Pantauan (Temuan awal, chat asli, keputusan yang bisa diurungkan); false = versi sebelumnya, yang hanya punya Cek sheet. */
    @Volatile var adaPantau = false
        set(ada) {
            field = ada
            isiSheet()
        }

    /** True = website 30 Desember: temuan per tanggal, RFU dengan pesannya, UPDATE UNIT, semua laporan, pencarian, dan pesan yang belum pasti. */
    @Volatile var adaPerTanggal = false
        set(ada) {
            field = ada
            if (ada) adaPantau = true else isiSheet()
        }
    private val perTanggal: Map<*, *> by lazy { Json.parse(berkas("pantauan")) as Map<*, *> }

    /** True = website 31 Desember: juga keadaan semua unit (BD, CONTINUE, READY) dengan patokan sheet. */
    @Volatile var adaUnit = false
        set(ada) {
            field = ada
            if (ada) adaPerTanggal = true else isiSheet()
        }

    /** Dengan [adaUnit]: Base Control sudah mengetik yang kurang di sheet (kejadian kedua DT-920, RFU DT-921, baris lama DT-933), dan DT-925 memang BD lagi. */
    @Volatile var sudahDiketik = false
        set(sudah) {
            field = sudah
            versiSheet++
            isiSheet()
        }

    /** Dengan [adaUnit]: pagi pertama bulan baru, baris kemarin ada di tab bulan lalu dan BD semalam sudah Ready di grup. */
    @Volatile var pagiBulanBaru = false
        set(pagi) {
            field = pagi
            versiSheet++
            isiSheet()
        }
    private val unitPagi: Map<*, *> by lazy { Json.parse(berkas("unit-pagi")) as Map<*, *> }
    private val unitSebelum: Map<*, *> by lazy { Json.parse(berkas("unit")) as Map<*, *> }
    private val unitSesudah: Map<*, *> by lazy { Json.parse(berkas("unit-sesudah")) as Map<*, *> }

    /** Unit yang keadaannya berubah karena jawaban, dan status baris sheet untuk laporan yang dikirim HP ini: "DT-922" → RFU jam sekian. */
    private val unitBerubah = HashMap<String, Map<*, *>>()
    val diSheet = HashMap<String, Pair<String, Long>>()

    /** Baris RFU yang sudah diputuskan: 1 = benar Ready, -1 = belum. */
    val yakin = HashMap<String, Int>()

    /** Pesan yang belum pasti, dan yang dinyatakan bukan laporan: id → isinya. */
    val tanya = LinkedHashMap<String, Map<*, *>>()
    val bukan = LinkedHashMap<String, Map<*, *>>()
    private var atur: Map<*, *> = emptyMap<String, Any?>()

    /** Naik tiap isi sheet berubah. */
    @Volatile var versiSheet = 1_000L

    /** False = website yang sudah punya Cek sheet, tetapi belum menu Laporan. */
    @Volatile var adaLaporan = true

    /** Isi sheet untuk menu Laporan: nomor baris → ke-23 selnya. */
    private val barisSheet = TreeMap<Int, List<String>>()
    private val contohLaporan: Map<*, *> by lazy { Json.parse(berkas("laporan")) as Map<*, *> }
    private val kolom: List<String> by lazy { (contohLaporan["kolom"] as List<*>).map { it as String } }
    private var versiLaporan = 1

    /** Diisi untuk memaksa jawaban lain, misalnya 500. */
    @Volatile var paksa: ((Permintaan) -> Pair<Int, String>?)? = null
    @Volatile var peran = "basecontrol"
    @Volatile private var hitung = 0

    private val soket = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
    val alamat = "http://127.0.0.1:${soket.localPort}"

    init {
        isiSheet()
        thread(isDaemon = true, name = "kotak-tiruan") {
            while (!soket.isClosed) {
                val s = try {
                    soket.accept()
                } catch (_: Exception) {
                    break
                }
                thread(isDaemon = true) { runCatching { s.use(::layani) } }
            }
        }
    }

    /** Mengembalikan isi Cek sheet ke contoh awalnya. */
    fun isiSheet() = synchronized(this) {
        temuan.clear()
        dibiarkan.clear()
        awal.clear()
        keputusan.clear()
        pengurung.clear()
        unitBerubah.clear()
        ((dasar()["hasil"] as Map<*, *>)["temuan"] as List<*>).forEach { t -> (t as Map<*, *>).let { temuan[it["id"] as String] = it } }
        atur = dasar()["atur"] as Map<*, *>
        yakin.clear()
        tanya.clear()
        bukan.clear()
        if (adaPerTanggal) (Json.parse(berkas(if (adaUnit) "unit-tanya" else "tanya")) as List<*>).forEach { t -> (t as Map<*, *>).let { tanya[it["id"] as String] = it } }
        if (adaPantau) {
            (isiPantau()["awal"] as List<*>).forEach { a -> (a as Map<*, *>).let { awal[it["no"] as String] = it } }
            (isiPantau()["keputusan"] as List<*>).forEach { k -> keputusan += (k as Map<*, *>).entries.associate { it.key as String to it.value } }
        }
        barisSheet.clear()
        (contohLaporan["baris"] as List<*>).forEach { b -> (b as List<*>).let { barisSheet[(it[0] as Double).toInt()] = (it[2] as List<*>).map { x -> x as String } } }
        versiLaporan++
    }

    /** Seperti mengetik di sheet: sel yang tidak disebut tetap. Nomor yang belum ada = baris baru dengan tanggal baris terakhir. */
    fun tulis(nomor: Int, vararg sel: Pair<String, String>) = synchronized(this) {
        val lama = barisSheet[nomor] ?: kolom.map { if (it == "tanggal" || it == "bd_date") barisSheet.lastEntry()?.value?.get(1).orEmpty() else if (it == "shift") "DAY" else "" }
        barisSheet[nomor] = lama.toMutableList().also { l -> sel.forEach { (k, v) -> l[kolom.indexOf(k)] = v } }
        versiLaporan++
    }

    private fun hari(t: String) = t.split('/').reversed().joinToString("")

    private fun isiLaporan(p: Permintaan): Pair<Int, String> {
        val tanya = p.jalur.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        val perHari = barisSheet.values.groupingBy { it[1] }.eachCount().entries.sortedByDescending { hari(it.key) }
        if (tanya["daftar"] == "1") return 200 to Json.write(mapOf("hari" to perHari.map { listOf(it.key, it.value) }))
        val baru = perHari.firstOrNull()?.key.orEmpty()
        val tanggal = tanya["tanggal"] ?: baru
        val v = "$versiLaporan.${hari(baru)}.${tanya["tanggal"]?.let(::hari).orEmpty()}"
        val kini = System.currentTimeMillis()
        val jembatan = mapOf("ada" to true, "pernah" to kini - 20_000, "waktu" to kini - 20_000, "baca" to kini - 20_000, "versi" to 2, "terbaru" to 2, "cara" to "baca")
        val setelan = (contohLaporan["atur"] as Map<*, *>) + mapOf("jembatan" to jembatan)
        if (tanya["v"] == v) return 200 to Json.write(mapOf("v" to v, "t" to kini, "sama" to true, "atur" to setelan))
        val tampil = barisSheet.filterValues { it[1] == tanggal }
        return 200 to Json.write(
            contohLaporan + mapOf(
                "v" to v, "t" to kini, "tanggal" to tanggal, "baru" to baru, "baris" to tampil.map { (n, sel) -> listOf(n, "", sel) }, "atur" to setelan, "lain" to emptyList<Any>(),
                "jalan" to if (tanggal != baru) emptyMap() else tampil.filterValues { it[kolom.indexOf("status")] != "RFU" }.entries.associate { (n, sel) -> "$n" to listOf(kini - 3_600_000, if (sel[4] == sel[1]) kini - 3_600_000 else kini - 90_000_000) }
            )
        )
    }

    /** Laporan [unit] yang dikirim HP ini belum ada barisnya di sheet. */
    fun belumDiinput(unit: String) = synchronized(this) {
        val contoh = Json.write(temuan.values.first { it["k"] == "belum" && it["unit"] == "DT-910" })
        val t = Json.parse(contoh.replace((Json.parse(contoh) as Map<*, *>).let { (it["l"] as Map<*, *>)["no"] as String }, "WA-UJI-$unit").replace("DT-910", unit)) as Map<*, *>
        temuan[t["id"] as String] = t
        versiSheet++
    }

    /** Seperti barisnya sudah dibetulkan di sheet: temuannya hilang. */
    fun bereskan(id: String) = synchronized(this) {
        temuan.remove(id)
        versiSheet++
    }

    private fun berkas(nama: String) = KotakTiruan::class.java.getResourceAsStream("/sheet/$nama.json")!!.use { it.readBytes().toString(Charsets.UTF_8) }

    private fun isiPantau(): Map<*, *> = if (adaUnit) (if (pagiBulanBaru) unitPagi else if (sudahDiketik) unitSesudah else unitSebelum) else if (adaPerTanggal) perTanggal else pantau

    private fun unitDi(dari: Map<*, *>): List<Map<*, *>> = (((dari["cek"] as Map<*, *>)["hasil"] as Map<*, *>)["unit"] as List<*>).map { it as Map<*, *> }

    /** Unit yang semua temuannya sudah dijawab tidak ditandai lagi. */
    private fun keadaanUnit(): List<Map<*, *>> = unitDi(isiPantau()).map { x ->
        val masih = (x["k"] as List<*>).any { k -> ((k as Map<*, *>)["x"] as? List<*>).orEmpty().any { it in temuan } }
        unitBerubah[x["u"]] ?: if (masih) x else x - "f"
    }

    private fun dasar(): Map<*, *> = if (adaPantau) isiPantau()["cek"] as Map<*, *> else cek

    private fun jumlah() = temuan.values.groupingBy { it["k"] as String }.eachCount()

    private fun hasilCek() = mapOf("atur" to atur, "hasil" to (dasar()["hasil"] as Map<*, *>) + mapOf("temuan" to temuan.values.toList(), "diabaikan" to dibiarkan.size) + if (adaUnit) mapOf("unit" to keadaanUnit()) else emptyMap())

    // ------------------------------------------------------------------ Pantauan

    private fun catat(unit: Any?, jadi: String, kalimat: String, urungkan: () -> Unit) {
        val id = 100L + keputusan.size
        keputusan.add(0, mapOf("id" to id, "k" to "awal", "unit" to unit, "jawab" to jadi, "teks" to "$unit: $kalimat", "oleh" to "Base Control Uji", "waktu" to System.currentTimeMillis(), "urung" to 0, "bisa" to true))
        pengurung[id] = urungkan
    }

    /** Keadaan laporan yang dikirim HP ini, dikaitkan lewat pengenal pesannya. */
    private fun keadaan(): List<Any?> = isi.filterKeys { it !in batal }.mapNotNull { (id, m) ->
        val unit = Regex("\\b(DT|EX)[ -]?(\\d+)").find(m["teks"] as String)?.let { "${it.groupValues[1]}-${it.groupValues[2]}" } ?: return@mapNotNull null
        listOf("WA-UJI-$unit", unit, m["status"], diBaris[unit] ?: 0, "", listOf(id)) + diSheet[unit]?.let { (status, rfu) -> listOf("", status, rfu) }.orEmpty()
    }

    private fun simpan(no: String, dari: Map<*, *>, o: Map<*, *>): String {
        val nama = MENUNGGU.getValue(o["jadi"] as String)
        awal[no] = dari + mapOf("no" to no, "status" to o["jadi"], "nama" to nama, "buka" to true, "ditanya" to (o["ditanya"] ?: ""), "alasan" to (o["alasan"] ?: ""), "ingat" to o["ingat"])
        return nama + if (o["ditanya"] == null || o["ditanya"] == "") "" else ": ${o["ditanya"]}"
    }

    private fun putuskan(o: Map<*, *>): Pair<Int, String> {
        val no = o["no"] as String
        val jadi = o["jadi"] as String
        val lama = awal[no]
        if (lama == null) {
            // "Bukan BD" boleh langsung dari temuan yang belum diinput.
            val t = temuan.values.firstOrNull { (it["l"] as? Map<*, *>)?.get("no") == no } ?: return galat(404, "Laporannya tidak ditemukan")
            if (jadi != "BUKAN") return galat(409, "Temuan ini sudah diputuskan")
            temuan.remove(t["id"])
            catat(t["unit"], jadi, "Bukan BD") { temuan[t["id"] as String] = t }
            return 200 to Json.write(mapOf("ok" to true, "teks" to "Bukan BD"))
        }
        val teks = if (jadi in MENUNGGU) simpan(no, lama, o) else {
            val lain = kembar
            if (jadi == "BD" && lain != null && o["paksa"] != true) return 409 to Json.write(mapOf("galat" to "${lama["unit"]} sudah punya BD yang masih terbuka: \"Lampu mati\" mulai 27/12 jam 8.10. Kejadian yang sama?", "ada" to mapOf("no" to lain)))
            awal.remove(no)
            when (jadi) {
                "BD" -> "Jadi BD mulai ${(lama["tanggal"] as String).take(5)} jam ${((o["jam"] ?: lama["jam"]) as String).replace(':', '.')}"
                "BUKAN" -> "Bukan BD"
                "ADA" -> o["ke"]?.let { "Sama dengan laporan $it" } ?: "Sudah ada laporannya"
                else -> "Selesai, unit lanjut jalan"
            }
        }
        catat(lama["unit"], jadi, teks) { awal[no] = lama }
        return 200 to Json.write(mapOf("ok" to true, "teks" to teks))
    }

    private fun pantauan(p: Permintaan): Pair<Int, String> {
        if (p.token !in token || p.token !in tokenSheet) return galat(401, "Sesi habis. Masuk lagi")
        return when (p.jalur.substringBefore('?')) {
            "/api/bc/pantau" -> {
                val dasar = isiPantau()
                val segar = (dasar["segar"] as Map<*, *>) + if (adaPerTanggal) mapOf("cek" to tanya.size) else emptyMap()
                val lain = if (adaPerTanggal) mapOf("lain" to mapOf("cek" to tanya.keys.toList(), "bukan" to bukan.keys.toList())) else emptyMap()
                200 to Json.write(dasar + lain + mapOf("cek" to hasilCek(), "awal" to awal.values.toList(), "keputusan" to keputusan.toList(), "segar" to segar, "laporan" to (dasar["laporan"] as List<*>) + keadaan()))
            }
            "/api/bc/chat" -> {
                val unit = p.jalur.substringAfter("unit=").substringBefore('&')
                if (unit == "DT-901") 200 to berkas("chat")
                else 200 to Json.write(mapOf("unit" to unit, "pesan" to temuan.values.firstOrNull { it["unit"] == unit }?.let { t -> (t["chat"] as? List<*>)?.reversed()?.map { (it as Map<*, *>).let { c -> mapOf("id" to c["id"], "waktu" to c["w"], "grup" to c["g"], "pengirim" to c["p"], "teks" to c["t"], "status" to c["s"], "milik" to true) } } }.orEmpty()))
            }
            "/api/bc/rfu" -> {
                val o = Json.parse(berkas("rfu")) as Map<*, *>
                200 to Json.write(
                    o + mapOf(
                        "baris" to (o["baris"] as List<*>).map { b -> (b as Map<*, *>) + mapOf("ya" to (yakin[b["id"]] ?: 0)) },
                        "belum" to (o["belum"] as List<*>).filter { (it as Map<*, *>)["id"] !in bukan }
                    )
                )
            }
            "/api/bc/semua" -> 200 to Json.write((Json.parse(berkas("semua")) as Map<*, *>) + mapOf("bukan" to bukan.values.toList()))
            "/api/bc/cari" -> {
                val q = java.net.URLDecoder.decode(p.jalur.substringAfter("q="), "UTF-8")
                200 to if (adaUnit && "920" in q) berkas("unit-cari") else if (!adaUnit && "902" in q) berkas("cari") else Json.write(mapOf("q" to q, "unit" to emptyList<Any>(), "hasil" to emptyList<Any>(), "hari" to 14, "penuh" to false))
            }
            "/api/bc/kotak/cek" -> 200 to Json.write(tanya.values.toList())
            "/api/bc/kotak/jawab" -> {
                val o = p.json
                val id = o["id"] as String
                if ((o["j"] as? Map<*, *>)?.get("ulang") != null) bukan.remove(id)
                else {
                    val t = tanya.remove(id)
                    if (o["bukan"] == true) {
                        val belum = ((Json.parse(berkas("rfu")) as Map<*, *>)["belum"] as List<*>).firstOrNull { (it as Map<*, *>)["id"] == id } as Map<*, *>?
                        bukan[id] = belum?.plus(mapOf("versi" to 1L)) ?: mapOf("id" to id, "versi" to 1L, "w" to t?.get("waktu"), "p" to t?.get("pengirim"), "g" to t?.get("grup"), "t" to t?.get("teks"), "u" to emptyList<Any>())
                    } else if (t == null) return galat(409, "Pesannya sudah berubah. Muat ulang halamannya")
                }
                200 to "{\"ok\":true,\"tempat\":\"masuk\"}"
            }
            "/api/bc/temuan" -> putuskan(p.json)
            "/api/bc/temuan/tulis" -> {
                val o = p.json
                val unit = o["unit"] as String
                if (!Regex("DT-9\\d\\d").matches(unit)) return galat(400, "Unit $unit tidak ada di master")
                val no = "WA-20261227-BC-0${awal.size + 1}"
                simpan(no, mapOf("unit" to unit, "sejak" to System.currentTimeMillis(), "ingat_lagi" to 0, "tanggal" to "27/12/2026", "shift" to "DAY", "jam" to o["jam"], "hm" to "", "posisi" to o["posisi"], "problem" to o["problem"], "teks" to ""), o)
                200 to "{\"ok\":true}"
            }
            "/api/bc/keputusan/urung" -> {
                val id = (p.json["id"] as Double).toLong()
                val undo = pengurung.remove(id) ?: return galat(409, "Keputusan ini tidak bisa diurungkan lagi")
                undo()
                keputusan.replaceAll { if ((it["id"] as? Number)?.toLong() == id) it + mapOf("urung" to System.currentTimeMillis(), "bisa" to false) else it }
                200 to "{\"ok\":true}"
            }
            else -> galat(404, TIDAK_ADA)
        }
    }

    private fun sheet(p: Permintaan): Pair<Int, String> {
        if (p.token !in token || p.token !in tokenSheet) return galat(401, "Sesi habis. Masuk lagi")
        return when (p.jalur.substringBefore('?').removePrefix("/api/bc/sheet/")) {
            "cek" -> 200 to Json.write(hasilCek())
            "atur" -> {
                val o = p.json
                val link = o["link"] as? String
                if (link != null && "/spreadsheets/d/" !in link) return galat(400, "Link Google Sheet tidak dikenal")
                atur = atur + mapOf("link" to (link ?: atur["link"]), "mode" to o["mode"], "tab" to (o["tab"] ?: ""), "dibaca" to listOf(if (o["mode"] == "tetap") o["tab"] else "DESEMBER"))
                200 to Json.write(atur)
            }
            "jawab" -> {
                val o = p.json
                val id = o["id"] as String
                if (o["jawab"] == "rfu") {
                    yakin[id] = (o["ya"] as Double).toInt()
                    return 200 to "{\"ok\":true}"
                }
                if (o["jawab"] == "urung") {
                    val balik = if (id == "*") dibiarkan.keys.toList() else listOf(id.removePrefix("sama|").let { x -> dibiarkan.keys.firstOrNull { it == id || it.contains(x.substringBefore('|')) } ?: id })
                    balik.forEach { k -> dibiarkan.remove(k)?.let { temuan[k] = it } }
                    return 200 to "{\"ok\":true}"
                }
                val t = temuan.remove(id) ?: return galat(409, "Barisnya di sheet sudah berubah. Muat ulang halamannya")
                if (adaPantau && (o["jawab"] == "awal" || o["jawab"] == "pisah")) {
                    val l = t["l"] as Map<*, *>
                    val no = l["no"] as String
                    val kata = if (o["jawab"] == "pisah") "BD baru" else simpan(
                        no, mapOf("unit" to t["unit"], "sejak" to System.currentTimeMillis(), "ingat_lagi" to 0, "tanggal" to l["tanggal"], "shift" to l["shift"], "jam" to l["mulai"], "hm" to l["hm"], "posisi" to l["posisi"], "problem" to l["problem"], "teks" to ""), o
                    )
                    catat(t["unit"], o["jawab"] as String, kata) {
                        awal.remove(no)
                        temuan[id] = t
                    }
                    return 200 to "{\"ok\":true}"
                }
                if (o["jawab"] == "lagi") {
                    // Pesan sesudah RFU-nya dibaca ulang: menjadi kejadian baru yang belum diinput.
                    val unit = t["unit"] as String
                    val hasil = (unitSesudah["cek"] as Map<*, *>)["hasil"] as Map<*, *>
                    val baru = (hasil["temuan"] as List<*>).map { it as Map<*, *> }.first { it["unit"] == unit }
                    temuan[baru["id"] as String] = baru
                    unitBerubah[unit] = unitDi(unitSesudah).first { it["u"] == unit }
                    catat(unit, "lagi", "BD lagi") {
                        temuan.remove(baru["id"])
                        temuan[id] = t
                        unitBerubah.remove(unit)
                    }
                    return 200 to "{\"ok\":true}"
                }
                if (o["jawab"] == "abai" || o["jawab"] == "sama" && o["ikut"] != true) dibiarkan[id] = t
                200 to Json.write(buildMap<String, Any> {
                    put("ok", true)
                    if (o["jawab"] != "abai") put("ubah", if (o["jawab"] == "ikut") listOf("RFU jam 10.15") else emptyList<String>())
                })
            }
            "pilih" -> 200 to "{\"ok\":true}"
            "ulang" -> 200 to "{\"ok\":true}"
            "laporan" -> if (adaLaporan) isiLaporan(p) else galat(404, TIDAK_ADA)
            "pelajaran" -> 200 to if ("sesudah=" in p.jalur) "{\"sampai\":\"${p.jalur.substringAfter("sesudah=")}\",\"lagi\":false,\"baris\":[],\"akhir\":{\"DESEMBER\":13},\"unit\":[]}" else berkas("pelajaran")
            else -> galat(404, TIDAK_ADA)
        }
    }

    /** Teks yang ada di kotak masuk sekarang, tanpa yang dibatalkan. */
    fun teks(): List<String> = synchronized(this) { isi.filterKeys { it !in batal }.values.map { it["teks"] as String } }

    private fun layani(s: Socket) {
        s.soTimeout = 10_000
        val masuk = BufferedInputStream(s.getInputStream())
        val pertama = baris(masuk).split(' ')
        val kepala = HashMap<String, String>()
        while (true) {
            val b = baris(masuk)
            if (b.isEmpty()) break
            kepala[b.substringBefore(':').trim().lowercase()] = b.substringAfter(':').trim()
        }
        val badan = ByteArray(kepala["content-length"]?.toInt() ?: 0)
        var n = 0
        while (n < badan.size) {
            val dibaca = masuk.read(badan, n, badan.size - n)
            if (dibaca < 0) break
            n += dibaca
        }
        val p = Permintaan(pertama.getOrElse(1) { "" }, pertama[0], kepala, badan.toString(Charsets.UTF_8))
        permintaan += p
        val (status, jawab) = paksa?.invoke(p) ?: jawab(p)
        val bytes = jawab.toByteArray()
        val lokasi = if (status in 300..399) "Location: http://127.0.0.1:1/lain\r\n" else ""
        s.getOutputStream().apply {
            write("HTTP/1.1 $status X\r\nContent-Type: application/json; charset=utf-8\r\n${lokasi}Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(bytes)
            flush()
        }
    }

    private fun baris(masuk: InputStream): String {
        val b = StringBuilder()
        while (true) {
            val c = masuk.read()
            if (c < 0 || c == '\n'.code) return b.toString().trimEnd('\r')
            b.append(c.toChar())
        }
    }

    private fun galat(status: Int, kata: String) = status to Json.write(mapOf("galat" to kata))

    private fun jawab(p: Permintaan): Pair<Int, String> = synchronized(this) {
        when {
            p.jalur == "/api/login" -> {
                val o = p.json
                if (o["id"] != "BC01" || o["password"] != SANDI) return galat(401, "ID karyawan, nomor HP, atau password salah")
                val kirim = "kirim-${++hitung}"
                token += kirim
                200 to Json.write(
                    mapOf(
                        "token" to "sesi-$hitung", "habis" to 1, "perangkat" to "K1", "akun" to mapOf("id" to "BC01", "nama" to "Base Control Uji", "peran" to peran), "wajib_ganti" to false,
                        "kirim" to mapOf("token" to kirim, "habis" to System.currentTimeMillis() + 7 * 86_400_000L)
                    )
                )
            }
            // Token yang lama digantikan, juga di server yang belum punya Cek sheet.
            p.jalur == "/api/kirim-token" -> {
                val lama = p.token?.removePrefix("sesi-") ?: return galat(401, "Sesi habis. Masuk lagi")
                if (!token.remove("kirim-$lama")) return galat(401, "Sesi habis. Masuk lagi")
                val baru = "kirim-$lama-b"
                token += baru
                val boleh = adaSheet && p.json["sheet"] == true
                if (boleh) tokenSheet += baru
                200 to Json.write(buildMap { put("token", baru); put("habis", System.currentTimeMillis() + 7 * 86_400_000L); if (boleh) put("sheet", true) })
            }
            p.jalur.startsWith("/api/bc/sheet/") && adaSheet -> sheet(p)
            adaSheet && adaPantau && PANTAU.any { p.jalur.startsWith(it) } || adaSheet && adaPerTanggal && PER_TANGGAL.any { p.jalur.startsWith(it) } -> pantauan(p)
            p.jalur == "/api/logout" -> {
                token.remove(p.token)
                200 to "{}"
            }
            p.jalur == "/api/bc/kotak" && terpasang -> {
                if (p.token !in token) return galat(401, "Sesi habis. Masuk lagi")
                var diterima = 0; var ada = 0; var berubah = 0; var dibatalkan = 0
                for (m in p.pesan) {
                    val id = m["id"] as String
                    if (m["hasil"] == "batal") {
                        if (id in isi && batal.add(id)) dibatalkan++ else ada++
                        continue
                    }
                    val lama = isi.put(id, m)
                    val hidup = batal.remove(id)
                    if (lama == null) diterima++ else if (lama == m && !hidup) ada++ else {
                        berubah++
                        // Yang disalin isi lamanya; isi barunya belum.
                        diambil.remove(id)
                    }
                }
                val ringkas = if (p.token in tokenSheet) mapOf(
                    "waktu" to 1, "baca" to System.currentTimeMillis() - 60_000, "galat" to "", "jumlah" to jumlah(), "masih" to 3, "tab" to "DESEMBER",
                    "salah" to temuan.values.filter { it["k"] == "salah" }.map { it["id"] }, "v" to versiSheet
                ) + (if (adaPantau) mapOf("awal" to awal.size) else emptyMap()) else null
                200 to Json.write(
                    mapOf(
                        "diterima" to diterima, "sudah_ada" to ada, "diperbarui" to berubah, "dibatalkan" to dibatalkan, "ditolak" to emptyList<Any>(), "diambil" to diambil.toList(),
                        "sekarang" to System.currentTimeMillis()
                    ) + if (ringkas != null) mapOf("sheet" to ringkas) else emptyMap()
                )
            }
            else -> galat(404, TIDAK_ADA)
        }
    }

    override fun close() = soket.close()

    companion object {
        const val SANDI = "kata sandi uji"
        private const val TIDAK_ADA = "Alamat tidak dikenal"
        private val PANTAU = listOf("/api/bc/pantau", "/api/bc/chat", "/api/bc/temuan", "/api/bc/keputusan/")
        private val PER_TANGGAL = listOf("/api/bc/rfu", "/api/bc/semua", "/api/bc/cari", "/api/bc/kotak/cek", "/api/bc/kotak/jawab")
        private val MENUNGGU = mapOf(
            "AWAL" to "Temuan awal", "MEKANIK" to "Menunggu info mekanik", "GL" to "Menunggu info GL", "INFO" to "Menunggu informasi tambahan", "RUNNING" to "Unit masih running", "ULANG" to "Perlu diperiksa ulang"
        )
    }
}
