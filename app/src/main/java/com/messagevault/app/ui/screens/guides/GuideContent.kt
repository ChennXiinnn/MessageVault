package com.messagevault.app.ui.screens.guides

/**
 * Panduan memakai fitur RESMI WhatsApp & Android. Nama menu bisa sedikit berbeda
 * tergantung versi WhatsApp, bahasa, dan merek HP.
 */
enum class GuideActionKind {
    OPEN_WHATSAPP,
    OPEN_WHATSAPP_BUSINESS,
    OPEN_IMPORT,
    OPEN_NOTIFICATION_SETTINGS,
    OPEN_APP_DETAILS,
    OPEN_BATTERY,
    OPEN_MV_BACKUP,
    OPEN_DIAGNOSTICS,
    OPEN_WHATSAPP_NOTIFICATIONS,
    OPEN_INTAKE
}

data class GuideAction(val label: String, val kind: GuideActionKind)

data class Guide(
    val id: String,
    val title: String,
    val summary: String,
    val intro: String,
    val steps: List<String>,
    val notes: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val actions: List<GuideAction> = emptyList()
)

object Guides {
    private const val MENU_NOTE = "Nama menu bisa sedikit berbeda tergantung versi WhatsApp dan bahasa yang dipakai."

    val archivedChats = Guide(
        id = "archived_chats",
        title = "Menemukan Chat yang Diarsipkan",
        summary = "Chat yang disembunyikan dari daftar utama tanpa dihapus",
        intro = "Chat yang diarsipkan di WhatsApp tidak tampil di daftar chat utama, tetapi tidak dihapus dan bisa dibuka kapan saja.",
        steps = listOf(
            "Buka WhatsApp, lalu buka tab Chat.",
            "Gulir ke paling atas daftar chat, lalu ketuk \"Diarsipkan\" (Archived).",
            "Untuk mengembalikan chat ke daftar utama: tekan lama chat → ketuk ikon \"Batal arsipkan\" (Unarchive).",
            "Untuk mengarsipkan riwayatnya ke MessageVault: buka chat → ⋮ → Lainnya → Ekspor chat → bagikan ke MessageVault."
        ),
        notes = listOf(
            "Jika \"Tetap arsipkan chat\" (Keep chats archived) aktif di WhatsApp › Setelan › Chat, chat yang diarsipkan " +
                "tetap di arsip saat ada pesan baru dan umumnya tidak memunculkan notifikasi. Tanpa notifikasi, MessageVault " +
                "tidak bisa menangkap pesannya secara otomatis — gunakan Ekspor chat.",
            MENU_NOTE
        ),
        actions = listOf(
            GuideAction("Buka WhatsApp", GuideActionKind.OPEN_WHATSAPP),
            GuideAction("Impor hasil Export Chat", GuideActionKind.OPEN_IMPORT)
        )
    )

    val lockedChats = Guide(
        id = "locked_chats",
        title = "Membuka Chat Terkunci",
        summary = "Folder \"Chat terkunci\" yang dilindungi autentikasi",
        intro = "Fitur Kunci Chat (Chat Lock) memindahkan chat ke folder \"Chat terkunci\" yang hanya bisa dibuka dengan " +
            "autentikasi perangkat (sidik jari, wajah, PIN/pola HP) atau kode rahasia pilihan Anda.",
        steps = listOf(
            "Di tab Chat WhatsApp, tarik daftar chat ke bawah sampai folder \"Chat terkunci\" (Locked chats) terlihat, lalu ketuk.",
            "Verifikasi dengan sidik jari, wajah, atau PIN/pola HP Anda.",
            "Jika folder disembunyikan dengan kode rahasia, ketik kode rahasia di kolom pencarian WhatsApp.",
            "Mengunci chat: tekan lama chat → ⋮ → Kunci chat. Membuka kunci: buka info chat → Kunci chat → matikan."
        ),
        notes = listOf(
            "Notifikasi dari chat terkunci tidak menampilkan nama pengirim maupun isi pesan. MessageVault hanya bisa mencatat " +
                "bahwa ada pesan masuk dengan label \"isi tidak tersedia\".",
            "MessageVault TIDAK membuka, membaca, atau membobol chat terkunci. Untuk mengarsipkan isinya, buka chat dengan " +
                "autentikasi Anda sendiri lalu gunakan Ekspor chat.",
            "Media dari chat terkunci tidak bisa disimpan selama kunci chat masih aktif.",
            MENU_NOTE
        ),
        actions = listOf(
            GuideAction("Buka WhatsApp", GuideActionKind.OPEN_WHATSAPP),
            GuideAction("Impor hasil Export Chat", GuideActionKind.OPEN_IMPORT)
        )
    )

    val secretCode = Guide(
        id = "secret_code",
        title = "Menggunakan Kode Rahasia",
        summary = "Menyembunyikan folder chat terkunci dari daftar chat",
        intro = "Kode rahasia menyembunyikan folder Chat terkunci dari daftar chat. Kode ini berbeda dari kunci layar HP dan " +
            "boleh berisi huruf, angka, simbol, maupun emoji.",
        steps = listOf(
            "Buka folder Chat terkunci (lihat panduan \"Membuka Chat Terkunci\").",
            "Ketuk ⋮ → Setelan kunci chat (Chat lock settings) → Kode rahasia (Secret code).",
            "Buat dan konfirmasi kode rahasia.",
            "Aktifkan \"Sembunyikan chat terkunci\" (Hide locked chats) jika ingin foldernya tidak terlihat.",
            "Untuk membuka kembali: ketik kode rahasia di kolom pencarian WhatsApp."
        ),
        notes = listOf(
            "Simpan kode rahasia dengan baik. MessageVault tidak bisa membantu memulihkan kode yang lupa — ikuti petunjuk " +
                "di Pusat Bantuan WhatsApp.",
            MENU_NOTE
        ),
        actions = listOf(GuideAction("Buka WhatsApp", GuideActionKind.OPEN_WHATSAPP))
    )

    val chatAuth = Guide(
        id = "chat_auth",
        title = "Autentikasi Chat (PIN / Biometrik)",
        summary = "Sidik jari, wajah, atau PIN HP untuk chat terkunci",
        intro = "WhatsApp memakai kunci layar HP Anda (sidik jari, wajah, pola, PIN, atau kata sandi) untuk membuka chat terkunci.",
        steps = listOf(
            "Pastikan kunci layar HP aktif: Pengaturan Android → Keamanan → Kunci layar.",
            "Daftarkan sidik jari atau wajah di Pengaturan Android jika ingin membuka dengan biometrik.",
            "Saat membuka folder Chat terkunci, WhatsApp akan meminta verifikasi tersebut.",
            "Opsional: kunci seluruh WhatsApp lewat WhatsApp › Setelan › Privasi › Kunci aplikasi (App lock / Fingerprint lock)."
        ),
        notes = listOf(
            "Jika WhatsApp dipulihkan dari backup di HP baru, chat terkunci tetap terkunci; atur autentikasi perangkat terlebih dahulu.",
            "Kunci aplikasi MessageVault (PIN/sidik jari) terpisah dari WhatsApp dan hanya melindungi arsip MessageVault.",
            MENU_NOTE
        )
    )

    val exportChat = Guide(
        id = "export_chat",
        title = "Ekspor Chat lalu Impor ke MessageVault",
        summary = "Cara resmi menyalin riwayat chat, termasuk pesan Anda sendiri",
        intro = "Ekspor chat adalah cara resmi WhatsApp untuk menyalin riwayat sebuah chat — termasuk pesan yang Anda kirim — " +
            "ke file teks.",
        steps = listOf(
            "Buka chat yang ingin disalin (termasuk chat diarsipkan, atau chat terkunci yang sudah Anda buka sendiri).",
            "Ketuk ⋮ (Lainnya) → Lainnya → Ekspor chat.",
            "Pilih \"Tanpa media\" (disarankan) atau \"Sertakan media\".",
            "Di menu Bagikan, pilih MessageVault. Atau simpan file, lalu buka MessageVault › Impor Export Chat.",
            "Periksa pratinjau, pilih nama Anda di chat tersebut, lalu ketuk Impor."
        ),
        notes = listOf(
            "File ekspor .txt TIDAK terenkripsi. Setelah berhasil diimpor, hapus file itu dari folder Unduhan/Download.",
            "WhatsApp membatasi jumlah pesan yang bisa diekspor (lebih sedikit jika menyertakan media).",
            "Pesan yang sudah dihapus sebelum diekspor tidak ada di file.",
            MENU_NOTE
        ),
        actions = listOf(
            GuideAction("Buka WhatsApp", GuideActionKind.OPEN_WHATSAPP),
            GuideAction("Impor sekarang", GuideActionKind.OPEN_IMPORT)
        )
    )

    val waBackup = Guide(
        id = "wa_backup",
        title = "Memeriksa Backup WhatsApp",
        summary = "Tanggal backup terakhir, akun Google, dan enkripsi",
        intro = "WhatsApp di Android mencadangkan chat ke Akun Google dan menyimpan salinan lokal di HP.",
        steps = listOf(
            "Buka WhatsApp → ⋮ → Setelan → Chat → Cadangan chat (Chat backup).",
            "Lihat \"Cadangan terakhir\": tanggal, jam, dan ukuran cadangan.",
            "Periksa \"Akun Google\": pastikan akun inilah yang akan Anda pakai saat memulihkan.",
            "Periksa \"Cadangan terenkripsi end-to-end\". Jika aktif, pemulihan membutuhkan password, kunci enkripsi 64 digit, " +
                "atau passkey yang Anda buat.",
            "Ketuk \"Cadangkan\" untuk membuat cadangan terbaru sebelum ganti HP atau memasang ulang WhatsApp.",
            "Atur frekuensi cadangan otomatis dan pilih apakah video ikut dicadangkan."
        ),
        notes = listOf(
            "Cadangan di Akun Google memakai kuota penyimpanan akun tersebut.",
            "MessageVault tidak bisa membaca atau mendekripsi cadangan WhatsApp. Untuk arsip MessageVault, gunakan Backup & Restore MessageVault.",
            MENU_NOTE
        ),
        warnings = listOf(
            "Mematikan cadangan terenkripsi atau membuat passkey baru TIDAK membuka cadangan terenkripsi yang lama — " +
                "Anda tetap butuh password/kunci aslinya."
        ),
        actions = listOf(
            GuideAction("Buka WhatsApp", GuideActionKind.OPEN_WHATSAPP),
            GuideAction("Backup arsip MessageVault", GuideActionKind.OPEN_MV_BACKUP)
        )
    )

    val waRestore = Guide(
        id = "wa_restore",
        title = "Memulihkan Backup WhatsApp (Resmi)",
        summary = "Restore hanya lewat WhatsApp saat pendaftaran ulang",
        intro = "Riwayat chat WhatsApp hanya bisa dipulihkan oleh WhatsApp sendiri, saat aplikasi didaftarkan ulang " +
            "(setelah dipasang ulang atau di HP baru).",
        warnings = listOf(
            "Memulihkan cadangan lama MENGGANTI riwayat chat di HP dengan isi cadangan. Pesan yang diterima setelah tanggal " +
                "cadangan — dan belum ikut dicadangkan — akan HILANG dari WhatsApp.",
            "Sebelum restore: buat cadangan terbaru, ekspor chat penting, dan backup arsip MessageVault."
        ),
        steps = listOf(
            "Pastikan Anda memakai nomor telepon dan Akun Google yang sama dengan cadangan (lihat \"Memeriksa Backup WhatsApp\").",
            "Hapus instalan lalu pasang ulang WhatsApp dari Play Store, atau pasang di HP baru.",
            "Buka WhatsApp dan verifikasi nomor Anda.",
            "Saat ditawari, ketuk Pulihkan (Restore). Jika cadangan terenkripsi, masukkan password, kunci 64 digit, atau passkey.",
            "Tunggu hingga selesai, lalu ketuk Berikutnya. Media dipulihkan setelah chat."
        ),
        notes = listOf(
            "Pesan yang sudah ditarik pengirim sebelum dicadangkan tidak akan kembali lewat restore.",
            "Arsip MessageVault tidak terpengaruh oleh restore WhatsApp (selama MessageVault tidak dihapus).",
            "MessageVault tidak menyediakan tombol \"Pulihkan ke WhatsApp\" karena tidak ada cara resmi bagi aplikasi lain " +
                "untuk memasukkan pesan ke riwayat chat WhatsApp.",
            MENU_NOTE
        ),
        actions = listOf(GuideAction("Backup arsip MessageVault dulu", GuideActionKind.OPEN_MV_BACKUP))
    )

    val notificationAccess = Guide(
        id = "notification_access",
        title = "Memberi Izin Notification Access",
        summary = "Izin wajib untuk pengarsipan otomatis",
        intro = "Notification Access hanya bisa diberikan oleh pemilik HP melalui Pengaturan Android. MessageVault tidak bisa " +
            "mengaktifkannya sendiri.",
        steps = listOf(
            "Ketuk \"Buka pengaturan akses notifikasi\" di bawah.",
            "Pilih MessageVault, aktifkan, lalu konfirmasi peringatan Android (Izinkan).",
            "Kembali ke MessageVault. Status pembaca di Beranda berubah menjadi hijau.",
            "Jika tidak menemukan halamannya, cari \"akses notifikasi\" di kolom pencarian Pengaturan Android."
        ),
        warnings = listOf(
            "Android 13 ke atas: karena MessageVault dipasang dari file APK (bukan Play Store), tombol izin bisa terkunci dengan " +
                "pesan \"Setelan terbatas\". Buka Info aplikasi MessageVault → ketuk ⋮ di kanan atas → \"Izinkan setelan " +
                "terbatas\" → verifikasi, lalu ulangi langkah di atas. Menu ⋮ tersebut biasanya baru muncul setelah Anda " +
                "mencoba mengaktifkan izin satu kali."
        ),
        notes = listOf(
            "Secara teknis Android mengirim semua notifikasi ke aplikasi yang diberi izin ini. MessageVault langsung " +
                "mengabaikan notifikasi selain WhatsApp dan WhatsApp Business tanpa membaca atau menyimpannya.",
            "Izin bisa dicabut kapan saja dari halaman yang sama."
        ),
        actions = listOf(
            GuideAction("Buka pengaturan akses notifikasi", GuideActionKind.OPEN_NOTIFICATION_SETTINGS),
            GuideAction("Buka Info aplikasi (setelan terbatas)", GuideActionKind.OPEN_APP_DETAILS)
        )
    )

    val battery = Guide(
        id = "battery",
        title = "Agar Pengarsipan Tidak Dihentikan",
        summary = "Pengaturan baterai & mulai otomatis",
        intro = "Selama izin aktif, Android otomatis menyambungkan layanan pengarsipan, termasuk setelah HP restart. Namun " +
            "beberapa merek HP mematikan aplikasi latar belakang secara agresif.",
        steps = listOf(
            "Buka Info aplikasi MessageVault → Baterai → pilih \"Tidak dibatasi\" (Unrestricted). Nama menu berbeda tiap merek.",
            "Aktifkan \"Mulai otomatis\" (Autostart) bila ada — umum di Xiaomi/Redmi/POCO, OPPO, realme, vivo, Infinix, dan Tecno.",
            "Di layar Aplikasi terbaru, kunci MessageVault (ikon gembok) jika HP Anda mendukung.",
            "Jangan menutup paksa (Force stop) MessageVault — tindakan itu memutus layanan sampai aplikasi dibuka lagi.",
            "Uji hasilnya: Diagnostik → \"Uji pesan masuk saat layar mati\"."
        ),
        notes = listOf(
            "MessageVault tidak memakai layanan latar depan (foreground service) dan tidak membangunkan HP terus-menerus. " +
                "Pemeriksaan kesehatan ringan hanya berjalan ±6 jam sekali.",
            "Panduan khusus per merek HP tersedia di situs dontkillmyapp.com."
        ),
        actions = listOf(
            GuideAction("Pengaturan optimasi baterai", GuideActionKind.OPEN_BATTERY),
            GuideAction("Buka Info aplikasi", GuideActionKind.OPEN_APP_DETAILS),
            GuideAction("Buka Diagnostik", GuideActionKind.OPEN_DIAGNOSTICS)
        )
    )

    val silentGroup = Guide(
        id = "silent_group",
        title = "Kalau grup tidak mengirim notifikasi",
        summary = "Laporan hanya bisa dibaca dari notifikasinya",
        intro = "Aplikasi ini membaca notifikasi yang masuk ke HP. Bila WhatsApp tidak mengirim notifikasi untuk sebuah grup, pesannya tidak sampai ke sini.",
        steps = listOf(
            "Buka grupnya di WhatsApp, ketuk nama grup di atas, lalu Notifikasi. Pilih Semua, bukan Sorotan. Sorotan hanya memberi notifikasi untuk sebutan, balasan, dan pesan dari kontak.",
            "Di halaman yang sama, pastikan grupnya tidak dibisukan.",
            "Bila tidak ingin berbunyi: pilih nada Hening atau Tidak ada, bukan Bisukan. Notifikasinya tetap masuk tanpa suara.",
            "Pastikan grupnya tidak ada di daftar Diarsipkan. Chat yang diarsipkan umumnya tidak mengirim notifikasi.",
            "Buka Notifikasi WhatsApp lewat tombol di bawah, lalu pastikan izinnya menyala dan kategori pesan grup tidak dimatikan.",
            "Jangan biarkan chat grupnya terbuka di layar HP. Selama terbuka, WhatsApp tidak mengirim notifikasi untuk grup itu.",
            "Bila grupnya sering dibaca di WhatsApp Web, buka webnya sesudah laporan masuk ke HP. Pesan yang sudah dibaca di web bisa tidak muncul lagi di HP."
        ),
        notes = listOf("Laporan yang terlanjur terlewat bisa diambil dari chatnya.", MENU_NOTE),
        actions = listOf(
            GuideAction("Buka notifikasi WhatsApp", GuideActionKind.OPEN_WHATSAPP_NOTIFICATIONS),
            GuideAction("Buka WhatsApp", GuideActionKind.OPEN_WHATSAPP),
            GuideAction("Ambil pesan lama dari chat", GuideActionKind.OPEN_INTAKE)
        )
    )

    val privateChatGuides = listOf(archivedChats, lockedChats, secretCode, chatAuth, exportChat)
    val all = privateChatGuides + listOf(waBackup, waRestore, notificationAccess, battery, silentGroup)

    fun byId(id: String): Guide? = all.firstOrNull { it.id == id }
}
