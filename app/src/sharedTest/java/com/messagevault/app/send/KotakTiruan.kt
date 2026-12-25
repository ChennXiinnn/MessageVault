package com.messagevault.app.send

import com.messagevault.app.core.Json
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Server Base Control tiruan di dalam proses pengujian, sesuai kontrak di docs/KIRIM_BASE_CONTROL.md: masuk, kotak masuk, dan keluar. Hanya untuk tes;
 * semua akunnya fiktif.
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

    /** Diisi untuk memaksa jawaban lain, misalnya 500. */
    @Volatile var paksa: ((Permintaan) -> Pair<Int, String>?)? = null
    @Volatile var peran = "basecontrol"
    @Volatile private var hitung = 0

    private val soket = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
    val alamat = "http://127.0.0.1:${soket.localPort}"

    init {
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
                200 to Json.write(mapOf("diterima" to diterima, "sudah_ada" to ada, "diperbarui" to berubah, "dibatalkan" to dibatalkan, "ditolak" to emptyList<Any>(), "diambil" to diambil.toList(), "sekarang" to System.currentTimeMillis()))
            }
            else -> galat(404, "Tidak ada")
        }
    }

    override fun close() = soket.close()

    companion object {
        const val SANDI = "kata sandi uji"
    }
}
