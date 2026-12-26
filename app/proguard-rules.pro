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

# Dipanggil dari C++ (app/src/main/cpp/otak.cpp) lewat namanya.
-keep class com.messagevault.app.otak.OtakNative { native <methods>; }
-keep interface com.messagevault.app.otak.OtakNative$Sink { *; }
-keepclassmembers class * implements com.messagevault.app.otak.OtakNative$Sink { boolean text(byte[]); }

# Hapus log debug/verbose di build release (tidak ada isi pesan yang pernah dilog,
# tetapi ini lapisan pengaman tambahan).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
