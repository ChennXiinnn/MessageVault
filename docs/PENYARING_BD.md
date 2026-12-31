# Penyaring laporan BD (halaman Pesan grup di Cek laporan)

Laporan breakdown, continue, RFU, service, dan greasing dari grup WhatsApp yang Anda pilih dikumpulkan dan **dipisah
otomatis menurut jenisnya**, lalu disalin sekaligus ke alat Base Control. Info ritase, hauling, keselamatan,
pertanyaan, dan obrolan disisihkan, walaupun menyebut kode unit. Dasarnya dokumen *Panduan Integrasi Aplikasi Base
Control (Laporan BD)*, Tahap 1 (bagian 9 dan 12).

Sejak 1.3.0 penyaringan memakai **AI kecil yang berjalan di HP**, digabung dengan aturan panduan. Tidak ada layanan AI
di internet: isi pesan hanya dinilai di HP. Laporannya bisa disalin, atau sejak 2.3.0 dikirim langsung ke alat Base Control bila Anda menyambungkannya
([KIRIM_BASE_CONTROL.md](KIRIM_BASE_CONTROL.md)). Sejak 2.0.0 isi laporannya juga dibaca ke dalam isian, dan sejak 2.4.0 asistennya
belajar saat itu juga dari yang Anda betulkan: lihat [ASISTEN.md](ASISTEN.md).

> Google Spreadsheet Base Control tetap data resmi. MessageVault tidak mengisi Major Component, Sub Component,
> Reason, atau CODE, dan tidak menulis ke spreadsheet. Ia hanya menyiapkan laporannya untuk alat Base Control.

## Cara memakai

1. **Beranda → Siapkan pembaca, empat langkah**: izin membaca notifikasi, pilih grup laporannya (atau **Baca semua grup**), setel notifikasi grupnya di
   WhatsApp ke **Semua**, lalu **Tes baca**. Pesan 24 jam terakhir dari grup itu langsung ikut dipilah; bila riwayat chatnya sudah pernah diimpor, 48 jam terakhir.
2. Laporan masuk sendiri **saat itu juga**, tanpa Ekspor chat. **WhatsApp, grupnya, maupun MessageVault tidak perlu dibuka**, dan layar HP boleh mati. HP mengabari
   tiap laporan baru (lihat di bawah). Beranda menunjukkan jam shift, jumlah tiap jenis, dan unit yang belum RFU; halaman **Cek laporan** menyaringnya: Semua · BD · Continue · RFU · Service · Greasing · Running · Perlu cek · Disaring.
3. Ketuk satu laporan untuk membuka **lembarnya**: tanggal, shift, unit, HM, mulai, selesai, lokasi, problem, tindakan, status, mekanik, pesan aslinya, dan cerita
   unitnya. Isian yang salah diketuk untuk dibetulkan.
4. Di akhir shift: **Salin … laporan** → tempel di alat Base Control. Sesudahnya laporan pindah ke *Sudah disalin*. **Urungkan** membatalkannya.
5. Ada yang salah masuk? Ketuk ikon hapus di kartunya (lihat di bawah).

Sejak 3.6.0, bila HP tersambung ke website versi 31 Desember, menu Cek laporan terbuka di **keadaan semua unit** ([PANTAUAN.md](PANTAUAN.md)), dan halaman ini ada di tombol **Pesan grup** di atasnya. HP yang
tidak tersambung tetap membuka halaman ini langsung.

Bila HP tersambung ke website versi 30 Desember, halamannya dibagi menjadi **Belum beres · Menunggu · Sudah beres · Semua** (sejak 3.5.0): laporan yang barisnya sudah benar di Google Sheet pindah sendiri,
jadi tidak perlu diperiksa lagi. Selengkapnya di [PANTAUAN.md](PANTAUAN.md#pesan-grup-hanya-berisi-yang-belum-beres-sejak-350-pindah-ke-tombol-pesan-grup-di-360).

Yang benar-benar meragukan ditanyakan sebagai kartu **Ini laporan?** atau **Unitnya yang mana?**, di atas daftar Cek laporan dan di halaman Asisten.

### Baca langsung dan kabar laporan baru (sejak 2.1.0)

- **Semua, bukan Sorotan.** Notifikasi grup di WhatsApp punya dua pilihan. Dengan *Sorotan*, hanya sebutan, balasan, dan pesan dari kontak yang diberi
  notifikasi, dan grup besar bisa otomatis disetel begitu. Laporan orang lain lalu tidak pernah sampai ke HP sebagai notifikasi, jadi tidak ada aplikasi yang bisa
  membacanya. Setel sekali untuk tiap grup laporan: buka grupnya → ketuk namanya → **Notifikasi** → **Semua**, dan jangan dibisukan. Supaya chat grupnya
  tetap senyap, pilih nada *Hening* di halaman yang sama. Aplikasi ini tidak bisa melihat setelan itu, jadi Beranda mengingatkannya sampai Anda mengetuk *Sudah saya setel*.
- **Grup bisa dipilih sebelum ada notifikasinya**: Pembaca → *Grup lain, tulis namanya*. Grup yang pernah diambil lewat Ekspor chat dan notifikasi grup bernama sama
  dianggap satu grup, jadi pesan barunya langsung dibaca.
- **Kabar laporan baru.** Begitu ada laporan, HP berbunyi sekali dan menulis unit, status, dan problemnya, dengan tombol **Salin** (menyalin semua yang belum
  disalin) dan **Batalkan**. Obrolan dan info operasional tidak dikabarkan. Bila kunci aplikasi menyala, yang ditulis hanya jumlahnya, tanpa tombol Salin. Bunyi dan
  getarnya diatur di Cek laporan → ⋮ → *Pengaturan laporan*; di sana juga bisa dimatikan.
- **Tiap grup diperiksa**: halaman Pembaca menulis berapa pesan dari berapa orang yang sampai dalam 24 jam, dan berapa yang disembunyikan Android. Bila grup yang ramai hanya
  menunjukkan satu dua orang, setelannya mungkin masih Sorotan.
- **Salin ringkasan** (paling bawah di halaman Pembaca) menyalin keadaan pembaca berupa angka saja, tanpa isi pesan, nama orang, nama grup, atau unit, untuk dikirim ke orang yang
  membantu mencari sebabnya.

### Bila tidak ada laporan yang masuk

Beranda menulis penyebabnya, bukan hanya daftar kosong:

| Tulisan di Beranda | Artinya |
|---|---|
| Siapkan pembaca, empat langkah / Izin membaca notifikasi belum menyala | Tanpa izin ini tidak ada pesan yang sampai |
| Belum ada grup yang dibaca | Pilih grupnya, atau nyalakan *Baca semua grup* |
| **Android menyembunyikan … pesan** | Sejak Android 15, notifikasi yang dikira berisi kode OTP isinya ditutupi. Laporan ber-HM atau berangka panjang sering kena. *Cara membukanya* menunjukkan satu setelan HP yang perlu dimatikan |
| **Setel grup laporannya ke Semua** | Belum ditandai sudah disetel. Dengan *Sorotan*, laporan dari orang yang bukan kontak tidak diberi notifikasi |
| Pembaca terputus | Android menghentikan layanannya; ketuk *Sambungkan lagi* |
| Tidak ada notifikasi WhatsApp / Grup laporan tidak mengirim notifikasi | Biasanya dibisukan, diarsipkan, disetel Sorotan, notifikasinya dimatikan, atau sudah dibaca lebih dulu di WhatsApp Web |

Pesan yang terlanjur dikirim sebelum pembacanya siap tidak punya notifikasi lagi. Ambil lewat **Ambil pesan lama** (di bawah).

## Bagaimana AI membedakan laporan

Kode unit saja tidak pernah cukup. AI membaca maksud kalimatnya dan memilih satu dari sepuluh:

| Dianggap laporan | Bukan laporan (masuk *Disaring*) |
|---|---|
| kerusakan (BD) · masih dikerjakan (Continue) · selesai/siap (RFU) · masih running · service · greasing/inspeksi | info operasional (ritase, tujuan, muatan, antrian, cuaca) · keselamatan & disiplin (overspeed, coaching) · permintaan, jadwal, pertanyaan · obrolan |

Contoh yang kini disaring: "DT 911 perdana RNI", "Dt 965 RNI per jam sekarang", "Info muatan 920", "Tolong di coaching
DT 941 terkait overspeed…". Kata yang sama dibedakan dari konteksnya: *lepas timbangan* dan *baut roda lepas*, *selesai
muat* dan *selesai ganti ban*, *ready muat* dan *ready ganti kampas*, *ganti operator* dan *ganti ban*.

Keputusan akhirnya gabungan:

- **Yang tertulis jelas tidak pernah dibuang diam-diam.** Format aplikasi (6.4), formulir dengan isian Problem/Action/Status,
  dan pesan berkode unit dengan kata *BD*, *breakdown*, *RFU*, atau *rusak* tetap masuk; bila AI sangat tidak setuju, masuk
  *Perlu cek*. Perkecualian: pertanyaan seperti "Laporan BD DT 901 mana?".
- Pesan lain mengikuti AI: yakin laporan → masuk; ragu → *Perlu cek*; yakin bukan → *Disaring*.
- Yang hanya menyebut posisi atau HM ("DT 902 di workshop", "DT 905 HM 6097") tidak ditanyakan (sejak 2.2.0): disaring dengan alasan itu, dan dicatat di
  [Posisi dan HM unit](ASISTEN.md#posisi-dan-hm-unit-sejak-220). Kalau Anda mengajarkan bahwa pesan seperti itu laporan, pelajaran Anda yang dipakai.
- Formulir produksi (timesheet, ritase, pengisian solar, pelanggaran) bukan laporan, walaupun berlabel "Unit" dan "Jam".
- Satu pesan berisi beberapa unit dibaca per unit, juga bila ditulis dalam satu baris: unit yang hanya info tidak dihitung, dan pesannya tampil di tiap saringan yang cocok.

Setiap kartu menulis **alasannya**, mis. *unit DT-901 · kata masalah "blong" · AI: laporan kerusakan (BD), yakin 99% (kata
penentu: rem, blong)*. Aturan panduan (bagian 9.3) tetap dipakai untuk membaca format, unit, status, jam, dan tanggal shift.
**Asisten → Coba baca pesan** menilai teks apa pun yang Anda ketik, tanpa menyimpannya.

### Status yang dibaca AI

Bila kata statusnya tidak tertulis ("DT 901 sudah bisa jalan lagi, ganti hose rem"), AI membacanya dari maksud kalimat dan
kartunya diberi tanda, karena alat Base Control bisa membacanya sebagai BD. "Belum ready/RFU/selesai" dibaca CONTINUE.

### Unit yang salah ketik atau hanya ditulis nomornya (sejak 2.1.1)

| Tulisan di pesan | Yang terjadi |
|---|---|
| "Exa 950", "exka 950", "dumtruk 901", "DT.901", "dt no 901", "grader 12" | Langsung dibaca EX-950, DT-901, MG-12. Ejaan lain yang bunyinya mirip ikut dikenali |
| Hanya nomor ("904"), dan nomor itu milik beberapa jenis unit | Dipilih dari petunjuk di laporannya: ban berarti bukan excavator atau dozer, boom berarti bukan truk, HM dicocokkan dengan yang terakhir di daftar unit (juga bila titiknya lupa ditulis, 615001 = 6150.01), dan tempat yang biasa. Perlu berkas [pengetahuan Base Control](PENGETAHUAN.md) |
| Jenisnya tidak dikenal ("Merah 950"), petunjuknya kurang, atau bertentangan | **Ditanyakan dulu**: "Unitnya yang mana?", dengan satu tombol per kemungkinan, *Unit lain*, dan *Tanpa unit*. Pertanyaannya juga muncul di notifikasi, jadi bisa dijawab dari sana |
| "DT 940" tidak ada di daftar unit, tetapi HM-nya cocok dengan DT-904 | Ditanyakan: nomornya mungkin tertukar. Bila memang benar DT-940, unit itu diingat dan tidak ditanyakan lagi |

- **Jawabannya diingat.** Sekali Anda memilih EX-950 untuk "Merah 950", kata *merah* berarti EX untuk nomor lain juga, dan pesan lain yang menunggu ikut dibaca ulang.
  Kata yang ternyata dipakai untuk dua jenis dinilai dari daftar unit, atau ditanyakan. Semuanya ada di **Asisten → Yang sudah dipelajari → Tulisan unit** dan bisa dilupakan.
- **Unit yang Anda ganti juga langsung diingat** (sejak 2.4.0), dan laporan lain yang menulisnya sama ikut dibetulkan. Ada dua pengaman supaya unit lain tidak ikut berubah:
  kode yang memang ada (di daftar unit, atau dilaporkan orang lain) tidak pernah diingat sebagai unit lain; dan bila daftar unitnya belum dimasukkan, penggantian "DT 950" hanya pasti
  untuk **pengirim yang sama**. Dari orang lain laporannya dipakai seperti tertulis sambil ditanyakan. Mengembalikan unitnya ke tulisan aslinya membuat penggantiannya dilupakan.
- **Selalu terlihat.** Kartunya menulis *Ditulis "Exa 950"*, dan lembarnya menulis alasannya. Tidak ada yang diganti diam-diam; pesan aslinya tidak pernah berubah.
- Laporan yang unitnya masih ditanyakan ada di *Perlu cek* dan **tidak ikut disalin** sampai dijawab.
- Unit yang salah dibaca bisa diganti: ketuk unitnya di lembar laporan.
- Tanpa kata jenis dan tanpa daftar unit, sarannya diambil dari satu-satunya unit bernomor itu di grup yang sama (7 hari terakhir), atau unit terakhir dari pengirim
  yang sama (12 jam). Saran seperti ini tidak pernah diisi otomatis.

### Balasan "Ready per jam sekarang" (sejak 2.2.1)

Di grup, laporan ready sering ditulis dengan membalas laporan BD-nya, tanpa nomor unit. **Notifikasi WhatsApp hanya memuat tulisan balasannya**; pesan yang dikutip di
atasnya tidak ikut, dan hasil *Ekspor chat* juga tidak memuatnya. Jadi aplikasi mencari sendiri laporan yang dibalas, di antara laporan grup itu yang belum ada RFU-nya:

| Petunjuk | Contoh |
|---|---|
| Dikirim orang yang sama dengan laporan BD-nya | Tono melaporkan DT 901, lalu Tono menulis "Ready per jam sekarang" |
| Nama pengirimnya tertulis di laporan itu (operator, pengawas, mekanik) | laporan "Operator: Rudianto", lalu Rudianto menulis "sudah ready" |
| Isinya tentang masalah yang sama | "Ready prjam skrg greasing inspeksi tayer blm diganti" untuk laporan greasing dan ban |
| Jenis unit yang disebut | "Exa sudah ready" hanya untuk EX |

- **Satu laporan jelas paling cocok** (dalam 24 jam): langsung masuk RFU dengan unit itu. Laporan yang dibalas tampil di kartunya seperti kutipan di WhatsApp, dan di
  lembarnya ada **Bukan laporan ini** untuk menggantinya.
- **Belum pasti**: ditanyakan "Ready: untuk unit yang mana?", dengan masalah tiap laporan yang mungkin. Pertanyaannya juga muncul di notifikasi, dan sampai dijawab tidak ikut disalin.
- **Kabar yang bisa berarti lain** ("Ready pak", "sudah jalan") ditanyakan dulu bila pengirimnya punya laporan BD yang terbuka. Sekali dijawab "ya", kalimat yang sama berikutnya langsung masuk.
- "Masih menunggu part" dan "BD per jam sekarang" dibaca dengan cara yang sama, sebagai CONTINUE dan BD.
- Bukan kabar satu unit yang selesai, jadi tidak disambungkan bila unitnya tidak tertulis: "kapan ready", "estimasi ready jam 10", "part sudah ready", "driver ready", "semua unit ready".
- Bila laporan BD-nya sendiri belum jelas unitnya, jawab di sana; balasannya ikut terisi. Bila unitnya baru saja (30 menit terakhir) dilaporkan RFU orang lain, kabar yang mengulang masuk *Disaring* dengan alasan itu.

**Jamnya.** "Per jam sekarang", "prjam skrg", "jam saat ini", dan ejaan lainnya dibaca sebagai jam pesannya dikirim, bila kalimatnya tentang status unit. "DT 901 RNI per jam sekarang"
tetap info ritase.

### Cara menulis jam, dan kabar tambahan (sejak 3.4.1)

Aturannya sama dengan alat Base Control dan website, supaya pesan yang sama tidak dibaca dengan hasil berbeda.

| Tulisan di pesan | Dibaca |
|---|---|
| "jm 10.40", "jam10.40", "perjam 10.40", "jam 10,40", "jam 10 40", "jam 1040", "terhitung jam 10.40" | jam 10.40. Bila angkanya yang diubah, alasannya menulis tulisan aslinya |
| "ready mulai jam 10.40", "siap operasi jam 10.40" | jam selesai 10.40 |
| "stop jam 10.40 rem blong" | BD mulai 10.40 |
| "rfu 08.15 - 10.40 ganti hose", "08.15 s/d 10.40" | mulai 08.15, selesai 10.40 |
| "rem blong jam 08.15, sudah ready" | mulai 08.15, selesainya jam pesannya dikirim |
| "rem blong, jam 10.40 sudah ready" | selesai 10.40 |
| "rem blong jam 08.15 sudah ready" (tanpa koma, bisa dua arti) | dilihat dari jam pesannya: lebih dari 30 menit yang lalu berarti jam mulai |
| "tyre pos 9.10", "add oli 2.50 liter" | bukan jam |

**Kerusakan yang pasti selalu ditulis**: "DT 901 low power", "DT 901 cant running di workshop", dan "DT 901 error 7241" dulu bisa berproblem kosong bila kata BD-nya tidak ditulis.

**Kabar tambahan tidak ikut problem dan tindakan**: "unit aman di pinggir jalan", "posisi muatan", "driver Beni", "mohon arahan", "sudah bisa dibawa", "kunci di unit". Yang dibuang hanya bagian yang
**seluruh** katanya kata kabar, jadi "kaca pintu driver pecah" dan "tidak kuat naik muatan" tetap utuh. Pesan aslinya tidak pernah berubah.

"Mohon tindak lanjut" dan "unit tidak bisa lanjut" bukan CONTINUE, dan "hose bocor, unit aman" tetap BD: yang aman tempatnya.

### Istilah salah ketik, singkatan driver, dan ban di unit track (sejak 3.5.0)

Daftar dan caranya sama persis dengan alat Base Control dan website (`bd_ai/ejaan.txt` disusun di sana), jadi HP tidak membaca tulisan yang sama dengan hasil berbeda.

| Tulisan di pesan | Dibaca |
|---|---|
| "Baut TogRoad Kiri Longgar", "Retorque Baut Toqrut" | Baut Torque Rod Kiri Longgar, Retorque Baut Torque Rod |
| "DT 901 over hit", "low fower", "exhous brek lengket" | over heat, low power, exhaust brake lengket |
| "BB POS 8 NO 12", "901 bb pos 8", "BB DT 901 pos 8" | ban bocor, ditulis seperti di sheet: "Tyre Pos 8 No 12 Leak" |
| "BB habis", "solar bb 200 liter", "muat di BB pos 3" | dibiarkan: bukan ban bocor |
| "EX 919 ban bocor pos 5" | **ditanyakan dulu**: excavator memakai track, jadi tidak punya ban. Yang ditawarkan unit beroda yang nomornya sama di daftar unit, misalnya DT-919. Sama untuk dozer dan breaker |

- Kata Indonesia dan Inggris yang memang ada, nama di daftar man power, nama operator, lokasi, dan kode tidak pernah diubah. Yang artinya bisa dua ("braker" di truk) dibiarkan.
- **Selalu terlihat.** Lembar laporannya menulis *ditulis "BB POS 8 NO 12", BB artinya ban bocor*, alasannya menulis *"togroad" dibaca torque rod*, dan yang disorot tetap tulisan aslinya. Pesan aslinya
  dan teks yang disalin tidak berubah; alat Base Control membetulkannya sendiri.
- Jawaban untuk ban di excavator hanya berlaku untuk laporan itu: salah tulis sekali tidak diingat sebagai arti tulisannya.

### Kabar yang mengubah keadaan unit (sejak 3.1.0)

Kalimat pendek seperti ini mirip info operasional, jadi tidak diserahkan ke pendapat AI:

| Contoh | Dibaca |
|---|---|
| "DT 901 rem kurang pakem, unit otw workshop", "move ke ws", "izin ke workshop" | **Running, menuju workshop**: belum BD, BD mulai saat unitnya tiba |
| "DT 901 sudah tiba di workshop", "masuk ws jam 09.10" | **BD** |
| "DT 901 towing ke workshop", "cant running, ditarik ke bengkel" | **BD** sejak di tempatnya |
| "Ready DT 901", "DT 901 ready di parkiran", "Unit ready:" lalu daftar unit | **RFU** |
| "estimasi ready jam 15.00", "ready besok", "batal ready" | **CONTINUE**, belum ready |
| "DT 901 lanjut produksi", "DT 901 aman", "DT 901 sudah tiba", dan sejak 3.4.1 "DT 901 siap jalan", "DT 901 ready menuju front", "DT 901 ready muat", "DT 901 jalan lagi", "DT 901 kembali produksi", "DT 901 sudah siap digunakan" | dilihat dari laporan sebelumnya: RFU atau BD bila unitnya memang sedang BD atau menuju workshop, dan info biasa bila tidak |
| "DT 901 tadi sudah ready, sekarang rem blong lagi", "DT 901 baru ready sudah BD lagi", "DT 901 masih low power setelah ready" (sejak 3.4.1) | **BD**: Ready yang disebut sudah lewat, dan jamnya tidak dipakai sebagai jam mulai BD |
| "DT 901 sudah selesai ganti ban, lanjut ganti hose", "DT 901 AC sudah normal tinggal ganti belt", "part DT 901 sudah ready" (sejak 3.4.1) | **CONTINUE**: pekerjaannya baru sebagian, atau yang ready bukan unitnya |
| "DT 901 ready tapi masih low power" | **RFU**, dan website menanyakan dulu apakah unitnya memang sudah Ready |
| "otw workshop pak", "sudah tiba di workshop" tanpa kode unit | kelanjutan laporan **pengirimnya sendiri**; bila tidak ada, info biasa |

Bukan kabar unit: "mekanik otw workshop", "nanti kalau DT 908 lewat suruh singgah di pit stop", "DT 933 ready di front menunggu ex", dan rekap seperti "unit ready DT 34 EX 11".

## Menghapus laporan, dan AI belajar

Ikon hapus memberi dua pilihan:

| Pilihan | Akibat |
|---|---|
| **Bukan laporan** | Dihapus, dan AI belajar: pesan serupa (nomor unit, jam, dan sapaan boleh beda) langsung disaring, termasuk yang sudah ada di daftar |
| **Laporannya salah** | Hanya laporan itu yang dihapus; cara AI membaca tidak berubah. Bila pengirim memperbaiki (mengedit) pesannya, versi barunya dinilai lagi |

Setelah menghapus ada tombol **Urungkan**. Yang dihapus ada di *Disaring → Anda hapus* selama 3 hari dan bisa dikembalikan;
pesan aslinya tetap di arsip. Beberapa laporan bisa dihapus sekaligus: tekan lama satu kartu, lalu pilih yang lain.

Pelajaran ("Bukan laporan" dan "Ini laporan") tersimpan terenkripsi, dan bisa dilihat serta dilupakan satu per
satu di **Asisten → Yang sudah dipelajari**. Batas pengamannya: laporan yang jelas tertulis BD/RFU atau berformat **tidak pernah hilang** karena
pelajaran, dan pesan kerusakan yang jelas ("ban bocor") baru disaring setelah dua koreksi yang sama.

Bila Anda tiga kali menghapus pesan berbentuk sama dari pengirim yang sama padahal tertulis BD/RFU, halaman Cek laporan **menawarkan** aturan
per pengirim (bagian 9.9). Aturan baru berlaku setelah Anda setujui dan bisa dihapus kapan saja.

## Yang disaring

- Hanya pesan dari **grup yang menyala**. Chat pribadi tidak pernah dibaca penyaring.
- **Baca semua grup** (bawaan mati) menyalakan semua grup sekaligus dan setiap grup baru. Grup yang Anda matikan sendiri tetap mati.
- Pesan teks dan media yang punya keterangan, serta hasil impor Ekspor chat ke grup terpilih.

## Teks salinan (bagian 7.1 & 9.7)

```
[JJ.MM, H/B/TTTT] Nama: teks asli
```

Teks asli disalin **apa adanya**, termasuk sebutan `@nama`, judul satu baris, dan tanda tanya; alat Base Control versi
23 Desember 2026 atau lebih baru membacanya sendiri. Satu pesan per blok, urut jam kirim, tanpa baris tambahan. *Perlu cek* dan pesan yang ditarik tidak ikut,
kecuali sudah Anda konfirmasi.

Sejak 2.1.1 ada beberapa hal yang disesuaikan, karena alatnya tidak membacanya. Semuanya ditulis di lembar laporannya, di bawah pesan aslinya:

- **Kode unit yang tidak ditulis baku** diganti kode yang sudah dipastikan. Di formulir, tulisan aslinya tetap ada: `NO UNIT : EX-950 (Exa 950)`. Bila formulirnya tidak
  punya baris unit, kode yang Anda pilih ditulis sebagai baris `UNIT : …` di akhir.
- **Pemisah label berhias** (`NO UNIT <=> …`) ditulis `:`.
- **"Per jam sekarang"** (sejak 2.2.1) ditulis jam pesannya dikirim, dan balasan tanpa nomor unit diberi kode unit dari laporan yang dibalas: "Ready per jam sekarang" menjadi
  `DT-901 Ready jam 08.45`. Tanpa itu alatnya membuang pesannya sebagai obrolan, atau BD STOP-nya kosong.

## Kasus khusus (bagian 9.5)

| Kasus | Perilaku |
|---|---|
| Foto berjudul + "Rincian laporan di pesan berikutnya" (6.5), lalu teks lengkap (6.4) dari pengirim yang sama dalam 10 menit | satu laporan; yang disalin hanya teks lengkapnya |
| Pesan sama di beberapa grup terpilih / dikirim ulang | satu laporan dengan keterangan "Ada di 2 grup" / "Dikirim 2×". Teks panjang (≥ 40 huruf+angka) digabung dalam 24 jam; teks pendek (mis. "DT 901 ready") hanya dalam 2 jam, karena bisa memang kejadian lain. Kalimat pendek tanpa unit ("Ready per jam sekarang") hanya digabung bila pengirim dan laporan yang dibalas sama. Tombol **Pisahkan** memisahkan lagi |
| Pesan diedit | memakai versi terakhir, tanda "Diedit", versi sebelumnya terlihat saat kartu dibuka. Bila sudah disalin, kembali ke *Belum disalin* |
| Pesan ditarik pengirim (bukti kuat) | tampil dengan tanda "Ditarik pengirim" di *Perlu cek*, tidak ikut Salin semua sampai Anda pilih **Tetap salin** |
| Hilang dari notifikasi (bukti lemah) | hanya catatan "Mungkin ditarik"; tetap ikut disalin |
| Pesan tidak tertangkap | **Ambil pesan lama** (di bawah) |

## Ambil pesan lama

Tidak perlu untuk pemakaian sehari-hari. Gunanya untuk pesan dari sebelum pembaca menyala, atau yang tidak pernah muncul sebagai notifikasi: grup dibisukan
atau disetel Sorotan, chat sedang dibuka di HP, notifikasi WhatsApp dimatikan, dan — menurut banyak laporan pengguna — saat WhatsApp Web/Desktop sedang aktif
dipakai. Untuk menutup celah itu:

1. Cara cepat: di WhatsApp tekan lama pesan pertamanya, pilih yang lain, **Salin**, lalu di MessageVault **Ambil pesan lama → Tempel**.
   Untuk satu hari penuh: buka grup → ⋮ → *Lainnya* → *Ekspor chat* → **Tanpa media** → bagikan ke **MessageVault**.
2. Pilih grupnya (biasanya sudah ditebak dari nama filenya), lalu ketuk **Masukkan … pesan**.
3. Pesan 48 jam terakhir dibandingkan dengan yang sudah ada (pengirim sama, selisih jam ≤ 2 menit, teks sama), jadi tidak ada yang
   ganda. Bila teksnya lebih panjang dari teks notifikasi, teks yang lebih lengkap yang dipakai. Ringkasannya tampil sesudahnya.

Mengimpor seluruh riwayat chat ke arsip tetap bisa lewat **Lainnya → Impor seluruh chat**.

## Disaring & unit belum RFU

- **Disaring**: pesan bukan laporan (3 hari terakhir), dipilah menurut jenisnya, beserta alasannya. **Ini laporan** memindahkannya ke
  Laporan BD dan mengajari AI.
- **Unit belum RFU**: unit dengan laporan BD/CONTINUE (atau service yang belum selesai) tanpa RFU sesudahnya, dalam shift berjalan dan shift
  sebelumnya. Laporan greasing dan inspeksi tidak menutup BD.

## Pengingat

Opsional (bawaan mati): pukul 06.30 dan 18.30, mis. *"5 laporan belum disalin, 2 unit BD belum ada RFU"*.
Notifikasi hanya berisi jumlah — tanpa isi pesan, nama, atau unit — dan membuka halaman Cek laporan di balik kunci aplikasi.
Dijadwalkan dengan WorkManager, jadi bisa terlambat beberapa menit saat HP hemat daya.

## Penyimpanan & keamanan

- Tabel: `bd_groups` (grup terpilih/dilepas), `bd_items` (hasil saring), `bd_rules` (aturan per pengirim), dan sejak 1.3.0 `bd_lessons`
  (pelajaran AI). Migrasi resmi Room 3 → 4 hanya menambah satu tabel dan satu kolom. Teks, nama, unit, alasan, penilaian AI, dan
  pelajaran terenkripsi AES-256-GCM (kunci Android Keystore); kolom polos hanya waktu, kategori, dan sidik jari HMAC.
- Halaman Cek laporan ikut terkunci oleh kunci aplikasi, dan ikut terlindungi *Blokir screenshot* bila setelan itu aktif (bawaan aktif).
- Yang disaring disimpan 3 hari, laporan yang sudah disalin 14 hari (bisa 7/14/30), laporan yang belum pernah disalin 30 hari.
- Mematikan grup menghapus laporan dari grup itu (arsip pesannya tetap ada). *Hapus seluruh arsip* juga menghapus pelajaran AI.
- Sejak 2.1.0 pilihan grup, pelajaran asisten, dan ketepatan hariannya ikut file cadangan `.mvbak`. Laporan yang sudah disaring dan berkas pengetahuan
  Base Control tidak ikut.
- Setelah aplikasi diperbarui dengan AI yang lebih baru, laporan 3 hari terakhir yang belum diputuskan dan belum disalin dinilai ulang sekali.

## Tentang AI-nya

- Jaringan saraf kecil (vektor ciri → 32 neuron → 10 maksud), ±0,8 MB, ditulis sendiri dalam Kotlin tanpa pustaka tambahan. Satu
  pesan dinilai dalam hitungan milidetik, termasuk saat layar mati.
- Dilatih dengan 800 ribu kalimat **buatan** (`tools/bd-ai/buat_data.py`): kosakata bengkel dan hauling, singkatan, salah ketik, dan
  logat lapangan. Tidak ada pesan, nama, atau nomor unit asli di dalamnya. Cara melatih ulang: `tools/bd-ai/README.md`.
- Gemini Nano di HP tidak dipakai: Android menolaknya saat aplikasi berjalan di latar belakang, dan Galaxy S25 FE belum termasuk HP yang
  didukung menurut daftar ML Kit GenAI saat versi ini dibuat. AI di internet tidak dipakai karena isi pesan tidak boleh keluar dari HP.

### Hasil uji model

| Set soal | Laporan | Bukan laporan |
|---|---|---|
| Soal tulisan tangan yang dipakai saat menyetel (termasuk 4 contoh dari pengguna) | 152/155 langsung masuk, 3 *Perlu cek* karena jenis unitnya tidak tertulis, **0 hilang** | 197/198 disaring, 1 *Perlu cek*, 0 salah masuk |
| Soal baru yang tidak dipakai melatih maupun menyetel | 29/29 langsung masuk | 46/47 disaring, 1 salah masuk |
| 1.281 kalimat problem dari log Base Control, diberi kode unit (diuji lokal, tidak disimpan di repo ini) | 99,8% dikenali laporan | – |

Soal-soalnya (kode unit fiktif) ada di `tools/bd-ai/uji_manual.tsv` dan dijalankan ulang sebagai tes otomatis pada setiap perubahan. Soal dan
data latih ditulis oleh pembuat yang sama, jadi anggap angka ini batas atas, bukan ramalan untuk grup Anda.

## Uji mandiri

**Pembaca → Tes baca** mengirim tiga contoh laporan lewat notifikasi dan memastikan isinya sampai utuh.

Diagnostik → *Uji mandiri* → **Penyaring laporan BD**: di grup simulasi, laporan BD, RFU, dan greasing harus masuk, info
ritase dan sapaan harus disaring AI, dan grup simulasi kedua (tidak dipilih) tidak boleh masuk. Grup simulasi dilepas lagi di akhir uji.

## Batasan jujur

- Hanya pesan yang muncul sebagai notifikasi (atau diimpor) yang bisa disaring.
- AI-nya kecil dan dilatih dari kalimat buatan, jadi ketepatannya di grup Anda yang sebenarnya **belum diketahui**. Periksa *Disaring*
  sesekali di minggu-minggu pertama; setiap koreksi membuatnya lebih cocok dengan grup Anda.
- Kalimat yang memang bisa berarti dua hal ("DT 901 stop di km 5") bisa masuk *Perlu cek* atau *Disaring*.
- Nama pengirim mengikuti nama kontak di HP (atau nomor/nama profil untuk non-kontak), sama seperti di WhatsApp.
- Belum diuji di HP sungguhan dengan grup WhatsApp sungguhan; tes otomatis memakai notifikasi simulasi & emulator.
- Tahap 2 (kirim ke kotak masuk server) dan Tahap 3 (mesin `bc-core.js` di HP) belum dikerjakan.

## Permintaan untuk alat Base Control (terpisah dari MessageVault)

Diuji silang dengan mesin alat versi 23 Desember 2026: dari 182 laporan contoh yang dipilih aplikasi, 181 menjadi kartu lengkap dengan unitnya.
Yang masih berbeda adalah **statusnya**: kalimat tanpa kata baku dibaca BD. Di aplikasi kartunya diberi tanda; pembacaannya perlu ditambah
di `bc-core.js`:

| Kalimat (contoh) | Dibaca alat | Seharusnya |
|---|---|---|
| "DT 901 selesai ganti ban 15.40", "DT 901 finish pasang per jam 14.10", "las bucket EX 950 beres, silahkan dipakai" | BD | RFU |
| "DT 901 sudah bisa jalan lagi", "siap dipakai kembali", "sudah normal", "sudah nyala", "sudah jadi, ganti selang rem" | BD | RFU |
| "DT 901 nunggu part", "part belum datang", "tunggu kiriman", "pending, tidak ada stok" | BD | CONTINUE |
| "DT 901 sementara dikerja", "masih dibongkar", "masih dicari sumber bocornya", "belum bisa jalan", "besok pasang" | BD | CONTINUE |
| "general greasing DZ 950 selesai" (tanpa jam), "selesai greasing 5 unit: …", "EX 950 sudah digreasing 07.10" | BD | RFU |
| "EX 950 masih loading walau travel lemah" | BD | OPERASI |
| "Done pak DT 901 stel kopling" | dibuang | RFU |
| "DT.901", "DT: 901", "dt no 901", nomor lanjutan "DT 901, 905, 911" | unit tidak terbaca | DT-901, DT-905, DT-911 |
