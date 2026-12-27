package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdStory
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Istilah lapangan dan penjelasannya. Pengetahuan umum alat berat; tidak memuat data internal siapa pun. */
internal object ChatTerms {
    private class Term(val names: List<String>, val text: String)

    private val TERMS: List<Term> = listOf(
        t("rfu", "RFU singkatan dari Ready For Use: unitnya sudah selesai dikerjakan dan siap dipakai lagi."),
        t("bd|breakdown", "BD singkatan dari breakdown: unit berhenti karena rusak dan belum bisa dipakai."),
        t("continue|lanjut", "Continue berarti pekerjaannya belum selesai dan dilanjutkan, biasanya ke shift berikutnya atau karena menunggu part. Unitnya masih terhitung berhenti sampai ada RFU."),
        t("running|masih running", "Masih running berarti unitnya tetap jalan walaupun ada keluhan. Belum terhitung BD, tetapi keluhannya perlu dicatat."),
        t("hm|hour meter|hourmeter", "HM singkatan dari hour meter: jumlah jam mesin sudah bekerja. Dipakai untuk menentukan jadwal service."),
        t("km|odometer", "KM adalah jarak tempuh unit, dibaca dari odometer. Untuk truk sering ditulis berdampingan dengan HM."),
        t("mp|man power|manpower", "MP singkatan dari man power: orang yang mengerjakan, di laporan BD artinya mekaniknya."),
        t("pm|preventive maintenance", "PM singkatan dari preventive maintenance: perawatan terjadwal supaya unit tidak keburu rusak, misalnya ganti oli dan filter."),
        t("ps|periodic service|service berkala", "PS adalah periodic service: service berkala menurut HM, lazimnya kelipatan 250 jam."),
        t("midlife|mid life", "Midlife adalah perbaikan besar di pertengahan umur unit atau komponen, supaya bisa dipakai sampai akhir umurnya. Lebih ringan daripada overhaul penuh."),
        t("overhaul", "Overhaul adalah membongkar komponen besar seperti engine atau transmisi, memeriksa semuanya, mengganti yang aus, lalu merakit dan mengujinya lagi."),
        t("greasing|gemuk", "Greasing adalah memberi gemuk pada pin, bushing, dan sambungan supaya tidak cepat aus. Pekerjaan rutin, jadi tidak menutup laporan BD unitnya."),
        t("p2h", "P2H adalah pemeriksaan harian oleh operator sebelum unit dijalankan. Temuannya dilaporkan, tetapi P2H sendiri bukan laporan BD."),
        t("p5m", "P5M adalah pembicaraan lima menit sebelum kerja, biasanya soal keselamatan. Bukan laporan BD."),
        t("rolling tyre|rolling ban|rotasi ban", "Rolling tyre adalah memindah posisi ban supaya ausnya rata. Termasuk pekerjaan terjadwal."),
        t("standby", "Standby berarti unitnya siap dipakai tetapi sedang tidak bekerja, misalnya karena hujan atau antri. Bukan BD."),
        t("downtime", "Downtime adalah lamanya unit tidak bisa dipakai, dari mulai BD sampai RFU."),
        t("mttr", "MTTR adalah rata-rata lama memperbaiki satu kerusakan: total jam perbaikan dibagi jumlah kejadiannya."),
        t("mtbf", "MTBF adalah rata-rata jam kerja di antara dua kerusakan. Makin besar, makin jarang unitnya rusak."),
        t("pa|physical availability|availability", "PA (physical availability) adalah persentase waktu unit siap dipakai dibanding seluruh waktu yang tersedia."),
        t("major component|major", "Major Component adalah kelompok besar bagian unit di sheet Base Control, misalnya brake atau engine. Pilihannya harus persis seperti di ketentuan."),
        t("sub component|sub", "Sub Component adalah bagian yang lebih rinci di dalam Major Component. Pilihannya mengikuti kelompok Major Component-nya."),
        t("reason", "Reason di sheet Base Control adalah sebab atau bentuk kerusakannya, misalnya bocor atau aus."),
        t("desc code|kode bd|code", "Code menandai jenis pekerjaannya: kerusakan mendadak atau pekerjaan terjadwal."),
        t("shift|shift 1|shift 2", "Shift 1 (DAY) mulai 07.00 dan shift 2 (NIGHT) mulai 19.00. Laporan lewat tengah malam sampai 07.00 masih tanggal shift malamnya."),
        t("retarder", "Retarder membantu menahan laju unit di turunan tanpa memakai rem utama, sehingga rem tidak cepat panas dan habis."),
        t("turbo|turbocharger", "Turbo memakai tenaga gas buang untuk memadatkan udara yang masuk ke engine, jadi tenaganya lebih besar."),
        t("gardan|differential|diff", "Gardan (differential) meneruskan putaran ke roda dan membuat roda kiri dan kanan bisa berputar beda cepat saat menikung."),
        t("propeller|propeller shaft|kopel", "Propeller shaft adalah poros yang meneruskan putaran dari transmisi ke gardan."),
        t("transmisi|transmission", "Transmisi mengatur perbandingan putaran dan tenaga dari engine ke roda, termasuk maju dan mundur."),
        t("torque converter|converter", "Torque converter menyambung engine ke transmisi lewat oli dan menambah torsi saat unit mulai bergerak."),
        t("kopling|clutch", "Kopling menyambung dan memutus putaran engine ke transmisi."),
        t("alternator", "Alternator membuat listrik saat engine hidup, untuk mengisi aki dan menghidupkan kelistrikan unit."),
        t("radiator", "Radiator mendinginkan coolant yang membawa panas dari engine."),
        t("intercooler|aftercooler", "Intercooler atau aftercooler mendinginkan udara dari turbo sebelum masuk engine, supaya pembakarannya lebih baik."),
        t("final drive", "Final drive adalah penurun putaran terakhir sebelum roda atau track, sehingga tenaganya besar."),
        t("undercarriage", "Undercarriage adalah kaki unit track: track link, shoe, roller, idler, dan sprocket."),
        t("swing", "Swing adalah gerakan berputar badan atas excavator, digerakkan swing motor."),
        t("boom", "Boom adalah lengan utama excavator yang menempel ke badannya; ujungnya disambung arm, lalu bucket."),
        t("bucket", "Bucket adalah keranjang di ujung alat untuk menggali dan memuat material."),
        t("vessel|bak", "Vessel adalah bak dump truck tempat material dimuat."),
        t("accumulator|akumulator", "Accumulator menyimpan tekanan, misalnya untuk rem, supaya masih ada tenaga saat engine mati."),
        t("seal kit|seal", "Seal menahan oli supaya tidak keluar. Seal kit adalah satu set seal untuk satu komponen."),
        t("o ring|oring", "O-ring adalah karet bulat penyekat di sambungan supaya oli atau udara tidak bocor."),
        t("injector|injektor", "Injector menyemprotkan solar ke ruang bakar."),
        t("ecu|ecm", "ECU adalah komputer unit yang mengatur engine dan membaca semua sensornya."),
        t("dtc|kode error|fault code", "DTC atau fault code adalah kode kerusakan yang disimpan komputer unit. Kodenya menunjuk sistem yang bermasalah."),
        t("low power|kurang tenaga", "Low power berarti tenaga engine lemah, misalnya tidak kuat menanjak dengan muatan."),
        t("overheat|kepanasan", "Overheat berarti suhu engine atau oli melewati batas. Unitnya harus dihentikan supaya tidak rusak lebih parah."),
        t("rni|ritase|rit", "Itu istilah angkutan di grup, bukan kerusakan, jadi saya saring dan tidak dimasukkan ke Cek laporan."),
        t("washing|cuci unit", "Washing adalah pencucian unit, biasanya sebelum service atau inspeksi supaya kebocoran dan keretakan kelihatan."),
        t("troubleshooting", "Troubleshooting adalah mencari sumber kerusakan selangkah demi selangkah sebelum mengganti part.")
    )

    /** Kode jenis unit; "DT 901 itu apa" menanyakan unitnya, bukan arti kodenya, jadi yang diikuti nomor tidak dihitung. */
    private val TYPES: List<Term> = listOf(
        t("ex|exa|exca|excavator|eksavator", "EX adalah excavator: alat gali dan muat dengan boom, arm, dan bucket."),
        t("dt|dump truck|dumptruck", "DT adalah dump truck: truk pengangkut material yang baknya bisa diangkat."),
        t("adt", "ADT adalah articulated dump truck: dump truck yang badannya bisa menekuk di tengah, untuk jalan lunak dan bergelombang."),
        t("d|dz|dozer|bulldozer", "D atau DZ adalah dozer: alat dengan blade di depan untuk mendorong dan meratakan material."),
        t("mg|motor grader|grader", "MG adalah motor grader: alat perata untuk merawat jalan."),
        t("vb|cp|vibro|compactor", "VB atau CP adalah compactor (vibro): alat pemadat tanah dan jalan."),
        t("wt|water truck", "WT adalah water truck: truk penyiram jalan supaya tidak berdebu."),
        t("ft|fuel truck", "FT adalah fuel truck: truk yang mengantar solar ke unit di lapangan."),
        t("st|service truck", "ST adalah service truck: truk pembawa oli, gemuk, dan perlengkapan service ke lapangan."),
        t("ct|crane truck", "CT adalah crane truck: truk dengan crane untuk mengangkat barang berat."),
        t("rb|rock breaker|breaker", "RB adalah rock breaker: excavator yang bucket-nya diganti alat pemecah batu."),
        t("lv|light vehicle", "LV adalah light vehicle: kendaraan ringan untuk orang."),
        t("mh|manhaul", "MH adalah manhaul: kendaraan pengangkut karyawan."),
        t("tl|lp|tower lamp", "TL atau LP adalah tower lamp: lampu penerangan untuk kerja malam."),
        t("gs|genset", "GS adalah genset: mesin pembangkit listrik.")
    )

    private fun t(names: String, text: String) = Term(names.split('|'), text)

    /** Semua istilah yang disebut di kalimat, menurut urutan disebutnya. */
    fun find(text: String): List<String> {
        val s = " " + text.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim() + " "
        return hits(TERMS, s).ifEmpty { hits(TYPES, s.replace(Regex(" [a-z]+ (?=\\d)"), " # ")) }
    }

    private fun hits(terms: List<Term>, s: String): List<String> =
        terms.mapNotNull { t -> t.names.filter { " $it " in s }.maxByOrNull { it.length }?.let { n -> Triple(s.indexOf(" $n "), n.length, t.text) } }
            .sortedBy { it.first }.let { hits -> hits.filter { h -> hits.none { o -> o !== h && o.first <= h.first && o.first + o.second >= h.first + h.second } } }.map { it.third }.distinct()

    /** Istilah yang hanya ada di ketentuan yang dimasukkan pengguna. */
    fun inRules(words: List<String>, k: BdKnowledge?): String? {
        val name = words.joinToString(" ").uppercase(Locale.ROOT).ifBlank { return null }
        if (k == null) return null
        k.majors.keys.firstOrNull { it.equals(name, true) }?.let { return "$it adalah salah satu Major Component di ketentuan. Sub Component-nya antara lain ${k.subsOf(it).take(6).joinToString(", ")}." }
        k.subs.entries.firstOrNull { (_, v) -> v.any { it.equals(name, true) } }?.let { (_, _) -> return "$name adalah Sub Component di ketentuan, dipakai di ${k.majors.keys.filter { m -> k.subsOf(m).any { it.equals(name, true) } }.take(4).joinToString(", ")}." }
        k.reasons.firstOrNull { it.equals(name, true) }?.let { return "$it adalah salah satu Reason di ketentuan." }
        return null
    }
}

/** Penyebab umum kerusakan dan yang biasa diperiksa lebih dulu. Bahan awal untuk mekanik, bukan diagnosis. */
internal object ChatCauses {
    private class Cause(val pattern: Regex, val name: String, val check: String, val stop: Boolean = false)

    private fun c(pattern: String, name: String, check: String, stop: Boolean = false) = Cause(Regex(pattern), name, check, stop)

    private val CAUSES = listOf(
        c("rem.*(blong|dol|bocor|tidak.?pakem|kurang.?pakem|lemah|panas|macet|lengket)|blong", "Rem blong atau kurang pakem", "tekanan angin atau oli rem yang turun karena bocor, kampas habis, udara di saluran hidroliknya, booster atau master rem lemah, dan rem yang kepanasan di turunan panjang", stop = true),
        c("(setir|stir).*(berat|macet|goyang|lepas|bunyi|kendor)|setir", "Setir berat atau goyang", "oli power steering kurang, pompa steering lemah, kebocoran hose, tie rod atau king pin aus, dan tekanan ban depan", stop = true),
        c("retarder|exhaust.?brake|engine.?brake", "Retarder tidak bekerja", "fuse dan relay-nya, kabel atau soket ke switch, solenoid atau selenoid valve, sensor, serta oli atau anginnya sesuai jenis retardernya", stop = true),
        c("ban.*(bocor|pecah|kempes|robek|sobek|meletus)|ban", "Ban bocor atau pecah", "benda tajam di jalan, tekanan angin yang tidak sesuai, muatan berlebih, dinding ban tergores batu, dan pentil atau pelek yang bocor", stop = true),
        c("overheat|panas.*(mesin|engine)|(mesin|engine).*panas|suhu.*(tinggi|naik)", "Engine overheat", "coolant kurang atau bocor, radiator kotor atau buntu, fan belt kendor atau putus, kipas, thermostat, dan water pump", stop = true),
        c("low.?power|kurang.?tenaga|tidak.?tenaga|tenaga|tidak.?kuat|ngempos|loyo|lemah.*(mesin|engine)|(mesin|engine).*lemah", "Engine kurang tenaga", "filter solar dan filter udara yang buntu, solar tercampur air, kebocoran di saluran udara turbo, turbo, injector, serta fault code yang membatasi tenaga engine"),
        c("(tidak.?bisa|cant|tidak.?mau|susah|sulit).*(start|nyala)|cant_start|start", "Unit tidak bisa start", "aki lemah atau terminalnya kendor dan berkarat, fuse dan relay starter, dinamo starter, posisi netral, solar habis atau masuk angin, dan filter solar"),
        c("mati.*(sendiri|mendadak|tiba)|(mesin|engine).*mati|mesin mati", "Engine mati sendiri", "solar habis atau masuk angin, filter solar buntu, sensor engine, fuse dan kabel, serta fault code di monitor"),
        c("aki|baterai|battery|tekor|pengisian", "Aki tekor", "alternator dan regulatornya, belt alternator, terminal yang kendor atau berkarat, kebocoran arus, dan umur akinya"),
        c("ac.*(tidak.?dingin|panas|mati|kurang.?dingin|bocor)|freon|\\bac\\b", "AC tidak dingin", "freon kurang karena bocor, kompresor dan magnetic clutch, kondensor kotor, filter kabin atau blower, dan belt kompresor"),
        c("(kopling|clutch).*|selip kopling", "Kopling slip atau susah", "kampas kopling aus, setelannya, booster atau master kopling, dan oli yang masuk ke kampas"),
        c("(transmisi|persneling|gigi).*", "Transmisi bermasalah", "jumlah dan kebersihan oli transmisi, filter, solenoid, setelan linkage, kopling yang tidak bebas, dan fault code transmisi"),
        c("(gardan|differential|diff).*", "Gardan bunyi atau bocor", "oli gardan kurang, bearing, gigi ring dan pinion aus, baut kendor, serta seal pinion"),
        c("(propeller|kopel|shaft).*", "Propeller getar atau bunyi", "cross joint aus, baut flange kendor, center bearing, dan poros yang bengkok", stop = true),
        c("(per |per$|spring|suspensi|shock).*|per patah", "Per atau suspensi rusak", "per patah karena muatan berlebih atau jalan rusak, U-bolt kendor, bushing aus, dan pada suspensi angin atau nitrogen: tekanan dan seal-nya"),
        c("(tekanan|pressure|lampu|alarm|indikator).*(oli|oil)(?!.*(hidrolik|rem))|(oli|oil) (pressure|indikator)", "Tekanan oli mesin rendah", "jumlah oli, kebocoran, filter oli, sensornya, lalu pompa oli", stop = true),
        c("(kompresor|tekanan|angin).*(lemah|kurang|tidak.?naik|habis|bocor|turun)|angin", "Tekanan angin tidak naik", "kebocoran selang dan sambungan, kompresor, air dryer, dan governor atau unloader valve", stop = true),
        c("(selang|hose).*|hose", "Hose bocor atau pecah", "umur hose, bagian yang bergesekan, sambungan dan O-ring, klem yang lepas, dan tekanan yang terlalu tinggi"),
        c("(hidrolik|pompa|silinder|lift|hoist|boom|arm|bucket|blade).*(lemah|lambat|turun|bocor|tidak|berat|drop)|hidrolik", "Hidrolik lemah atau lambat", "oli hidrolik kurang, filter dan strainer buntu, udara di dalam sistem, setelan relief valve, pompa aus, dan silinder bocor dalam"),
        c("swing.*", "Swing lemah atau macet", "oli swing reduction, swing motor, relief valve, rem swing yang tidak lepas, dan swing bearing"),
        c("(track|undercarriage|rante|rantai|roller|idler|sprocket).*", "Track kendor atau lepas", "setelan track, link dan pin aus, roller, idler, sprocket, dan material yang menumpuk di sela track", stop = true),
        c("(oli|oil).*(bocor|rembes|netes|kurang|habis)|rembes|seal", "Oli bocor atau rembes", "seal dan gasket aus, baut kendor, breather buntu, retak di rumah komponennya, dan sambungan hose"),
        c("(lampu|sein|rotary|hazard).*", "Lampu mati", "bohlam atau LED-nya, fuse, relay, soket, kabel putus, saklar, dan tegangan aki"),
        c("(wiper|klakson|gps|radio|panel|monitor|speedometer|kabel|sensor|elektrik|konslet).*", "Kelistrikan bermasalah", "fuse, relay, soket longgar atau berkarat, kabel tergesek, massa (ground), lalu komponennya sendiri"),
        c("asap.*hitam|hitam.*asap", "Asap hitam", "filter udara buntu, injector, turbo, dan muatan berlebih"),
        c("asap.*putih|putih.*asap", "Asap putih", "engine masih dingin, solar tidak terbakar sempurna, atau coolant masuk ke ruang bakar"),
        c("asap.*biru|biru.*asap", "Asap biru", "oli ikut terbakar karena ring piston, seal klep, atau seal turbo aus"),
        c("asap", "Asap berlebih", "filter udara, injector, dan turbo bila asapnya hitam; coolant yang bocor ke ruang bakar bila putih; oli yang terbakar bila biru"),
        c("(bunyi|getar|suara).*", "Bunyi atau getar tidak biasa", "baut kendor, bearing, sambungan poros, oli yang kurang, dan komponen yang bergesekan. Catat kapan bunyinya muncul: saat jalan, belok, atau mengerem"),
        c("(vessel|dump|bak).*", "Vessel tidak naik", "oli hidrolik, PTO, pompa dan katup hoist, silinder, serta saklar atau kabelnya"),
        c("baut.*|roda.*", "Baut roda kendor atau putus", "kekencangan baut tidak sesuai, ulir rusak, dudukan pelek kotor atau aus, dan muatan berlebih", stop = true),
        c("(turbo|knalpot|exhaust).*", "Turbo bermasalah", "kebocoran saluran udara, oli pelumas turbo, filter udara, dan sudu yang rusak"),
        c("(solar|fuel|bbm|filter).*", "Solar tidak lancar", "tangki kosong atau kotor, filter dan racor buntu, udara di saluran, feed pump, dan selang yang bocor")
    )

    /** Dicocokkan dengan kalimat yang kata-katanya sudah dibakukan. */
    fun find(plain: String): String? {
        val hit = CAUSES.firstOrNull { it.pattern.containsMatchIn(plain) } ?: return null
        return "${hit.name}: yang biasa diperiksa ${hit.check}." + (if (hit.stop) " Unitnya sebaiknya tidak dijalankan dulu sampai dipastikan aman." else "") + " Ini penyebab umum, kepastiannya tetap dari pemeriksaan mekanik."
    }
}

/** Hitungan sederhana dan selisih jam: "250 dibagi 8", "dari 19.20 sampai 04.15 berapa lama". */
internal object ChatMath {
    private val CLOCKS = Regex("(\\d{1,2})[.:](\\d{2})(?!\\d).{0,24}?(?<![\\d.,])(\\d{1,2})[.:](\\d{2})(?!\\d)")
    private const val N = "(\\d{1,3}(?:\\.\\d{3})+(?:,\\d+)?|\\d+(?:[.,]\\d+)?)"

    /** "12 ritase kali 20 ton": satuannya boleh ikut ditulis. */
    private const val OF = "(?:\\s*(?:ton|rit|ritase|ret|liter|jam|menit|orang|unit|km|kg|hari|buah|kali jalan))?"
    private val PLAIN = Regex("$N$OF\\s*(x|\\*|×|kali|dikali|dikalikan|\\+|tambah|ditambah|plus|-|–|kurang|dikurang|dikurangi|minus|/|:|÷|bagi|dibagi)\\s*(?:dengan |oleh )?$N")
    private val SPREAD = Regex("(?:selisih|beda|jarak)\\D{0,16}$N\\D{1,16}$N")
    private val PERCENT = Regex("$N\\s*(?:%|persen)\\s*(?:dari|x|\\*)?\\s*$N")

    /** "HM 14023, servis tiap 250 jam, berikutnya di berapa": kelipatan berikutnya dan sisa jamnya. */
    private val SERVICE = Regex("\\bhm\\D{0,12}$N.*?(?:servis|service|pm|ganti oli)\\D{0,30}?(?:tiap|setiap|per|interval|kelipatan)\\D{0,8}(\\d{2,4})(?!\\d)")

    /** "HM awal 12050, HM akhir 12062, berapa jam kerja". */
    private val METERS = Regex("\\bhm\\D{0,14}$N\\D{1,24}$N")

    /** Selisih dua HM yang ditulis; null bila bukan itu yang ditanyakan. */
    fun hours(text: String): String? {
        val s = text.lowercase(Locale.ROOT)
        val g = METERS.find(s)?.groupValues ?: return null
        val a = num(g[1])
        val b = num(g[2])
        if (b <= a || b - a > 2_000 || a < 1_000 || !Regex("\\b(?:awal|akhir|berapa|selisih|jam|sampai|mulai|selesai)\\b").containsMatchIn(s)) return null
        return "${show(b - a)} jam kerja: HM ${show(b)} dikurangi ${show(a)}."
    }

    fun nextService(text: String): String? {
        val g = SERVICE.find(text.lowercase(Locale.ROOT))?.groupValues ?: return null
        val now = num(g[1])
        val every = g[2].toInt()
        if (every < 50 || now <= 0) return null
        val next = (Math.floor(now / every) + 1) * every
        return "Servis berikutnya di HM ${show(next)}, tinggal ${show(next - now)} jam lagi dari HM ${show(now)} (kelipatan $every)."
    }

    fun answer(text: String): String? {
        nextService(text)?.let { return it }
        val s = text.lowercase(Locale.ROOT)
        CLOCKS.find(s)?.let { m ->
            val v = m.groupValues.drop(1).map { it.toInt() }
            if (v[0] <= 24 && v[2] <= 24 && v[1] < 60 && v[3] < 60) {
                val a = v[0] * 60 + v[1]
                val b = v[2] * 60 + v[3]
                val minutes = if (b >= a) b - a else b + 24 * 60 - a
                return "Dari %02d.%02d sampai %02d.%02d".format(v[0], v[1], v[2], v[3]) + (if (b < a) " (lewat tengah malam)" else "") + " lamanya ${BdStory.duration(minutes * 60_000L)}, atau $minutes menit."
            }
        }
        PERCENT.find(s)?.let { m -> return "${m.groupValues[1]}% dari ${m.groupValues[2]} = ${show(num(m.groupValues[1]) * num(m.groupValues[2]) / 100)}." }
        val m = PLAIN.find(s)
        if (m != null) {
            val a = num(m.groupValues[1])
            val b = num(m.groupValues[3])
            val (sign, r) = when (m.groupValues[2]) {
                "x", "*", "×", "kali", "dikali", "dikalikan" -> "×" to a * b
                "+", "tambah", "ditambah", "plus" -> "+" to a + b
                "/", ":", "÷", "bagi", "dibagi" -> if (b == 0.0) return "Tidak bisa dibagi nol." else "÷" to a / b
                else -> "−" to a - b
            }
            return "${m.groupValues[1]} $sign ${m.groupValues[3]} = ${show(r)}."
        }
        SPREAD.find(s)?.let { x -> return "Selisihnya ${show(abs(num(x.groupValues[1]) - num(x.groupValues[2])))}." }
        return null
    }

    /** "14.250" = empat belas ribu; "2,5" dan "2.5" = dua setengah. */
    private fun num(s: String): Double = when {
        Regex("\\d{1,3}(\\.\\d{3})+(,\\d+)?").matches(s) -> s.replace(".", "").replace(',', '.').toDouble()
        else -> s.replace(',', '.').toDouble()
    }

    private fun show(v: Double): String {
        val r = (v * 100).roundToLong() / 100.0
        val whole = r.toLong()
        val body = "%,d".format(Locale.ROOT, abs(whole)).replace(',', '.')
        val rest = abs(((abs(r) - abs(whole)) * 100).roundToLong())
        return (if (r < 0) "-" else "") + body + if (rest == 0L) "" else "," + "%02d".format(rest).trimEnd('0')
    }
}
