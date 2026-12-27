# Instalasi: membangun APK release & memasangnya di HP

Proyek ini adalah proyek Android Studio standar (Gradle Kotlin DSL). Ada tiga cara menghasilkan APK.
Pilih salah satu. **Cara A** paling mudah jika Anda punya PC/laptop.

| | Cara A: Android Studio | Cara B: Command line | Cara C: GitHub Actions |
|---|---|---|---|
| Butuh | PC + Android Studio | PC + JDK 17 + Android SDK | Akun GitHub + 1 secret (bisa dari HP) |
| Hasil | APK release bertanda tangan | APK release bertanda tangan | APK release bertanda tangan di halaman Releases |

## Kebutuhan umum

- **Android Studio Narwhal 3 Feature Drop (2025.1.3) atau lebih baru.** Versi terbaru (Otter, Panda, dst.) juga bisa.
  Proyek memakai Android Gradle Plugin 8.13.2, Gradle 8.14.3, dan Kotlin 2.2.20.
- **Koneksi internet saat build pertama.** Gradle mengunduh Gradle 8.14.3, library AndroidX, dan Android SDK Platform 36.
  Aplikasinya sendiri hanya memakai internet bila *Kirim ke Base Control* disambungkan.
- **HP Android 10 (API 29) atau lebih baru.**
- RAM PC 8 GB atau lebih disarankan. `gradle.properties` memberi Gradle maksimal 4 GB (`-Xmx4g`). Jika PC Anda
  hanya 8 GB dan terasa berat, turunkan ke `-Xmx3g`.

> Jika Android Studio menawarkan **"AGP Upgrade Assistant"** atau meminta upgrade ke AGP 9.x, pilih
> **"Don't ask again for this project"** atau *Remind me later*. Versi yang terpasang sudah diuji
> konsistensinya. Upgrade AGP 9 butuh Gradle 9 dan penyesuaian. Alasannya ada di `ARSITEKTUR.md` → *Target SDK*.

---

## Cara A: Android Studio (disarankan)

1. Ekstrak `MessageVault.zip`, lalu buka Android Studio → **File → Open** → pilih folder `MessageVault`
   (folder yang berisi `settings.gradle.kts`).
2. Tunggu **Gradle Sync** selesai (pertama kali bisa 5–15 menit).
   - Jika muncul *"SDK Platform 36 not installed"*, klik tautan **Install** pada pesan tersebut, atau buka
     **Tools → SDK Manager → SDK Platforms**, centang **Android 16 (API 36)**, lalu Apply.
   - Jika muncul error JDK, buka **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK**
     dan pilih **jbr-21** (JDK bawaan Android Studio).
3. (Disarankan) Jalankan unit test: buka panel **Terminal** di Android Studio, ketik
   `./gradlew testDebugUnitTest` (Windows: `gradlew.bat testDebugUnitTest`). Hasil yang diharapkan: `BUILD SUCCESSFUL`.
4. Buat APK release: **Build → Generate Signed App Bundle / APK…** → pilih **APK** → Next.
5. Pada *Key store path* klik **Create new…**:
   - Simpan file keystore, misalnya `messagevault-release.jks`, **di luar folder proyek**.
   - Isi password keystore, *Alias* (mis. `messagevault`), password key, *Validity* 25 tahun, dan minimal satu kolom nama.
   - **Simpan file .jks dan password-nya baik-baik.** Tanpa keystore yang sama, versi berikutnya tidak bisa dipasang
     sebagai update. Anda harus uninstall, dan arsip ikut terhapus kecuali sudah dibackup ke `.mvbak`.
6. Next → pilih build variant **release** → **Create**.
7. Setelah selesai, klik **locate** pada notifikasi Android Studio. File APK ada di `app/release/app-release.apk`.

Untuk mencoba langsung di HP lewat kabel USB (mode debug): aktifkan *Opsi pengembang → USB debugging* di HP,
sambungkan, lalu tekan **Run ▶**. Varian debug terpasang sebagai aplikasi terpisah (lihat bagian *Debug vs release*).

---

## Cara B: Command line

Butuh JDK 17 atau lebih baru dan Android SDK (variabel `ANDROID_HOME`, atau file `local.properties` berisi `sdk.dir=...`).

1. Buat keystore (sekali saja), misalnya di folder `signing/` dalam proyek. File `*.jks` diabaikan git:
   ```bash
   mkdir -p signing
   keytool -genkeypair -v -storetype PKCS12 -keystore signing/messagevault-release.jks \
     -alias messagevault -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Salin `keystore.properties.example` menjadi `keystore.properties` di root proyek, lalu isi:
   ```properties
   storeFile=signing/messagevault-release.jks
   storePassword=PASSWORD_KEYSTORE
   keyAlias=messagevault
   keyPassword=PASSWORD_KEYSTORE
   ```
   `storeFile` relatif terhadap folder root proyek (boleh juga path absolut). `keystore.properties` sudah masuk
   `.gitignore`, jangan di-commit. Tetap simpan salinan `.jks` + password di tempat lain (mis. flashdisk).
3. Bangun:
   ```bash
   ./gradlew testDebugUnitTest assembleRelease
   ```
   Hasil: `app/build/outputs/apk/release/app-release.apk`.
   Tanpa `keystore.properties`, Gradle tetap membuat `app-release-unsigned.apk`. File itu **tidak bisa dipasang**
   sebelum ditandatangani.
4. APK debug (untuk uji cepat): `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.

---

## Cara C: GitHub Actions (tanpa Android Studio, bisa dari HP)

APK dibangun oleh server GitHub, lalu otomatis ditaruh di halaman **Releases** repositori.
Dari sana file `.apk` bisa langsung diunduh dan dipasang di HP.

1. Masuk ke github.com → **+** (pojok kanan atas) → **New repository**.
   Nama: `MessageVault`, pilih **Private**, **jangan** centang *Add a README* → **Create repository**.
2. Buat **satu secret**: di repositori itu buka **Settings → Secrets and variables → Actions →
   New repository secret**.
   - *Name*: `MV_KEYSTORE_PASSWORD`
   - *Secret*: password buatan Anda sendiri, **minimal 8 karakter**. Catat di tempat aman.
   Jika menu *Settings* tidak terlihat di HP, aktifkan **Situs desktop** di menu Chrome.
3. Unggah kode proyek ke repositori. Jika Claude terhubung ke akun GitHub Anda, Claude bisa melakukannya.
   Jika tidak, unggah isi folder `MessageVault` lewat *Add file → Upload files*, termasuk `.github`, `gradlew`,
   dan `gradle/wrapper/gradle-wrapper.jar`.
4. Build berjalan **otomatis** setiap ada push ke branch `main`, kecuali jika yang berubah hanya dokumen (`*.md`, `docs/`).
   Bisa juga dipicu manual: tab **Actions → Build APK → Run workflow** (versi boleh diisi), atau dengan push tag `v*`.
5. Tunggu ±10–15 menit, lalu buka **Releases** di halaman repositori dan unduh `MessageVault-<versi>.apk` dari HP.

Yang terjadi di balik layar:
- **Build pertama** membuat keystore tanda tangan secara otomatis, terenkripsi dengan password dari secret, lalu
  menyimpannya sebagai lampiran **draft Release** bernama `signing-key`. Draft hanya terlihat oleh pemilik repo,
  juga jika repo dijadikan publik. **Jangan dipublikasikan dan jangan dihapus.** Password-nya **hanya** ada di
  GitHub Secrets.
- **Build berikutnya** memakai keystore yang sama, dan nomor versi (`versionCode`) naik otomatis. APK baru selalu
  bisa dipasang langsung di atas versi lama, dan arsip tetap utuh.
- Nomor versi diambil dari file `VERSION` (mis. `1.0.0`). Jika tag `v<versi>` belum ada, terbit Release resmi
  *MessageVault 1.0.0*. Jika versi itu sudah pernah dirilis, build berikutnya terbit sebagai Release uji
  (*prerelease*) `1.0.0-build.N`. Untuk rilis baru, naikkan angka di `VERSION` (mis. `1.0.1`).
- Unit test dijalankan dulu. Jika ada test gagal, APK tidak dibuat.
- Catatan rilis memuat sidik jari sertifikat SHA-256. Jika sidik jari ini berubah, berarti APK ditandatangani
  kunci lain.

| Masalah | Solusi |
|---|---|
| Release berisi `...-UJI-debug.apk` | Secret `MV_KEYSTORE_PASSWORD` belum dibuat. Buat secret itu, lalu **Run workflow** lagi. APK uji tidak bisa di-update ke APK release, jadi uninstall dulu (backup `.mvbak` bila perlu). |
| Build gagal: *password tidak cocok* | Isi secret dengan password yang dipakai saat build pertama. |
| Password terlanjur hilang | Hapus draft release `signing-key`, buat secret baru, lalu build ulang. Versi lama harus di-uninstall karena tanda tangannya berbeda. |
| Ingin memakai keystore sendiri | Tambahkan secret `MV_KEYSTORE_BASE64` (isi base64 file keystore), `MV_KEYSTORE_PASSWORD`, serta `MV_KEY_ALIAS` dan `MV_KEY_PASSWORD` bila berbeda. Membuat base64 di Windows (PowerShell): `[Convert]::ToBase64String([IO.File]::ReadAllBytes("kunci.jks")) \| Set-Content kunci.txt` |

> Build lokal (Android Studio) memakai `versionCode` 1. APK itu tidak bisa dipasang di atas APK dari GitHub
> yang nomornya lebih tinggi. Untuk pemakaian sehari-hari, pilih satu jalur saja.

---

## Memasang APK di HP

1. Pindahkan `app-release.apk` ke HP (kabel USB, Google Drive, Telegram, dsb.).
2. Ketuk file APK. Jika diminta, izinkan **"Instal aplikasi tidak dikenal"** untuk aplikasi pembuka file
   (mis. *File Manager* atau *Chrome*).
3. Jika **Google Play Protect** memperingatkan "aplikasi tidak dikenal", itu wajar untuk APK di luar Play Store.
   Pilih **Detail lainnya → Tetap instal**. Play Protect mungkin menawarkan pemindaian. Aplikasi ini memakai internet hanya
   untuk mengirim laporan ke alat Base Control, dan hanya bila Anda menyambungkannya.
   - **Diblokir total ("Tidak dapat menginstal", tanpa tombol Tetap instal)?** Di beberapa negara, termasuk Indonesia,
     Play Protect memblokir APK yang diunduh dari internet bila aplikasinya meminta izin sensitif seperti akses
     notifikasi atau Aksesibilitas. Pilihan resminya: pasang lewat **PC dengan `adb install`**, atau matikan sementara
     **Play Store → profil → Play Protect → ⚙ → Pindai aplikasi dengan Play Protect**, pasang, lalu **nyalakan lagi**.
   - **Samsung (One UI 6+)**: bila muncul pesan **Auto Blocker**, matikan sementara di **Pengaturan → Keamanan dan
     privasi → Auto Blocker**, pasang APK, lalu nyalakan lagi.
4. Buka **MessageVault** → **Siapkan, empat langkah** (izin, grup, setelan Semua, tes baca) → lanjutkan ke
   [IZIN_NOTIFICATION_ACCESS.md](IZIN_NOTIFICATION_ACCESS.md).

### Memasang otak asisten (sejak 3.2.0)

Aplikasinya sekitar 27 MB. Otaknya, yang membuat asisten bisa diajak mengobrol bebas dan menulis, dipasang terpisah dari beberapa berkas: *Lainnya → Otak asisten*. Langkahnya di
[OTAK_ASISTEN.md](OTAK_ASISTEN.md#memasangnya). Yang perlu disiapkan:

- **Wi-Fi** dan ruang kosong **dua kali ukuran otaknya** selama memasang (Otak penuh 4,2 GB, Otak ringan 1,6 GB). Sesudah terpasang, berkas unduhannya boleh dihapus.
- Unduhan yang terputus cukup diulang untuk bagian itu saja; aplikasinya menyebut nomor bagian yang rusak atau kurang.
- **Memperbarui dari 3.0 atau 3.1:** otak yang ditanam di versi itu ikut terhapus saat diperbarui, karena tempatnya di dalam aplikasinya. Bila berkas APK 3.0 atau 3.1 masih tersimpan, pilih berkas itu di *Pasang dari
  berkas*: Otak ringan diambil dari sana tanpa mengunduh lagi. Laporan, pelajaran, dan pengaturan tidak berubah.

### Memperbarui ke versi baru

- Naikkan `versionCode` (dan `versionName`) di `app/build.gradle.kts`, lalu bangun dengan **keystore yang sama**.
- Pasang APK baru di atas yang lama. Arsip, pengaturan, dan izin tetap ada.
- Sebelum update, sebaiknya buat cadangan: **Lainnya → Cadangan arsip → Ekspor**.

### Debug vs release

| | Release | Debug |
|---|---|---|
| Package | `com.messagevault.app` | `com.messagevault.app.debug` |
| Nama di HP | MessageVault | MessageVault |
| Data & izin | terpisah | terpisah |

Keduanya bisa terpasang bersamaan, tetapi **masing-masing memerlukan izin Notification Access sendiri**
dan menyimpan arsip sendiri. Untuk pemakaian sehari-hari gunakan **release**.

---

## Masalah umum

| Gejala | Solusi |
|---|---|
| *"App not installed" / "Paket bertentangan"* | Sudah ada versi dengan tanda tangan berbeda. Buat backup `.mvbak` dulu, uninstall versi lama, pasang yang baru, lalu restore backup. |
| *"There was a problem parsing the package"* | File APK rusak/terpotong saat dipindah, atau HP di bawah Android 10. |
| Gradle sync: *"Could not resolve ..."* | Periksa koneksi internet/proxy, lalu **File → Sync Project with Gradle Files**. |
| Gradle sync: *"Unsupported class file major version"* | Gradle JDK terlalu baru/lama. Pilih **jbr-21** (lihat Cara A langkah 2). |
| Build: *"Failed to find target with hash string 'android-36'"* | Pasang **Android 16 (API 36)** lewat SDK Manager. |
| Tombol izin Notification Access abu-abu | Lihat *Setelan terbatas* di [IZIN_NOTIFICATION_ACCESS.md](IZIN_NOTIFICATION_ACCESS.md). |
| Sakelar *MessageVault – Pembaca Status* di Aksesibilitas abu-abu | Sama: **Info aplikasi → ⋮ → Izinkan setelan terbatas**, lalu aktifkan lagi. Detail: [STORY_ANALYTICS_DAN_MEDIA.md](STORY_ANALYTICS_DAN_MEDIA.md). |
| Pemilih folder tidak langsung terbuka di folder media WhatsApp | Buka menu ☰ di pemilih folder → pilih penyimpanan internal (nama HP) → **Android → media → com.whatsapp → WhatsApp → Media** → *Gunakan folder ini*. |
| Lupa PIN aplikasi | Di layar kunci pilih **Lupa PIN → ketik RESET**. Arsip dihapus permanen, karena PIN tidak bisa dipulihkan tanpa melemahkan keamanan. Restore dari backup `.mvbak` setelahnya. |
