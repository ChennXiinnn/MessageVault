# Aturan R8 untuk MessageVault.
# Library (Room, WorkManager, Compose, DataStore) membawa consumer rules sendiri.
# Komponen yang didaftarkan di AndroidManifest (Activity, NotificationListenerService)
# otomatis dipertahankan oleh R8.

# Simpan nomor baris agar laporan error tetap bisa dibaca.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Nama konstanta enum (MessageType, SourceType, DeletedStatus, ...) disimpan sebagai teks
# di database, dipakai di literal SQL ('REVOKED_DETECTED', 'MANUAL', ...) dan di file backup.
# Pertahankan apa adanya agar optimasi R8 (mis. enum unboxing) tidak mengubah perilakunya.
-keep enum com.messagevault.app.** { *; }

# Hapus log debug/verbose di build release (tidak ada isi pesan yang pernah dilog,
# tetapi ini lapisan pengaman tambahan).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
