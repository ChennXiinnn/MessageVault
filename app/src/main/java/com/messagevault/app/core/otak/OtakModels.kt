package com.messagevault.app.core.otak

import java.util.Locale

/**
 * Satu otak yang bisa dipasang: model bahasa yang dibagikan terpisah dari aplikasinya, dalam beberapa berkas supaya mudah diunduh dan dikirim. Ukuran dan
 * sidik tiap bagiannya dikunci di aplikasi, jadi hanya berkas yang asli dan utuh yang diterima.
 */
class OtakModel(
    val id: String,
    val title: String,
    /** Untuk siapa otak ini, satu kalimat. */
    val about: String,
    /** Nama model dan lisensinya. */
    val origin: String,
    val size: Long,
    val partSize: Long,
    /** HP yang memorinya di bawah ini tidak kuat menjalankannya, dalam bita. */
    val memory: Long,
    /** Memori yang harus sedang kosong saat dimuat; di bawah ini HP-nya tersendat. */
    val work: Long,
    /** Memori kosong yang cukup untuk menatanya ulang bagi prosesor HP ini, supaya lebih kencang. */
    val comfort: Long,
    /** Halaman tempat berkasnya diunduh; null = tidak diterbitkan, hanya bisa diambil dari aplikasi versi lama. */
    val page: String?,
    /** SHA-256 tiap bagian, berurutan. */
    val parts: List<String>
) {
    /** Letak bagian ke-[part] (mulai 1) di dalam modelnya. */
    fun offset(part: Int): Long = (part - 1) * partSize

    fun length(part: Int): Long = minOf(partSize, size - offset(part))

    fun fileName(part: Int): String = "MessageVault-otak-$id-$part-dari-${parts.size}.otak"

    /** Alamat langsung satu bagian, untuk dibuka di peramban. */
    fun link(part: Int): String? = page?.replace("/releases/tag/", "/releases/download/")?.let { "$it/${fileName(part)}" }

    /** Ukuran seluruh berkasnya, termasuk kepala tiap bagian. */
    val download: Long get() = size + parts.size.toLong() * OtakPart.HEAD
}

/** Otak yang dikenal versi aplikasi ini (`resources/otak/daftar.txt`, ditulis tools/otak/potong.py). */
object OtakModels {
    const val FILE = "/otak/daftar.txt"
    val all: List<OtakModel> by lazy { parse(OtakModels::class.java.getResourceAsStream(FILE)!!.bufferedReader().use { it.readText() }) }

    /** Tiap otak mulai dengan `[nama]`, lalu baris `kunci = isi`; `bagian` ditulis berulang, berurutan. */
    fun parse(text: String): List<OtakModel> {
        val out = ArrayList<OtakModel>()
        var id: String? = null
        val value = HashMap<String, String>()
        val parts = ArrayList<String>()
        fun close() {
            val name = id ?: return
            fun need(key: String) = value[key] ?: throw IllegalArgumentException("$name: $key tidak ada")
            val m = OtakModel(
                name, need("judul"), need("untuk"), need("asal"), need("ukuran").toLong(), need("bagian_ukuran").toLong(), giga(need("memori")), giga(need("kerja")), giga(need("lancar")),
                value["halaman"]?.takeIf { it.isNotEmpty() }, parts.toList()
            )
            require(m.size > 0 && m.partSize > 0 && m.parts.size.toLong() == (m.size + m.partSize - 1) / m.partSize && m.parts.all { SHA.matches(it) }) { "$name: bagiannya tidak pas" }
            out += m
        }
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                close()
                id = line.substring(1, line.length - 1)
                value.clear()
                parts.clear()
                continue
            }
            val key = line.substringBefore('=').trim()
            val v = line.substringAfter('=', "").trim()
            if (key == "bagian") parts += v.lowercase(Locale.ROOT) else value[key] = v
        }
        close()
        return out
    }

    /** "5,2" gigabita; HP menulis memorinya dalam satuan ini. */
    private fun giga(s: String): Long = (s.replace(',', '.').toDouble() * 1e9).toLong()
    private val SHA = Regex("[0-9a-f]{64}")
}
