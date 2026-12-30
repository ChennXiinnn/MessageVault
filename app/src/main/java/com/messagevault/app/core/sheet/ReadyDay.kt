package com.messagevault.app.core.sheet

import com.messagevault.app.core.Json

/** Seberapa cocok baris RFU dengan pesan Ready-nya di grup. */
enum class Proof(val key: String, val label: String) {
    MATCH("cocok", "ada chatnya"), LATER("telat", "chatnya menyusul"), OFF("beda", "jamnya berbeda"),

    /** Bisa jadi kabarnya lewat radio atau kertas, jadi bukan tuduhan salah. */
    NONE("tanpa", "tanpa chat");

    companion object {
        fun of(key: String?): Proof = entries.firstOrNull { it.key == key } ?: NONE
    }
}

/** Satu baris yang sudah RFU di sheet, dengan pesan grup yang mengatakannya. */
data class ReadyRow(
    /** Kunci keputusan di website; berubah bila jamnya diubah. */
    val id: String, val row: Int, val unit: String, val start: String, val stop: String,
    /** BD DATE bila berbeda dari tanggal barisnya. */
    val since: String, val problem: String, val place: String, val people: String,
    /** Greasing, inspeksi, atau service terjadwal. */
    val routine: Boolean, val proof: Proof,
    /** Nomor laporannya di website; kosong = belum ada. */
    val report: String,
    /** Keputusan pengguna: 1 = memang Ready, -1 = belum Ready, 0 = belum diputuskan. */
    val decided: Int, val quotes: List<ChatQuote>, val messages: Int
) {
    /** "7.20–8.55 · KM 9 · MP Andi Uji". */
    val line: String
        get() = listOf(if (since.isEmpty()) "" else "BD ${since.take(5)}", listOf(start, stop).filter { it.isNotEmpty() }.joinToString("–").replace(':', '.'), place, if (people.isEmpty()) "" else "MP ${UnitUpdate.short(people, 40)}").filter { it.isNotEmpty() }.joinToString(" · ")
}

/** Kabar Ready di grup yang belum punya baris RFU. */
data class ReadyNews(val units: List<String>, val quote: ChatQuote, /** Masih menunggu jawaban pengguna di Putuskan. */ val asked: Boolean)

/** Dari mana barisnya dibaca, seperlunya untuk membuka barisnya di Google Sheet. */
data class SheetSpot(val id: String, val gid: Long?, val letter: String, val pasted: Boolean) {
    fun link(row: Int): String? = if (id.isEmpty() || pasted || row <= 0) null else "https://docs.google.com/spreadsheets/d/$id/edit" + (gid?.let { "#gid=$it&range=$letter$row" }).orEmpty()

    companion object {
        internal fun of(v: Any?): SheetSpot = (v as? Map<*, *>).let { SheetSpot(it.text("id"), (it?.get("gid") as? Double)?.toLong(), it.text("huruf").ifEmpty { "D" }, it?.get("tempel") == true) }
    }
}

/** Semua baris RFU di satu TANGGAL sheet, supaya tiap RFU bisa diperiksa: grup mana, siapa, jam berapa, dan bunyi pesannya apa. */
data class ReadyDay(
    val date: String, /** TANGGAL terbaru di sheet. */ val newest: String, /** Tanggal dan jumlah baris RFU-nya, terbaru dulu. */ val days: List<Pair<String, Int>>, val rows: List<ReadyRow>, val waiting: List<ReadyNews>, val spot: SheetSpot
) {
    /** Kabar Ready per unit, yang terbaru dulu. */
    val waitingUnits: List<Pair<String, List<ReadyNews>>> get() = waiting.groupBy { it.units.firstOrNull().orEmpty() }.toList()

    companion object {
        /** Null = bukan jawaban RFU. */
        fun parse(text: String): ReadyDay? {
            val o = runCatching { Json.parse(text) as? Map<*, *> }.getOrNull()?.takeIf { it["baris"] is List<*> && it["belum"] is List<*> } ?: return null
            return ReadyDay(
                o.text("tanggal"), o.text("baru"), days(o["hari"]),
                o.list("baris").mapNotNull { x ->
                    val r = x as? Map<*, *> ?: return@mapNotNull null
                    ReadyRow(
                        r.text("id"), r.long("b").toInt(), r.text("u").ifEmpty { return@mapNotNull null }, r.text("m"), r.text("s"), r.text("bd"), r.text("p"), r.text("l"), r.text("mp"), r.text("j").let { it == "harian" || it == "service" }, Proof.of(r["v"] as? String),
                        r.text("no"), r.long("ya").toInt(), r.list("chat").mapNotNull(ChatQuote::of), r.long("n").toInt()
                    )
                },
                o.list("belum").mapNotNull { x -> (x as? Map<*, *>)?.let { p -> ChatQuote.of(p)?.let { ReadyNews(p.list("u").filterIsInstance<String>(), it, p["cek"] != null) } } }, SheetSpot.of(o["sumber"])
            )
        }

        internal fun days(v: Any?): List<Pair<String, Int>> = (v as? List<*>).orEmpty().mapNotNull { d -> (d as? List<*>)?.let { l -> (l.getOrNull(0) as? String)?.let { it to ((l.getOrNull(1) as? Double)?.toInt() ?: 0) } } }
    }
}

/** Saringan daftar RFU. Bawaannya pekerjaan BD dan ban; greasing dan service jarang perlu diperiksa. */
enum class ReadyFilter(val label: String) {
    WORK("BD dan ban"), NO_CHAT("Tanpa chat"), OFF("Jamnya berbeda"), ROUTINE("Greasing dan service"), ALL("Semua");

    /** [found] = pesannya ditemukan di arsip HP ini, walau tidak ada di website. */
    fun shows(r: ReadyRow, found: Boolean = false): Boolean = when (this) {
        WORK -> !r.routine
        NO_CHAT -> !r.routine && r.proof == Proof.NONE && r.decided == 0 && !found
        OFF -> r.proof == Proof.OFF && r.decided == 0
        ROUTINE -> r.routine
        ALL -> true
    }
}
