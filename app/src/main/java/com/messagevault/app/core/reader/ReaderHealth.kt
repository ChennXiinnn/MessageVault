package com.messagevault.app.core.reader

/**
 * Keadaan "pembaca laporan" dalam bahasa sehari-hari: apakah pesan grup benar-benar sampai ke aplikasi ini, dan bila tidak,
 * apa penyebabnya serta satu tindakan yang memperbaikinya. Logika murni (diuji di JVM); faktanya dikumpulkan ReaderMonitor.
 *
 * Semua kesimpulan berasal dari hal yang tercatat di HP. Yang hanya dugaan ditulis sebagai dugaan ("biasanya karena …").
 */
enum class ReaderIssue {
    WHATSAPP_MISSING, PERMISSION, PAUSED, DISCONNECTED, NO_GROUP, HIDDEN, NOTIFY_ALL, NO_NOTIFICATION, GROUP_SILENT, BATTERY, ALERTS;

    /** Pembacanya tetap ditulis sedang bekerja; ini hanya saran di bawahnya. */
    val advice: Boolean get() = this == BATTERY || this == ALERTS
}

/** Tindakan satu ketukan untuk [ReaderIssue]. */
enum class ReaderFix(val label: String) {
    OPEN_PERMISSION("Buka izinnya"),
    RESUME("Nyalakan lagi"),
    RECONNECT("Sambungkan lagi"),
    CHOOSE_GROUPS("Pilih grup"),
    UNHIDE("Cara membukanya"),
    NOTIFY_ALL("Caranya"),
    CHECK("Periksa"),
    BATTERY("Izinkan jalan terus"),
    ALERTS("Izinkan")
}

data class ReaderFacts(
    val now: Long,
    val whatsAppInstalled: Boolean = true,
    val permission: Boolean = false,
    val archiving: Boolean = true,
    /** null = aplikasi baru saja dibuka, sambungannya belum bisa dipastikan. */
    val connected: Boolean? = null,
    val batteryUnrestricted: Boolean = true,
    /** Grup terpilih yang notifikasinya sudah pernah masuk. */
    val groupsSelected: Int = 0,
    /** Grup yang dipilih lewat namanya atau Ekspor chat dan belum pernah mengirim notifikasi. */
    val groupsWaiting: Int = 0,
    val groupsKnown: Int = 0,
    val allGroups: Boolean = false,
    /** Notifikasi WhatsApp terakhir dari chat mana pun (0 = belum pernah). */
    val lastNotificationAt: Long = 0,
    /** Sejak kapan pembaca terpasang; pesan sebelum itu memang tidak bisa dibaca. */
    val listeningSince: Long = 0,
    /** Pesan grup terpilih yang isinya terbaca, terakhir kali dan jumlahnya dalam 24 jam. */
    val lastReadAt: Long = 0,
    val read24h: Int = 0,
    /** Pesan yang isinya disembunyikan Android. */
    val lastHiddenAt: Long = 0,
    val hidden24h: Int = 0,
    /** Pesan grup terpilih yang terbaca sesudah pesan terakhir yang disembunyikan (dalam 24 jam). */
    val readSinceHidden: Int = 0,
    /** Hasil "Tes baca" terakhir: ada contoh laporan yang disembunyikan Android. */
    val testHidden: Boolean = false,
    /** Kapan "Tes baca" terakhir lolos semuanya (0 = belum pernah, atau yang terakhir tidak lolos). */
    val testPassedAt: Long = 0,
    /** Pengguna sudah menyetel grupnya ke "Semua" di WhatsApp. */
    val groupsSetToAll: Boolean = true,
    /** Kabar laporan baru menyala tetapi izin menampilkan notifikasi belum diberikan. */
    val alertsBlocked: Boolean = false
) {
    val anyGroup: Boolean get() = groupsSelected > 0 || groupsWaiting > 0 || allGroups
}

data class ReaderReport(
    val issue: ReaderIssue?,
    val title: String,
    val message: String,
    val fix: ReaderFix?,
    /** true = laporan tidak bisa masuk; false = masih masuk, tetapi ada yang sebaiknya dibereskan. */
    val blocking: Boolean
) {
    val ok: Boolean get() = issue == null
}

object ReaderHealth {
    private const val HOUR = 3_600_000L

    /** Tanpa notifikasi WhatsApp selama ini, pengguna diajak memeriksa. */
    const val QUIET_MS = 8 * HOUR
    const val GROUP_QUIET_MS = 8 * HOUR
    const val DAY_MS = 24 * HOUR

    /** Masalah paling mendesak, atau keadaan baik. */
    fun diagnose(f: ReaderFacts): ReaderReport = problems(f).firstOrNull() ?: healthy(f)

    /** Semua masalah, yang paling mendesak dulu. */
    fun problems(f: ReaderFacts): List<ReaderReport> = buildList {
        if (!f.whatsAppInstalled) {
            add(block(ReaderIssue.WHATSAPP_MISSING, "WhatsApp tidak ditemukan", "Pembaca hanya bekerja di HP yang ada WhatsApp-nya.", null))
        }
        if (!f.permission) {
            add(
                block(
                    ReaderIssue.PERMISSION, "Izin membaca notifikasi belum menyala",
                    "Tanpa izin ini tidak ada pesan yang bisa dibaca. Nyalakan sekali saja, lalu laporan masuk sendiri.", ReaderFix.OPEN_PERMISSION
                )
            )
        }
        if (f.permission && !f.archiving) {
            add(block(ReaderIssue.PAUSED, "Pembaca sedang dimatikan", "Pesan baru tidak dibaca sampai dinyalakan lagi.", ReaderFix.RESUME))
        }
        if (f.permission && f.archiving && f.connected == false) {
            add(
                block(
                    ReaderIssue.DISCONNECTED, "Pembaca terputus",
                    "Android menghentikan layanannya, biasanya karena penghemat baterai atau sesudah aplikasi diperbarui.", ReaderFix.RECONNECT
                )
            )
        }
        if (f.permission && !f.anyGroup) {
            add(
                block(
                    ReaderIssue.NO_GROUP, "Belum ada grup yang dibaca",
                    if (f.groupsKnown == 0) "Nyalakan \"Baca semua grup\", supaya setiap grup langsung dibaca begitu ada pesan baru."
                    else "${f.groupsKnown} grup sudah dikenali. Pilih grup laporannya, atau baca semua grup sekaligus.",
                    ReaderFix.CHOOSE_GROUPS
                )
            )
        }
        hiddenNow(f)?.let { add(it) }
        if (f.permission && f.archiving && f.anyGroup && !f.groupsSetToAll) {
            add(
                ReaderReport(
                    ReaderIssue.NOTIFY_ALL, "Setel grup laporannya ke Semua",
                    "Grup besar di WhatsApp bisa disetel Sorotan: hanya sebutan, balasan, dan pesan dari kontak yang diberi notifikasi. Laporan orang lain tidak sampai ke sini.",
                    ReaderFix.NOTIFY_ALL, blocking = false
                )
            )
        }
        if (f.permission && f.archiving && f.connected != false) {
            val reference = maxOf(f.lastNotificationAt, f.listeningSince)
            val quiet = reference > 0 && f.now - reference > QUIET_MS
            if (quiet) {
                add(
                    ReaderReport(
                        ReaderIssue.NO_NOTIFICATION, "Tidak ada notifikasi WhatsApp",
                        "Sudah ${span(f.now - reference)} tidak ada notifikasi WhatsApp yang masuk. Biasanya karena chat dibisukan, notifikasi WhatsApp " +
                            "dimatikan, atau pesannya sudah dibaca lebih dulu di WhatsApp Web.",
                        ReaderFix.CHECK, blocking = false
                    )
                )
            } else {
                val group = maxOf(f.lastReadAt, f.lastHiddenAt)
                val since = maxOf(group, f.listeningSince)
                if ((f.groupsSelected > 0) && f.lastNotificationAt > 0 && since > 0 && f.now - since > GROUP_QUIET_MS) {
                    add(
                        ReaderReport(
                            ReaderIssue.GROUP_SILENT, "Grup laporan tidak mengirim notifikasi",
                            "Chat lain masuk, tetapi grup yang dipilih diam selama ${span(f.now - since)}. Biasanya karena grupnya dibisukan, diarsipkan, atau disetel Sorotan.",
                            ReaderFix.CHECK, blocking = false
                        )
                    )
                }
            }
        }
        if (f.permission && !f.batteryUnrestricted) {
            add(
                ReaderReport(
                    ReaderIssue.BATTERY, "Android bisa mematikan pembaca",
                    "Penghemat baterai masih mengatur aplikasi ini. Izinkan berjalan terus supaya laporan malam hari tidak terlewat.",
                    ReaderFix.BATTERY, blocking = false
                )
            )
        }
        if (f.permission && f.alertsBlocked) {
            add(
                ReaderReport(
                    ReaderIssue.ALERTS, "Kabar laporan baru belum diizinkan",
                    "Izinkan notifikasinya, supaya HP memberi tahu begitu ada laporan dan bisa langsung disalin dari sana.", ReaderFix.ALERTS, blocking = false
                )
            )
        }
    }

    private fun hiddenNow(f: ReaderFacts): ReaderReport? {
        val recent = f.hidden24h > 0 && f.now - f.lastHiddenAt <= DAY_MS
        if (!recent && !f.testHidden) return null
        if (!f.testHidden && (f.testPassedAt > f.lastHiddenAt || stopped(f))) return null
        return ReaderReport(
            ReaderIssue.HIDDEN,
            if (recent) "Android menyembunyikan ${f.hidden24h} pesan" else "Android menyembunyikan laporan berangka",
            "Laporan yang memuat HM atau angka panjang dikira kode rahasia, jadi isinya tidak diberikan ke aplikasi ini. Matikan satu setelan di HP, lalu laporan berikutnya terbaca.",
            ReaderFix.UNHIDE, blocking = f.read24h == 0
        )
    }

    /**
     * Penyembunyiannya sudah berhenti: sejak yang terakhir, pesan yang terbaca sudah lima kali jarak biasanya. Sekadar ada pesan yang terbaca
     * sesudahnya bukan bukti, karena di grup ramai obrolan biasa tetap masuk sementara laporan berangka terus tertutup.
     */
    private fun stopped(f: ReaderFacts): Boolean {
        val before = f.read24h - f.readSinceHidden + f.hidden24h
        return f.readSinceHidden >= 20 && f.readSinceHidden.toLong() * f.hidden24h >= 5L * before
    }

    /** Keadaan baik: sedang membaca grup apa, dan kapan pesan terakhirnya. */
    fun healthy(f: ReaderFacts): ReaderReport {
        val scope = if (f.allGroups) "semua grup" else "${if (f.groupsSelected > 0) f.groupsSelected else f.groupsWaiting} grup"
        return ReaderReport(
            null,
            "Membaca otomatis",
            when {
                f.connected == null -> "Menyambungkan ke $scope…"
                f.lastReadAt <= 0 -> "Siap membaca $scope begitu ada pesan baru. WhatsApp tidak perlu dibuka."
                else -> "Membaca $scope. Pesan terakhir ${ago(f.now - f.lastReadAt)}."
            },
            null, blocking = false
        )
    }

    private fun block(issue: ReaderIssue, title: String, message: String, fix: ReaderFix?) = ReaderReport(issue, title, message, fix, blocking = true)

    /** "3 jam", "2 hari". */
    fun span(ms: Long): String {
        val minutes = (ms / 60_000L).coerceAtLeast(0)
        return when {
            minutes < 60 -> "$minutes menit"
            minutes < 48 * 60 -> "${minutes / 60} jam"
            else -> "${minutes / (24 * 60)} hari"
        }
    }

    fun ago(ms: Long): String = if (ms < 60_000L) "baru saja" else span(ms) + " lalu"
}
