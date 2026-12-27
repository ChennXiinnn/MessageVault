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
 * Server Base Control tiruan di dalam proses pengujian, sesuai kontrak di docs/KIRIM_BASE_CONTROL.md: masuk, kotak masuk, Cek sheet, isi sheet untuk menu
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
        ((cek["hasil"] as Map<*, *>)["temuan"] as List<*>).forEach { t -> (t as Map<*, *>).let { temuan[it["id"] as String] = it } }
        atur = cek["atur"] as Map<*, *>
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

    /** Seperti barisnya sudah dibetulkan di sheet: temuannya hilang. */
    fun bereskan(id: String) = synchronized(this) {
        temuan.remove(id)
        versiSheet++
    }

    private fun berkas(nama: String) = KotakTiruan::class.java.getResourceAsStream("/sheet/$nama.json")!!.use { it.readBytes().toString(Charsets.UTF_8) }

    private fun jumlah() = temuan.values.groupingBy { it["k"] as String }.eachCount()

    private fun sheet(p: Permintaan): Pair<Int, String> {
        if (p.token !in token || p.token !in tokenSheet) return galat(401, "Sesi habis. Masuk lagi")
        return when (p.jalur.substringBefore('?').removePrefix("/api/bc/sheet/")) {
            "cek" -> 200 to Json.write(mapOf("atur" to atur, "hasil" to (cek["hasil"] as Map<*, *>) + mapOf("temuan" to temuan.values.toList(), "diabaikan" to dibiarkan.size)))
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
                if (o["jawab"] == "urung") {
                    val balik = if (id == "*") dibiarkan.keys.toList() else listOf(id.removePrefix("sama|").let { x -> dibiarkan.keys.firstOrNull { it == id || it.contains(x.substringBefore('|')) } ?: id })
                    balik.forEach { k -> dibiarkan.remove(k)?.let { temuan[k] = it } }
                    return 200 to "{\"ok\":true}"
                }
                val t = temuan.remove(id) ?: return galat(409, "Barisnya di sheet sudah berubah. Muat ulang halamannya")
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
                ) else null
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
    }
}
