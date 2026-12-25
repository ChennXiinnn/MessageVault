#!/usr/bin/env python3
"""
Merakit kalimat latihan untuk mengenali maksud obrolan dengan asisten (ChatIntent).

    python3 buat_niat.py <jumlah per maksud> <benih> > latih.tsv      # maksud <tab> kalimat

Semua kalimatnya buatan. Tidak boleh berisi pesan, nama, atau nomor unit asli. {a|b|} = pilih satu (boleh kosong), $X = isian acak di bawah.
"""
import os
import random
import re
import subprocess
import sys

SINI = os.path.dirname(os.path.abspath(__file__))

# ------------------------------------------------------------------ isian
UNIT = ["DT", "EX", "ADT", "ST", "LV", "WL", "DZ", "MG", "FT", "WT", "GD", "BD", "EXCA", "HD", "TL", "CR"]
NAMA = "dimas budi rudi seno wawan tono dedi yoga agus slamet joko anton hendra rizal fajar ilham arif bayu eko gilang irfan jefri kiki lukman nanda oki putra reza surya taufik umar vino yusuf zaki andi bagus candra doni edi ferry".split()
TEMPAT = ["workshop", "bengkel", "pit utara", "pit selatan", "pit timur", "km 7", "km 12", "disposal", "jetty", "stockpile", "crusher", "parkiran", "kantor", "simpang lima", "tyre shop", "washing bay", "jalan hauling", "front 3"]
MASALAH = ["rem blong", "ban bocor", "ban pecah", "hose bocor", "engine overheat", "low power", "transmisi slip", "tidak bisa start", "aki tekor", "ac tidak dingin", "lampu mati", "kopling slip", "gardan bunyi", "oli rembes", "seal bocor",
           "per patah", "baut roda lepas", "radiator bocor", "retarder tidak berfungsi", "klakson mati", "wiper mati", "swing macet", "track putus", "bucket retak", "alternator rusak", "kabel konslet", "pompa hidrolik lemah", "turbo bunyi"]
KOMP = ["rem", "ban", "hose", "engine", "mesin", "transmisi", "ac", "lampu", "aki", "kopling", "gardan", "radiator", "per", "hidrolik", "bucket", "track", "turbo", "kabel", "seal", "oli", "filter", "kampas", "retarder", "elektrik"]
ISTILAH = ["rfu", "bd", "breakdown", "continue", "hm", "hour meter", "mp", "man power", "pm", "ps", "midlife", "greasing", "p2h", "p5m", "overhaul", "retarder", "turbo", "gardan", "differential", "transmisi", "torque converter", "alternator", "radiator", "intercooler",
           "aftercooler", "kopling", "final drive", "track", "undercarriage", "swing", "boom", "bucket", "suspensi", "accumulator", "seal kit", "o ring", "low power", "overheat", "rolling tyre", "tyre", "vessel", "propeller shaft", "ecu", "sensor", "injector", "dtc", "downtime", "standby", "major component", "sub component", "reason", "desc code", "shift 1"]
JENIS = ["bd", "breakdown", "rfu", "continue", "service", "greasing", "ready", "rusak", "servis", "inspeksi", "lanjutan"]
WAKTU = ["hari ini", "kemarin", "tadi malam", "semalam", "shift ini", "shift lalu", "shift 1", "shift 2", "shift malam", "shift siang", "minggu ini", "seminggu ini", "bulan ini", "minggu lalu", "bulan lalu", "tadi pagi", "tadi siang", "malam ini",
         "siang ini", "tanggal 20", "tgl 12", "tanggal 5 desember", "3 hari terakhir", "2 hari lalu", "sekarang", "saat ini", "kemarin malam", "sejak kemarin", "7 hari terakhir", "sebulan terakhir", "hari senin", "dari tanggal 1 sampai 10"]
SEMUA = ["semua laporan", "seluruh laporan", "semua laporan yang tersimpan", "semua laporan yang ada", "keseluruhan laporan", "semua data laporan", "semua yang tersimpan", "seluruh data yang tersimpan", "semua laporan di sini", "semua laporan yang masuk"]


def unit(r):
    n = r.randint(1, 999) if r.random() < 0.8 else r.randint(1000, 1999)
    u, s = r.choice(UNIT), r.choice([" ", " ", " ", "-", "", " "])
    return f"{u}{s}{n:02d}"


def isian(k, r):
    if k == "U":
        return unit(r)
    if k == "V":  # nomor saja
        return str(r.randint(100, 999))
    if k == "N":
        return r.choice(NAMA)
    if k == "L":
        return r.choice(TEMPAT)
    if k == "M":
        return r.choice(MASALAH)
    if k == "K":
        return r.choice(KOMP)
    if k == "J":
        return r.choice(JENIS)
    if k == "W":
        return r.choice(WAKTU)
    if k == "S":
        return r.choice(SEMUA)
    if k == "I":
        return r.choice(ISTILAH)
    if k == "T":  # jam
        return f"{r.randint(0, 23):02d}{r.choice(['.', '.', ':'])}{r.choice([0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55]):02d}"
    if k == "A":  # angka biasa
        return str(r.choice([r.randint(1, 99), r.randint(100, 20000)]))
    if k == "D":
        return str(r.randint(2, 30))
    raise ValueError(k)


# ------------------------------------------------------------------ pola
A = "{apa|apa saja|apa aja|mana|mana saja|mana aja|yang mana}"
TAMPIL = "{tampilkan|lihat|kasih lihat|tunjukkan|sebutkan|carikan|cari|kasih tahu|minta|berikan|beri tahu|perlihatkan|list|daftar|saya mau lihat|saya ingin tahu|saya mau tahu|bisa lihat|boleh lihat|coba tampilkan|coba lihat}"
SAYA = "{saya|aku|sy|gue|kami|}"
KAMU = "{kamu|anda|asisten|kau|lu|dia|ai ini|aplikasi ini|asisten ini}"

POLA = {
    "MASIH_BD": [
        "{unit|} {apa|mana|siapa} {saja|aja|} {yang|} {masih|lagi} di {bengkel|workshop}", "{apa|apakah} {semua|seluruh} unit {sudah|udah} {rfu|ready|selesai|jalan|normal}", "{sudah|udah} {rfu|ready} semua {belum|}", "yang masih di {bengkel|workshop} {apa|siapa|berapa} {saja|aja|}",
        "unit " + A + " yang {masih|lagi|sedang} {bd|breakdown|rusak|berhenti|trouble|stop|perbaikan|diperbaiki}", "unit " + A + " {masih|lagi} {bd|rusak|breakdown}", "{yang|unit yang} {masih|lagi} {bd|breakdown|rusak} {apa|apa saja|apa aja|mana saja|berapa|ada berapa|siapa}",
        "unit " + A + " yang {belum|blm} {rfu|ready|selesai|beres|siap|jadi|bisa jalan|bisa operasi|normal|kelar}", "{berapa|ada berapa|jumlah} unit {yang|} {masih|lagi|sedang} {bd|breakdown|rusak} {sekarang|saat ini|$W|}", "{berapa|ada berapa} {unit|} yang belum {rfu|ready|selesai}",
        "masih ada {yang|unit yang|unit} {bd|rusak|breakdown|belum rfu} {tidak|kah|gak|}", TAMPIL + " unit yang {masih bd|belum rfu|belum ready|masih rusak|masih breakdown}", "{sisa|outstanding} {bd|breakdown|unit bd} {berapa|apa saja|hari ini|sekarang|}", "bd {terbuka|aktif|yang masih terbuka|yang belum selesai|yang masih jalan}",
        "{unit|alat|kendaraan} {apa|mana} {saja|aja|} yang {tidak|belum|gak} bisa {jalan|dipakai|operasi|beroperasi} {sekarang|saat ini|}", "daftar {bd|breakdown|unit bd} {aktif|terbuka|sekarang|saat ini}", "apa {ada|masih ada} unit yang {rusak|bd|belum selesai diperbaiki}",
        "unit yang {sedang|lagi} {dikerjakan|diperbaiki} {apa saja|mekanik|sekarang}", "yang {belum|blm} {rfu|ready} {apa|mana|siapa} {saja|aja|}", "kondisi unit {sekarang|saat ini} {bagaimana|gimana|}, {ada yang bd|yang bd apa|masih ada yang rusak}", "status {unit|semua unit|unit bd} {sekarang|saat ini|$W}",
        "siapa saja yang masih bd", "ada {bd|unit rusak} apa {sekarang|saat ini|}", "{bd|breakdown} sekarang {berapa|apa saja|ada berapa}", "belum rfu", "yang masih bd", "unit bd", "unit belum rfu",
    ],
    "UNIT": [
        "{info|informasi|kabar|riwayat|riwayat kerusakan|sejarah|data} $U {dong|}", "riwayat {kerusakan|bd|perbaikan} $U",
        "$U {kenapa|knp|kenapa ya|kenapa itu|ada apa|bagaimana|gimana|apa masalahnya|masalahnya apa|rusak apa|rusaknya apa|problemnya apa|apa problemnya|bd kenapa|bd karena apa}", "{kenapa|mengapa|knp} $U {bd|rusak|berhenti|mati|breakdown|belum rfu|belum ready|tidak jalan|}",
        "{status|kabar|kondisi|cerita|riwayat|info|informasi|detail|perkembangan|update} {unit|} $U {bagaimana|gimana|sekarang|dong|}", "{bagaimana|gimana} {kabar|status|kondisi|perkembangan|} {unit|} $U", "siapa {yang|} {kerjakan|mengerjakan|pegang|menangani|perbaiki|mekanik} $U",
        "$U {dikerjakan|ditangani|dipegang} {siapa|oleh siapa|sama siapa}", "mekanik $U siapa {saja|}", "$U {di mana|dimana|posisi di mana|lokasinya di mana|ada di mana} {sekarang|}", "{lokasi|posisi} $U {di mana|sekarang|}", "di mana $U {sekarang|}", "{hm|km|hour meter} {unit|} $U {berapa|terakhir berapa|sekarang|}",
        "$U {hm|hm nya|hmnya} berapa", "$U {sudah|udah} {rfu|ready|selesai|jadi|bisa jalan|beres|normal} {belum|atau belum|kah|apa belum|}", "{apakah|apa} $U sudah {rfu|ready|selesai|siap|bisa dipakai}", "$U {berapa lama|sudah berapa lama|berapa jam} {bd|berhenti|rusak|breakdown|}", "{sudah|udah} berapa lama $U {bd|rusak|berhenti}",
        "kapan $U {rfu|ready|selesai|mulai bd|bd|rusak|diservice|service terakhir|terakhir bd}", "$U {rfu|selesai|ready|mulai bd|bd} {jam berapa|kapan}", "$U {pernah|sudah pernah} {rusak|bd|ganti} apa {saja|}", "$U {berapa kali|sering} {bd|rusak|breakdown} {bulan ini|$W|}", "berapa kali $U {bd|rusak|breakdown}",
        "$U {diapakan|diperbaiki apanya|ganti apa|tindakannya apa|perbaikannya apa}", "tindakan {untuk|di|} $U {apa|}", "{cari|lihat|tampilkan|cek|buka} {laporan|} $U", "laporan {tentang|untuk|dari|} {unit|} $U", "$U", "$U ?", "unit $U", "{kalau|klo|terus|lalu|bagaimana dengan|gimana dengan} $U", "$U {menunggu apa|nunggu apa|part apa yang ditunggu}",
        "ada {laporan|kabar|info} {apa|} {tentang|soal|untuk|dari|} $U", "$U dan $U {kenapa|bagaimana|statusnya apa}", "unit {nomor|} $V {kenapa|bagaimana|statusnya apa|rusak apa|sudah ready belum}", "$V {kenapa|bagaimana|sudah rfu belum}", "ceritakan {tentang|soal|} $U", "jelaskan {soal|kenapa|} $U {bd|}", "apa yang terjadi {dengan|pada|di} $U",
        "kenapa $U belum {selesai|rfu|ready} juga", "$U statusnya {apa|gimana|sekarang apa}", "saya {mau|ingin} tanya {soal|tentang|} $U", "$U estimasi selesai {kapan|jam berapa}",
    ],
    "REKAP": [
        "{laporkan|ceritakan|kasih tahu|sampaikan} {ke saya|} {apa|apa saja} yang terjadi {selama|waktu|saat|ketika} saya {tidur|pulang|istirahat|libur|tidak masuk|di rumah}", "{shift 1|shift 2|shift malam|shift siang|$W} {kemarin|tadi malam|} ada {apa|apa saja|kejadian apa|laporan apa saja}", "$W {gimana|bagaimana|ada apa}",
        "{rekap|ringkasan|rangkuman|resume|summary|kesimpulan} {shift ini|laporan|hari ini|$W|bd|laporan $W|}", "{buatkan|buat|kasih|minta|tolong buatkan|bikin|kirim} {rekap|ringkasan|rangkuman|laporan ringkas|laporan akhir shift} {$W|shift ini|laporan|}", "{bagaimana|gimana} {laporan|situasi|kondisi|keadaan} {$W|shift ini|hari ini}",
        "{ada apa|ada apa saja|ada kejadian apa|apa yang terjadi|apa saja yang terjadi|ada berita apa} {$W|shift ini|hari ini|tadi malam}", "laporan {$W|shift ini|hari ini|tadi malam} {apa|apa saja|ada apa saja|isinya apa|gimana|}", "rangkum {laporan|} {$W|shift ini|hari ini}", "ringkas laporan {$W|shift ini|}", "apa yang {penting|perlu saya tahu|harus saya tahu} {$W|hari ini|shift ini|}",
        "rekap", "rekapan {$W|}", "rekap dong", "{gambaran|gambaran umum} {$W|shift ini}", "bahan {serah terima|handover|operan} shift", "{handover|serah terima} {shift|$W|}", "laporkan {keadaan|situasi} {shift ini|hari ini|}", "saya baru {masuk|datang|mulai shift}, {ada apa saja|apa yang perlu saya tahu|situasinya bagaimana}",
        "total laporan {per jenis|menurut jenis} {$W|}", "hasil {shift|kerja} {$W|ini|tadi}", "perkembangan {hari ini|shift ini|$W}",
    ],
    "DAFTAR": [
        "$J {$W} sudah berapa {unit|}", "{greasing|service|rfu} {hari ini|$W} {sudah|} {ada|} berapa {unit|yang selesai|}",
        "{apa saja|apa aja|unit apa saja|mana saja|siapa saja} yang {rfu|ready|selesai|service|greasing|bd|breakdown|continue|rusak} {$W}", "{berapa|ada berapa|jumlah|total|banyaknya} {$J|laporan|unit $J|laporan $J|unit yang $J} {$W|}", TAMPIL + " {laporan|semua laporan|} {$J|bd|rfu} {$W|}", TAMPIL + " {semua|} laporan {$W|dari $L|dari $N|tentang $K|yang $J|$K}",
        "laporan {$J|$K|$M} {$W|}", "{yang|unit yang} {$J|$M|$K nya rusak|$K} {$W}", "{unit|laporan} {yang|dengan|tentang|soal|masalah} {$M|$K|$K rusak|$K bocor} {$W|}", "ada {laporan|yang|unit} {$M|$J|$K rusak} {$W|tidak|gak|}", "{unit apa saja|siapa saja|unit mana} yang {$M|$K nya rusak|$K bocor|ganti $K|diganti $K nya} {$W|}",
        "{unit|yang bd|laporan} {di|dari} $L {$W|apa saja|ada berapa|}", "{ada|berapa} {bd|laporan|unit rusak} {di|dari} $L {$W|}", "$J {$W}", "$M {$W}", "berapa {kali|banyak} $M {$W|}", "berapa banyak {laporan|bd|rfu} {yang masuk|} {$W|}", "cari {kata|yang ada kata|laporan yang menyebut|tulisan} {$K|$M|$L}", "yang ada kata $K {$W|}",
        "{laporan|pesan} {terakhir|terbaru|paling baru|barusan}", "{apa|mana} laporan {terakhir|terbaru|yang paling baru}", "$D laporan terakhir", "laporan masuk {$W|hari ini|}", "laporan dari {$N|pak $N} {$W|}", "unit yang {diservice|digreasing|sudah rfu|sudah ready|ready|sudah selesai} {$W|}", "{daftar|list} {$J|laporan|unit $J} {$W|}",
        "tampilkan yang {$J|$M|$K}", "yang {masalah|masalahnya|problemnya|kena} $K {apa|mana|siapa|unit apa} {saja|aja|}", "{barusan|tadi} ada {laporan|} apa {saja|}", "{ada|} laporan apa {barusan|tadi|yang baru}", "berapa yang {$J|rfu|bd|selesai} {$W|}", "sudah berapa {laporan|rfu|bd} {$W|}", "$J berapa {$W|}", "berapa laporan {$W}", "total {bd|rfu|laporan|service} {$W}",
    ],
    "SERING_UNIT": [
        "unit {apa|mana|yang mana|} {yang|} {paling|} {sering|banyak|sering sekali|langganan} {bd|rusak|breakdown|bermasalah|trouble} {$W|}", "unit {terbanyak|tersering} {bd|rusak|breakdown}", "{unit|alat} {paling bermasalah|paling parah|langganan bd|yang sering bermasalah|yang bandel}", "{peringkat|ranking|top|urutan|5 besar|10 besar} unit {bd|rusak|yang sering bd|bermasalah} {$W|}",
        "unit yang {bd|rusak} {berkali kali|lebih dari sekali|berulang|bolak balik|berulang kali} {$W|}", "siapa yang paling sering bd", "unit mana yang harus diperhatikan", "unit mana yang {sering|kerap} {rusak|bd|masuk bengkel} {$W|}", "dt {mana|apa} yang paling sering {rusak|bd}", "unit {yang|} bd terus", "unit {apa|mana} yang {bd|rusak} {paling|ter} banyak {$W|}",
    ],
    "SERING_MASALAH": [
        "{kerusakan|masalah|problem|trouble|keluhan|penyebab bd} {apa|yang mana|mana|} {yang|} {paling|} {sering|banyak|umum} {terjadi|muncul|dilaporkan|} {$W|}", "{kerusakan|masalah|problem} {tersering|terbanyak|terbesar|utama} {$W|apa|}", "{paling|yang paling} {sering|banyak} {rusak|bermasalah|bd} {apanya|bagian apa|komponen apa|di bagian mana|karena apa}",
        "komponen {apa|mana|yang mana} {yang|} {paling|} {sering|banyak} {rusak|bermasalah|diganti|bocor}", "{rata rata|kebanyakan|umumnya|biasanya} {bd|rusak|unit rusak} {karena apa|kenapa|apa masalahnya}", "{penyebab|sebab} {bd|breakdown|kerusakan} {terbanyak|paling sering|utama|yang paling banyak} {$W|}",
        "{peringkat|ranking|top|urutan} {kerusakan|masalah|problem|penyebab bd} {$W|}", "masalah apa saja yang {sering|banyak} {muncul|terjadi} {$W|}", "part apa yang paling sering {diganti|rusak|dipakai}", "kerusakan {apa saja|apa} {$W|yang terjadi}", "{analisa|analisis|pola} {kerusakan|masalah|bd} {$W|}", "kenapa {$W|} banyak {yang|} {bd|unit rusak|rusak} {$W|}", "kenapa {bd|yang rusak} {banyak|sering} {sekali|} {$W|}",
    ],
    "SERING_LOKASI": [
        "{lokasi|tempat|di mana|daerah|area} {mana|yang mana|apa|} {yang|} {paling|} {sering|banyak} {bd|unit rusak|breakdown|kejadian|laporan} {$W|}", "di mana {paling|yang paling} {banyak|sering} {bd|unit rusak|breakdown|terjadi kerusakan} {$W|}", "{lokasi|tempat} {bd|breakdown|kerusakan} terbanyak {$W|}", "bd {paling banyak|terbanyak} di mana {$W|}", "{unit|alat} {paling|} {sering|banyak} {bd|rusak} di mana",
        "sebaran {bd|lokasi bd|kerusakan} {$W|}", "bd {menurut|per|berdasarkan} lokasi {$W|}", "titik rawan {bd|kerusakan|}",
    ],
    "SERING_ORANG": [
        "{siapa|mekanik mana|mekanik siapa} {yang|} {paling|} {banyak|sering|rajin} {mengerjakan|kerja|menangani|memperbaiki|kerjakan unit|perbaiki unit} {$W|}", "mekanik {paling|yang paling} {banyak|sering|rajin|sibuk} {kerja|mengerjakan unit|tugas|} {$W|}", "{peringkat|ranking|urutan} mekanik {$W|}", "berapa unit yang dikerjakan {masing masing|tiap|setiap} mekanik {$W|}",
        "siapa yang paling {sering|banyak} {lapor|kirim laporan|melapor|mengirim laporan} {$W|}", "{daftar|list} mekanik {yang bekerja|yang mengerjakan|yang masuk|} {$W|}", "siapa saja mekanik {yang bekerja|yang kerja|yang tertulis|} {$W|}", "pekerjaan mekanik {$W|}", "jumlah {pekerjaan|unit} per mekanik {$W|}", "siapa saja yang kerja {$W|}",
    ],
    "TERLAMA": [
        "{bd|breakdown|unit} {mana|apa|} {yang|} {paling lama|terlama} {bd|berhenti|rusak|belum selesai|menunggu|} {$W|sekarang|}", "unit {yang|} {paling lama|terlama} {bd|berhenti|rusak|di bengkel|belum rfu}", "{paling lama|terlama} {bd|rusak|berhenti} {unit apa|yang mana|siapa|berapa lama}", "unit yang {sudah|udah} lama {bd|rusak|berhenti|tidak jalan}", "unit yang bd lebih dari {$D jam|sehari|seharian|satu shift|$D hari}",
        "yang {paling lama|terlama} {yang mana|apa|mana|}", "{perbaikan|pengerjaan} {paling lama|terlama} {$W|}", "bd {berhari hari|lama|lebih dari sehari}", "mana yang harus {didahulukan|diprioritaskan|dikejar}", "urutkan {dari|} yang paling lama",
    ],
    "RATA_LAMA": [
        "{rata rata|rata2|rerata|rata-rata} {lama|berapa lama|waktu|durasi} {perbaikan|bd|pengerjaan|breakdown|unit berhenti} {$W|}", "{perbaikan|bd|pengerjaan} {rata rata|rata2|biasanya|umumnya} {berapa lama|berapa jam|makan waktu berapa}", "berapa {lama|jam} {rata rata|rata2} {perbaikan|bd|unit diperbaiki} {$W|}", "{mttr|waktu perbaikan|lama perbaikan} {$W|berapa|rata rata|}", "total {jam|waktu|lama} {bd|breakdown|berhenti} {$W|}", "berapa jam {bd|breakdown|unit berhenti} {$W|semuanya|}",
        "seberapa cepat {mekanik|unit|perbaikan} {selesai|memperbaiki|}", "downtime {$W|berapa|total|}",
    ],
    "BELUM_LENGKAP": [
        "laporan {apa saja|mana|mana saja|yang mana|} {yang|} {belum|tidak|kurang|gak} lengkap {$W|}", "{yang|laporan yang} {kurang|datanya kurang|tidak ada jamnya|belum ada mekaniknya|belum ada lokasinya|tidak ada hm nya|jamnya tidak ada|belum tertulis jamnya}", "ada laporan yang {kurang datanya|belum lengkap|tidak lengkap|perlu dilengkapi}", "laporan {mana|apa} yang {harus|perlu} {dilengkapi|ditanyakan lagi|dikonfirmasi}",
        "cek kelengkapan {laporan|}", "yang {belum|tidak} ada {jam|mekanik|lokasi|hm|problem|nama mekanik|jam mulai|jam selesai} {nya|}", "laporan tanpa {jam|mekanik|lokasi|unit|hm|problem}", "data apa yang {kurang|belum ada}", "siapa yang laporannya {kurang|tidak lengkap|belum lengkap}",
    ],
    "PERLU_CEK": [
        "{pesan|laporan} {apa|mana|apa saja|yang|} {yang|} {perlu|harus} {dicek|cek|diperiksa|saya cek|saya periksa} {$W|}", "{yang|pesan yang} {kamu|asisten|} {ragu|ragukan|belum yakin|tidak yakin|bingung}", "ada {yang|pesan yang} {meragukan|perlu dicek|perlu saya cek|kamu ragukan}", "perlu cek {apa saja|ada berapa|berapa|}", "pesan yang {belum pasti|belum jelas|meragukan}",
        "apa yang {perlu|harus} saya {cek|periksa|putuskan|jawab}", "mana yang {masih|belum} kamu {yakin|bingungkan}", "berapa pesan yang ragu",
    ],
    "BELUM_SALIN": [
        "laporan {apa saja|mana|mana saja|yang|} {yang|} {belum|blm} {disalin|saya salin|dicopy|diinput|masuk sheet|saya input|dipindahkan|dimasukkan ke sheet} {$W|}", "{berapa|ada berapa} {laporan|} {yang|} belum {disalin|diinput|dicopy|saya salin} {$W|}", "{masih ada|ada} {laporan|} yang belum {disalin|diinput|saya masukkan|dicopy}", "yang belum disalin", "sisa laporan yang {harus|perlu} {diinput|disalin|dicopy}",
        "{mana|apa} yang {sudah|udah} {disalin|diinput|dicopy}", "laporan yang sudah saya salin", "apa semua laporan sudah {disalin|diinput|dicopy}", "input saya {sudah|udah} lengkap belum",
    ],
    "TUNGGU_PART": [
        "unit {apa|mana|apa saja|yang|} {yang|} {menunggu|nunggu|tunggu} {part|sparepart|spare part|barang|suku cadang}", "{yang|} {menunggu|nunggu|tunggu} part {apa saja|siapa|unit apa|berapa|}", "part apa {saja|} yang {ditunggu|belum datang|dibutuhkan|diperlukan|kosong}", "{ada|berapa} unit {yang|} {menunggu|nunggu} {part|sparepart}", "waiting part {apa saja|berapa|}", "unit yang {terhambat|tertahan|pending} {karena|gara gara|} part", "apa saja yang ditunggu", "bd karena {part|sparepart} {tidak ada|kosong|belum datang}",
        "kebutuhan part {$W|apa saja|}", "sparepart yang {dibutuhkan|harus dipesan|belum ada}",
    ],
    "BANDING": [
        "{bandingkan|banding|perbandingan|compare} {$W|bd|laporan|} {dengan|sama|vs|dan} {$W|kemarin|minggu lalu|shift sebelumnya}", "{lebih banyak|banyakan|lebih sedikit|naik|turun|meningkat|berkurang} {mana|dari|dibanding|daripada|dari pada|atau} {kemarin|$W|shift lalu|minggu lalu} {tidak|gak|}", "{bd|laporan|rfu} {$W} {lebih banyak|naik|turun|lebih sedikit|meningkat} {dari|dibanding|daripada} {kemarin|$W|}",
        "{shift 1|shift siang} {atau|dan|dengan|vs} {shift 2|shift malam} {lebih banyak mana|banyak mana|bedanya apa|}", "{bd|laporan} {naik|turun} {tidak|gak|kah|atau turun|} {$W|}", "apa bedanya {$W} {dan|dengan} {$W}", "{tren|trend|grafik|perkembangan} {bd|laporan|kerusakan} {$W|}", "{hari|tanggal} {apa|berapa} {yang|} {paling banyak|terbanyak} {bd|laporan}", "{shift|hari} {mana|apa} {yang|} paling {banyak|parah|ramai} {bd|laporan|}",
        "dibanding {kemarin|$W} {gimana|bagaimana|}",
    ],
    "ORANG": [
        "siapa {itu|} {$N|pak $N|mas $N|bang $N|si $N}", "$N itu siapa", "$N {mekanik|bagian|kerja|section|orang} {apa|mana|di mana}", "$N {dari|bagian|section} {mana|apa}", "{apa|unit apa} {saja|} yang {dikerjakan|dipegang|ditangani|diperbaiki} {$N|pak $N} {$W|}", "$N {mengerjakan|kerja|kerjakan|pegang|menangani} {apa|unit apa|apa saja|unit mana} {$W|}", "pekerjaan $N {$W|}", "{laporan|kerjaan|unit} {$N|yang dikerjakan $N} {$W|}",
        "$N {hari ini|$W} {ngapain|kerja apa|mengerjakan apa|pegang unit apa}", "berapa unit yang dikerjakan $N {$W|}", "{jabatan|bagian|posisi} $N {apa|}", "{kenal|tahu} {$N|pak $N} {tidak|gak|}", "$N siapa", "nama lengkap $N", "$N {masuk|kerja} {tidak|gak} {$W|}", "cari {nama|orang|mekanik} $N",
    ],
    "SEMUA": [
        "{jangan|bukan} {cuma|hanya} {shift ini|hari ini} {saja|}, {saya mau|saya ingin|tapi|lihat} {semua|semuanya|keseluruhan}", "{saya|} mau {semuanya|semua laporannya}",
        "{ada|} berapa {banyak|} laporan yang tersimpan", "$S {ada berapa|berapa|apa saja|isinya apa|}", "saya {ingin|mau|pengen|hendak} {bertanya|tanya|menanyakan} {untuk|tentang|soal|mengenai|terkait|dari|} $S", "{pakai|gunakan|dari|berdasarkan|untuk|cek|baca|lihat} $S", "jawab {dari|berdasarkan|pakai} $S", "laporan {tersimpan|yang tersimpan} {sejak kapan|dari kapan|dari tanggal berapa|berapa|sampai kapan}",
        "{data|laporan} {yang kamu punya|yang kamu simpan|yang ada di kamu} {apa saja|berapa|sejak kapan|}", "dari kapan {kamu|laporan|data} {menyimpan|tersimpan|disimpan} {laporan|}", "seberapa banyak {data|laporan} yang {kamu punya|tersimpan|ada}", "{ringkas|rangkum|rekap|simpulkan|analisa} $S", "{apa saja|ada apa saja} {di|dalam} {$S|data kamu|arsip}", "saya mau {semua|semuanya}, bukan {hari ini|shift ini} saja",
        "jangan hanya {shift ini|hari ini}, {semua|semuanya|$S}", "$S", "kamu {menyimpan|punya} laporan {apa saja|dari kapan|berapa banyak}", "bisa {baca|lihat|cek} $S {tidak|gak|}", "tentang $S",
    ],
    "KOMPONEN": [
        "{komponen|major component|sub component|major|component} {apa|yang tepat|yang cocok|yang benar|} {untuk|buat|dari} {$M|$U}", "$M {masuk|input|dimasukkan|pilih} {komponen|major|major component|kode|reason} {apa|mana}", "{kalau|jika} $M {komponennya|majornya|kodenya|reasonnya} apa", "{saran|rekomendasi} {komponen|input|major component} {untuk|} {$M|$U}", "{reason|kode|code|desc code|kode bd} {untuk|buat|dari} $M {apa|}", "$M {masuk ke mana|diinput sebagai apa|pakai kode apa|reasonnya apa}",
        "{input|isi} {komponen|major|sheet} {untuk|} {$M|$U} {apa|bagaimana|}", "komponen $U {apa|}", "major component nya apa {untuk|} {$M|$U}", "di log $M {biasanya|} {masuk|pakai} {apa|komponen apa}",
    ],
    "SAPA": [
        "{halo|hai|hi|hello|hallo|helo|hei|hey|woi|oi|oy|p|ping|tes|test|alo} {asisten|bos|min|bro|kak|pak|semua|}", "selamat {pagi|siang|sore|malam} {asisten|pak|}", "{pagi|siang|sore|malam} {pak|bos|asisten|min|}", "{assalamualaikum|assalamu alaikum|asalamualaikum|salam|ass wr wb}", "{permisi|punten|spada}", "{halo|hai} {apa ada orang|ada orang|kamu di sana|bisa dengar}", "good {morning|evening|afternoon}",
    ],
    "MAU_TANYA": [
        "{halo|hai|pagi|siang pak|malam} {asisten|} {saya|} {mau|ingin} {tanya|bertanya}", "{bisa|boleh|dapat} {kamu|} {bantu|bantuin|tolong} saya {sebentar|dong|}", "{bantu|tolong} {saya|aku}",
        "{saya|aku|sy|} {ingin|mau|pengen|hendak|boleh|numpang|izin|ijin} {bertanya|tanya|nanya|tanya tanya|bertanya sesuatu|tanya sesuatu|nanya dong} {boleh|dong|bisa|sebentar|dulu|sama kamu|ke kamu|}", "{bisa|boleh} {tanya|bertanya|nanya} {tidak|gak|dong|sebentar|sesuatu|}", "{ada yang|ada hal yang|sesuatu yang} {mau|ingin} {saya|} {tanyakan|ditanyakan|tanya}", "{tanya|nanya} {dong|ya|sebentar|}", "{saya|aku} {punya|ada} pertanyaan",
        "{mau|ingin} {ngobrol|chat|diskusi|bicara|konsultasi} {sama kamu|dengan kamu|dong|}", "{bantu|bantuin|tolong bantu} saya {dong|sebentar|}", "saya {butuh|perlu} {bantuan|bantuanmu|dibantu}", "{minta|butuh} tolong {dong|}", "saya ingin {bertanya|tanya} {tentang|soal|mengenai|terkait|untuk} {laporan|unit|bd|laporan bd|unit saya|laporan ini}",
    ],
    "TERIMA_KASIH": [
        "{terima kasih|terimakasih|makasih|makasi|trims|tks|thanks|thank you|thx|suwun|tengkyu} {ya|banyak|asisten|pak|bos|atas bantuannya|infonya|}", "{oke|ok|sip|siap|baik} {terima kasih|makasih|thanks|tks}", "{sangat|} {membantu|berguna} {sekali|}", "{mantap|keren|hebat|bagus|pintar|top} {makasih|terima kasih|sekali|banget|kamu|}", "kamu {hebat|pintar|keren|membantu|baik}",
    ],
    "OKE": [
        "{oke|ok|okay|sip|siap|baik|baiklah|mantap|noted|good|iya|ya|yoi|yes|betul|benar|bener|begitu ya|oh begitu|ooh|oh|hmm|paham|mengerti|ngerti|saya mengerti|sudah|cukup|lanjut} {pak|deh|kalau begitu|saya paham|bos|}", "{ya|iya|oh} {sudah|udah} {kalau begitu|}", "{jadi begitu|oh gitu|gitu ya|begitu rupanya}",
    ],
    "KABAR": [
        "{apa kabar|gimana kabarmu|bagaimana kabarmu|kabar kamu gimana|kabarnya|sehat|sehat selalu} {hari ini|asisten|}", "{lagi|sedang} {apa|ngapain|sibuk apa} {kamu|sekarang|}", "kamu {lagi|sedang} {apa|ngapain|sibuk|kerja}", "{masih|kamu masih} {bangun|hidup|nyala|bekerja|kerja|aktif}", "{capek|lelah|ngantuk} {tidak|gak|} {kamu|}",
    ],
    "SIAPA_KAMU": [
        "{kamu|anda|ini|kau|lu} {siapa|itu siapa|itu apa|ini siapa|apa}", "siapa {kamu|anda|ini|nama kamu|namamu|yang membuat kamu|yang bikin kamu|pembuatmu|penciptamu}", "nama {kamu|anda|mu} siapa", "namamu siapa", "{kamu|anda|ini} {robot|ai|bot|manusia|orang|mesin|program|chatgpt|claude|gemini} {ya|kah|bukan|atau bukan|beneran|}", "apa {kamu|anda|ini} {ai|robot|manusia|chatgpt|claude}", "{kenalkan dirimu|perkenalkan diri|kenalan dong}",
        "kamu {pakai|menggunakan|memakai} {internet|chatgpt|claude|ai apa|model apa|server}", "apa bedanya kamu {dengan|dan|sama} {claude|chatgpt|gemini|ai lain}", "kamu {seperti|sama dengan|secanggih} {claude|chatgpt} {tidak|gak|kah|}", "{pesan|data|chat} saya {dikirim|disimpan|dibaca} {ke mana|di mana|siapa}", "apakah {data|pesan|laporan} saya aman",
    ],
    "BISA_APA": [
        "bantuan", "bantuan dong", "help", "menu", "petunjuk", "panduan pakai",
        "{kamu|anda|asisten|} {bisa|dapat|mampu} {apa|apa saja|apa aja|ngapain|ngapain aja|bantu apa|melakukan apa|menjawab apa}", "{apa|apa saja} {yang|} {bisa|dapat} {kamu|anda|saya} {lakukan|kerjakan|bantu|jawab|tanyakan|bantu jawab}", "{cara|gimana cara|bagaimana cara} {pakai|memakai|menggunakan|bertanya|chat|ngobrol} {kamu|asisten|aplikasi ini|ini|dengan kamu|}", "{help|bantuan|menu|panduan|petunjuk|contoh|contoh pertanyaan|fitur|perintah}", "fungsi {kamu|asisten|aplikasi ini} {apa|}",
        "{kasih|beri|berikan} contoh {pertanyaan|}", "saya {bisa|boleh|harus} tanya apa {saja|}", "apa {gunanya|kegunaan|fungsi} {kamu|asisten|ini}", "kamu {bisa|dapat} {bantu|membantu} {saya|apa|}", "{bingung|saya bingung} {mau tanya apa|cara pakainya|harus apa|}",
    ],
    "PAMIT": [
        "{sudah|udah|cukup} {dulu|sekian|itu saja|segitu dulu} {ya|terima kasih|makasih|}", "{dadah|bye|dah|sampai jumpa|sampai nanti|sampai besok|see you|goodbye}", "saya {pulang|istirahat|tidur|tutup|lanjut kerja|ganti shift} dulu {ya|}", "selamat {tidur|istirahat|bekerja}", "{itu saja|segitu saja|cukup itu saja}", "{tidak ada|gak ada} {pertanyaan|} lagi",
    ],
    "KELUHAN": [
        "saya {chat|tanya|tulis|ketik} {begini|itu|} {tetapi|tapi} {tidak|gak|belum} {ada balasannya|dibalas|dijawab|ada jawaban}", "{chatnya|obrolannya} {tidak|gak} {nyambung|seperti asisten|jelas}",
        "{bukan|bukan itu|bukan begitu|salah|kok salah|itu salah|jawabannya salah|jawabanmu salah} {maksud saya|yang saya maksud|jawabannya|yang saya tanya|}", "{gak|tidak|kok gak|kok tidak} {nyambung|jelas|ngerti|mengerti|sesuai|paham|cocok|benar}", "{kamu|asisten} {tidak|gak|kok tidak|belum} {mengerti|paham|ngerti|nyambung|pintar|membantu|menjawab}", "{bodoh|goblok|payah|jelek|parah|lemot|bego|tolol|ngaco|ngawur|aneh} {kamu|sekali|banget|}",
        "{jawabanmu|jawabannya|balasannya|jawabnya} {tidak|gak|kok tidak|} {nyambung|membantu|jelas|sesuai|aneh|ngawur|benar}", "bukan itu {maksud saya|yang saya tanya|yang saya mau|}", "saya tidak {tanya|bertanya|nanya} {itu|begitu}", "kok {begitu|gitu|aneh} {jawabannya|sih|}", "{kenapa|kok} {tidak|gak} {dijawab|dibalas|ada balasannya|jawab|balas}", "{coba|tolong} {perbaiki|ulangi|jawab lagi|jawab yang benar}", "kamu {salah|keliru|error|rusak}",
    ],
    "ISTILAH": [
        "apa {itu|arti|artinya|arti dari|maksud|maksud dari|kepanjangan|kepanjangan dari|singkatan} $I", "$I {itu apa|artinya apa|apa artinya|apa itu|maksudnya apa|singkatan dari apa|kepanjangannya apa|adalah}", "apa {beda|bedanya|perbedaan|perbedaannya} $I {dan|dengan|sama} $I", "{apa|} fungsi {dari|} $I {apa|}", "{jelaskan|terangkan|definisi} {apa itu|tentang|soal|} $I",
        "saya {belum|tidak} {tahu|paham} {apa itu|arti|} $I", "$I {gunanya|fungsinya|kegunaannya} {apa|untuk apa}", "istilah $I {apa|artinya}", "yang dimaksud $I {apa|itu apa}", "$I sama $I {bedanya apa|beda ya|sama saja}",
    ],
    "PENYEBAB": [
        "{kenapa|mengapa|apa yang membuat|apa yang menyebabkan} {unit|$K|} {bisa|sampai|} $M", "{apa|} penyebab {umum|} $M {apa|apa saja|}", "$M {penyebabnya apa|biasanya kenapa|biasanya karena apa|karena apa|sebabnya apa|kenapa ya}", "{kalau|jika|bila} $M {apa yang harus dicek|cek apa dulu|apa yang diperiksa|harus bagaimana|solusinya apa|gimana|apa yang rusak|perbaikannya apa|tindakannya apa}",
        "{cara|bagaimana cara|gimana cara} {memperbaiki|mengatasi|menangani|mencegah} $M", "{solusi|tindakan|penanganan|langkah perbaikan|pertolongan pertama} {untuk|kalau|} $M", "apa {saja|} yang {harus|perlu|bisa} {dicek|diperiksa|diganti} {kalau|untuk|saat} $M", "$M {bahaya|berbahaya} {tidak|gak|kah|}", "ciri ciri $K {rusak|bermasalah|aus}", "tanda {tanda|} $K {rusak|mau rusak|harus diganti}",
        "{kemungkinan|kira kira} {apa|} {penyebab|sebab} $M",
    ],
    "HITUNG": [
        "{berapa|hitung|tolong hitung|hasil|hitungkan|berapa hasil|} $A {x|kali|dikali|*|+|tambah|ditambah|-|kurang|dikurang|dikurangi|/|bagi|dibagi|:} $A {berapa|=|}", "{selisih|jarak|beda} {jam|waktu|} $T {sampai|dan|ke|dengan|-} {jam|} $T {berapa|berapa lama|berapa jam|}", "{dari|kalau|bd|mulai} {jam|} $T {sampai|ke|s/d|selesai|hingga} {jam|} $T {berapa lama|berapa jam|itu berapa lama|lamanya berapa|durasinya berapa|}",
        "{selisih|beda} {hm|} $A {dan|dengan|ke|sampai} $A {berapa|}", "hm $A {dikurang|kurang|-} $A", "$A persen dari $A", "berapa $A % dari $A", "$T {tambah|+|ditambah} {$D|2|3} jam {jam berapa|}", "{jumlahkan|total dari} $A {,|+|dan} $A {,|+|dan} $A", "berapa menit dari $T {ke|sampai} $T",
    ],
    "CANDA": [
        "{cerita|ceritakan|kasih|bikin|buat|buatkan|ada} {lelucon|cerita lucu|yang lucu|jokes|joke|humor|candaan|tebak tebakan|pantun|pantun lucu} {dong|lagi|}", "{hibur|hiburlah} saya {dong|}", "{bikin|buat} saya {ketawa|tertawa|senyum}", "{pantun|lelucon|tebakan} {lagi|dong|}", "kamu {lucu|bisa bercanda|bisa melucu|punya lelucon} {tidak|gak|juga|}", "{ayo|yuk} bercanda", "main tebak tebakan {yuk|}",
    ],
    "CURHAT": [
        "{ngantuk|capek|bosan|lapar|haus|pusing|lelah|stres|sedih|jenuh|kesal|galau|mager}", "saya {ngantuk|capek|bosan|lapar|pusing|lelah}",
        "{saya|aku|badan saya|} {capek|cape|lelah|ngantuk|pusing|bosan|jenuh|stres|stress|lapar|haus|sedih|kesal|bete|galau|kurang tidur|sakit kepala|tidak enak badan|kurang semangat} {sekali|banget|nih|hari ini|terus|}", "{hari ini|shift ini|malam ini|kerjaan|kerjaan hari ini} {banyak|berat|ramai|melelahkan|sibuk|capek|padat} {sekali|banget|}", "{sudah|udah} {makan|ngopi|istirahat|tidur} {belum|kamu|}",
        "{belum|saya belum} {makan|tidur|istirahat|ngopi}", "{mau|ingin|pengen} {pulang|tidur|libur|ngopi|cuti|makan}", "{kangen|rindu} {rumah|keluarga|anak|istri}", "{banyak|numpuk} {sekali|} {kerjaan|laporan|tugas} {saya|}", "{dimarahi|ditegur|kena marah} {atasan|bos|pengawas} {tadi|}", "{hujan|panas|dingin} {deras|sekali|banget} {di sini|hari ini|}", "{semangat|ayo semangat} {ya|kerja|asisten|}", "temani saya {kerja|begadang|shift malam|ngobrol|}",
        "{senang|bahagia|lega} {sekali|} {hari ini|kerjaan selesai|}", "akhirnya {selesai|libur|pulang}", "lagi {santai|nganggur|tidak ada kerjaan}",
    ],
    "LUAR": [
        "siapa {presiden|gubernur|bupati|menteri|raja} {indonesia|gorontalo|sekarang|amerika|}", "{cuaca|ramalan cuaca} {hari ini|besok|di sini|}", "{besok|hari ini} {hujan|panas} {tidak|gak|}", "{bikin|buatkan} {puisi|lagu|cerpen|gambar}", "{nyanyi|nyanyikan lagu|main game} {dong|}", "ibu kota {jepang|indonesia|australia} {apa|}",
        "{harga|kurs} {emas|dolar|solar|beras|bitcoin} {hari ini|berapa|}", "{resep|cara masak|cara membuat} {nasi goreng|rendang|kopi|kue}", "{berita|kabar} {terbaru|politik|bola|dunia} {hari ini|}", "{skor|hasil} {bola|timnas|pertandingan} {tadi malam|semalam|}", "{terjemahkan|translate|artikan} {ini|kalimat ini|ke bahasa inggris|}", "{buatkan|bikin} {kode|program|website|aplikasi|surat lamaran|email|makalah} {untuk saya|dong|}", "{kapan|tanggal berapa} {lebaran|natal|puasa|gajian|tahun baru}",
        "{apa itu|jelaskan} {gravitasi|demokrasi|inflasi|blockchain|fotosintesis|kecerdasan buatan}", "{siapa|apa} {penemu|pencipta} {lampu|telepon|mobil}", "{jarak|berapa jauh} {ke bulan|jakarta ke bandung}", "{rekomendasi|saran} {film|lagu|makanan|hp|restoran}", "kamu {suka|punya} {pacar|makan apa|warna apa|hobi apa}", "{menurutmu|menurut kamu} {siapa yang menang|tim mana yang bagus}",
    ],
    "KEPINTARAN": [
        "{seberapa|berapa|udah seberapa|sudah seberapa} {pintar|cerdas|tepat|akurat|hebat|jago} {kamu|asisten|sekarang|kamu sekarang}", "{ketepatan|akurasi|tingkat|level|nilai} {kamu|asisten|mu|sekarang|} {berapa|sekarang|}", "kamu {sudah|udah} {pintar|belajar|expert|ahli|cerdas|hebat} {belum|apa saja|sampai mana|}", "{sudah|udah} belajar apa {saja|} {kamu|asisten|}", "apa {saja|} yang {sudah|} kamu {pelajari|tahu|ketahui}",
        "{berapa lama|kapan|butuh berapa lama} {kamu|asisten|dia|} {bisa|akan|jadi|sampai|} {pintar|expert|ahli|paham|jago|cerdas|mahir}", "{berapa lama|sampai kapan} saya {harus|perlu} {mengajari|melatih|ajari|ngajarin} {kamu|asisten|aplikasi ini|}", "{perkembangan|kemajuan|progres} {kamu|asisten|belajar|belajarmu} {bagaimana|gimana|}", "kapan {terakhir|} {kamu|asisten} belajar", "{berapa lama|sampai kapan} saya {harus|} {mengajari|melatih|ajari} {kamu|aplikasi saya|asisten saya|dia} {sampai pintar|sampai expert|}", "berapa persen {ketepatan|akurasi|kamu benar}", "kamu {sering|pernah} salah {tidak|gak|berapa kali|}", "bisakah kamu {dipercaya|diandalkan}",
    ],
    "CARA_AJAR": [
        "saya {mau|ingin} {mengajari|ajari|melatih} kamu mana yang laporan {dan|} mana yang bukan {laporan|}", "{ajari|mengajari} kamu {membedakan|mengenali|memilah} laporan",
        "{bagaimana|gimana|cara|bagaimana cara|gimana cara} {saya|} {mengajari|melatih|ngajarin|mengajar|membuat pintar|memperbaiki} {kamu|asisten|ai ini|dia|}", "{kamu|asisten} {bisa|dapat} {belajar|diajari|dilatih} {tidak|gak|dari mana|bagaimana|}", "{apakah|apa} {kamu|asisten|dia} {belajar|bisa belajar|terus belajar|ingat} {dari saya|dari jawaban saya|sendiri|tiap hari|}", "{saya|aku} {mau|ingin} {mengajari|melatih|ngajarin|ajari} {kamu|asisten|}", "{ajak|mulai|ayo|mari} {latihan|belajar|berlatih}", "{latihan|latih kamu|tanya saya|uji saya|belajar} {dong|sekarang|yuk|}",
        "{jika|kalau} {saya|sudah saya|sudah} {ajari|mengajari|diajari} {kamu|dia|apakah|apakah kamu|apakah dia akan} {langsung tahu|langsung paham|langsung pintar|ingat} {mana yang laporan|yang mana laporan|}", "{yang saya ajari|pelajaran kamu|yang sudah kamu pelajari} {hilang|terhapus|ikut} {tidak|gak|kah|} {kalau update|kalau aplikasi diperbarui|kalau dibagikan|}", "bagaimana {kamu|asisten} {belajar|bisa tahu|jadi pintar}", "{bagaimana|gimana} kalau {kamu|jawabanmu|penilaianmu} salah", "biar kamu {tambah|makin} pintar {bagaimana|gimana|harus apa}",
    ],
    "AJAR_BUKAN": [
        "{yang|pesan|kalimat} {seperti|kayak|begini|model begini|macam} {ini|} {bukan|itu bukan} laporan {: $M|$U perdana rni|: info muatan|}", "{bukan laporan|ini bukan laporan|itu bukan laporan|jangan anggap laporan} {: $U perdana rni|: info muatan 220|: siap pak|: $U rni per jam|}", "{jangan|tidak usah|gak usah|stop} {masukkan|anggap|catat|ambil|baca} {info|pesan|laporan|yang} {rni|muatan|ritase|coaching|overspeed|operasional|ada kata rni|obrolan} {lagi|sebagai laporan|}",
        "{kalau|jika} {ada kata|pesannya|tulisannya|isinya} {rni|muatan|ritase|coaching|overspeed|perdana|kosongan} {itu|berarti|} bukan laporan", "{pesan|yang} {tadi|itu|barusan|terakhir} bukan laporan", "$U {perdana rni|info muatan|antri timbangan|sudah kosongan} {itu|} bukan laporan", "{abaikan|buang|saring|hapus|singkirkan} {pesan|info|yang} {rni|muatan|ritase|coaching|obrolan|seperti itu|begitu}", "saya {mau|ingin} {ajari|mengajari} {pesan yang|contoh|} bukan laporan", "ini bukan laporan", "yang ini bukan laporan",
        "info {muatan|rni|ritase|antrian} bukan {laporan|tugas saya|urusan saya}",
    ],
    "AJAR_LAPORAN": [
        "{yang|pesan|kalimat} {seperti|kayak|begini|model begini|macam} {ini|} {itu|adalah|termasuk|harusnya|} laporan {: $U $M|: $M|}", "{ini|itu} {laporan|adalah laporan|termasuk laporan|harusnya laporan|seharusnya laporan|juga laporan} {: $U $M|: $M $U|}", "{masukkan|catat|simpan|anggap|tambahkan|input} {ini|pesan ini|yang ini|berikut ini|yang seperti ini|} {sebagai|ke|jadi} laporan {: $U $M|: $U rfu|}", "{kalau|jika} {ada kata|pesannya|isinya} {$M|$K|rusak|bocor} {itu|berarti|} laporan",
        "{pesan|yang} {tadi|itu|barusan|terakhir} {itu|} laporan", "harusnya {ini|itu|pesan tadi|yang tadi} {masuk|jadi} laporan", "saya {mau|ingin} {ajari|mengajari} {pesan yang|contoh|} laporan", "{tambah|tambahkan|buat|catat} laporan {: $U $M|baru|manual|$U $M}", "tolong {catat|masukkan} {$U $M|laporan $U}", "yang ini laporan",
    ],
    "TIDAK_MASUK": [
        "{padahal|pedahal|padahal sudah} {banyak|ada} laporan {di grup|dari grup|di wa} {tetapi|tapi} {tidak|belum|masih tidak} ada {laporan yang|yang} {masuk|otomatis masuk|disaring|terbaca|muncul}", "{sudah|udah} banyak laporan {di|dari} grup {tapi|tetapi} {di sini|} {kosong|tidak ada|belum ada}",
        "{kenapa|kok|mengapa} {laporan|laporannya|tidak ada laporan|laporan bd|semua laporan} {tidak|belum|gak|yang|} {masuk|muncul|ada|terbaca|tersaring|kelihatan|otomatis masuk|masuk otomatis} {ya|sih|padahal banyak|padahal di grup banyak|}", "{laporan|laporannya} {tidak|belum|gak} {masuk|muncul|terbaca|ada} {semua|sama sekali|padahal di grup banyak|}", "{kamu|asisten|aplikasi} {tidak|gak|kok tidak|belum} {membaca|baca|menangkap} {grup|pesan|laporan|wa|whatsapp|pesan grup}",
        "{apakah|apa|sudah} {kamu|aplikasi ini|pembacanya|} {membaca|baca|terhubung|tersambung|jalan|bekerja|berfungsi} {grup|ke grup|ke wa|whatsapp|dengan whatsapp|pesan|}", "{pembaca|pembacanya|notifikasi|koneksi} {mati|tidak jalan|berfungsi tidak|terputus|menyala tidak|bekerja}", "kenapa {sedikit|cuma sedikit|cuma satu} laporan {yang masuk|yang ada|}", "{ada|} laporan yang {terlewat|hilang|tidak terbaca|ketinggalan|tidak kamu tangkap} {tidak|gak|}",
        "kenapa kosong", "kok {sepi|kosong} {laporannya|}", "{apakah|apa} {harus|perlu} {buka|membuka} {wa|whatsapp|grup} {dulu|}", "{android|hp} {menyembunyikan|menutup} {pesan|isi pesan}", "tes baca {dong|sekarang|}", "{apakah|} pesan {terakhir|dari grup} {sudah|} {terbaca|masuk|kamu baca}", "{pesan|chat} {di grup|grup} {tidak|gak|belum} {terbaca|masuk|kebaca}",
    ],
    "GRUP": [
        "grup {apa|mana|apa saja|mana saja|yang mana} {saja|} {yang|} {dibaca|kamu baca|dipantau|dipilih|tersambung|dipakai}", "{daftar|list|nama} grup {yang dibaca|yang dipantau|}", "berapa {grup|pesan dari grup|pesan di grup} {yang dibaca|yang kamu baca|}", "dari grup {mana|apa} {saja|} {laporannya|laporan ini|kamu baca|}", "{tambah|tambahkan|baca|pilih|ganti|hapus} grup {lain|baru|laporan|}", "grup mana {yang|} {paling|} {banyak|ramai|aktif} {laporannya|laporan|pesannya|}", "{laporan|bd} per grup",
        "berapa pesan {yang masuk|yang kamu baca|dari grup} {hari ini|$W|}",
    ],
    "ALASAN": [
        "{kenapa|mengapa|kok} {pesan|yang} {ini|itu|tadi} {disaring|dibuang|dianggap bukan laporan|dianggap laporan|masuk laporan|tidak masuk|masuk perlu cek}", "{kenapa|mengapa|kok} $U {tidak masuk|disaring|dianggap bukan laporan|masuk laporan|tidak ada di laporan|tidak masuk laporan}", "{bagaimana|gimana|dari mana} {kamu|asisten} {tahu|menentukan|membedakan|menilai|memilih|memilah} {itu|mana yang|yang mana|} {laporan|laporan atau bukan|yang laporan dan yang bukan|}", "{apa|} {alasannya|dasarnya|alasan kamu} {apa|}",
        "apa saja yang {disaring|kamu buang|kamu saring|dianggap bukan laporan} {$W|}", "{pesan|yang} {disaring|dibuang} {apa saja|ada berapa|}", "{ciri|ciri ciri|kriteria|syarat} laporan {apa|menurut kamu|}", "kenapa kamu {pilih|anggap|bilang} {itu|begitu}", "berapa pesan yang {disaring|dibuang|bukan laporan} {$W|}",
    ],
    "SALIN": [
        "{salin|copy|kopi|copas|salinkan|copykan} {semua|semuanya|laporan|semua laporan|yang belum disalin|laporan bd|laporan rfu|laporan $W|ini|rekap|rekapnya|} {$W|dong|sekarang|}", "{tolong|bisa|} {salin|copy} {laporan|} {$J|$U|$W} {dong|}", "saya {mau|ingin} {salin|copy|menyalin} {laporan|semua|}", "{siapkan|buatkan} {laporan|teks} {untuk|buat} {ditempel|disalin|dikirim|base control|input}", "{kirim|pindahkan|masukkan} {ke sheet|ke base control|ke spreadsheet|ke alat}",
    ],
    "WAKTU": [
        "{jam|pukul} berapa {sekarang|ini|}", "sekarang {jam|hari|tanggal|shift} {berapa|apa}", "shift {berapa|apa} {sekarang|ini|hari ini|}", "{berapa lama lagi|berapa jam lagi|kapan} {ganti|pergantian|selesai|habis|tukar} shift", "sisa {waktu|jam} shift {berapa|ini|}", "{hari|tanggal} {ini|} {hari|tanggal} {apa|berapa}", "shift {1|2|siang|malam} {mulai|dari|selesai} jam berapa", "{tanggal|hari} {berapa|apa} {sekarang|ini}",
    ],
    "LUPAKAN": [
        "{batalkan|batal|urungkan|undo|kembalikan|balikin|cancel} {yang tadi|yang barusan|itu|terakhir|}", "lupakan {yang tadi|itu|pelajaran tadi|contoh tadi|yang barusan|semua|semuanya|}", "{hapus|bersihkan|clear|reset} {obrolan|chat|percakapan|riwayat|riwayat chat} {ini|}", "tidak jadi", "gak jadi", "{salah pencet|salah ketik|salah kirim}", "jangan {diingat|disimpan} {yang tadi|itu|}", "mulai {dari awal|baru|obrolan baru}",
    ],
}

AWAL = ["", "", "", "", "", "", "", "tolong ", "coba ", "eh ", "halo, ", "pak, ", "bos ", "min ", "maaf, ", "permisi, ", "saya mau tanya, ", "mau tanya dong, ", "boleh tanya, ", "saya ingin bertanya, ", "saya ingin bertanya ", "mau tanya ", "asisten, ",
        "hai asisten, ", "kalau boleh tahu, ", "terus ", "lalu ", "oke, ", "ini ", "jadi ", "tolong bantu, ", "saya mau tahu ", "bisa kasih tahu ", "pagi, ", "siang pak, ", "malam, "]
AKHIR = ["", "", "", "", "", "", "", "?", "?", "?", " ?", " dong", " ya", " ya?", " pak", " sih", " min", " bos", " tolong", " kira kira", " nih", " tuh", " dong pak", "...", "!", "??", " tolong dijawab", " menurut data"]
# Maksud pendek yang tidak wajar diberi pembuka seperti "saya mau tanya".
POLOS = {"CANDA", "CURHAT", "HITUNG", "SAPA", "MAU_TANYA", "TERIMA_KASIH", "OKE", "PAMIT", "KELUHAN", "LUPAKAN", "AJAR_BUKAN", "AJAR_LAPORAN"}
SINGKAT = {"yang": "yg", "tidak": ["tdk", "gak", "ga", "nggak"], "sudah": ["sdh", "udah", "udh"], "belum": ["blm", "blom"], "berapa": ["brp", "brapa"], "kenapa": ["knp", "knapa"], "bagaimana": ["gmn", "gimana", "bgmn"], "apa": ["ap", "apaa"], "saja": ["aja", "sj"], "dengan": "dgn", "untuk": ["utk", "buat"],
           "laporan": ["laporn", "lapran", "laporanya", "lpran"], "sekarang": ["skrg", "skrang"], "semua": ["smua", "semuanya"], "saya": ["sy", "sya", "aku"], "kamu": ["km", "kmu", "anda"], "siapa": ["siapaa", "sapa"], "paling": ["plg", "palng"], "sering": ["sring", "serng"], "tampilkan": ["tampilin", "tampilkn"], "unit": ["unt", "unitnya"],
           "mekanik": ["mknk", "mekanix"], "dimana": ["dmn", "dimna"], "mana": ["mn"], "tanya": ["nanya", "tnya"], "ingin": ["pengen", "ingn"], "mau": ["maw", "mo"], "bisa": ["bs", "bsa"], "tolong": ["tlg", "tolng"], "hari": ["hri"], "masih": ["msh", "msih"], "rekap": ["rekp", "rekapan"], "makasih": ["mksh"], "bukan": ["bkn", "bukn"]}


def pilih(pola, r):
    """Memilih acak dari {a|b|c}, dari yang paling dalam."""
    while True:
        m = re.search(r"\{([^{}]*)\}", pola)
        if not m:
            break
        pola = pola[:m.start()] + r.choice(m.group(1).split("|")) + pola[m.end():]
    return re.sub(r"\$([A-Z])", lambda k: isian(k.group(1), r), pola)


def salah_ketik(w, r):
    if len(w) < 4 or not w.isalpha():
        return w
    i = r.randrange(1, len(w) - 1)
    c = r.random()
    if c < 0.35:
        return w[:i] + w[i + 1:]
    if c < 0.6:
        return w[:i] + w[i] + w[i:]
    if c < 0.85:
        return w[:i] + w[i + 1] + w[i] + w[i + 2:]
    return w[:i] + r.choice("aiueonrs") + w[i + 1:]


def ubah(t, r):
    out = []
    for w in t.split(" "):
        k = SINGKAT.get(w)
        if k and r.random() < 0.22:
            w = k if isinstance(k, str) else r.choice(k)
        elif r.random() < 0.035:
            w = salah_ketik(w, r)
        elif r.random() < 0.012:
            continue
        out.append(w)
    return " ".join(out)


def kalimat(maksud, r):
    t = pilih(r.choice(POLA[maksud]), r)
    if maksud not in POLOS:
        t = r.choice(AWAL) + t
    t = t + r.choice(AKHIR)
    if maksud == "SAPA" and r.random() < 0.15:
        t += r.choice([" apa kabar", " saya mau tanya", ""])
    t = re.sub(r"\s+", " ", t).strip()
    return ubah(t, r)


def pesan_grup(n, benih):
    """Kalimat grup buatan dari pembuat data penyaring: laporan dan info (bukan pertanyaan atau obrolan)."""
    out = subprocess.run([sys.executable, "-I", os.path.join(SINI, "../bd-ai/buat_data.py"), str(n * 3), str(benih + 77)], capture_output=True, check=True).stdout.decode()
    hasil = []
    for line in out.splitlines():
        p = line.split("\t")
        if len(p) < 2 or line.startswith("# "):
            continue
        kelas, teks = p[-2], p[-1]
        utama = max(kelas.split(","), key=lambda k: float(k.partition(":")[2] or 1)).partition(":")[0]
        if utama in ("TUGAS", "OBROLAN") or "?" in teks:
            continue
        hasil.append(teks)
        if len(hasil) >= n:
            break
    return hasil


def main():
    n, benih = int(sys.argv[1]), int(sys.argv[2])
    r = random.Random(benih)
    baris = []
    for maksud in POLA:
        lihat = set()
        for _ in range(n * 6):
            t = kalimat(maksud, r)
            if t and t not in lihat:
                lihat.add(t)
                baris.append((maksud, t))
            if len(lihat) >= n:
                break
    baris += [("PESAN", t) for t in pesan_grup(int(n * 1.5), benih)]
    r.shuffle(baris)
    for m, t in baris:
        print(f"{m}\t{t}")


if __name__ == "__main__":
    main()
