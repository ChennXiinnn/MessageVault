package com.messagevault.app.core.chat

import com.messagevault.app.core.bd.BdShift
import com.messagevault.app.core.bd.BdStory
import java.time.Duration
import java.time.Instant
import java.time.LocalTime

/** Kalimat obrolan sehari-hari. Beberapa bentuk per maksud supaya tidak terasa diulang-ulang. */
internal class ChatTalk(private val f: ChatFacts, private val m: ChatMemory) {
    private val clock = Instant.ofEpochMilli(f.now).atZone(f.zone)
    private val shift = f.zone.shiftOf(f.now)

    private fun pick(vararg s: String): String = s[Math.floorMod(m.turn * 7 + clock.minute, s.size)]

    /** "Pagi" sampai 10.59, "Siang" sampai 14.59, "Sore" sampai 17.59, selebihnya "Malam". */
    private val greeting: String get() = when (clock.hour) {
        in 4..10 -> "Pagi"
        in 11..14 -> "Siang"
        in 15..17 -> "Sore"
        else -> "Malam"
    }

    /** Sisa waktu sampai pergantian shift 07.00 atau 19.00. */
    fun left(): String {
        val end = if (clock.hour in 7..18) clock.toLocalDate().atTime(19, 0) else if (clock.hour >= 19) clock.toLocalDate().plusDays(1).atTime(7, 0) else clock.toLocalDate().atTime(7, 0)
        return BdStory.duration(Duration.between(clock.toLocalDateTime(), end).toMillis())
    }

    /** Satu kalimat keadaan shift, dari laporan yang ada. */
    fun state(): String {
        val open = f.open.size
        val here = f.sure.count { it.shiftDate == shift.first && it.shift == shift.second }
        return when {
            f.all.isEmpty() -> "Belum ada laporan yang tersimpan."
            here == 0 && open == 0 -> "Shift ini belum ada laporan, dan tidak ada unit yang tercatat masih BD."
            here == 0 -> "Shift ini belum ada laporan baru, tetapi masih ada $open unit yang belum RFU."
            open == 0 -> "Shift ini sudah ada $here laporan, semua yang BD sudah RFU."
            else -> "Shift ini sudah ada $here laporan, dan $open unit belum RFU."
        }
    }

    private fun held(): String {
        if (f.all.isEmpty()) return "Sekarang belum ada laporan yang tersimpan, jadi untuk soal unit saya belum bisa banyak membantu."
        val from = f.all.minOf { it.shiftDate }
        return "Saya memegang ${f.sure.size} laporan sejak ${ChatTime.date(from)}."
    }

    private val starters: List<String> get() = if (f.all.isEmpty()) listOf("Kenapa laporan tidak masuk?", "Kamu bisa apa saja?") else listOf("Unit apa yang masih BD?", "Rekap shift ini", "Semua laporan yang tersimpan")

    /** Kalimat pertama sebelum pernah mengobrol. */
    fun welcome(): ChatReply = r(
        "$greeting! Saya asisten Anda. Tulis saja seperti mengobrol biasa: tanya unit atau shift, minta rekap, atau tempel pesan grup untuk saya pilah. " +
            (if (f.brain) "Obrolan bebas dan menulis juga bisa, misalnya \"rapikan: ...\" atau \"buatkan pesan izin telat\". " else "") + state(),
        starters.take(2) + "Kamu bisa apa saja?"
    )

    fun hello(): ChatReply {
        val doubt = f.all.count { it.check && f.now - it.sentAt < 24 * 3_600_000L }
        if (doubt > 0) return r("$greeting! ${state()} Ada $doubt pesan yang belum saya yakini. Mau dibahas sekarang?", listOf("Ayo latihan") + starters.take(2))
        return r(pick("$greeting! ${state()} Ada yang mau ditanyakan?", "$greeting. ${state()} Mau mulai dari mana?", "Halo, ${greeting.lowercase()}! ${state()}"), if (f.brain) starters.take(2) + "Kamu bisa apa saja?" else starters)
    }

    fun ask(): ChatReply = r(pick("Silakan, tanya saja. ${held()} Mau soal unit, shift, atau mekaniknya?", "Boleh. ${held()} Mau tanya apa?", "Tentu, silakan. ${held()}"), starters)

    fun thanks(): ChatReply = r(pick("Sama-sama. Kalau ada yang kurang, bilang saja.", "Sama-sama, senang bisa membantu.", "Siap, sama-sama."), if (f.open.isEmpty()) emptyList() else listOf("Unit apa yang masih BD?"))

    /** "yakin?", "tahu dari mana?": dari mana jawaban tadi. */
    fun source(m: ChatMemory): ChatReply = r(
        "Jawaban saya diambil dari ${f.sure.size} laporan dan pesan grup yang tersimpan di HP ini, bukan perkiraan. Yang tidak tertulis di grup tidak saya ketahui" +
            (if (f.checks.isEmpty()) "." else ", dan ${f.checks.size} pesan yang masih meragukan belum ikut dihitung.") + (if (m.units.isEmpty()) "" else " Ketuk barisnya untuk melihat pesan aslinya."),
        (if (f.checks.isEmpty()) emptyList() else listOf("Ayo latihan")) + "Kamu bisa apa saja?"
    )

    fun praised(): ChatReply = r(pick("Terima kasih. Itu berkat koreksi Anda juga.", "Senang mendengarnya. Kalau ada yang salah baca, betulkan saja, nanti saya ingat.", "Terima kasih, saya masih terus belajar."), starters.take(1))

    fun okay(): ChatReply = r(pick("Siap. Ada lagi?", "Oke. Kalau mau lanjut, tanya saja.", "Baik. Saya tetap di sini."), if (m.intent == null) starters else emptyList())

    fun bye(): ChatReply {
        val open = f.open
        return r(
            pick("Selamat istirahat.", "Oke, sampai nanti.", "Siap, hati-hati di jalan.") + (if (open.isEmpty()) " Tidak ada unit yang tercatat masih BD." else " Yang masih BD untuk shift berikutnya: ${open.take(5).joinToString(", ") { it.unit }}${if (open.size > 5) ", dan ${open.size - 5} lagi" else ""}.") +
                " Laporan baru tetap saya baca."
        )
    }

    fun howAreYou(): ChatReply = r(pick("Baik, siap bekerja. ${state()} Anda sendiri bagaimana?", "Sehat. ${state()}", "Lagi menunggu laporan masuk. ${state()}"), starters)

    fun who(): ChatReply = r(
        if (f.brain) "Saya asisten di MessageVault. Tugas saya membaca pesan grup yang Anda pilih, memilah mana yang laporan, dan menjawab pertanyaan dari isinya. Untuk obrolan bebas dan menulis, saya memakai otak asisten: model bahasa yang dipasang di HP ini. " +
            "Semuanya berjalan di HP ini tanpa internet, jadi obrolan kita tidak keluar dari HP. Saya tidak sepintar Claude atau ChatGPT dan tetap bisa keliru untuk pengetahuan umum, tetapi soal laporan Anda saya hafal."
        else "Saya asisten di MessageVault. Tugas saya membaca pesan grup yang Anda pilih, memilah mana yang laporan, dan menjawab pertanyaan dari isinya. Saya berjalan di HP ini sendiri, tanpa layanan AI di internet, jadi obrolan kita dan arsip pesannya tidak keluar dari HP. " +
            "Karena itu saya juga bukan AI besar seperti Claude atau ChatGPT: soal laporan saya hafal, soal lain pengetahuan saya terbatas.",
        listOf("Kamu bisa apa saja?", "Seberapa pintar kamu sekarang?")
    )

    fun can(): ChatReply = ChatReply(
        "Tanya dengan kalimat biasa saja. Contohnya:",
        listOf(
            ChatLine("Unit", "\"DT 901 kenapa?\", lalu \"siapa mekaniknya?\" atau \"sudah berapa lama?\"", plate = false),
            ChatLine("Posisi dan HM", "\"DT 901 di mana?\", \"unit apa saja di workshop\", \"HM DT 901 berapa\"", plate = false),
            ChatLine("Shift", "\"rekap tadi malam\", \"berapa RFU hari ini\", \"bandingkan dengan kemarin\"", plate = false),
            ChatLine("Pola", "\"unit yang paling sering BD\", \"kerusakan yang paling sering\", \"rata-rata lama perbaikan\"", plate = false),
            ChatLine("Istilah", "\"apa itu midlife\", \"kalau low power cek apa dulu\", \"dari 19.20 sampai 04.15 berapa lama\"", plate = false),
            ChatLine("Betulkan", "\"DT 901 seharusnya DT 910\", \"ubah DT 907 jadi RFU\", \"jam mulai DT 910 harusnya 12.30\"", plate = false),
            ChatLine("Buatkan pesan", "\"balas pesan ini: ...\", \"buatkan pesan minta laporan dilengkapi\"", plate = false),
            ChatLine("Ajari", "\"bukan laporan: ...\", \"exka itu EX\", kalau saya tulis \"...\" jawab \"...\"", plate = false)
        ) + (if (!f.brain) emptyList() else listOf(
            ChatLine("Obrolan bebas", "\"cara minta naik gaji\", \"resep nasi goreng\", \"apa bedanya hidrolik dan pneumatik\"", plate = false),
            ChatLine("Menulis", "\"rapikan: ...\", \"terjemahkan ke bahasa Inggris: ...\", \"buatkan ucapan ulang tahun\"", plate = false)
        )) + if (f.components != null) listOf(ChatLine("Input", "\"komponen untuk rem blong\", \"siapa itu ...\"", plate = false)) else emptyList(),
        listOf("Unit apa yang masih BD?", "Kerusakan yang paling sering", "Ayo latihan"), memory = m
    )

    fun joke(rhyme: Boolean = false): ChatReply = (if (rhyme) PANTUN else JOKES).let { list ->
        r(list[Math.floorMod(m.turn + clock.dayOfYear + clock.minute, list.size)], listOf(if (rhyme) "Pantun lagi dong" else "Lagi dong", "Rekap shift ini"))
    }

    fun mood(text: ChatText): ChatReply {
        val left = left()
        val help = if (f.all.isEmpty()) "" else " Kalau mau, rekap shift ini saya siapkan supaya serah terimanya cepat."
        return when {
            text.has("capek", "cape", "lelah", "lemah", "lemas") -> r(pick("Wajar, kerjaan lapangan memang tidak ringan. Shift ini tinggal $left lagi.$help", "Istirahat sebentar kalau sempat, minum dulu. Tinggal $left lagi sampai ganti shift.$help"), listOf("Rekap shift ini", "Cerita lucu dong"))
            text.has("ngantuk", "kurang", "begadang", "tidur") -> r("Cuci muka dan jalan sebentar biasanya membantu. Kalau masih harus menyetir atau di dekat unit, lebih baik istirahat dulu. Shift ini tinggal $left lagi.", listOf("Rekap shift ini", "Cerita lucu dong"))
            text.has("lapar", "haus", "makan", "ngopi", "kopi") -> r(pick("Saya tidak makan, cukup dicas. Anda jangan sampai lupa makan ya.", "Makan dulu saja. Laporan yang masuk tetap saya kumpulkan dan HP akan mengabari."), listOf("Unit apa yang masih BD?"))
            text.has("banyak", "ramai", "sibuk", "berat", "padat", "numpuk", "kerja") -> r("Kita cicil. ${state()} Mau saya mulai dari yang belum disalin, atau yang paling lama BD?", listOf("Laporan yang belum disalin", "Unit yang paling lama BD"))
            text.has("bosan", "jenuh", "santai", "nganggur", "temani") -> r("Boleh, saya temani. Mau tebak-tebakan, latihan mengenali laporan, atau lihat unit yang paling sering rusak?", listOf("Cerita lucu dong", "Ayo latihan", "Unit yang paling sering BD"))
            text.has("sedih", "kesal", "stres", "stress", "galau", "bete", "marah", "ditegur", "dimarahi", "kangen", "rindu", "sakit", "pusing") ->
                r("Saya ikut prihatin. Pelan-pelan saja, tidak semuanya harus selesai sekarang. Kalau ada bagian kerjaan yang bisa saya ringankan, bilang saja, dan jangan ragu cerita ke teman atau orang rumah.", listOf("Rekap shift ini", "Cerita lucu dong"))
            text.has("semangat", "senang", "lega", "akhirnya", "bahagia", "libur", "pulang") -> r(pick("Mantap! ${state()}", "Ikut senang. Selamat ya."), if (f.open.isEmpty()) emptyList() else listOf("Unit apa yang masih BD?"))
            text.has("hujan", "panas", "dingin") -> r("Hati-hati, jalan bisa licin atau jarak pandang berkurang. Laporan yang masuk tetap saya baca.", listOf("Unit apa yang masih BD?"))
            else -> r(pick("Saya dengarkan. Mau cerita, atau langsung ke laporan?", "Oke. Saya temani dari sini."), starters)
        }
    }

    fun time(text: ChatText): ChatReply {
        val name = if (shift.second == BdShift.DAY) "Shift 1 (DAY)" else "Shift 2 (NIGHT)"
        val now = "%02d.%02d".format(clock.hour, clock.minute)
        val low = text.original.lowercase()
        val other = DAY_NAMES.entries.firstOrNull { (w, _) -> Regex("\\b$w\\b").containsMatchIn(low) }
        if (other != null && Regex("\\b(?:tanggal|tgl|hari apa)\\b").containsMatchIn(low)) return r("${other.key.replaceFirstChar { it.uppercase() }} ${com.messagevault.app.core.bd.BdReader.dateText(clock.toLocalDate().plusDays(other.value))}.")
        return r(
            if (text.has("mulai", "selesai", "ganti", "lama", "sisa", "kapan")) "$name selesai ${LocalTime.of(if (shift.second == BdShift.DAY) 19 else 7, 0).let { "%02d.00".format(it.hour) }}, tinggal ${left()} lagi. Shift 1 mulai 07.00 dan shift 2 mulai 19.00."
            else "Sekarang ${com.messagevault.app.core.bd.BdReader.dateText(clock.toLocalDate())}, jam $now. $name, tinggal ${left()} lagi.", listOf("Rekap shift ini")
        )
    }

    fun outside(): ChatReply = r(
        pick(
            "Itu di luar yang saya tahu. Saya tidak mencari di internet, jadi pengetahuan saya hanya laporan di HP ini, istilah alat berat, dan hitungan sederhana.",
            "Yang itu saya tidak tahu, dan saya tidak mau mengarang. Kalau soal unit, shift, mekanik, atau istilah bengkel, saya bisa."
        ), listOf("Kamu bisa apa saja?") + starters.take(1)
    ).copy(understood = false)

    fun distress(): ChatReply = r(
        "Saya ikut khawatir membaca itu. Tolong jangan sendirian sekarang: hubungi orang yang Anda percaya atau teman satu shift, dan ceritakan apa adanya. " +
            "Layanan krisis Kemenkes bisa ditelepon di 119 ekstensi 8, 24 jam dan gratis; untuk keadaan darurat telepon 119. Kalau Anda sedang di dekat unit atau di jalan, berhenti dulu di tempat aman."
    )

    /** Mengirim aplikasinya ke atasan atau teman, beserta yang sudah dipelajari. */
    fun sharing(): ChatReply = r(
        "Buka Lainnya, lalu Bagikan aplikasi. Jadinya satu berkas berisi aplikasi beserta semua yang sudah Anda ajarkan. Kirim lewat WhatsApp sebagai dokumen; penerimanya cukup memasang, tidak perlu mengajari dari awal. " +
            "Laporan, arsip pesan, dan PIN Anda tidak ikut, dan bekalnya bisa dikunci dengan kata sandi." +
            (if (f.brain) " Otak asistennya dikirim terpisah dari halaman yang sama, dalam beberapa berkas." else ""),
        listOf("Bagikan aplikasi")
    )

    /** Apakah pelajarannya hilang saat diperbarui, pindah HP, atau dibagikan. */
    fun kept(): ChatReply = r(
        "Tidak hilang saat aplikasinya diperbarui: pelajarannya ada di data aplikasi, dan versi baru dipasang di atasnya. Yang menghapusnya hanya uninstall atau Hapus data. " +
            "Untuk HP lain, pakai Bagikan aplikasi di menu Lainnya: aplikasinya dikirim beserta yang sudah saya pelajari, jadi di sana saya tidak mulai dari nol.",
        listOf("Bagikan aplikasi", "Seberapa pintar kamu sekarang?")
    )

    fun smart(question: ChatText): ChatReply {
        val s = f.self
        val learned = listOfNotNull(
            s.lessons.takeIf { it > 0 }?.let { "$it contoh pesan" }, s.fieldLessons.takeIf { it > 0 }?.let { "$it isian yang Anda betulkan" }, s.phrases.takeIf { it > 0 }?.let { "$it cara bertanya Anda" }, s.replies.takeIf { it > 0 }?.let { "$it balasan" }
        ).joinToString(", ")
        val text = if (s.percent == null) "Ketepatan saya belum bisa dihitung, karena belum ada laporan yang Anda periksa. Menyalin laporan berarti benar, menghapusnya berarti salah."
        else "Ketepatan saya ${s.percent}%, dihitung dari ${s.checked} laporan yang Anda periksa dalam 14 hari. Tingkatnya ${s.level.label}" + (s.next?.let { (l, need) -> ", dan untuk naik ke ${l.label} perlu $need" } ?: ", yang tertinggi") + "."
        val how = if (question.matches(Regex("berapa lama|sampai kapan|\\bkapan\\b"))) "Tidak ada masa belajar khusus, saya belajar sambil Anda bekerja. " else ""
        return r(
            how + text + (if (learned.isEmpty()) " Saya belum punya pelajaran dari Anda, jadi masih memakai bekal bawaan." else " Yang sudah saya pelajari dari Anda: $learned.") +
                " Satu koreksi langsung berlaku untuk pesan yang mirip: unit yang Anda ganti, jenisnya, maupun isian laporannya.",
            listOf("Ayo latihan", "Bagaimana cara mengajari kamu?")
        )
    }

    fun teachHow(): ChatReply = r(
        "Cukup dibetulkan sambil bekerja. Unit, jenis, atau isian yang Anda ganti di laporan langsung saya pelajari, begitu juga Hapus lalu Bukan laporan. Lewat obrolan juga bisa, misalnya \"DT 901 seharusnya DT 910\" atau \"bukan laporan: DT 911 perdana RNI\". " +
            "Balasan saya pun bisa diajari: kalau saya tulis \"oke gas\" jawab \"siap komandan\". Kalau punya waktu, ketik \"ayo latihan\" dan saya tanyakan pesan yang masih saya ragukan.",
        listOf("Ayo latihan", "Seberapa pintar kamu sekarang?")
    )

    private fun r(text: String, chips: List<String> = emptyList()) = ChatReply(text, chips = chips, memory = m)

    companion object {
        private val DAY_NAMES = linkedMapOf("besok lusa" to 2L, "besok" to 1L, "lusa" to 2L, "kemarin" to -1L, "kemaren" to -1L)
        val DISTRESS = Regex("bunuh diri|akhiri hidup|mengakhiri hidup|(?:mau|ingin|pengen|lebih baik) mati(?! lampu)|tidak (?:mau|ingin|sanggup) hidup|menyakiti diri|lukai diri|melukai diri")
        private val JOKES = listOf(
            "Kenapa ban paling sabar di antara semua komponen? Karena diinjak terus, tetap menggelinding.",
            "Apa bedanya kopi sama unit BD? Kopi ditunggu sampai dingin, unit BD ditunggu sampai part datang.",
            "Kenapa mekanik jarang kalah berdebat? Karena selalu punya kunci jawabannya, dari ukuran 8 sampai 32.",
            "Excavator curhat ke dump truck: \"Kamu enak, tiap hari jalan-jalan. Saya muter di tempat terus.\"",
            "Kenapa radiator tidak pernah marah? Karena tugasnya menenangkan yang panas.",
            "Ada unit yang tiap malam minta diservice. Setelah dicek, ternyata cuma kangen mekaniknya."
        )
        private val PANTUN = listOf(
            "Beli paku di toko besi,\npulangnya mampir membeli sarung.\nKalau laporan rapi dan terisi,\nBase Control kerja tanpa bingung.",
            "Naik truk membawa batu,\nlewat jalan penuh tikungan.\nKalau mengantuk berhenti dulu,\nnyawa lebih berharga dari muatan.",
            "Beli senter di pasar baru,\ndipakai malam di tepi jalan.\nLaporan masuk salinlah dulu,\nbaru pulang dengan senyuman.",
            "Pagi cerah minum jamu,\njamu dibeli di tepi kali.\nUnit RFU catat jamnya dulu,\nsupaya rekapnya rapi sekali."
        )
    }
}
