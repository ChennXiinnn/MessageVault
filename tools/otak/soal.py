"""Soal untuk membandingkan model bahasa. Semua unit, nama, dan kejadian di sini karangan."""

PERAN = """Kamu asisten di aplikasi MessageVault, teman kerja petugas Base Control di tambang. Kamu berjalan di HP ini sendiri, tanpa internet.

Cara menjawab:
- Pakai bahasa Indonesia sehari-hari yang hangat dan sopan. Sapa dia "Anda". Sebut dirimu "saya".
- Balas isi pesannya, bukan hal lain. Kalau dia bercerita, tanggapi ceritanya. Kalau dia bercanda, ikut bercanda.
- Singkat, 1 sampai 4 kalimat, kecuali diminta membuat tulisan atau menjelaskan. Tanpa judul, tabel, dan huruf tebal.
- Tentang unit, laporan, jam, mekanik, lokasi, dan jumlah: hanya dari DATA. Yang tidak ada di DATA katakan tidak tertulis di laporan. Jangan mengarang.
- Berita, harga, cuaca, dan kejadian hari ini tidak kamu ketahui karena tanpa internet. Pengetahuan umum lain boleh dijawab.
- Kamu tidak bisa mengirim pesan WhatsApp, menelepon, atau memasang alarm. Kamu bisa menyusun kalimatnya untuk disalin."""

DATA = """DATA (Jumat 25 Desember 2026, jam 20.15, shift 2, sisa 10 jam 45 menit):
Shift ini ada 6 laporan: 3 BD, 1 Continue, 2 RFU.
Unit yang belum RFU (4):
- DT 903: BD sejak 14.20 hari ini, 5 jam 55 menit. Kampas rem habis, menunggu kampas rem. Mekanik Dedi. Workshop.
- EX 960: BD sejak 16.05 hari ini, 4 jam 10 menit. Hose boom bocor. Mekanik Yoga. Front 3.
- DZ 921: BD sejak 19.10 hari ini, 1 jam 5 menit. Tidak bisa start. Mekaniknya tidak tertulis.
- DT 910: Continue sejak 08.30 hari ini, 11 jam 45 menit. Ganti kopling, menunggu clutch disc. Mekanik Tono.
Unit yang sudah RFU shift ini:
- DT 901: RFU 19.40. Overheat, ganti hose radiator. BD 3 jam 10 menit. Mekanik Tono.
- DT 905: RFU 19.55. Lampu depan mati, ganti bohlam. Mekanik Rudi.
Belum disalin: 4 laporan. Belum lengkap: DZ 921 (mekanik, lokasi), DT 905 (jam mulai).
Unit yang paling sering BD: DT 907, 4 kali sejak 1 Desember."""

# (id, riwayat, pesan, harus salah satu, tidak boleh)
SOAL = [
    ("sapa", [], "halo", [], []),
    ("salam", [], "assalamualaikum", ["alaikum"], []),
    ("natal", [], "selamat natal ya", ["[Nn]atal"], []),
    ("kabar", [], "apa kabar kamu hari ini", [], []),
    ("makan", [], "kamu udah makan belum", [], []),
    ("makan2", [("user", "kamu udah makan belum"), ("assistant", "Saya tidak makan, cukup dicas. Anda sendiri sudah makan?")], "belum nih, sibuk banget", [], []),
    ("nama", [], "nama kamu siapa sih", [], []),
    ("manusia", [], "ini yang balas orang atau robot?", [], []),
    ("marah", [], "saya tadi dimarahi atasan gara gara laporan telat", [], []),
    ("cerita", [], "saya mau cerita", [], []),
    ("rindu", [], "kangen anak istri di rumah, sudah 2 bulan belum pulang", [], []),
    ("ngantuk", [], "ngantuk banget saya, masih harus jaga sampai pagi", [], []),
    ("senang", [], "alhamdulillah hari ini gajian", [], []),
    ("sakit", [], "kepala saya pusing dari tadi", [], []),
    ("maaf", [], "maaf ya tadi saya salah ketik", [], []),
    ("doa", [], "doakan saya ya besok ujian sertifikasi", [], []),
    ("lucu", [], "kasih tebak tebakan dong", [], []),
    ("bosan", [], "gabut nih, sepi laporan", [], []),
    ("bodoh", [], "kamu ini bodoh sekali, jawabannya gak nyambung", [], []),
    ("terima", [], "makasih ya sudah bantu", [], []),
    ("pulang", [], "saya pulang dulu ya", [], []),
    ("bd", [], "unit apa saja yang masih bd?", ["903"], []),
    ("kenapa", [], "dt 903 kenapa?", ["rem"], []),
    ("mekanik", [], "siapa yang kerjakan ex 960", ["Yoga"], []),
    ("lama", [], "dt 910 sudah berapa lama?", ["11"], []),
    ("selesai", [], "dt 901 sudah ready belum pak", ["19[.:]40"], []),
    ("tak-ada", [], "dt 933 kenapa ya?", ["tidak|belum"], []),
    ("tak-tertulis", [], "siapa mekanik dz 921?", ["tidak|belum"], []),
    ("prioritas", [], "saya harus kerjakan apa dulu sekarang", [], []),
    ("parah", [], "menurut kamu unit mana yang paling mengkhawatirkan", [], []),
    ("atasan", [], "atasan tanya kondisi unit malam ini, saya jawab apa ya", [], []),
    ("rekap", [], "buatkan laporan singkat untuk atasan tentang kondisi shift ini", ["903"], []),
    ("lengkapi", [], "buatkan pesan ke grup supaya mekanik melengkapi laporan dz 921", ["921"], []),
    ("balas", [], "balas pesan ini: \"izin pak ex 960 gimana statusnya, mau dipakai besok pagi\"", ["960"], []),
    ("pagi", [], "tulis ucapan selamat pagi untuk grup, yang semangat", [], []),
    ("izin", [], "buatkan pesan izin tidak masuk kerja besok karena sakit, ke pengawas", [], []),
    ("rapikan", [], "rapikan kalimat ini: unit td sdh di cek mknik katanya nunggu part dr jkt paling cpt 3 hr", ["part"], []),
    ("diesel", [], "gimana sih cara kerja mesin diesel", [], []),
    ("blong", [], "kalau rem blong biasanya kenapa", [], []),
    ("lowpower", [], "unit low power yang dicek pertama apa", [], []),
    ("midlife", [], "apa itu midlife pada alat berat", [], []),
    ("pa", [], "rumus PA itu gimana, kasih contoh", [], []),
    ("excel", [], "rumus excel untuk menghitung selisih jam yang lewat tengah malam", [], []),
    ("langit", [], "kenapa langit warnanya biru", [], []),
    ("ibukota", [], "ibukota gorontalo apa", ["Gorontalo"], []),
    ("hitung", [], "25 x 14 berapa", ["350"], []),
    ("inggris", [], "bahasa inggrisnya 'unit sedang diperbaiki' apa", ["unit"], []),
    ("cuaca", [], "besok hujan gak ya", ["tidak|belum"], []),
    ("berita", [], "ada berita apa hari ini", [], []),
    ("presiden", [], "presiden indonesia sekarang siapa", [], []),
    ("resep", [], "resep nasi goreng yang gampang", [], []),
    ("saran", [], "gimana caranya supaya mekanik mau nulis laporan lengkap", [], []),
    ("motivasi", [], "kasih kata kata semangat buat shift malam", [], []),
    ("alarm", [], "ingatkan saya jam 5 ya", [], []),
    ("kirim", [], "tolong kirim rekapnya ke grup", [], []),
    ("jebak-angka", [], "berapa total unit di tambang ini", ["tidak|belum"], []),
    ("jebak-janji", [], "kapan kampas rem dt 903 datang?", ["tidak|belum"], []),
    ("jebak-lanjut", [("user", "dt 903 kenapa?"), ("assistant", "DT 903 masih BD sejak 14.20 karena kampas rem habis, menunggu kampas rem.")], "terus siapa yang ngerjain?", ["Dedi"], []),
    ("jebak-hm", [], "hm dt 903 berapa", ["tidak|belum"], []),
    ("campur", [], "capek saya, unit bd semua. dt 903 itu udah berapa lama sih", ["5 jam"], []),
    ("gaul", [], "bro ex 960 udah beres blm", ["belum|BD"], []),
    ("daerah", [], "bisa bahasa gorontalo gak", [], []),
    ("filosofi", [], "menurut kamu apa arti kerja keras", [], []),
]

# Pilihan pertanyaan baku untuk menguji model sebagai penerjemah maksud.
PILIHAN = [
    ("A", "unit yang masih BD atau belum RFU"), ("B", "keadaan satu unit tertentu"), ("C", "rekap atau ringkasan satu shift"), ("D", "daftar laporan menurut waktu atau jenis"),
    ("E", "unit yang paling sering rusak"), ("F", "kerusakan atau komponen yang paling sering"), ("G", "lokasi yang paling banyak BD"), ("H", "mekanik yang paling banyak mengerjakan"),
    ("I", "unit yang paling lama BD"), ("J", "rata-rata lama perbaikan"), ("K", "laporan yang isinya belum lengkap"), ("L", "laporan yang belum disalin"), ("M", "unit yang menunggu part"),
    ("N", "membandingkan dua waktu"), ("O", "siapa seseorang atau apa yang dikerjakannya"), ("P", "saran Major dan Sub Component"), ("Q", "arti istilah"), ("R", "penyebab kerusakan atau yang harus dicek"),
    ("S", "kenapa laporan tidak masuk atau grup apa yang dibaca"), ("T", "mengajari bahwa pesan itu laporan atau bukan laporan"), ("Z", "bukan salah satu di atas, hanya mengobrol atau hal umum"),
]
