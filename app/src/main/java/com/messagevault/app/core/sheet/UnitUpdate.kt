package com.messagevault.app.core.sheet

/** Satu laporan di file UPDATE UNIT. Pembagian dan namanya dari website. [key] kosong = unitnya tidak ada di laporan mana pun (OUT PLAN, OUT POPULATION). */
data class UnitReport(val key: String, val label: String)

/** Satu unit yang akan terbaca BD di laporan UPDATE UNIT. */
data class UnitDown(
    val unit: String, val since: String, val start: String, val problem: String, val place: String,
    /** Sudah berapa hari sejak BD DATE-nya; 0 = mulai hari itu. */
    val days: Int,
    /** Berapa baris unit ini di tanggal itu. */
    val rows: Int,
    /** Baris yang membuatnya terbaca BD. */
    val open: List<Int>, val section: String,
    /** [UnitReport.key]; null = pembagian laporannya belum terbaca. */
    val report: String?,
    /** Keterangan STANDBY-nya; kosong = beroperasi. */
    val standby: String = ""
) {
    /** "27/12 9.10 · 2 hari · KM 24". */
    val line: String
        get() = listOf(since.take(5) + if (start.isEmpty() || start == "7:00") "" else " " + start.replace(':', '.'), if (days > 0) "$days hari" else "", place, section, if (rows > 1) "$rows baris" else "").filter { it.isNotBlank() }.joinToString(" · ")
}

/** Unit yang akan keliru terbaca, dan temuan yang membuatnya begitu. */
data class UnitMistake(
    val unit: String,
    /** "bd" = terbaca BD padahal tidak; "rfu" = tidak terbaca BD padahal BD; "unit" = nomor unitnya mungkin keliru. */
    val reads: String, val kind: FindingKind?, val finding: String
) {
    val text: String
        get() = when (kind) {
            FindingKind.TWICE_OPEN -> "terbaca BD, padahal baris yang lebih baru sudah RFU. Baris lamanya belum ditutup"
            FindingKind.NOT_READY -> "terbaca BD, padahal di grup sudah Ready"
            FindingKind.MISFIT -> "terbaca BD, tetapi nomor unitnya mungkin keliru: masalahnya ban"
            FindingKind.WRONG_READY -> "terbaca RFU, padahal di grup masih BD"
            FindingKind.NOT_ENTERED -> "tidak terbaca BD, padahal di grup BD dan belum diinput"
            FindingKind.NOT_CARRIED -> "tidak terbaca BD, padahal masih BD kemarin dan belum dibawa ke tanggal ini"
            FindingKind.CARRY -> "tidak terbaca BD. Mungkin pendingan tadi malam"
            else -> if (reads == "rfu") "tidak terbaca BD, padahal masih BD" else "terbaca BD, padahal sudah tidak BD"
        }
}

/** TANGGAL yang lebih maju dari hari ini: selama ada, laporannya hanya membaca tanggal itu dan unit lain terbaca RFU. */
data class DateAhead(val row: Int, val date: String, val unit: String)

/**
 * Isi laporan UPDATE UNIT bila disegarkan sekarang, dihitung server dari sheet Base Control dengan cara yang sama seperti rumusnya. Laporannya sendiri
 * tidak dibuka dan tidak diubah.
 */
data class UnitUpdate(val date: String, val down: List<UnitDown>, val ready: Int, val mistakes: List<UnitMistake>, val ahead: List<DateAhead>, /** Yang utama dulu. */ val reports: List<UnitReport> = emptyList(), /** Tab barisnya, "DESEMBER". */ val tab: String = "", /** Barisnya sudah tidak ada di sheet. */ val gone: Boolean = false) {
    /** Pembagian laporannya sudah terbaca dari file UPDATE UNIT. */
    val divided: Boolean get() = reports.isNotEmpty() && down.any { it.report != null }

    /** Laporan utama, dan laporan lain yang sekarang ada isinya. */
    val shown: List<UnitReport> get() = if (divided) reports.filterIndexed { i, r -> i == 0 || down.any { it.report == r.key } } else emptyList()

    /** [report] = [UnitReport.key]. Yang laporannya belum diketahui ikut di semuanya, supaya tidak terlewat. */
    fun of(report: String): List<UnitDown> = if (divided) down.filter { it.report == report || it.report == null } else down

    /** Yang mulai hari itu dulu, lalu yang sudah berhari-hari. */
    fun groups(report: String): List<Pair<String, List<UnitDown>>> = of(report).let { l ->
        listOf("Mulai hari itu" to l.filter { it.days <= 0 }, "1 sampai 7 hari" to l.filter { it.days in 1..7 }, "Lebih dari seminggu" to l.filter { it.days > 7 })
    }.filter { it.second.isNotEmpty() }

    /** Daftar BD untuk ditempel di WhatsApp. [clock] = "14.35". */
    fun text(report: String, clock: String): String = buildString {
        append("*UNIT BD $date $clock*").append(reports.indexOfFirst { it.key == report }.let { if (divided && it > 0) " (${reports[it].label})" else "" })
        for ((name, list) in groups(report)) {
            append("\n\n*$name: ${list.size}*")
            for (u in list) append("\n- ${u.unit} ${if (u.days > 0) u.since.take(5) else u.start.replace(':', '.')} ${short(u.problem, 70)}").append(if (u.place.isEmpty()) "" else ", ${u.place}")
        }
    }

    companion object {
        internal fun of(v: Any?): UnitUpdate? {
            val o = v as? Map<*, *> ?: return null
            return UnitUpdate(
                o.text("tanggal"),
                o.list("bd").mapNotNull { x ->
                    val b = x as? Map<*, *> ?: return@mapNotNull null
                    UnitDown(
                        b.text("u").ifEmpty { return@mapNotNull null }, b.text("d"), b.text("a"), b.text("p"), b.text("l"), b.long("h").toInt(), b.long("n").toInt(), b.list("r").mapNotNull { (it as? Double)?.toInt() }, b.text("sek"),
                        b["lap"] as? String, b.text("std")
                    )
                },
                o.long("rfu").toInt(),
                o.list("perlu").mapNotNull { x -> (x as? List<*>)?.let { l -> UnitMistake(l.getOrNull(0) as? String ?: return@mapNotNull null, l.getOrNull(1) as? String ?: "", FindingKind.of(l.getOrNull(2) as? String), l.getOrNull(3) as? String ?: "") } },
                o.list("maju").mapNotNull { x -> (x as? List<*>)?.let { l -> DateAhead((l.getOrNull(0) as? Double)?.toInt() ?: return@mapNotNull null, l.getOrNull(1) as? String ?: "", l.getOrNull(2) as? String ?: "") } },
                o.list("lap").mapNotNull { x -> (x as? List<*>)?.let { l -> UnitReport(l.getOrNull(0) as? String ?: return@mapNotNull null, l.getOrNull(1) as? String ?: "") } }, o.text("tab"), o.long("h") > 0
            )
        }

        internal fun short(text: String, max: Int): String = text.replace(Regex("\\s+"), " ").trim().let { if (it.length > max) it.take(max - 1).trimEnd() + "…" else it }
    }
}

/** File UPDATE UNIT: linknya, dan keadaan bacaannya. Hanya unit STANDBY, lokasi, dan pembagian laporannya yang dibaca. */
data class UnitSource(val link: String, val readAt: Long, val standby: Int, val error: String, /** Kode jembatan yang terpasang belum bisa membacanya. */ val oldBridge: Boolean) {
    companion object {
        internal fun of(v: Any?): UnitSource? = (v as? Map<*, *>)?.let { UnitSource(it.text("link"), it.long("baca"), it.long("standby").toInt(), it.text("galat"), it["butuh"] == true) }
    }
}
