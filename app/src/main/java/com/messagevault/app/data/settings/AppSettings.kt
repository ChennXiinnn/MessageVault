package com.messagevault.app.data.settings

import com.messagevault.app.core.MonitoredApps

enum class ThemeMode(val label: String) {
    DARK("Gelap"),
    LIGHT("Terang"),
    SYSTEM("Ikuti sistem")
}

/** Pilihan kebijakan penyimpanan arsip (0 = simpan selamanya). */
val RETENTION_OPTIONS = listOf(0, 30, 90, 180, 365)
val AUTO_LOCK_OPTIONS = listOf(0, 30, 60, 300)
val BD_COPIED_RETENTION_OPTIONS = listOf(7, 14, 30, 90, 365)

/** "blong, ngadat , Overheat" → [blong, ngadat, overheat] (huruf kecil, tanpa duplikat). */
fun splitList(value: String): List<String> =
    value.split(',', ';', '\n').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()

data class AppSettings(
    val archivingEnabled: Boolean = true,
    val monitorWhatsApp: Boolean = true,
    val monitorWhatsAppBusiness: Boolean = true,
    val recordHiddenNotifications: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val pinIterations: Int = 0,
    val autoLockSeconds: Int = 60,
    val secureScreen: Boolean = true,
    val retentionDays: Int = 0,
    val keepDeletedOnRetention: Boolean = true,
    val onboardingDone: Boolean = false,
    val pinFailedAttempts: Int = 0,
    val pinLockoutUntil: Long = 0L,
    /** Story Analytics: rekam daftar penonton saat layar "Dilihat oleh" dibuka (butuh izin Aksesibilitas). */
    val statusRecordingEnabled: Boolean = true,
    /** Ambil foto profil penonton dari layar (tangkapan sesaat, hanya area foto yang disimpan). */
    val statusAvatarCapture: Boolean = true,
    /** Media Manager: cocokkan file dengan notifikasi media berdasarkan waktu (hanya jika pasti). */
    val mediaSenderMatching: Boolean = true,
    /** Folder tujuan cadangan media (URI SAF); khusus perangkat ini, tidak ikut backup. */
    val mediaBackupTreeUri: String? = null,
    /** Penyaring BD: kata masalah tambahan dari pengguna (dipisah koma). Khusus perangkat ini. */
    val bdExtraProblemWords: String = "",
    /** Penyaring BD: awalan kode unit tambahan ("hjp") dan ejaan lain yang diajarkan pengguna ("exka=ex"), dipisah koma. */
    val bdExtraUnitPrefixes: String = "",
    /** Pengingat 06.30 & 18.30 berisi jumlah saja (tanpa isi pesan). Bawaan mati. */
    val bdRemindersEnabled: Boolean = false,
    /** Ringkasan Pantauan setengah jam sebelum ganti shift; hanya bila HP ini boleh membaca hasil dari website. */
    val shiftCheckEnabled: Boolean = true,
    /** Kabar begitu ada laporan baru, dengan tombol Salin di notifikasinya. */
    val bdAlertsEnabled: Boolean = true,
    /** Pengguna sudah menyetel grup laporannya ke "Semua" (bukan "Sorotan") di WhatsApp; tidak bisa diperiksa aplikasi ini. */
    val groupsSetToAll: Boolean = false,
    /** Laporan yang sudah disalin dihapus dari Kotak Laporan BD setelah N hari. */
    val bdCopiedRetentionDays: Int = 14,
    /** Semua grup disaring otomatis, termasuk grup baru (pilihan pengguna). Chat pribadi tidak pernah ikut. */
    val bdAllGroups: Boolean = false,
    /** Versi AI yang terakhir dipakai menilai laporan (lihat BdBrain.VERSION). */
    val bdEngineVersion: Int = 0,
    /** Asisten belajar sendiri tiap malam dari jawaban pengguna. */
    val assistantLearning: Boolean = true,
    /** Obrolan bebas dijawab otak asisten ([com.messagevault.app.otak.OtakClient]). */
    val otakEnabled: Boolean = true,
    /** Pesan lama yang sebenarnya disembunyikan Android sudah ditandai (sekali, sesudah pembaruan ke 2.0). */
    val hiddenRepairDone: Boolean = false,
    /** Petunjuk "4 langkah" di Beranda sudah ditutup pengguna. */
    val setupDone: Boolean = false,
    /** Ajakan menyambungkan ke website di Beranda sudah disembunyikan pengguna. */
    val sendHintHidden: Boolean = false
) {
    fun bdProblemWords(): List<String> = splitList(bdExtraProblemWords)
    fun bdUnitPrefixes(): List<String> = splitList(bdExtraUnitPrefixes)

    /** Ejaan jenis unit yang diajarkan pengguna: "exka=ex". */
    fun bdUnitSpellings(): List<String> = bdUnitPrefixes().filter { '=' in it }

    val pinConfigured: Boolean get() = !pinHash.isNullOrBlank() && !pinSalt.isNullOrBlank()

    /** Paket yang boleh diarsipkan. Simulasi selalu diizinkan agar Uji Mandiri bisa berjalan. */
    fun monitoredPackages(): Set<String> = buildSet {
        if (monitorWhatsApp) add(MonitoredApps.WHATSAPP)
        if (monitorWhatsAppBusiness) add(MonitoredApps.WHATSAPP_BUSINESS)
        add(MonitoredApps.SIMULATION)
    }
}
