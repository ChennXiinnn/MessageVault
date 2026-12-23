#!/usr/bin/env python3
"""Generator data latih AI Penyaring BD.

Semua kalimat dirakit dari kosakata umum. Nomor unit, nama orang, dan nama tempat acak/fiktif; tidak ada pesan,
nomor unit, atau nama asli di sini. Pemakaian: python3 buat_data.py <jumlah> <benih> > data.tsv
Kolom keluaran: label lunak ("BD:1" atau "RFU:0.5,BD:0.5") <TAB> pesan ("\\n" = baris baru)
"""
import os
import random
import re
import sys

KELAS = ["BD", "CONT", "RFU", "RUN", "SERV", "GREAS", "INFO", "HSE", "TUGAS", "OBROLAN"]
R = random.Random()


def pilih(xs):
    return R.choice(xs)


def jadi(t):
    """Menguraikan templat: (a|b) = salah satu, [x] = boleh ada, {slot} = isian."""
    for _ in range(60):
        m = re.search(r"\[([^\[\]]*)\]", t)
        if m:
            t = t[:m.start()] + (m.group(1) if R.random() < 0.5 else "") + t[m.end():]
            continue
        m = re.search(r"\(([^()]*\|[^()]*)\)", t)
        if m:
            t = t[:m.start()] + pilih(m.group(1).split("|")) + t[m.end():]
            continue
        m = re.search(r"\{(\w+)\}", t)
        if m:
            t = t[:m.start()] + str(SLOT[m.group(1)]()) + t[m.end():]
            continue
        break
    return re.sub(r" {2,}", " ", t).strip()


# ------------------------------------------------------------------ unit, jam, tempat, orang
def unit(tipe=None):
    tipe = tipe or R.choices(["DT", "EX", "ADT", "LV", "D", "DZ", "LP", "WT", "ST", "FT", "MG", "VB", "RB", "CP", "CT", "TL", "MH", "EXHJP", "GS"],
                             [46, 18, 9, 6, 3, 2, 3, 3, 2, 1, 2, 1, 1, 1, 1, 1, 1, 1, 1])[0]
    n = R.choice([R.randint(1, 99), R.randint(100, 260), R.randint(100, 260), R.randint(900, 999), R.randint(2000, 4060)])
    if tipe in ("DT",) and n < 90:
        n += 90
    sep = R.choice([" ", " ", " ", "-", "-", "", ""])
    t = tipe if R.random() < 0.5 else tipe.lower() if R.random() < 0.75 else tipe.capitalize()
    if tipe == "LV" and R.random() < 0.3:
        t = pilih(["ABC-LV", "KTR-LV", "ktr lv", "ABC LV"])
    return f"{t}{sep}{n}"


def unit_banyak(k=None):
    k = k or R.choice([2, 2, 3, 3, 4, 5, 6])
    tipe = R.choice(["DT", "DT", "DT", "EX", "ADT", None])
    xs = [unit(tipe) for _ in range(k)]
    if tipe and R.random() < 0.35:
        return xs[0] + pilih([", ", ",", " "]) + pilih([", ", ",", " "]).join(re.sub(r"\D", "", x) for x in xs[1:])
    return pilih([", ", ",", " ", " dan ", "\n", " & "]).join(xs)


def jam():
    h, m = R.randint(0, 23), R.choice([0, 0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55, R.randint(0, 59)])
    s = R.choice([".", ".", ".", ":", ":", ";"])
    a = f"{h:02d}{s}{m:02d}" if R.random() < 0.75 else f"{h}{s}{m:02d}"
    return a + (pilih([" wita", " Wita"]) if R.random() < 0.08 else "")


def jam_teks():
    return pilih(["jam ", "jam ", "", "pukul ", "pkl ", "jm "]) + jam()


def jam_rentang():
    h = R.randint(0, 23)
    return f"{h:02d}.00" + pilih([" - ", "-", " s/d ", " sampai "]) + f"{(h + 1) % 24:02d}.00"


KODE = "KBR LMT SNP GTR BLM PKT TRB MRW SGL DPK NRT WLK".split()
TUJUAN = "RNI ONI HNI ANI HNC ENC QMB".split()


def tujuan():
    return pilih([pilih(TUJUAN), pilih(TUJUAN), pilih(TUJUAN).lower(), pilih(KODE), pilih(KODE).lower(), "kawasan", "IMIP", "ETO", "EFO", "jetty", "crusher", "stockpile", "smelter",
                  "pabrik", "pelabuhan", "stokpile " + pilih("ABCD"), "ROM " + str(R.randint(1, 9))])


def lokasi():
    n = R.randint(1, 8)
    return pilih([f"CE {n}", f"CE{n}", f"ce {n}", f"CW {n}", f"BB {n}", f"km {R.randint(1, 26)}", f"KM {R.randint(1, 26)}", f"km {R.randint(1, 25)},5", "workshop", "Workshop", "pit stop",
                  "parkiran " + pilih(["atas", "bawah", "hauling", "DT", pilih(KODE), "crusher", "depan"]), "quarry", "Quary", "crusher bawah", "crusher atas", "disposal", "disposal utara",
                  "WB", "timbangan " + str(R.randint(1, 32)), "front " + pilih(["utara", "timur", "barat", "selatan"]), "jembatan", f"pos {R.randint(1, 9)}", "tanjakan " + pilih(["tower", pilih(KODE), "pertama"]),
                  "stockpile", "jetty", "fuel station", "pencucian", "pit", "Pit " + pilih("ABCD"), "simpang " + pilih(["tiga", "empat", pilih(KODE)]), "jalan hauling", pilih(KODE), "dumpingan", "settling pond " + str(n),
                  "tikungan km " + str(R.randint(1, 26)), "depan tower", "dekat jembatan"])


NAMA = ("Tono Dedi Yoga Surya Rudi Bayu Wawan Andi Budi Agus Eko Joko Rizal Fajar Ilham Iwan Hendra Arif Dian Sari Asep Ujang Heri Hendri Yusuf Anwar Basri Darwis Fikri Gilang Hamka Irwan Jaya Kadir "
        "Lukman Mansur Nasir Opik Putra Ramli Salim Taufik Umar Wahyu Yanto Zaenal Rahmat Rian Reza Nanda Dimas Aldi Aris Bagus Candra Deni Edi Feri Galih Hasbi Imam").split()


def nama():
    n = pilih(NAMA)
    return n if R.random() < 0.6 else n.lower()


def nama_banyak():
    return pilih([", ", ",", " ", " & ", " dan "]).join(nama() for _ in range(R.choice([1, 2, 2, 3])))


def sebut():
    if R.random() < 0.4:
        return "@+62" + str(R.choice([811, 812, 813, 821, 822, 823, 852, 853])) + "".join(str(R.randint(0, 9)) for _ in range(8))
    return pilih(["@", "@~", "@~ "]) + nama() + pilih(["", "", " " + nama()])


def orang():
    return pilih(["pak", "pak", "pak " + nama(), "bang", "bos", "om", "mas", "ndan", "komandan", "pak GL", "pak pengawas", "rekan", "pak foreman", sebut()])


def pos():
    return pilih([str(R.randint(1, 12)), f"{R.randint(1, 5)},{R.randint(6, 12)}", f"{R.randint(1, 5)}&{R.randint(6, 12)}", f"{R.randint(1, 4)} dan {R.randint(5, 10)}"])


def sisi():
    return pilih(["kiri", "kanan", "LH", "RH", "lh", "rh", "depan", "belakang", "depan kiri", "belakang kanan", "sebelah kiri", "sebelah kanan"])


# ------------------------------------------------------------------ kerusakan & pekerjaan
GEJALA = [
    ("(rem|brake|rem depan|rem belakang|rem tangan|hand brake|parking brake|rem kaki|break)", "blong|kurang pakem|tidak pakem|bunyi|macet|lengket|panas|tidak berfungsi|keras|bocor|tidak makan|kurang|los|dalam sekali|nyangkut|problem|tidak normal"),
    ("(kampas rem|lining brake|lining pos {pos}|kampas pos {pos}|kampas {sisi})", "habis|aus|tipis|limit|lepas|pecah|tinggal sedikit|bunyi"),
    ("(ban|ban pos {pos}|tyre pos {pos}|ban {sisi}|tyre|ban dalam pos {pos}|ban luar)", "bocor|kempes|pecah|meletus|robek|sobek|gundul|aus|kurang angin|low pressure|leak|benjol|gembos|kena batu|tertusuk besi|goyang"),
    ("(hose|selang|hose hidrolik|hose boom|hose arm|hose bucket|selang angin|hose dump|hose tilt|selang oli|hose breaker|hose radiator|hose travel|hose grease|hose swing)", "bocor|pecah|putus|leak|lepas|rembes|retak|menetes|jebol|gesek"),
    ("(engine|mesin)", "mati sendiri|tidak bisa hidup|overheat|panas|low power|noise|bunyi kasar|tersendat|getar|rembes oli|berasap putih|tiba tiba mati|rpm turun|tidak bisa start|brebet|kasar|over heat|susah hidup|pincang|mati total|off"),
    ("(turbo|blower turbo)", "bunyi|rembes oli|lepas|lemah|noise|siul"),
    ("(radiator|air radiator|coolant)", "bocor|habis|rembes|kurang|low|mendidih|cepat habis|leak"),
    ("(transmisi|T/M|t/m|gigi|persneling|perseneling)", "problem|susah masuk|keras|tidak mau masuk|slip|rontok|bunyi|nyangkut|los|loncat|macet di gigi {satu}|error|abnormal|kasar|tidak bisa mundur|tidak respon"),
    ("(kopling|clutch|master kopling|disc clutch|booster kopling)", "habis|slip|keras|bocor|tidak bisa bebas|dalam|macet|rusak|limit|getar"),
    ("(retarder|exhaust brake|engine brake)", "tidak menahan|tidak nahan|tidak berfungsi|lemah|error|low|kurang menahan|problem|aktif sendiri|leak"),
    ("(gardan|differential|diff|propeller shaft|propeller|center joint)", "bunyi|patah|lepas|rembes|goyang|getar|bocor|noise|hilang baut|longgar"),
    ("(seal hub pos {pos}|seal hub|final drive|hub pos {pos}|oring final drive)", "bocor|leak|rembes|panas|bunyi"),
    ("(baut roda|bolt roda|baut roda pos {pos}|wheel nut|baut|bolt propeller|baut mounting|center bolt|baut bucket|baut track shoe)", "patah|longgar|lepas|hilang|kendor|putus|patah {satu}|broken|mising|tinggal {satu}"),
    ("(per|spring|per {sisi}|spring no {satu}|torque rod|bantalan spring|stabilizer|shock|suspensi)", "patah|aus|oblak|geser|hilang|bunyi|pecah|lepas|broken|mati|keras"),
    ("(setir|steering|tie rod|draglink|kemudi|power steering)", "berat|oblak|goyang|getar|lari sebelah|tidak lurus|bunyi|bocor|keras|longgar"),
    ("(lampu|lampu kerja|work lamp|headlamp|lampu utama|lampu stop|lampu rem|lampu sein {sisi}|sein|rotary|lampu rotary|lampu kabut|lampu mundur|lampu belakang|worklamp|lampu {sisi}|stop lamp|fog lamp|lampu tangga)", "mati|off|tidak menyala|tidak nyala|putus|pecah|mati sebelah|mati satu|redup|kedip kedip|problem|konslet|mati semua|lepas"),
    ("(aki|battery|baterai|accu)", "tekor|soak|drop|lemah|tidak isi|habis|hilang|kendor|tidak ngisi"),
    ("(alternator|dinamo|dinamo starter|starter|motor starting|pengisian)", "tidak berfungsi|mati|problem|terbakar|bunyi|tidak ngisi|lemah|rusak|tidak mau putar"),
    ("(AC|ac|ac kabin|blower ac|freon)", "tidak dingin|panas|mati|bocor|hot|problem|kurang dingin|tidak keluar angin|not cold|bau|habis"),
    ("(klakson|horn|alarm mundur|wiper|power window {sisi}|kaca {sisi}|speedometer|spidometer|hour meter|radio|GPS|gps|washer|kamera mundur|sabuk pengaman unit)", "mati|tidak bunyi|tidak berfungsi|rusak|error|off|tidak jalan|macet|tidak bisa naik|tidak bisa turun|problem|putus|lepas|hilang|patah"),
    ("(monitor|panel|indikator engine|indikator oli|indikator rem|indikator ABS|check engine|kode error)", "menyala|nyala|error|muncul|mati|menyala merah|tidak hilang|kedip kedip|menyala terus|muncul di monitor"),
    ("(oli engine|oli mesin|oli hidrolik|oli transmisi|oli retarder|oli gardan|oli|oil hyd|minyak rem)", "bocor|rembes|menetes|kurang|low|habis|netes|leak|berkurang|keluar terus|muncrat"),
    ("(angin|tekanan angin|angin rem|air pressure|tabung angin)", "bocor|tidak mau naik|tekor|drop|kurang|low|lemah|lambat naik|tidak cukup|habis terus|tidak isi|leak"),
    ("(chamber rem|chamber pos {pos}|air dryer|kompresor angin|valve angin|selang chamber)", "bocor|rusak|macet|lepas|leak|pecah|bunyi angin"),
    ("(vessel|bak|tailgate|tail gate|pintu vessel|hoist|silinder dump|lock manual tail gate|cylinder hoist)", "tidak bisa naik|tidak bisa turun|lambat|retak|bengkok|tidak bisa dikunci|kendor|bocor|lepas|patah|macet|putus|berat naik|miring"),
    ("(bucket|kuku bucket|tooth bucket|adaptor bucket|pin bucket|lock pin bucket|cutting edge)", "lepas|hilang|patah|aus|retak|longgar|missing|goyang|jatuh|putus"),
    ("(boom|arm|stick|silinder boom|silinder arm|cylinder bucket|silinder blade|blade|ripper|silinder tilt)", "retak|bocor|rembes|lemah|lambat|patah|tidak bisa naik|turun sendiri|crack|leak|lambat naik|bengkok"),
    ("(swing|swing motor|travel|travel motor|travel {sisi}|final drive travel)", "lemah|lambat|bunyi|bocor|tidak bisa|jalan sendiri|noise|macet|error|tidak kuat|berat sebelah"),
    ("(track|rante|track shoe|track link|roller|carrier roller|idler|sprocket|track {sisi}|undercarriage)", "putus|kendor|lepas|patah|macet|aus|keluar jalur|bunyi|longgar|hilang baut|anjlok"),
    ("(spion {sisi}|kaca depan|kaca {sisi}|pintu kabin|pintu {sisi}|handle pintu|jok operator|kursi operator|spakbor {sisi}|bumper|tangga naik|pijakan|cover engine|kap mesin)", "pecah|retak|lepas|patah|hilang|rusak|tidak bisa dikunci|bengkok|tidak bisa dibuka|goyang|penyok|jatuh"),
    ("(fuel filter|filter solar|water separator|racor|injector|nozzle|pompa solar|tangki solar|saluran solar|fuel line)", "buntu|kotor|bocor|rembes|netes|rusak|tersumbat|masuk angin|kemasukan air|problem"),
    ("(knalpot|muffler|manifold|pipa exhaust)", "lepas|bocor|patah|bunyi keras|pecah|copot|retak"),
    ("(kabel|wiring|kabel lampu|kabel aki|sekring|fuse|relay|soket|kabel starter)", "putus|terbakar|konslet|korslet|lepas|gosong|rusak|digigit tikus|terkelupas|panas"),
    ("(v-belt|vbelt|fan belt|kipas|tensioner|belt ac|water pump)", "putus|slip|kendor|bunyi|pecah|rusak|bocor|aus|longgar"),
    ("(pompa air|water pump tank|sprayer|genset|tiang lampu|winch|sling|pto)", "tidak nyedot|tidak keluar|mati|macet|putus|rusak|tidak mau hidup|bocor|tidak bisa naik|lemah"),
    ("(bracket {sisi}|braket|dudukan tangki|bracket spion|chassis|rangka|dudukan aki|guard|undercover|mounting engine)", "retak|patah|lepas|crack|bengkok|longgar|broken|goyang"),
    ("(autolube|nipple greasing|pompa grease|line autolube)", "tidak keluar|buntu|error|lepas|patah|tidak jalan|bocor|putus"),
    ("(pedal gas|gas|akselerator|rpm)", "lengket|tidak naik|hilang|nyangkut|tidak respon|turun sendiri|naik turun|tidak stabil|mentok"),
]

KALIMAT_RUSAK = """tidak bisa start|can't start|cant start|low power|tidak ada tenaga|kurang tenaga|asap hitam|keluar asap putih|asap tebal dari engine|mogok|mogok tidak bisa jalan|tidak bisa jalan|unit mati total|tidak mau hidup
susah start|ngempos di tanjakan|tidak kuat nanjak|tidak bisa mundur|tidak bisa maju|jalan pelan tidak bisa kencang|bunyi keras di bagian bawah|bunyi aneh di mesin|bunyi kasar di roda {sisi}|getar kalau dibawa lari
ada bocoran di bawah mesin|ada tetesan oli|ada rembesan oli di (hub|transmisi|swing|gardan|karter|silinder|final drive)|banyak oli keluar|kebocoran oli di pos {pos}|ada kebocoran angin|kebocoran coolant|solar rembes di (tangki|filter)
suhu naik|temperatur tinggi|suhu mesin naik terus|indikator (engine|oli|rem|suhu|transmisi|aki|abs) (menyala|nyala|merah|muncul)|kode error (di monitor|muncul|e{satu}{satu})|check engine nyala|layar monitor mati|monitor blank
bau hangus|bau kabel terbakar|terbakar di bagian engine|keluar api dari knalpot|air radiator (habis|muncrat|mendidih)|mesin tidak mau mati|gas tidak balik|putaran mesin tidak stabil|vessel tidak bisa turun|vessel macet di atas
nabrak tanggul|menabrak tebing|tabrakan dengan {unit}|disenggol {unit}|terguling|terbalik|amblas di disposal|amblas tidak bisa keluar|kecelakaan|insiden di {lokasi}|masuk parit|terperosok|keluar jalur dan miring|kena longsoran batu
aki hilang|dongkrak hilang|apar kosong|apar expired|kotak p3k tidak ada|operator tidak bisa buka pintu|kunci kontak patah|kunci kontak rusak|tidak bisa pindah gigi|gigi tidak mau masuk|double aktif sendiri|high low tidak masuk
minta adjust brake|minta stel rem|minta stel kopling|minta tambah angin ban|minta tambah oli hidrolik|minta tambah oli retarder|minta isi freon|perlu ganti ban|perlu ganti lampu|perlu stel rem|minta cek kebocoran oli|minta cek bunyi di roda
stel rem|adjust brake|add oil hyd|tambah coolant|tambah angin ban pos {pos}|ganti lampu {sisi}|ganti ban pos {pos}|cek kebocoran angin|cek bunyi mesin|cek lampu mati|cek rem|perbaiki lampu|repair lampu kerja""".replace("\n", "|").split("|")
# potongan yang terpecah oleh "(a|b)" di dalam kalimat digabung lagi


def _gabung(xs):
    out, buf = [], ""
    for x in xs:
        buf = buf + "|" + x if buf else x
        if buf.count("(") == buf.count(")"):
            out.append(buf)
            buf = ""
    return out


KALIMAT_RUSAK = _gabung(KALIMAT_RUSAK)


def rusak():
    if R.random() < 0.68:
        k, g = pilih(GEJALA)
        a, b = jadi(k), jadi(pilih(g.split("|")))
        t = f"{a} {b}" if R.random() < 0.85 else f"{b} {a}"
        if R.random() < 0.18:
            t += " " + sisi()
        return t
    return jadi(pilih(KALIMAT_RUSAK))


def rusak_banyak():
    return pilih([", ", ",", " dan ", " & ", ", sama ", " + "]).join(rusak() for _ in range(R.choice([1, 1, 1, 1, 2, 2, 3])))


BARANG = """oli engine|filter oli|fuel filter|filter solar|water separator|racor|air cleaner|kampas rem|lining brake pos {pos}|ban pos {pos}|tyre pos {pos}|ban {sisi}|hose boom|hose arm|hose hidrolik|hose bucket|selang angin|seal hub|oring final drive
v-belt|fan belt|alternator|dinamo starter|aki|battery|bohlam|lampu {sisi}|bohlam H4|lampu kerja|rotary lamp|sekring 10A|fuse|relay retarder|relay|sensor speed|sensor suhu|spion {sisi}|kaca {sisi}|klakson|wiper|baut roda pos {pos}
bolt propeller|per no {satu}|spring|torque rod|tie rod|master kopling|disc clutch|booster rem|chamber pos {pos}|turbo|water pump|radiator|hose radiator|injector|nozzle|tooth bucket|kuku bucket|pin bucket|adaptor|track shoe|roller|seal silinder|silinder boom
packing exhaust|bracket lampu|kompresor ac|freon|filter ac|condensor|selenoid|valve angin|air dryer|power window|kabel starter|soket lampu|nipple grease|bearing roda|cross joint|bantalan spring|gasket|cylinder head|engine assy|transmisi assy|motor swing|pompa hidrolik""".replace("\n", "|").split("|")

KERJA = """ganti {barang}|ganti {barang}|ganti {barang}|replace {barang}|replace {barang} {satu} pcs|penggantian {barang}|pasang {barang}|pasang {barang} baru|instal {barang}|repair {barang}|perbaiki {barang}|perbaikan {barang}|las bracket {sisi}|welding {barang}|bongkar {barang}
adjust brake|adjust brake all|stel rem|stel kopling|adjust clutch|adjust tail gate|adjust track|kencangkan baut {sisi}|retorque bolt {barang}|tightening bolt roda|tambah oli retarder {satu} liter|add oil hyd {satu} L|add oil engine|top up coolant|tambah coolant {satu} liter
tambah angin ban pos {pos}|bleeding|bleeding solar|cleaning air cleaner|clean up filter ac|cleaning radiator|flushing radiator|repair wiring lampu|rewiring|reset error|cek kebocoran|cek charging|ground test|ground test aman|tambal ban|rolling ban|isi freon|charging aki|jumper aki
ganti oli mesin|ganti oli transmisi|ganti filter semua|overhaul engine|turunkan transmisi|turunkan mesin|pasang mesin|pasang transmisi|reseal silinder|swap {barang}|lumasi tie rod|crimping hose|poles kaca|potong baut patah""".replace("\n", "|").split("|")


def kerja():
    return jadi(pilih(KERJA))


def kerja_banyak():
    return pilih([", ", ",", " dan ", " & ", " + ", "\n- "]).join(kerja() for _ in range(R.choice([1, 1, 1, 2, 2, 3])))


def mp():
    return pilih(["mp ", "MP ", "mekanik ", "mp: ", "MP : ", "oleh ", "by "]) + nama_banyak()


BARANG += ["kursi operator", "operator seat", "seat operator", "jok operator", "lock manual tail gate", "karet v-stay", "rubber torque rod", "front glass", "kaca front", "festo", "gear box steering", "tutup radiator", "tombol start", "layar monitor", "switch lampu", "devider autolube", "final drive", "mounting engine"]

UMUM = """jaga malam|ikut rombongan|dicari pak {nama}|punya {nama}|baru|lama|yang kemarin|yang tadi|dengan {unit}|bersama {unit}|sama {unit}|sudah di depan|di belakang|sebentar lagi|nanti sore|dari tadi pagi|sampai pagi|mulai besok|untuk tamu|untuk rapat|ke kampung|warna merah|nomor lambung baru|stiker baru|sudah ditimbang|belum ditimbang|bawa tamu|dipakai rapat|jemput tamu
sudah laporan|belum lapor|tidak dengar radio|radio channel {satu}|sudah dihubungi|tidak ada di tempat|ada di depan kantor|di area sebelah|jalan pelan pelan saja|duluan|belakangan|paling depan|urutan {satu}|bagian kiri|sebelah kanan jalan|satu rombongan|dua orang|tim malam|tim siang|shift berikutnya|sudah tercatat|belum tercatat|masuk daftar|di luar daftar""".replace("\n", "|").split("|")


def asing():
    """Kata karangan, supaya kata yang tidak dikenal tidak otomatis dianggap kerusakan."""
    k = "".join(R.choice("bcdfghjklmnprstw") + R.choice("aiueo") for _ in range(R.randint(2, 4)))
    return k + R.choice(["", "", "n", "r", "s", "k", "ng"])


SERVIS = ["service", "service PS {satu}", "PS {satu}", "ps{satu}", "PS 250", "PS 500", "service 250", "service 500", "service 1000 jam", "servis", "servis berkala", "periodic service", "PM 250", "PM 500", "pm 1000", "service ps {satu}", "P/S 2000", "service rutin", "midlife",
          "service {satu}50 jam", "periodical service", "service besar", "rolling tyre", "PS{satu}"]
GREASE = ["greasing", "general greasing", "greasing & inspeksi", "greasing dan inspeksi", "greasing inspeksi", "gresing", "greasing all nipple", "greasing general", "inspeksi", "inspeksi harian", "daily greasing", "GG", "greasing + tambah oli hyd {satu} L", "greasing & inspection",
          "greasing breaker", "inspeksi autolube", "general greasing & adjust track", "greasing bucket", "inspeksi rutin", "greasing + cleaning tangki", "sch greasing"]

SLOT = {
    "unit": unit, "units": unit_banyak, "jam": jam, "jamt": jam_teks, "rentang": jam_rentang, "tujuan": tujuan, "lokasi": lokasi, "nama": nama, "namas": nama_banyak, "sebut": sebut, "orang": orang,
    "pos": pos, "sisi": sisi, "satu": lambda: R.randint(1, 9), "dua": lambda: R.randint(10, 99), "tiga": lambda: R.randint(100, 260), "ton": lambda: f"{R.randint(24, 45)}" + pilih(["", ",5", ".2"]),
    "hm": lambda: pilih([str(R.randint(1000, 20000)), f"{R.randint(1000, 20000)}.{R.randint(0, 9)}", f"{R.randint(1000, 20000)},{R.randint(0, 9)}"]),
    "rusak": rusak, "rusaks": rusak_banyak, "kerja": kerja, "kerjas": kerja_banyak, "barang": lambda: jadi(pilih(BARANG)), "mp": mp,
    "servis": lambda: jadi(pilih(SERVIS)), "grease": lambda: jadi(pilih(GREASE)),
    "tgl": lambda: pilih([f"{R.randint(1, 28):02d}/{R.randint(1, 12):02d}/2026", f"{R.randint(1, 28)}-{R.randint(1, 12)}-26", f"{R.randint(1, 28)} " + pilih(["Januari", "Maret", "Mei", "Juli", "Desember", "Nov", "Okt"]) + " 2026",
                          f"{R.randint(1, 28):02d}.{R.randint(1, 12):02d}.2026", f"{R.randint(1, 28):02d},{R.randint(1, 12):02d},2026"]),
    "hari": lambda: pilih(["Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Jum'at", "Sabtu", "Minggu"]),
    "shift": lambda: pilih(["day", "night", "1", "2", "siang", "malam", "1 (day)", "2 (night)", "Day", "Night"]),
    "material": lambda: pilih(["ore", "sapro", "limonit", "limo", "saprolit", "OB", "batu", "slag", "tanah", "boulder", "material", "pasir", "saprolite", "limonite", "tailing"]),
    "asing": asing, "verba": lambda: pilih(["ganti", "replace", "repair", "perbaiki", "perbaikan", "install", "instal", "pasang", "adjust", "stel", "welding", "las", "cleaning", "cek", "check", "add", "tambah", "tightening", "kencangkan", "reseal", "bongkar", "swap", "flushing"]),
    "partasing": lambda: jadi(pilih(["{asing}", "{asing}", "{asing} {sisi}", "{asing} assy", "{asing} {satu} pcs", "{asing} {satu}pcs", "{asing} pos {pos}", "{asing} pos {pos}/{satu} baru", "{asing} {barang}", "{barang} {asing}", "component & attachment", "component & attachment visual", "{asing} & {asing}"])), "umum": lambda: jadi(pilih(UMUM)),
    "persen": lambda: R.choice([10, 20, 30, 40, 50, 60, 70, 80, 90]),
    "tipe": lambda: pilih(["DT", "EX", "ADT", "LV", "dozer", "dt", "ex", "exca", "unit", "WT", "grader"]),
}

# ------------------------------------------------------------------ templat laporan
T = {}
T["BD"] = """{unit} {rusaks}|{unit} {rusaks}|{unit} {rusaks}|{unit} {rusaks} [di] {lokasi}|{unit} BD {rusaks}|{unit} BD {rusaks} {jamt}|{unit} bd {rusaks} di {lokasi}|{unit} breakdown {rusaks}|{unit} BD|BD {unit}|bd {unit} {rusaks}|{unit} break down
{rusaks} {unit}|{unit} trouble|{unit} trouble {rusaks}|{unit} rusak|{unit} mogok di {lokasi}|{unit} stop di {lokasi} {rusaks}|{unit} [posisi] {lokasi} {rusaks}|{unit} problem {rusaks}|{unit} kendala {rusaks}|{unit} masalah {rusaks}
(lapor|izin lapor|ijin info|info|izin|mohon maaf) {orang} {unit} {rusaks}|{orang} {unit} {rusaks}|{unit} {rusaks} mohon (bantuan|bantuannya|mekanik|penanganan|dicek|arahan)|{unit} {rusaks} (tolong|minta) mekanik [merapat]|{unit} {rusaks} butuh (mekanik|tyreman|elektrik|welder)
tolong mekanik {unit} {rusaks} di {lokasi}|minta mekanik [ke] {lokasi} {unit} {rusaks}|{sebut} {unit} {rusaks} tolong (dicek|ditangani|dibantu)|{unit} {rusaks} {sebut}|{unit} masuk workshop {rusaks}|{unit} dibawa ke workshop {rusaks}|{unit} ke pit stop {rusaks}
{unit} {jamt} {rusaks}|{unit} {rusaks} {jamt} [posisi {lokasi}]|{unit} start BD {jam} {rusaks}|{unit} HM {hm} {rusaks}|{unit} hm {hm} {rusaks} {lokasi}|keluhan {unit} {rusaks}|keluhan operator {unit}: {rusaks}|temuan p2h {unit} {rusaks}|temuan {unit} {rusaks}
{unit} {rusaks} unit (stop|parkir|berhenti|saya parkir|diparkir) di {lokasi}|{unit} tidak bisa (operasi|beroperasi|jalan|dipakai) {rusaks}|{unit} {rusaks} (belum ada mekanik|menunggu mekanik|mekanik belum datang)|unit {unit} {rusaks}|unit saya {unit} {rusaks}
{unit} (muatan|sementara muat|waktu dumping|saat hauling|di antrian) {rusaks}|{unit} posisi muatan {rusaks} di {lokasi}|{unit} kosongan {rusaks}|dari {jamt} {unit} {rusaks}|{unit} {rusaks} lagi|{unit} {rusaks} dari tadi (pagi|malam|siang)|sekarang {unit} {rusaks}
Laporan BD {unit} {rusaks} [{jamt}]|laporan kerusakan {unit} {rusaks}|report BD {unit} {rusaks}|{unit} : {rusaks}|{unit} = {rusaks}|{unit}\\n{rusaks}|{unit}\\n{rusaks}\\n{lokasi}|{unit}\\nBD {jam}\\n{rusaks}\\n{lokasi}|Unit {unit}\\nKendala {rusaks}\\nLokasi {lokasi}
{unit} (minta|perlu|tolong) {kerja}|{unit} {rusaks}, perlu {kerja}|{unit} insiden di {lokasi}, {rusaks}|{unit} (nabrak|tabrak|menyenggol) (tanggul|tebing|{unit}|rambu|tiang) {lokasi}|{unit} (terguling|terbalik|amblas|masuk parit) di {lokasi}|{unit} kehabisan solar di {lokasi}
{unit} {asing} (bocor|patah|pecah|rusak|putus|longgar|lepas|retak|macet|error|bunyi|aus|terbakar)|{unit} {asing} {sisi} (bocor|patah|rusak|lepas|retak|aus)|{unit} (cant|can't|cannot) (start|star|running)|{unit} LO {satu}|{unit} adjust pressure ban pos {pos}|{unit} tyre pos {pos} low pressure
unit {tiga} {rusaks}|{tiga} {rusaks} di {lokasi}|{tiga} BD {rusaks}|{unit} BD {rusaks}, {unit} BD {rusaks}|{unit} {rusaks}\\n{unit} {rusaks}|Update BD\\n- {unit} {rusaks}\\n- {unit} {rusaks}\\n- {unit} {rusaks}"""

T["RFU"] = """{unit} RFU|{unit} rfu {jamt}|{unit} RFU {jam} {kerjas}|{unit} ready|{unit} ready {jamt}|{unit} ready {jamt}, {kerjas}|{unit} sudah ready|{unit} sudah ready {kerjas}|{unit} sudah RFU {jamt}|RFU {unit}|RFU {unit} {kerjas} {jamt}|{unit} done {kerjas}|done {unit} {kerjas}
{unit} selesai {kerjas}|{unit} selesai {kerjas} {jamt}|{unit} selesai (perbaikan|diperbaiki|dikerjakan)|{unit} (sudah selesai|sudah beres|beres|kelar) {kerjas}|perbaikan {unit} selesai|{unit} finish {jam} {kerjas}|{unit} sudah normal [kembali]|{unit} normal kembali {kerjas}
{unit} sudah bisa (jalan|operasi|beroperasi|dipakai) [lagi|kembali]|{unit} sudah bisa jalan kembali {kerjas}|{unit} sudah (jalan|operasi) (lagi|kembali) [setelah] {kerjas}|{unit} siap (operasi|pakai) [{kerjas}]|{unit} siap operasi kembali|{unit} {kerjas} RFU {jamt} {mp}|{unit} {kerjas} {jamt} rfu
{unit} {kerjas} selesai [{jamt}] [{mp}]|{unit} {kerjas} sudah ready {mp}|{unit} RFU {mp}|{unit} ready {jam}\\n{kerjas}\\n{mp}|{unit}\\nRFU {jam}\\n{kerjas}|{units} RFU|{units} sudah ready|{unit} aman sudah {kerjas}|{unit} sudah {kerjas}, unit ready|{unit} sudah {kerjas} ground test aman
update {unit} RFU {jamt}|update {unit} sudah ready|info {unit} RFU {jamt}|{orang} {unit} sudah ready|{orang} {unit} RFU {kerjas}|{unit} RFU, unit (sudah diserahkan ke operator|kembali operasi|bisa dipakai|silakan dipakai)|{unit} (lampu|rem|ac|ban|klakson|swing) sudah (normal|aman|nyala|bisa|bagus|dingin|oke)
{unit} {kerjas}, unit ready|{unit} tyre pos {pos} sudah diganti|{unit} ban sudah diganti ready|{unit} RFU sudah {kerja} tapi temuan {rusak} dilanjut besok|laporan RFU {unit} {kerjas}|Laporan unit {unit} RFU {jam} {kerjas}|{tiga} sudah ready {kerjas}|{tiga} RFU {jam}
{unit} rfu lanjut (operasi|hauling|RNI|muat)|{unit} sudah ready silahkan operator merapat|{unit} BD {jam} RFU {jam} {kerjas}|{unit} {jam} s/d {jam} {kerjas} rfu|{unit} problem {rusak} sudah {kerja} rfu|{unit} {rusak} sudah {kerja} [unit ready]|{unit} RFU\\n{unit} RFU"""

T["RFU"] += """
{unit} {verba} {partasing}, {kerja}|{unit} RFU {verba} {partasing}|{unit} ready {jam} {verba} {partasing}|{unit} {verba} {partasing} selesai|{unit} sudah {verba} {partasing}|{unit} done {verba} {partasing} {mp}|{unit} selesai {verba} {partasing} {jamt}|{unit} RFU {jam}\\n{verba} {partasing}\\n{kerja}|{unit} {verba} {partasing} {mp}"""

T["CONT"] = """{unit} continue|{unit} continue {kerjas}|{unit} lanjut (besok|shift malam|shift siang|besok pagi|shift 2|shift berikutnya) {kerjas}|{unit} {kerjas} lanjut (besok|shift malam|shift siang|nanti malam)|{unit} masih proses|{unit} masih proses {kerjas}|{unit} masih dikerjakan
{unit} masih (dibongkar|perbaikan|pengerjaan|ditangani|di workshop) [{kerjas}]|{unit} menunggu part|{unit} menunggu part {barang}|{unit} tunggu part {barang} [dari gudang]|{unit} w/p {barang}|{unit} waiting part {barang}|{unit} W/P|{unit} part belum datang|{unit} part {barang} (belum ada|kosong|tidak ready|tidak ada stok)
{unit} belum ready|{unit} belum ready masih {kerjas}|{unit} belum RFU [masih] {kerjas}|{unit} belum selesai {kerjas}|{unit} belum bisa (jalan|operasi) masih {kerjas}|{unit} belum normal, {rusak}|{unit} pending {barang}|{unit} pending part|{unit} dipending dulu {barang} kosong|{unit} dilanjutkan (besok|shift malam|besok pagi)
{unit} (sementara|sedang) {kerjas}|{unit} (sementara|sedang) (dikerja|dikerjakan|ditangani|diperbaiki|dibongkar)|{unit} on progress {kerjas}|{unit} progress {kerjas}|{unit} progres 50% {kerjas}|{unit} proses {kerjas}|{unit} masih BD|{unit} masih BD {rusak}|{unit} masih BD menunggu {barang}|{unit} status continue {kerjas}
{unit} tunggu (mekanik|tyreman|welder|elektrik|crane|alat|tools|vendor|tim vendor) [untuk {kerja}]|{unit} menunggu (crane|vendor|alat|persetujuan) {kerjas}|{unit} baru turun {barang}, lanjut besok|{unit} masih troubleshooting|{unit} masih analisa, {rusak}|{unit} mekanik (sementara|masih|sedang) {kerjas}
update {unit} masih {kerjas}|update {unit} continue|info {unit} masih menunggu part|{orang} {unit} masih proses {kerjas}|{unit} masih menunggu {barang}|{unit} lanjut {kerjas}|{unit} lanjut perbaikan|{unit} (dilanjut|lanjutan) {kerjas}|{unit} continue {barang} {mp}|{unit}\\nCONTINUE\\n{kerjas}|{unit}\\nmasih proses\\n{kerjas}\\n{mp}
{unit} {rusak} masih (dikerjakan|dicek|dicari|diperiksa)|{unit} {rusak} menunggu part|{unit} {rusak} part besok datang|mekanik (sudah di lokasi|sedang menangani|sementara kerja) {unit}|mekanik otw {unit} {rusak}|{tiga} masih proses {kerjas}|{unit} tidak selesai hari ini, {kerjas} lanjut besok|{units} masih BD"""

T["RUN"] = """{unit} masih running {rusaks}|{unit} masih running, {rusaks}|{unit} masih jalan tapi {rusaks}|{unit} masih bisa jalan, {rusaks}|{unit} masih operasi, {rusaks}|{unit} masih bisa operasi {rusaks}|{unit} tetap (jalan|operasi|running) {rusaks}|{unit} {rusaks} tapi masih (jalan|bisa jalan|operasi|running|bisa operasi)
{unit} {rusaks} unit masih (jalan|running|operasi|beroperasi)|{unit} {rusaks}, masih (aman jalan|bisa dipakai|bisa muat)|{unit} masih running keluhan {rusaks}|{unit} running, keluhan {rusaks}|{unit} running temuan {rusaks}|{unit} masih hauling walaupun {rusaks}|{unit} masih loading walaupun {rusaks}
{unit} status running {rusaks}|{unit} masih running {rusaks} minta dicek (nanti|waktu istirahat|setelah rit ini)|unit {unit} masih beroperasi {rusaks}|{unit} masih running\\n{rusaks}|MASIH RUNNING {unit} {rusaks}|{unit} {rusaks} belum BD masih jalan|{unit} operasi, {rusaks}"""

T["SERV"] = """{unit} {servis}|{unit} {servis} {jamt}|{unit} masuk {servis}|{unit} masuk {servis} {jamt}|{unit} mulai {servis} {jamt}|{unit} {servis} selesai|{unit} {servis} selesai {jamt}|{unit} selesai {servis} {jamt}|{unit} {servis} RFU {jamt}|{unit} RFU {servis}|{unit} done {servis}|{servis} {unit}|{servis} {unit} selesai {jamt}
{servis} {unit} done {mp}|{unit} {servis} di workshop|{unit} {servis}, {kerjas}|{unit} {servis}\\n{kerjas}\\n{mp}|{unit} {servis} & greasing selesai|{unit} {servis} lanjut besok|{unit} {servis} masih proses|{unit} {servis} continue {kerjas}|{unit} HM {hm} {servis}|{unit} hm {hm} {servis} {jamt}|{unit} sementara {servis}|{unit} sedang {servis}
{units} {servis} selesai|update {unit} {servis} selesai|{unit} schedule {servis} {jamt}|{unit} {servis} {jam}-{jam}|{unit} BD {servis} {jamt}|{unit} {servis} ganti oli dan filter|{unit} ganti oli mesin dan semua filter, {servis}|laporan service {unit} {servis} selesai {jam}|{unit} {servis} tambah {kerja}|{orang} {unit} {servis} sudah selesai"""

T["GREAS"] = """{unit} {grease}|{unit} {grease} {jamt}|{unit} {grease} selesai|{unit} {grease} selesai {jamt}|{unit} selesai {grease} {jamt}|{unit} sudah {grease}|{unit} {grease} RFU {jamt}|{unit} {grease} rfu|{unit} {grease} done|{grease} {unit}|{grease} {unit} selesai|{grease} {unit} selesai {jamt} {mp}|{grease} {unit} done {jamt}
{units} {grease} selesai|{grease} {units} selesai {jamt}|{grease} {units}|{unit} {grease} aman|{unit} {grease} temuan {rusak}|{unit} {grease} tidak ada temuan|{unit} {grease} {mp}|{unit} {grease}\\n{jam}\\n{mp}|{unit} {grease} di {lokasi}|{unit} {grease} {lokasi} {jamt}|update {grease} {unit} selesai|laporan {grease} {unit} {jam} {mp}
{unit} HM {hm} {grease} {jamt}|{unit} hm {hm} {grease} selesai|{unit} {grease}, {kerjas}|{unit} BD {grease} {jamt}|{orang} {unit} {grease} sudah selesai|{unit} sch {grease} {jam}|{grease} selesai: {units}|{unit} sudah digreasing {jamt}|greasing hari ini selesai {units}|{unit} {grease} beres"""

# ------------------------------------------------------------------ templat bukan laporan
T["INFO"] = """{unit} perdana {tujuan}|{unit} perdana {tujuan} {jamt}|perdana {tujuan} {unit}|perdana {unit} {jamt}|{unit} (pertama|perdana) (muat|dumping|timbang|masuk) [{jamt}]|{unit} {tujuan}|{unit} {tujuan} per jam sekarang|{unit} {tujuan} perjam {jam}|{unit} {tujuan} {jamt}|{unit} {tujuan} rit {satu}|{unit} rit {satu}|{unit} rit ke {satu} {tujuan}
{unit} ritase {satu}|{unit} (total|dapat|baru) {satu} rit|{unit} tujuan {tujuan}|{unit} muatan {tujuan}|{unit} muatan {material} [tujuan] {tujuan}|info muatan {unit}|info muatan {tiga}|info muatan|info {unit}|info {unit} (tujuan mana|sudah di mana|muatan apa|muat di mana)|info (rit|ritase|tonase|muatan) {unit}|info muatan {tiga} {tiga} {tiga}
{unit} (otw|menuju|arah|lanjut|jalan ke|berangkat ke|balik ke|geser ke|pindah ke|ke|turun ke|naik ke|masuk ke|merapat ke|merapat|sampai di|tiba di|keluar dari|lewat) {tujuan}|{unit} (otw|menuju|arah|lanjut|jalan ke|balik ke|geser ke|pindah ke|ke|turun ke|naik ke|masuk|merapat ke|sampai di|keluar dari|lewat) {lokasi}
{unit} lanjut (muat|loading|hauling|dumping|rit {satu}|kerja|ambil {material}|{tujuan}|ke {lokasi}|jalan|gali|dorong|general|antri|timbang)|{unit} (sudah|baru|sementara|masih|sedang) (muat|loading|dumping|antri|hauling|timbang|jalan|istirahat|standby)|{unit} (antri|antrian|standby) di {lokasi}|{unit} antri (muat|dumping|timbang|solar)
{unit} selesai (muat|loading|dumping|timbang|rit {satu}|hauling|istirahat|isi solar|dorong|general) [{jamt}]|{unit} (lepas|keluar) (timbangan|antrian|front|loading|muat|WB|portal) {jamt}|{unit} lepas {jam}|{unit} ready (muat|di front|di {lokasi}|hauling|loading|jalan|tujuan {tujuan}|stand by)|{unit} siap (muat|hauling|loading|jalan ke {tujuan}|berangkat)
{units} {tujuan}|{units} tujuan {tujuan}|{units} (merapat|standby|geser|pindah|kumpul|parkir) [di|ke] {lokasi}|{units} muat di {unit}|{units} (sudah merapat|sudah di front|sudah jalan)|unit {tujuan}: {units}|yang {tujuan} {units}|DT {tujuan} {units}|unit hauling (malam|siang|pagi) [ini] {units}|tambahan unit {tujuan} {units}
{unit} {unit} loading|{unit} loading {material}|{unit} loading ke {unit}|{unit} (stop|berhenti) (loading|muat|gali|hauling) (hujan|istirahat|tunggu DT|tidak ada DT|ganti shift|jalan licin|front habis|material habis|makan)|{unit} standby (hujan|operator|tidak ada DT|tidak ada front|menunggu DT|menunggu arahan|makan|istirahat|cuaca)
{unit} ganti (operator|driver|shift|front|jalur|tujuan|lokasi|material|sopir) [{nama}]|{unit} (tidak ada|belum ada|kosong|tanpa) (operator|driver|sopir)|{unit} operator {nama}|{unit} (operatornya|drivernya) (sakit|izin|belum datang|pulang|cuti|baru)|{unit} dibawa (pak|) {nama}|{unit} dipakai {nama}|{nama} bawa {unit}
{unit} isi solar|{unit} (isi|ambil|antri) solar [di] {lokasi}|{unit} pengisian (fuel|solar) {tiga} liter|{unit} solar {tiga} liter|{unit} refueling|fuel {unit} {tiga} L|{unit} hm {hm}|{unit} HM {hm} fuel {tiga}|HM {unit} {hm}|hm awal {hm} hm akhir {hm} {unit}|{unit} tonase {ton}|{unit} {ton} ton|{unit} netto {ton}|{unit} (overload|kelebihan muatan) {ton} ton
{unit} muatan (kurang|lebih|penuh|basah|kering|ditolak|campur|tidak rata|{material})|{unit} (timbang ulang|ambil sampel|cek sampel|cek kadar|cek muatan|ditolak {tujuan})|{unit} (parkir|parkir dulu) di {lokasi}|{unit} parkir [semua] {lokasi}|{unit} (istirahat|makan) [dulu] [di {lokasi}]|{unit} (cuci unit|cuci ban) di {lokasi}|{unit} pasang terpal
{unit} (terakhir|rit terakhir) {tujuan}|{unit} (masuk|sudah masuk) (kawasan|portal|timbangan|antrian|front|pit) {jamt}|{unit} naik timbangan {jamt}|{unit} (sudah|belum) lewat (pos {satu}|jembatan|portal|{lokasi})|{unit} (salah jalur|putar balik|balik kanan|tunggu giliran|di belakang {unit}|di depan {unit}|ikut {unit}|gantikan {unit})
{tujuan} per jam {jam} total {dua} rit|{tujuan} perjam {jam} {satu} rit|hauling {tujuan} {dua} rit|total (rit|ritase|hauling) {dua}|update (rit|ritase|hauling|produksi) {rentang} {dua} rit|update hauling {tujuan} {rentang}\\n{unit} = {satu}\\n{unit} = {satu}\\n{unit} = {satu}|Rit {unit} {satu}, {unit} {satu}, {unit} {satu}
update unit hauling {tujuan} per jam {rentang}|Update Unit {tipe} {lokasi} Perjam {rentang}|update produksi {rentang}\\n{tujuan} {satu}\\n{tujuan} {satu}|plan {tipe} (malam|besok|siang)\\n{tujuan} : {dua} unit\\n{tujuan} : {dua} unit|Populasi {tipe} ready {dua} BD {dua}|jumlah unit ready {dua}|{tipe} ready {dua} unit|unit ready {tipe} {dua}, {tipe} {dua}
Unit ready (malam|siang|shift {shift}) {tipe} {dua} {tipe} {dua}|total unit BD {dua} ready {dua}|DT ready {dua} standby {satu} BD {satu}|{lokasi} {satu} exca {dua} dt|{unit} dengan {satu} DT|{unit} kurang DT|{unit} (butuh|minta|tambah) DT|{unit} DT nya {satu} unit|{lokasi} (kurang|butuh|tambah) {satu} DT|butuh {satu} dt di {lokasi}
{unit} (dorong|general|perataan|perapian|gali|stripping|buka jalan|spreading|ripping|dozing) [di] {lokasi}|{unit} (perbaikan|perawatan) jalan di {lokasi}|{unit} siram jalan {lokasi}|{unit} (grading|ratakan) jalan {lokasi}|{unit} stock {material}|stock {material} {tujuan} (habis|penuh|cukup|sisa sedikit)|{tujuan} (penuh|tutup|stop terima|antri panjang|buka|sudah buka)
antrian {tujuan} panjang|antrian di {lokasi} (panjang|kosong|lancar|macet)|timbangan {dua} (error|rusak|trouble|off|mati|normal|sudah normal|macet)|{lokasi} (hujan|licin|gerimis|kabut|cerah|lancar|macet|berdebu|padat)|hujan di {lokasi} semua unit stop|hujan sudah reda lanjut hauling|front {lokasi} (habis|becek|aman|ready)|jalan {lokasi} (rusak|putus|sempit|licin|berlubang) lewat jalur (kiri|lama|baru)
{unit} p2h aman|{unit} sudah p2h|p2h {unit} aman siap operasi|{unit} p2h ok lanjut kerja|{unit} (aktif|tidak aktif|off) di dispatch|{unit} (dipinjam|dipinjamkan|bantu|dibantu) {tujuan}|{unit} mobilisasi ke {lokasi}|{unit} diangkut lowbed ke {lokasi}|mobilisasi {unit} ke {lokasi}|{unit} antar (makan|mekanik|barang|tools|tamu|orang) ke {lokasi}|{unit} jemput (operator|mekanik|tamu|orang) [di {lokasi}]
service truck {unit} (merapat ke|di|standby di) {lokasi}|{unit} sudah refill (grease|oli|solar)|{unit} isi ulang grease|{unit} (standby|merapat) di {lokasi} untuk greasing|fuel truck {unit} (merapat|standby) {lokasi}|{unit} bawa (part|ban|tools|oli) ke {lokasi}|{unit} tarik {unit} ke {lokasi}|{unit} menarik unit|{unit} mati mesin sambil antri|{unit} matikan mesin selama antri|{unit} mesin dimatikan istirahat
LAPORAN RITASE\\nTanggal : {tgl}\\nShift : {shift}\\nUnit : {unit}\\nOperator : {nama}\\nRit : {satu}\\nTonase : {tiga} ton|LAPORAN HARIAN (PRODUKSI|HAULING|LOADING)\\nTanggal {tgl}\\nShift {shift}\\n{unit} : {dua} rit\\n{unit} : {dua} rit\\nTotal : {dua} rit|Laporan produksi {hari} {tgl}\\n{tujuan} = {dua} rit\\n{tujuan} = {dua} rit|laporan ritase {unit} {satu} rit {tujuan}
{unit} {umum}|{unit} {umum}|{unit} {umum}|{unit} {umum} {umum}|{unit} {asing}|{unit} {asing} {asing}|{unit} {asing} {tujuan}|{unit} ke {asing}|{unit} di {asing}|{unit} dari {asing}|{unit} {nama}|{unit} = {nama}|{unit} : {nama}|{unit} {nama}\\n{unit} {nama}\\n{unit} {nama}|operator malam\\n{unit} {nama}\\n{unit} {nama}|{unit} sama {nama}|{unit} lanjut ke {asing}|{unit} selesai {asing}|{unit} ready ke {asing}
Data operator\\nNama : {nama}\\nUnit : {unit}\\nShift : {shift}|TIMESHEET\\nNama : {nama}\\nUnit : {unit}\\nJam mulai : {jam}\\nJam selesai : {jam}\\nHM awal : {hm}\\nHM akhir : {hm}|Pengisian fuel\\nUnit : {unit}\\nHM : {hm}\\nLiter : {tiga}\\nJam : {jam}|Unit : {unit}\\nOperator : {nama}\\nTujuan : {tujuan}\\nMuatan : {material}|Unit : {unit}\\nMuatan : {ton} ton\\nTujuan : {tujuan}\\nJam : {jam}
Checklist P2H\\nUnit : {unit}\\nOperator : {nama}\\nKondisi : (baik|aman|ok|layak operasi)|Unit : {unit}\\nLokasi : {lokasi}\\nMaterial : {material}\\nOperator : {nama}|Rencana kerja\\n{unit} di {lokasi}\\n{unit} di {lokasi}|Posisi unit\\n{unit} {lokasi}\\n{unit} {lokasi}\\n{unit} {lokasi}|{unit} {lokasi}|{unit} di {lokasi}|{unit} [sudah] di {lokasi}|{unit} posisi {lokasi}|{unit}|{units}
{unit} jalan|{unit} sudah jalan|{unit} tidak jalan malam ini|{unit} tidak hauling|{unit} tidak operasi, operator (tidak ada|sakit|izin)|{unit} stand by|{unit} aman|{unit} aman pak|{unit} aman lancar|{unit} oke|{unit} hadir|{unit} monitor|{unit} standby radio|{unit} pakai radio channel {satu}|{unit} naik|{unit} turun|{unit} kosong|{unit} muatan"""

T["HSE"] = """tolong [di] coaching {unit} [terkait] (overspeed|ngebut|parkir sembarangan|tidak pakai sabuk|main hp|muatan tumpah|mengantuk)|{orang} tolong di coaching {unit} {hseb}|coaching (operator|driver) {unit}|{unit} (overspeed|over speed) [{laju}] [di {lokasi}]|{unit} {laju} di {lokasi}|{unit} kecepatan {laju}|{unit} terpantau {laju} {lokasi}
{unit} (ngebut|kencang sekali|ugal ugalan|laju sekali) di {lokasi}|{unit} (menyalip|nyalip|mendahului) (di tikungan|di tanjakan|di jembatan|sembarangan)|{unit} (tidak pakai|tidak menggunakan|lepas) (sabuk pengaman|seatbelt|helm|APD|rompi)|(operator|driver) {unit} (main hp|mengantuk|tertidur|merokok di kabin|tidak pakai sabuk|tidak pakai apd|tidak jaga jarak)
{unit} (melanggar|melanggar rambu|langgar aturan|pelanggaran) [{hseb}]|{unit} (melawan arah|lawan arah|tidak jaga jarak|jarak terlalu dekat|tidak antri|menyerobot antrian|parkir sembarangan|parkir di tikungan|parkir tanpa cone|tidak pasang cone|tidak klakson di simpang)|{unit} (muatan tumpah|muatan jatuh|muatan berceceran|terpal terbuka|tidak pakai terpal) di {lokasi}
tolong (ditegur|dibina|diingatkan|dipanggil|ditindak|diperingatkan) (operator|driver) {unit} {hseb}|{unit} tolong (ditegur|diingatkan|dibina|pelankan|kurangi kecepatan|jaga jarak)|ingatkan (driver|operator|semua) {hsei}|mohon (diingatkan|disampaikan ke driver) {hsei}|{unit} {hseb} mohon (ditindaklanjuti|ditegur|coaching|pembinaan)|{unit} terdeteksi (microsleep|mengantuk|menguap|main hp) {jamt}
hati hati {lokasi} (licin|berkabut|banyak debu|jalan sempit|ada perbaikan jalan|longsor|berlubang)|hati-hati jalan licin [di] {lokasi}|jalan licin [di] {lokasi} [kurangi kecepatan]|visibility rendah di {lokasi}|(jaga jarak aman|kurangi kecepatan|utamakan keselamatan|tetap waspada|jangan ngebut) [semua] [driver|operator] [di {lokasi}]|patuhi rambu [dan batas kecepatan]
dilarang (parkir di {lokasi}|bawa penumpang|main hp|menyalip|merokok di area fuel)|{unit} bawa penumpang|{unit} (tidak ikut konvoi|keluar konvoi|tidak nyalakan lampu|lampu jauh tidak diturunkan|tidak pakai rotary|tidak berhenti di stop sign)|laporan pelanggaran\\nUnit : {unit}\\nDriver : {nama}\\nPelanggaran : {hseb}\\nLokasi : {lokasi}\\nJam : {jam}
Data overspeed\\n{unit} {laju}\\n{unit} {laju}\\n{unit} {laju}|{units} overspeed|{units} tolong di coaching|pelanggaran speed {unit} {laju} {lokasi} {jamt}|{unit} hampir (tabrakan|nabrak) (karena ngebut|di {lokasi}), mohon ditegur|near miss {unit} (dengan|dan) {unit} di {lokasi}|{unit} surat peringatan [untuk operator]|operator {unit} kena SP|sanksi (operator|driver) {unit}|{unit} sudah di coaching
tolong siram jalan {lokasi} (debu|berdebu|debu tebal)|debu tebal di {lokasi} tolong water truck|{lokasi} butuh water truck|{lokasi} jalan (rusak|berlubang|bergelombang) mohon grader|tanggul {lokasi} (rendah|rusak|habis)|rambu di {lokasi} (jatuh|hilang|rusak)|speed limit {laju} [di {lokasi}]|semua unit batas kecepatan {laju}|inspeksi (K3|KTT|APD|jalan|safety) [di {lokasi}] {jamt}|safety talk {jamt} di {lokasi}"""

HSEB = ["overspeed", "ngebut di {lokasi}", "melanggar rambu", "tidak pakai sabuk", "main hp", "overspeed {laju}", "menyalip di tikungan", "jarak terlalu dekat", "lawan arah", "parkir sembarangan", "muatan tumpah", "tidak antri", "mengantuk", "terkait overspeed", "terkait pelanggaran rambu", "karena ugal ugalan"]
HSEI = ["jaga jarak", "pakai sabuk pengaman", "jangan ngebut", "kurangi kecepatan di {lokasi}", "pakai APD lengkap", "istirahat kalau mengantuk", "nyalakan lampu", "jangan parkir di {lokasi}", "batas kecepatan {laju}", "tidak main hp", "klakson di simpang"]
SLOT["hseb"] = lambda: jadi(pilih(HSEB))
SLOT["hsei"] = lambda: jadi(pilih(HSEI))
SLOT["laju"] = lambda: f"{R.randint(35, 70)}" + pilih([" km/jam", "km/jam", " km/j", " kpj", " km per jam", " KM/JAM", " km jam"])

T["TUGAS"] = """tolong cek {unit}|tolong dicek {unit} di {lokasi}|cek {unit}|mohon dicek {unit}|{sebut} tolong cek {unit}|{sebut} cek {unit} di {lokasi}|tolong mekanik merapat ke {lokasi}|mekanik (wheel|track|tyre|elektrik) merapat {lokasi}|mekanik standby {lokasi}|mekanik ada di mana|mekanik (sudah|belum) sampai?|mekanik menuju lokasi|siapa mekanik (jaga|standby|malam ini)
{unit} posisi di mana?|{unit} posisi?|posisi {unit}|posisi {unit} di mana pak|{unit} di mana?|{unit} sudah ready?|{unit} sudah ready belum|sudah ready {unit}?|{unit} kapan ready|kapan {unit} (ready|bisa jalan|selesai|dipakai)|{unit} belum ready?|{unit} statusnya bagaimana|bagaimana {unit}|update {unit} pak|tolong update {unit}|mohon update status {unit}|{unit} problemnya apa?|{unit} kenapa?|kenapa {unit} (stop|tidak jalan|parkir|berhenti)?
{unit} (rem|ban|ac|oli|lampu) nya sudah (aman|diganti|dicek)?|{unit} ganti apa?|{unit} BD apa?|apa problem {unit}?|{unit} jam berapa BD?|jam berapa {unit} RFU?|{unit} RFU jam berapa?|{unit} mekaniknya siapa|{unit} hm berapa?|berapa hm {unit}|minta (hm|foto|foto hm|data|laporan) {unit}|kirim foto {unit}|tolong foto (kerusakan|temuan|hm) {unit}|siapa operator {unit}?|siapa yang bawa {unit}
{unit} bawa ke workshop [ya]|{unit} arahkan ke (workshop|pit stop|{lokasi})|tolong {unit} diarahkan ke {lokasi}|{unit} suruh (ke workshop|merapat|parkir di {lokasi})|{unit} jangan dioperasikan dulu|jangan pakai {unit}|{unit} parkir di {lokasi} saja|{unit} tolong geser|tolong {unit} pindah|{unit} (nanti|besok) (masuk workshop|dicek|service|greasing|ganti ban)|besok {unit} (service|greasing|masuk workshop|ganti oli|inspeksi)
jadwal (service|greasing|inspeksi) (besok|hari ini|malam ini|minggu ini) {units}|jadwal service {unit} besok|list (greasing|service) {units}|plan (greasing|service) (besok|malam) {units}|rencana service {unit} (lusa|besok|minggu depan)|unit yang (mau|akan|belum) (greasing|service|digreasing|diservice) {units}|{units} belum greasing|{unit} belum service|{units} tolong digreasing [malam ini|hari ini]|tolong greasing {units}|minta greasing {unit}
laporan (greasing|service|BD|RFU|shift malam|pagi) (mana|belum masuk|belum ada|sudah dikirim?)|tolong kirim laporan [BD|RFU|greasing|service]|mohon laporan(nya|) dikirim|tolong laporan dilengkapi [hm|jam finish|mp]|tolong (isi|lengkapi) laporan|format laporan(nya|) (tolong diikuti|yang benar)|siapa yang (kerja|pegang|handle) {unit}|tolong (bantu|dibantu) {nama} di {lokasi}|tolong (antar|ambil|bawa|jemput) (part|oli|ban|tools|makan|mekanik) [ke|di] {lokasi}
operator {unit} (merapat|ke {lokasi}|tolong hubungi saya|monitor radio)|{sebut} merapat [ke {lokasi}]|panggil operator {unit}|tolong carikan operator {unit}|minta operator untuk {unit}|minta tambahan DT di {lokasi}|minta DT {satu} unit ke {lokasi}|tolong DT merapat ke {unit}|{unit} minta DT|ada yang lihat {unit}?|ada {unit} di situ?|{unit} ada di {lokasi}?|{unit} sudah jalan?|{unit} sudah muat?|{unit} muat di mana?|{unit} tujuan mana?
part {barang} (sudah ada|sudah datang|ada stok|masih ada)?|(ada|masih ada|cek) stok {barang} [tidak|di gudang]?|minta {barang} {satu} pcs|tolong siapkan {barang}|order {barang} [untuk {unit}]|PR {barang} sudah dibuat?|tolong buatkan PR {barang}|siapa yang bisa {kerja}?|tools {barang} ada di siapa|kunci {unit} di siapa|kunci {unit} taruh di mana|tolong {nama} telpon saya|minta nomor {nama}|share lokasi {orang}"""

T["OBROLAN"] = """siap|siap pak|siap ndan|siap {orang}|siap laksanakan|siap monitor|siap merapat|siap 86|ok|oke|oke pak|ok siap|oke siap {orang}|noted|noted pak|noted {orang}|sip|siip|mantap|mantap pak|mantap {orang}|terima kasih|terima kasih {orang}|makasih|makasih banyak|terimakasih infonya|thanks|tq|sama sama|monitor|monitor pak|dimonitor|termonitor|copy|roger|baik|baik pak|iya|iya pak|iye|betul|betul pak
siap lanjut|oke lanjut|lanjut|lanjut pak|lanjutkan|gas|gaskeun|gas pak|aman|aman pak|aman terkendali|aman lancar|aman ndan|semua aman|alhamdulillah aman|done|done pak|sudah|sudah pak|belum|belum pak|tunggu|tunggu sebentar|sebentar pak|otw|otw pak|merapat|izin merapat|izin pak|ijin {orang}|maaf|maaf pak|mohon maaf|tidak apa apa|wkwk|wkwkwk|haha|hehehe|hahaha|mantap jiwa|amin|aamiin
selamat pagi|selamat (pagi|siang|sore|malam) [semua|pak|rekan|semuanya]|pagi pak|malam pak|pagi semua|assalamualaikum|assalamualaikum warahmatullahi|waalaikumsalam|selamat (istirahat|bekerja|bertugas|beristirahat)|semangat pagi|semangat [semua|rekan]|tetap semangat|salam sehat|hati hati di jalan|selamat ulang tahun {nama}|selamat bergabung {nama}|turut berduka cita|semoga lekas sembuh|semoga sehat selalu|cepat sembuh {nama}
saya izin (tidak masuk|terlambat|pulang cepat|cuti) [hari ini|besok|karena sakit]|saya (sakit|demam|lagi sakit)|{nama} (sakit|izin|cuti|tidak masuk|off|alpa)|(siapa|yang) (off|cuti|libur|lembur|masuk) (besok|hari ini|minggu ini)|besok (libur|off|masuk jam {jam})|jadwal (cuti|off|roster) {nama}|absen (dulu|di {lokasi}|jangan lupa)|jangan lupa absen|daftar hadir|absensi (manual|error|tidak bisa)|gajian (besok|hari ini|sudah masuk|belum)|slip gaji (sudah|belum) keluar
makan (dulu|sudah datang|belum datang)|kopi (dulu|pak)|catering (terlambat|sudah sampai|belum datang)|(P5M|p5m|briefing|rapat|meeting|safety meeting) {jamt} [di {lokasi}]|ayo kumpul di {lokasi}|kumpul {jamt}|foto bersama dulu|sudah di kantor|saya di {lokasi}|saya otw|saya lagi di jalan|saya di mess|saya ke {lokasi} dulu|tunggu saya di {lokasi}|saya standby di {lokasi}|saya sudah sampai|ini siapa|salah kirim|salah grup|maaf salah kirim
(sinyal|internet|wifi|jaringan) (jelek|hilang|mati|putus|error|lemot|susah|tidak ada)|(hp|HP) (saya|) (mati|lowbat|error|rusak|hilang|jatuh|habis baterai)|(listrik|lampu|air) (mess|kantor|kamar) (mati|padam|bocor|habis|rusak)|listrik mati|mati lampu|(printer|laptop|komputer|aplikasi|sistem|email|excel|file) (error|rusak|tidak bisa dibuka|tidak bisa|lemot|hang|trouble|mati)|(ac|AC) (kantor|mess|kamar) (mati|bocor|tidak dingin|rusak)
(motor|mobil) saya (mogok|bocor ban|rusak|di bengkel)|ban motor saya (bocor|kempes)|(atap|pintu|kunci|kran|toilet|wc) (mess|kantor|kamar) (bocor|rusak|patah|hilang|macet|mampet)|kunci (kamar|motor|lemari) hilang|ht (saya|) (mati|habis baterai|rusak|lowbat)|(gelas|meja|kursi kantor|kursi mess) (pecah|patah|rusak)|cuaca (panas|dingin|buruk|cerah) sekali|panas sekali hari ini|hujan terus|hujan deras di mess|badan panas dingin|kepala sakit|kaki saya bengkak|sakit perut
siapa yang mau (kopi|makan|ikut|titip)|titip (rokok|makan|kopi|salam)|ada yang jual {nama}|jual (motor|hp|pulsa|jam tangan) (minat|nego)|minat hubungi {nama}|nonton bola (malam ini|di mess)|futsal {jamt}|main bola sore|jumatan dulu|sholat dulu|buka puasa bersama|pengumuman|mohon perhatian|info loker|info penting|[mohon] info|ada info?|bagaimana kabarnya|apa kabar|kenapa bisa begitu|kok bisa|masa sih|benar juga|lucu sekali|foto nya mana|fotonya bagus|videonya mana
sudah saya kirim|sudah dikirim|sudah saya laporkan|sudah dilaporkan|nanti saya kabari|nanti saya update|nanti saya kirim|laporan sudah masuk|laporan diterima|laporan unit sudah saya kirim|laporannya sudah lengkap|sudah di grup sebelah|cek japri|cek email|tolong dibaca|baca di atas|sudah dibaca|ikut saja|terserah|bebas|boleh|boleh pak|tidak usah|tidak jadi|batal|cancel|ditunda dulu|besok saja|nanti saja|https://contoh.com/{satu}|{nama} mana|{nama} di mana|{nama} dipanggil pak {nama}"""


# ------------------------------------------------------------------ variasi tambahan
T["BD"] += r"""
{unit} (minta|butuh|perlu) mekanik [di {lokasi}|segera]|{unit} ada (masalah|kendala|kerusakan) [di {lokasi}]|{unit} (tarikan|tarikannya) (berat|lemah|kurang|lambat|loyo)|{unit} kurang (tenaga|bertenaga|enak dibawa|respon)|{unit} (nyendat|tersendat|brebet|oleng|pincang|goyang|miring|loyo|ngebul|berasap|ngadat|mogok|ngempos) [di {lokasi}]
{unit} ada (bunyi|suara) (aneh|kasar|ngorok|decit|gesekan|keras) [di {sisi}|di {lokasi}|dari mesin|dari roda]|{unit} (bau hangus|bau kampas|keluar asap|keluar api|bau kabel terbakar)|{unit} tidak ada (rem|lampu|klakson|angin|tenaga|spion|wiper|alarm mundur|rotary)|{unit} tanpa (lampu belakang|spion|klakson|rem|rotary)
{unit} (rem|lampu|klakson|wiper|ac|spion|kopling|transmisi)nya (mati|rusak|tidak bisa|tidak ada|bermasalah|minta dicek)|{unit} (muncul|keluar) (kode|peringatan|indikator|alarm) di (monitor|panel|dashboard)|{unit} (rem|kopling|transmisi|lampu|ban|setir) (minta|perlu|mohon|tolong) (dicek|disetel|diperbaiki|diganti)
{unit} {rusak} (lanjut|menuju|otw|langsung|dibawa|ditarik|merapat|saya bawa|arah) [ke] (workshop|pit stop|{lokasi})|{unit} {rusak} lanjut ke workshop|{unit} {rusak} masih di {lokasi} (tunggu|butuh|menunggu) mekanik|{unit} {rusak} operator (aman|selamat|tidak apa apa|baik baik saja)|{unit} {rusak} muatan {material}|{unit} {rusak} (saat|waktu|pas) (dumping|loading|nanjak|turunan|muat di {unit}|hauling|mau jalan)
{unit} {rusak} (mulai|sejak|dari) {jamt}|{unit} {rusak} sudah (saya laporkan|dilaporkan ke mekanik)|{unit} {rusak} (parah|sedikit|sekali|terus|total)|(rem|lampu|ban|ac|oli|kopling|mesin|setir) {unit} (blong|mati|bocor|panas|kempes|rembes|slip|berat)|(ada|temuan) {rusak} di {unit}|{unit} temuan (operator|p2h|mekanik) {rusak}|{unit} kejadian {rusak} di {lokasi} {jamt}"""

T["RFU"] += r"""
{unit} sudah (oke|normal|aman dipakai|bisa dipakai|sehat) setelah {kerja}|{unit} (silahkan|silakan) (dioperasikan|dipakai|dibawa) [kembali]|{unit} (bisa|sudah bisa) (dioperasikan|dibawa|dijemput operatornya|dipakai lagi)|{unit} keluar [dari] workshop siap operasi|{unit} selesai ganti {barang}|{unit} selesai ganti {barang} {jamt}|{unit} perbaikan selesai [{jamt}]|{unit} sudah selesai dikerja
{unit} {rusak} sudah (diperbaiki|diganti|ditangani|diatasi|disetel) [unit ready]|{unit} {rusak} (sudah aman|sudah normal|teratasi|sudah oke)|{unit} sudah {kerja} silahkan operator|{unit} pekerjaan selesai {kerjas} {mp}|{unit} sudah test jalan aman|{unit} test unit aman RFU|{unit} {kerjas} sudah test aman|{unit} sudah serah terima ke operator|{units} sudah RFU semua"""

T["CONT"] += r"""
{unit} masih di workshop [{rusak}]|{unit} (antri dikerjakan|menunggu giliran dikerja|menunggu giliran perbaikan)|{unit} (baru|sudah) (dibongkar|diturunkan) {barang}, (besok lanjut|lanjut besok|belum dipasang|tunggu part)|{unit} tinggal (pasang|tunggu|ganti) {barang}|{unit} tunggu {barang} dari {asing}|{unit} {barang} masih di (bubut|press|las|vendor|bengkel luar)
{unit} (barang|part|partnya) masih di jalan|{unit} PR {barang} sudah dibuat (tunggu|menunggu) barang|{unit} estimasi (selesai|ready|RFU) {jamt}|{unit} est RFU {jamt}|{unit} target (RFU|ready|selesai) (besok|{jamt}|sore|malam ini|shift malam)|{unit} rencana RFU (besok|malam ini|sore)|{unit} kemungkinan ready (besok|malam|sore) masih {kerja}
{unit} masih dicek mekanik|{unit} mekanik masih (cari penyebabnya|cek kelistrikan|bongkar {barang})|{unit} (kanibal|canibal) {barang} dari {unit}|{unit} {barang} diambil dari {unit}, masih pemasangan|{unit} progres perbaikan {persen} persen|{unit} lanjut shift (malam|siang|2) {kerja}"""

T["RUN"] += r"""
{unit} {rusak} (aman dibawa dulu|dibawa dulu|dipakai dulu)|{unit} dipakai dulu walaupun {rusak}|{unit} (tetap|masih) dipakai, {rusak}|{unit} masih bisa dipakai cuma {rusak}|{unit} masih muat, keluhan {rusak}|{unit} masih jalan, {rusak} (nanti dicek|minta dicek nanti)"""

T["INFO"] += r"""
{unit} (bongkar|buang|unloading|buang muatan|bongkar muatan) di {tujuan}|{unit} timbang (kosong|isi)|{unit} antri timbang {dua}|{unit} last loading {jamt}|last loading {unit} {jamt}|first loading {unit} {jamt}|first (dumping|rit) {unit} {jamt}|start hauling {jamt} [{tujuan}]|start loading {unit} {jamt}|mulai (hauling|loading|muat) {jamt} [{unit}]
{unit} mulai (hauling|loading|muat|gali|dorong|general|kerja) {jamt}|{unit} stop (hauling|loading|muat) {jamt}|stop (hauling|loading) {jamt} (hujan|slippery|licin|cuaca)|{unit} (delay|idle|slippery) {jamt}|slippery {jamt} semua unit (standby|stop)|hujan {jamt} hauling stop|{lokasi} sudah kering hauling lanjut|{tujuan} (open|close|buka|tutup|hold|penuh) {jamt}
fleet {unit} : {units}|fleet {satu}\n{unit} : {units}|setingan (unit|fleet) malam ini\n{unit} = {units}\n{unit} = {units}|formasi (unit|DT) {hari}\n{unit} {units}|{unit} dilayani {units}|{unit} muat ke {unit} dan {unit}|target (malam ini|hari ini|shift ini) {dua} rit|pencapaian {dua} rit dari target {dua}|kurang {dua} rit lagi|{unit} target {satu} rit|{unit} kejar rit
surat jalan {unit} (sudah ada|belum ada|ketinggalan|hilang|sobek)|{unit} (bawa|ambil|antar) surat jalan|(nota|tiket|slip) timbang {unit} (hilang|belum ada|sobek|basah|rusak)|kadar {unit} {satu}.{satu}|{unit} kadar (rendah|tinggi|belum keluar)|hasil (lab|sampel) {unit} (belum keluar|sudah ada)|{unit} (tutup|buka|pasang) terpal|terpal {unit} (belum dibuka|belum ditutup)
{unit} (rombongan terakhir|urutan {satu}|paling belakang|paling depan|barisan depan)|konvoi {units} (berangkat|sudah jalan|menuju {lokasi})|{unit} (di pom|masuk pom|antri pom)|{unit} tambah solar {tiga} liter {jamt}|stok solar (habis|tinggal {tiga} liter|menipis)|solar (habis|belum datang) di fuel station|{unit} (minta|butuh) solar|{unit} solar tinggal sedikit
{unit} operator baru|{unit} (oper|over) shift di {lokasi}|{unit} pergantian (shift|operator) {jamt}|{unit} operator (istirahat|makan|sholat|ke toilet)|{unit} (tunggu|menunggu) operator|{unit} tanpa operator parkir di {lokasi}|{unit} kerja (general|malam|siang) di {lokasi}|{unit} bantu (loading|general|dorong) di {lokasi}
{unit} (cut and fill|land clearing|buat parit|buat tanggul|rapikan {material}|kupas {material}|angkat {material}|timbun jalan|pecah batu) di {lokasi}|{unit} sedang (ditimbang|dimuat|diisi)|{unit} muatan (dibongkar|dikembalikan|ditolak|dioper|dipindahkan)|{unit} (tukar|pindah) dengan {unit}|operator {unit} pindah ke {unit}|{unit} tukar operator dengan {unit}
{unit} sudah (dicuci|dibersihkan)|{unit} (cuci|steam|semprot) di {lokasi}|{unit} bersihkan (vessel|bak) di {lokasi}|{unit} (tertahan|nyangkut|ditahan) di (portal|antrian|timbangan)|{tujuan} : {units}|{tujuan}\n{units}|{tujuan} : {dua} unit|{unit} {unit} {unit} {tujuan}|{unit} {tujuan} {satu} kali|{unit} full {tujuan}|{unit} {tujuan} {material}
{unit} rute {lokasi} ke {tujuan}|{unit} jarak {satu} km ke {lokasi}|jarak {lokasi} ke {tujuan} {satu} km|{unit} (dibantu|ditemani) {unit}|{unit} (duluan|belakangan)|{unit} balik muat|{unit} balik kosong|{unit} arah pulang|{unit} pulang {jamt}|{unit} parkir pulang|{unit} sudah parkir operator pulang|{unit} selesai kerja parkir di {lokasi}|{unit} selesai shift
laporan (produksi|hauling|ritase|tonase|loading) {jamt} {tujuan} {dua} rit|laporan cuaca {lokasi} (hujan|cerah|kabut|gerimis)|laporan {lokasi} aman lancar|laporan antrian {tujuan} {dua} unit|{unit} (ada|sudah) di antrian {tujuan}|antrian {tujuan} {dua} unit|{unit} dapat antrian {satu}|{unit} (cek|periksa) muatan di {lokasi}|{unit} (kosongan|muatan) (naik|turun) {lokasi}"""

T["HSE"] += r"""
(SIM|sim|kimper|simper) {nama} (mati|expired|hilang|habis masa berlaku)|(SIM|kimper|simper) operator {unit} (mati|expired|hilang|habis masa berlaku|tidak ada)|{unit} (distop|di stop|dihentikan|ditahan) safety [di {lokasi}] karena {hseb}|{unit} kena (tilang|SP|teguran) {hseb}|{unit} speed {dua}|speed {unit} {dua}|{unit} melebihi batas kecepatan [di {lokasi}]|{unit} dilaporkan ngebut
{unit} lampu jauh mohon diturunkan|{unit} (jaga jarak|bunyikan klakson|nyalakan lampu|hati hati|pelan pelan|kurangi kecepatan) [di {lokasi}]|operator {unit} (ngantuk|kurang tidur|fatigue|mabuk) [istirahatkan dulu]|fatigue (check|test|tes) {jamt} di {lokasi}|housekeeping {lokasi}|{unit} buang sampah sembarangan|{unit} tidak (lapor|izin) masuk front|{unit} masuk front tanpa izin
{unit} (tidak respon|tidak menjawab) radio mohon ditegur|{unit} jalan di jalur kanan|{unit} ambil jalur orang|{unit} potong jalur {unit}|{unit} berhenti di tikungan|{unit} (hampir|nyaris) (senggolan|serempet) {unit}|operator {unit} (merokok|main tiktok|telponan|video call) sambil jalan|bahaya {unit} (ngebut|nyalip|tidak ada lampu hazard waktu parkir)|{unit} parkir tidak pakai (ganjal|cone|segitiga)
mohon semua operator (lengkapi apd|isi form p2h|cek fatigue|patuhi rambu)|rekan rekan {hsei}|ingat {hsei}|jangan lupa {hsei}|himbauan {hsei}|(coaching|teguran|pembinaan) untuk operator {unit} {hseb}|hasil coaching {unit}|{unit} sudah ditegur|{unit} ditegur karena {hseb}|data pelanggaran {hari}\n{unit} {hseb}\n{unit} {hseb}"""

T["TUGAS"] += r"""
{unit} tolong isi form p2h|mohon {unit} segera ke {lokasi}|tolong infokan ke operator {unit}|{unit} tolong lapor [posisi]|{unit} masuk radio|tolong panggilkan {unit}|info mekanik yang di {lokasi}|tolong (dicatat|difoto|diinput) {unit}|{unit} siapa yang kerjakan [kemarin]|{unit} kemarin ganti apa|riwayat {unit}|data {unit} kemarin|{unit} sudah berapa hari BD?|list unit BD (hari ini|malam ini)?
unit BD (berapa|ada berapa|apa saja|mana saja)|berapa unit yang BD|yang BD unit apa saja|unit yang BD (malam ini|hari ini) apa saja|{unit} BD atau tidak?|{unit} masih BD?|{unit} masih BD kah|{unit} sudah RFU belum|{unit} sudah selesai dikerja?|{unit} sudah ditangani?|sudah ada mekanik di {unit}?|mekanik sudah sampai di {unit}?|{unit} mana mekaniknya|{unit} butuh part apa?|{unit} part apa yang dibutuhkan
tolong (dibantu|bantu) cek {unit} [di {lokasi}]|tolong {nama} ke {unit}|{nama} tolong ke {unit}|mekanik (wheel|track|tyre|elektrik) tolong ke {unit}|tolong lengkapi laporan {unit}|laporan {unit} (kurang|belum lengkap|salah) [hm|jam|mp]|{unit} laporannya mana|{unit} hm nya berapa|{unit} jam berapa start?|{unit} finish jam berapa?|{unit} mp siapa?|minta jam finish {unit}|kirim laporan {unit}|{unit} nanti (saya|kami) cek|{unit} nanti dicek kalau sudah parkir
{unit} besok (cuci|dicuci|timbang|dipindah|dikirim ke {lokasi})|besok {unit} (mobilisasi|dipindah|berangkat) ke {lokasi}|tolong unit yang tidak operasi parkir di {lokasi}|tolong operator {unit} jangan (pulang|tinggalkan unit)|siapkan {unit} untuk {lokasi}|{unit} siapkan operator|carikan {barang} untuk {unit}|ada {barang} di gudang?|{barang} kosong di gudang?|stok {barang} (ada|habis|kosong|berapa)"""

T["OBROLAN"] += r"""
semoga (lancar|sehat|berkah)|sehat selalu {orang}|sukses selalu|selamat {nama}|selamat atas {asing}|izin keluar grup|{nama} masukkan ke grup|tambahkan {nama} ke grup|nomor baru {nama}|ganti nomor|save nomor saya|ini nomor baru saya|(besok|nanti) kita (bicarakan|bahas)|oh begitu|oh iya|iya betul|bukan begitu|bukan saya|saya kurang tau|tidak tau|belum tau|entah|coba tanya {nama}
tanya {nama} saja|nanti saya tanya|saya lupa|lupa bawa {asing}|{asing} mana|{asing}|{asing} {asing}|{asing} {asing} {asing}|iya nanti|nanti ya|sebentar lagi|masih di jalan|masih makan|masih tidur|baru bangun|baru sampai|sudah pulang|pulang jam berapa|jam berapa|jam {jam} ya|ok jam {jam}|di mana|dimana pak|ke mana|sama siapa|kapan|berapa|{dua}|{jam}|{tgl}|.|?|ok ok|yes|no|test|tes
barang saya (hilang|ketinggalan)|sepatu saya (rusak|hilang|jebol)|helm saya (hilang|pecah)|jaket ketinggalan di {unit}|hp ketinggalan di {unit}|dompet hilang di {lokasi}|mess (kosong|penuh|bocor)|kamar (penuh|bocor)|kunci mess di siapa|gaji (belum masuk|sudah masuk|dipotong)|bpjs {asing}|vaksin besok|donor darah|kerja bakti {hari}|senam pagi {jamt}|lomba (karaoke|futsal|domino)|undangan (nikah|syukuran) {nama}"""


T["INFO"] += r"""
(muatan|muatannya) {unit} (miring|tidak rata|penuh|kurang|basah|berat sebelah|kelebihan|sedikit)|{unit} muatannya (miring|tidak rata|berat sebelah|penuh sekali|kurang|kelebihan) [tolong (dirapikan|diratakan|dikurangi)]|(driver|operator) {unit} (sakit perut|sakit|pusing|demam|mules|izin|mengantuk) [minta (diganti|pulang|izin)]|{unit} (driver|operator)nya (sakit|pusing|demam|kecapean|minta ganti)
{unit} (tertahan|antri|berhenti|standby|parkir) di {tujuan}, (timbangan|jalan|jembatan|portal) (rusak|error|macet|tutup|penuh)|{unit} (tertahan|berhenti|antri) karena (timbangan|jembatan timbang|jalan|portal) (rusak|error|macet|ditutup)|{tujuan} (macet|antri) karena timbangan (rusak|error)|semua {tipe} (stop|berhenti) dulu ada (perbaikan jalan|tamu|blasting|peledakan) di {lokasi}
{unit} ban[nya] (dicuci|disemprot|dibersihkan) dulu [sebelum (masuk|keluar) {lokasi}]|cuci ban dulu {unit}|{unit} (bikin|buat|gali|rapikan|bersihkan) (parit|tanggul|jalan|jalur|drainase|lubang) di {lokasi}|{unit} (di belakang|dibelakang|di depan|didepan|di samping) (saya|{unit})|{unit} (pindahmi|geser|naikmi|turunmi|balik|mundur dulu|maju sedikit) [ke {lokasi}]
BD {satu} unit ready {dua} unit|ready {dua} BD {satu}|{tipe} BD {satu} ready {dua}|unit BD {satu} ready {dua} standby {satu}|total {tipe} {dua} ready {dua} BD {satu}|sisa {satu} unit belum (balik|muat|dumping|timbang) {units}|yang belum (timbang|muat|dumping|isi solar) {units}|{unit} (salah|keliru) (buang|dumping|muat|jalur)|{unit} mau diarahkan ke mana|{unit} (tidak jadi|batal) (muat|berangkat|ke {lokasi})
{unit} p2h (aman|ok|lengkap|selesai) siap (jalan|operasi|kerja)|{unit} (operator|driver) (sudah di unit|sudah naik|siap)|unit saya sudah (di parkiran|parkir|di {lokasi})|saya bawa {unit}|saya di {unit}|{unit} saya yang bawa|{unit} jalan (duluan|pelan pelan|terus)|{unit} (ikut|gabung) {unit} [ke {lokasi}]"""

T["HSE"] += r"""
{unit} (muatan|muatannya|material|batu) (tumpah|tumpah tumpah|jatuh|berceceran|jatuh di jalan)|(muatan|muatannya|material) {unit} (tumpah|berceceran|jatuh) di {lokasi}|{unit} pintu (vessel|bak) (tutup|ditutup|dikunci) [yang] rapat [muatannya tumpah]|{unit} tutup rapat (vesselnya|pintunya) (muatan|material) (tumpah|jatuh)|{unit} jangan (ngebut|ugal ugalan|nyalip|kencang kencang) [banyak orang]
(kasih tau|kasitau|bilangi|sampaikan ke|infokan ke) {unit} (pelan pelan|jangan ngebut|kurangi kecepatan|hati hati|jaga jarak)|yang bawa {unit} (tolong ditegur|ngebut|kencang sekali|ugal ugalan)|(driver|operator) {unit} (pingsan|kecelakaan motor|dibawa ke klinik|tertidur|kelelahan)|{unit} (kencang|laju) sekali (turun|naik|di {lokasi})"""

T["TUGAS"] += r"""
besok [pagi] {unit} (naik|masuk|ke) workshop [untuk] {servis}|{unit} besok [pagi] {servis}|{unit} besok (naik|masuk) workshop|{unit} (dijadwalkan|terjadwal) {servis} besok|besok {servis} {units}|{unit} nanti malam {servis}|{unit} jangan dulu (muat|jalan|operasi) tunggu arahan|(foto|video) (muatan|unit|posisi) {unit} [tolong]|mohon infonya {unit} (kenapa|di mana|posisi mana) [berhenti di {lokasi}]
siapa [yang] bawa {unit} [malam ini|tadi malam|kemarin]|{unit} sudah di mana|{unit} sudah (dimana|sampai mana)|{unit} mau ke mana|{unit} kenapa (berhenti|parkir|lama|tidak jalan)|kapan (datang|sampai|ada) {barang}[nya]|{barang} kapan datang|{barang} sudah datang belum|{unit} (pinjam|pinjamkan) {barang} (ke|dari) {unit}?"""

T["CONT"] += r"""
{unit} (mesinnya|transmisinya|kopling|{barang}) (dibongkar|diturunkan|dilepas|dibuka) [dulu] [lama ini|besok baru selesai|belum selesai]|{unit} (masih|sementara|sedang) dibongkar {barang}|{unit} dilas dulu {barang} [besok baru selesai|belum selesai]|{unit} {barang} (belum terpasang|belum dipasang|belum datang|belum ada)|{unit} masih ditunggu (part|{barang})[nya]|{unit} (lama|masih lama) ini {barang} {rusak}"""

T["GREAS"] += r"""
selesai {grease} {satu} unit : {units}|{grease} {satu} unit selesai {units}|{grease} {satu} unit: {units}|{grease} hari ini {units}|unit yang sudah {grease} {units}|sudah {grease} {units}|{units} sudah {grease}|{unit} sudah di gemuk|{unit} selesai di grease|{unit} insp & {grease} ok"""

T["RFU"] += r"""
sudah jadi {unit} [{kerja}]|{unit} sudah jadi [{kerja}]|{unit} sudah dikasih normal|{unit} (rem|lampu|ac|kopling|ban)nya sudah (normal|bagus|diganti|jadi|oke|nyala) [bisa jalan]|{unit} finish {kerja} lanjut (kerja|operasi|jalan)|{unit} beres {kerja} silahkan jalan"""


T["BD"] += r"""
{unit} minta tolong (dongkrak|mekanik|dibantu|ditarik|obeng|kunci roda), {rusak}|{unit} minta tolong {rusak}|tolong (bantu|dibantu) {unit} {rusak}|minta tolong {unit} {rusak} [di {lokasi}]|{unit} tolong (dibantu|dilihat|ditangani) {rusak}|{unit} minta (dongkrak|kunci roda|jumper) {rusak}|{unit} {rusak} minta tolong (dibantu|ditangani|segera)|{sebut} {unit} {rusak} (mohon|minta) (dibantu|ditangani)
{unit} {barang} (rusak|habis|tipis|pecah|bocor|putus)|{unit} {rusak}, {barang} (rusak|habis|tipis|pecah)|{unit} {rusak} lagi pak|{unit} (kumat|kambuh) lagi {rusak}"""

T["TUGAS"] += r"""
(jadwal|list|daftar|plan|rencana) {grease} (hari ini|malam ini|besok|shift 2|minggu ini) {units}|(jadwal|list|daftar|plan|rencana) {grease} : {units}|(jadwal|list|daftar|plan|rencana) {servis} (hari ini|besok|minggu ini) {units}|unit (yang akan|yang mau|untuk) {grease} {units}|{units} (masuk|ada di) jadwal {grease} (hari ini|besok)|tolong {grease} {units} (hari ini|malam ini)"""


T["INFO"] += r"""
{unit} (sementara|sedang|masih|baru) (bongkar|unloading|dumping|buang|muat|loading) di {tujuan}|{unit} (sementara|sedang|masih) (bongkar|unloading|buang) [muatan] di {lokasi}|{unit} (tunggu|menunggu|nunggu) (material|muatan|DT|giliran|antrian|{unit}|front|dozer|excavator|checker) [di {lokasi}]|{unit} (tunggu|menunggu|nunggu) (material|muatan) dari {unit}
{unit} muatan (habis|kosong) di {lokasi}|{unit} (minta|butuh) (air minum|makan|air galon)|{unit} air minum habis|{unit} ready di (front|{lokasi}) menunggu {unit}|{unit} sudah siap DT (merapat|masuk)|{unit} (loading point|titik muat) pindah ke {lokasi}|{unit} naik {lokasi} pelan muatan berat|{unit} muatan berat jalan pelan|operator {unit} sudah saya (hubungi|telpon|wa|kabari)"""

T["TUGAS"] += r"""
jadwal {grease} hari ini {units}|jadwal {grease} hari ini {units}|jadwal {grease} malam ini {units}|jadwal {grease} {units}|jadwal {servis} hari ini {units}|jadwal {servis} {units}|{unit} sudah saya (wa|telpon|hubungi|kabari) operatornya|sudah saya (wa|telpon|hubungi) operator {unit}|operator {unit} tidak angkat telpon"""


# Rekap jumlah unit: angkanya jumlah, bukan nomor unit.
T["INFO"] += r"""
unit ready {tipe} {dua} BD {dua}|unit ready {tipe} {dua} BD {satu}|{tipe} {dua} ready {dua} BD {satu}|ready {tipe} {dua} {tipe} {dua} {tipe} {satu} BD {satu}|unit (malam|siang|pagi) ready {tipe} {dua} BD {satu}|unit ready {tipe} {dua} {tipe} {dua} BD {satu}|{tipe} ready {dua} BD {dua}|total {tipe} {dua} BD {satu} standby {satu}
unit ready\n{tipe} {dua}\n{tipe} {dua}\nBD {satu}|{tipe} ready : {dua}\n{tipe} BD : {satu}|ready : {dua}\nBD : {satu}\nstandby : {satu}|populasi {tipe} {dua} ready {dua} BD {satu}|jumlah {tipe} {dua} yang jalan {dua} BD {satu}"""


# Di lapangan "schedule service" pada laporan berarti pekerjaannya sedang/sudah dilakukan; "jadwal ... besok" hanya rencana.
T["SERV"] += r"""
{unit} (schedule|sch) {servis}|{unit} (schedule|sch) {servis} {jamt}|(schedule|sch) {servis} {unit} {jamt}|{unit} (schedule|sch) {servis} RFU {jamt}|{unit} (schedule|sch) {servis}, {kerjas}|{unit} (schedule|sch) {servis} {mp}|{unit} (schedule|sch) {servis} selesai"""

T["GREAS"] += r"""
{unit} (schedule|sch) {grease}|(schedule|sch) {grease} {unit} {jamt}|{unit} (schedule|sch) {grease} {jamt}|{unit} (schedule|sch) {grease} selesai|{unit} (schedule|sch) {grease} {mp}"""

T["TUGAS"] += r"""
(schedule|sch) ({servis}|{grease}) (besok|lusa|minggu depan|minggu ini|nanti malam|bulan depan) {units}|{units} (schedule|sch) ({servis}|{grease}) (besok|lusa|minggu depan|nanti malam)|(schedule|jadwal) ({servis}|{grease}) (sudah keluar|belum keluar|berubah|diundur|mana)"""


# Kata sehari-hari tanpa arti mekanik: supaya kata yang tidak dikenal di samping kode unit tidak dianggap kerusakan.
def _kata_umum():
    kt = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/main/java/com/messagevault/app/core/bd/BdLexicon.kt"), encoding="utf-8").read()
    blok = kt[kt.index("private val COMMON"):]
    blok = blok[:blok.index(").split(")] if ").split(" in blok else blok[:6000]
    xs = " ".join(re.findall(r'"([^"]*)"', blok)).split()
    tambahan = """sudah belum masih akan bisa boleh harus ingin mau suka senang sedih marah kesal cepat lambat pelan kencang ramai sepi gelap terang mudah susah ringan bersih rapi berantakan jauh dekat tinggi rendah atas bawah
        depan belakang kiri kanan orang anak ibu bapak teman tetangga tamu polisi tentara guru siswa sekolah kampus kampung kota desa pasar warung mesjid masjid gereja kantor hotel rumah kamar dapur halaman kebun sawah hutan gunung sungai laut pantai
        nasi ikan ayam sayur buah air teh susu gula garam roti mie bakso sate gorengan makan minum masak cuci mandi tidur duduk berdiri jalan lari lompat bicara cerita tertawa menangis menunggu mencari menemukan membawa mengambil menaruh memberi menerima
        membeli menjual membayar menghitung menulis membaca melihat mendengar merasa berpikir ingat lupa tahu mengerti paham bingung yakin ragu takut berani kuat capek lelah segar sehat pagi siang sore malam kemarin tadi nanti lusa minggu bulan tahun
        pertama kedua ketiga terakhir berikutnya sebelumnya sekarang dulu lagi pernah sering jarang selalu kadang biasanya mungkin pasti tentu memang ternyata katanya kabarnya info berita kabar gambar foto video lagu musik film bola main menang kalah
        nama alamat nomor umur kerja libur cuti izin sakit sembuh dokter obat uang rekening hutang lunas mahal murah gratis diskon hadiah pesta acara undangan nikah lahir ulang tahun baju celana sepatu topi jaket tas payung kacamata jam gelang
        batu kayu besi pasir tanah rumput pohon daun bunga hujan panas dingin angin awan matahari bulan bintang langit warna merah kuning hijau biru hitam putih coklat abu besar kecil panjang pendek lebar sempit tebal tipis bulat kotak lurus bengkok
        mobil motor sepeda bis kapal pesawat kereta jembatan terminal bandara tiket parkir macet lancar jemput antar titip kirim paket barang kardus karung ember sapu tangga meja kursi lemari pintu jendela kunci lampu""".split()
    mekanik = set("rem ban oli mesin lampu kunci bocor rusak patah macet panas habis susah berat bengkok pintu kursi tipis angin belum masih menunggu".split())
    return [w for w in xs + tambahan if w not in mekanik and w.isalpha()]


def kata(n):
    return " ".join(pilih(KATA) for _ in range(n))


def selip(t):
    """Menyisipkan 1-2 kata umum di tengah kalimat."""
    ws = t.split(" ")
    if "\n" in t or len(ws) < 3:
        return t
    for _ in range(R.choice([1, 1, 2])):
        ws.insert(R.randint(1, len(ws)), pilih(KATA))
    return " ".join(ws)


def acak():
    """Kalimat dari kata umum acak: dengan kode unit condong ke info, tanpa kode unit obrolan."""
    n = R.choice([1, 2, 2, 3, 3, 4, 5, 6, 8])
    if R.random() < 0.6:
        ws = kata(n).split(" ")
        ws.insert(R.choice([0, 0, 0, len(ws), R.randint(0, len(ws))]), unit())
        return {"INFO": .6, "TUGAS": .15, "HSE": .15, "BD": .1}, " ".join(ws)
    return {"OBROLAN": .95, "BD": .05}, kata(n)


def bongkar(teks):
    out = []
    for baris in teks.strip().split("\n"):
        out += _pecah(baris)
    return [x for x in out if x.strip() or x == ""]


def _pecah(baris):
    """Memisahkan templat pada "|" yang berada di luar kurung."""
    out, buf, dalam = [], "", 0
    for c in baris:
        if c in "([":
            dalam += 1
        elif c in ")]":
            dalam -= 1
        if c == "|" and dalam == 0:
            out.append(buf)
            buf = ""
        else:
            buf += c
    out.append(buf)
    return out


KATA = _kata_umum()
TEMPLAT = {k: [x for x in bongkar(v) if x.strip()] for k, v in T.items()}


def isi(templat):
    # "[a|b]" = boleh ada, dan bila ada salah satu saja
    templat = re.sub(r"\[([^\[\]()]*\|[^\[\]()]*)\]", lambda m: "[(" + m.group(1) + ")]", templat)
    return jadi(templat).replace("\\n", "\n")


# ------------------------------------------------------------------ laporan berformat (label per baris)
def label(xs, v, tebal):
    k = pilih(xs)
    if R.random() < 0.25:
        k = k.upper()
    pemisah = pilih([" : ", ": ", " :", ":", "       : "])
    a = "*" if tebal else ""
    return f"{a}{k}{pemisah}{a and ''}{v}{a if R.random() < 0.3 else ''}"


def berformat(kelas):
    tebal = R.random() < 0.4
    b = []
    if R.random() < 0.55:
        b.append(pilih(["✅ LAPORAN UNIT ✅", "LAPORAN UNIT", "🚨 LAPORAN KERUSAKAN UNIT / BREAKDOWN REPORT 🚨", "Laporan BD", "BREAKDOWN REPORT", "Daily breakdown", "Laporan perbaikan", "Laporan pekerjaan", ""]) if kelas not in ("GREAS", "SERV")
                 else pilih(["LAPORAN UNIT", "Laporan greasing", "Laporan service", "Greasing harian", "✅ LAPORAN UNIT ✅", ""]))
    tg = SLOT["tgl"]()
    b.append(pilih([f"{SLOT['hari']()} {tg}", label(["Hari / Tanggal", "Tanggal", "Date", "Tgl"], tg, tebal), f"*{SLOT['hari']()}, {tg}*", ""]))
    if R.random() < 0.6:
        b.append(label(["Shift"], SLOT["shift"](), tebal))
    b.append(label(["Code Unit", "Code  Unit.", "Unit", "Kode Unit", "Unit No.", "Code Number", "No Unit", "🚜 Unit No."], unit(), tebal))
    if R.random() < 0.8:
        b.append(label(["HM/KM", "HM", "Hm", "Hour Meter (HM)", "HM / KM"], pilih([SLOT["hm"](), SLOT["hm"](), "-", ""]), tebal))
    ada_selesai = kelas in ("RFU", "GREAS", "SERV") or (kelas == "BD" and R.random() < 0.1)
    if R.random() < 0.85:
        b.append(label(["START", "Start", "Jam mulai", "BD Start", "Mulai"], jam() if kelas != "GREAS" or R.random() < 0.3 else "", tebal))
    if R.random() < 0.85:
        b.append(label(["FINISH", "Finish", "Jam selesai", "BD Stop", "Selesai"], jam() if ada_selesai else "", tebal))
    if R.random() < 0.8:
        b.append(label(["Location", "Lokasi", "Lokasi / Posisi", "Posisi", "LOCATION"], lokasi(), tebal))
    if kelas == "GREAS":
        if R.random() < 0.5:
            b.append(label(["Problem", "Problem.", "PROBLEM"], SLOT["grease"](), tebal))
        b.append(label(["Action", "Tindakan"], SLOT["grease"]() + (pilih([", ", " + "]) + kerja() if R.random() < 0.35 else ""), tebal))
    elif kelas == "SERV":
        b.append(label(["Problem", "Trouble", "Keluhan"], SLOT["servis"](), tebal))
        b.append(label(["Action", "Tindakan", "⚒️ Action"], "\n- " + "\n- ".join(kerja() for _ in range(R.randint(2, 5))) if R.random() < 0.5 else kerja_banyak(), tebal))
    else:
        b.append(label(["Problem", "PROBLEM / KENDALA", "Kendala", "Keluhan operator", "Trouble", "Keluhan", "❌ PROBLEM / KENDALA", "Masalah"], rusak_banyak(), tebal))
        if kelas != "BD" or R.random() < 0.4:
            b.append(label(["Action", "Tindakan", "Perbaikan", "⚒️ Action"], kerja_banyak() if kelas != "BD" else pilih(["", "-", kerja()]), tebal))
    st = {"BD": ["BD", "bd", "Breakdown", "BD", ""], "RFU": ["RFU", "Rfu", "rfu", "Ready", "RFU ✅"], "CONT": ["Continue", "CONTINUE", "W/P", "menunggu part", "masih proses", "lanjut"], "SERV": ["RFU", "Rfu", "RFU", "continue"], "GREAS": ["RFU", "rfu", "Rfu"], "RUN": ["Running", "RUNNING", "Beroperasi", "masih running"]}[kelas]
    if R.random() < 0.9:
        b.append(label(["Status", "STATUS", "Status Unit"], pilih(st), tebal))
    if R.random() < 0.7:
        b.append(label(["MP", "Man Power", "Mekanik", "👷🏻‍♂️Mekanik"], nama_banyak(), tebal))
    if R.random() < 0.3:
        b.append(label(["Pengawas", "GL", "Pengawas Lapangan", "Operator", "DRIVER/OPERATOR"], nama(), tebal))
    if R.random() < 0.3:
        b.append(label(["NOTE", "Noted", "Catatan", "Temuan"], pilih(["", "-", rusak(), "aman"]), tebal))
    if R.random() < 0.25:
        k = b[2:]
        R.shuffle(k)
        b = b[:2] + k
    return (pilih(["\n", "\n", "\n\n", "\n  "])).join(x for x in b if x != "" or R.random() < 0.3)


def judul_aplikasi(kelas):
    u = unit()
    j, w = {"BD": ("BREAKDOWN", "🔴"), "CONT": ("CONTINUE", "🟠"), "RFU": ("RFU", "🟢"), "RUN": ("MASIH RUNNING", "🔵"), "SERV": ("SERVICE", "🟢"), "GREAS": (pilih(["GREASING", "INSPEKSI"]), "🟢")}[kelas]
    return f"{w} *{u.upper()} · {j}*\n{SLOT['hari']().upper()}, {SLOT['tgl']().upper()}\nSHIFT {pilih(['1 (DAY)', '2 (NIGHT)'])}\n\n" + berformat(kelas)


# ------------------------------------------------------------------ gangguan: gaya ketik lapangan
SINGKAT = {
    "tidak": ["tdk", "gak", "ga", "tak", "gk", "tida", "nggak", "ndak"], "sudah": ["sdh", "udah", "sudh", "udh", "suda"], "belum": ["blm", "blum", "belom"], "yang": ["yg"], "untuk": ["utk", "buat"], "dengan": ["dgn"],
    "sekarang": ["skrg", "skrng"], "masih": ["msih", "msh"], "bisa": ["bs", "bsa"], "tolong": ["tlg", "tolng"], "mohon": ["mhn", "mohn"], "karena": ["krn", "karna"], "posisi": ["pss", "posis"], "mekanik": ["mknk", "mekanis"],
    "jam": ["jm"], "pak": ["pk", "pa"], "bang": ["bg"], "malam": ["mlm"], "pagi": ["pgi"], "besok": ["bsk"], "nanti": ["nnti", "ntar"], "di": ["d"], "dan": ["dn", "&"], "ganti": ["gnti", "diganti"], "selesai": ["slesai", "slsai", "kelar"],
    "menunggu": ["nunggu", "tunggu", "mnunggu"], "lanjut": ["lnjut", "lanjutt"], "operator": ["opr", "oprator"], "workshop": ["ws", "worshop"], "service": ["servis", "sevice"], "greasing": ["gresing", "greesing", "grising"], "ready": ["redy", "rady"],
    "bocor": ["bcor", "bocr"], "lampu": ["lmpu", "lamp"], "muatan": ["muatn", "mutan"], "loading": ["loding"], "standby": ["stanby", "stand by"], "timbangan": ["timbngan"], "kiri": ["kri"], "kanan": ["knan"], "belakang": ["blkg", "blakang"],
}
IMBUH = ["mi", "ji", "nya"]


def salah_ketik(w):
    if len(w) < 5 or not w.isalpha():
        return w
    i = R.randrange(1, len(w) - 1)
    c = R.random()
    if c < 0.35:
        return w[:i] + w[i + 1:]
    if c < 0.65:
        return w[:i] + w[i + 1] + w[i] + w[i + 2:]
    if c < 0.85:
        return w[:i] + w[i] + w[i:]
    return w[:i] + R.choice("aiueonrst") + w[i + 1:]


def gangguan(t, kuat):
    baris = []
    for line in t.split("\n"):
        kata = []
        for w in line.split(" "):
            low = w.lower()
            if low in SINGKAT and R.random() < 0.22 * kuat:
                w = pilih(SINGKAT[low])
            elif R.random() < 0.035 * kuat:
                w = salah_ketik(w)
            elif low in ("sudah", "ready", "bisa", "rusak", "masih", "bocor", "mati") and R.random() < 0.04 * kuat:
                w += pilih(IMBUH[:2])
            kata.append(w)
        baris.append(" ".join(kata))
    t = "\n".join(baris)
    c = R.random()
    if c < 0.30:
        t = t.lower()
    elif c < 0.36:
        t = t.upper()
    elif c < 0.62 and t:
        t = t[0].upper() + t[1:]
    return t


AWAL = ["izin info ", "ijin lapor ", "info ", "Info ", "lapor ", "selamat malam pak ", "malam pak, ", "pagi pak ", "Pagi ", "mohon maaf ", "update ", "Update : ", "pak ", "Pak ", "bang ", "siap pak ", "ndan ", "tabe pak ", "izin pak ", "monitor pak ", "ok pak ", "oke ", "siap, ", "assalamualaikum pak ", "bos ", "{sebut} "]
AKHIR = [" pak", " bang", " ya", " ya pak", " terima kasih", " makasih", " mohon arahan", " 🙏", " 🙏🙏", " tks", " bos", " ndan", " demikian", " mohon info", " {sebut}", ".", "..", " !", " sekarang", " barusan", " tadi", " malam ini", " pagi ini", " siap", " trims", " mohon dibantu", " infonya"]


def bungkus(t, kelas):
    if R.random() < 0.16:
        t = jadi(pilih(AWAL)) + " " + t if "\n" not in t else t
    if R.random() < 0.22 and "\n" not in t:
        x = pilih(AKHIR)
        t = t + (" " if x[0] == " " and R.random() < 0.96 else "") + jadi(x)
    return re.sub(r" {2,}", " ", t)


CAMPUR = [
    # pesan yang memang bisa dibaca dua arah: diajarkan sebagai "ragu"
    ("{unit} slip di {lokasi} jalan licin", {"INFO": .55, "BD": .45}), ("{unit} tidak bisa naik di {lokasi} jalan licin", {"INFO": .5, "BD": .5}), ("list unit BD {units}", {"BD": .5, "INFO": .5}), ("unit BD: {units}", {"BD": .6, "INFO": .4}),
    ("{unit} workshop", {"BD": .5, "INFO": .5}), ("{unit} di workshop", {"BD": .5, "INFO": .5}), ("{unit} masuk workshop", {"BD": .6, "INFO": .4}), ("{unit} stop", {"BD": .45, "INFO": .55}), ("{unit} stop di {lokasi}", {"BD": .4, "INFO": .6}), ("{unit} off", {"BD": .5, "INFO": .5}),
    ("{unit} tidak jalan", {"BD": .5, "INFO": .5}), ("{unit} habis solar", {"BD": .5, "INFO": .5}), ("{unit} gantikan {unit} yang BD", {"INFO": .6, "BD": .4}), ("{unit} ganti {unit} BD", {"INFO": .5, "BD": .5}), ("{unit} ditarik {unit} ke workshop", {"BD": .6, "INFO": .4}),
    ("unit ready {units}", {"RFU": .55, "INFO": .45}), ("{units} ready", {"RFU": .75, "INFO": .25}), ("{unit} sudah bisa", {"RFU": .6, "INFO": .4}), ("{unit} sudah aman", {"RFU": .55, "INFO": .45}), ("unit sudah ready", {"RFU": .65, "OBROLAN": .35}),
    ("unit sudah ready ya pak", {"RFU": .65, "OBROLAN": .35}), ("sudah ready", {"RFU": .5, "OBROLAN": .5}), ("siap operasi", {"RFU": .6, "OBROLAN": .4}), ("unitnya sudah RFU", {"RFU": .75, "OBROLAN": .25}), ("RFU", {"RFU": .7, "OBROLAN": .3}), ("RFU {jam}", {"RFU": .85, "OBROLAN": .15}), ("sudah RFU pak", {"RFU": .7, "OBROLAN": .3}),
    ("masih BD", {"CONT": .7, "OBROLAN": .3}), ("masih menunggu part", {"CONT": .7, "OBROLAN": .3}), ("masih proses", {"CONT": .6, "OBROLAN": .4}), ("belum ready", {"CONT": .55, "OBROLAN": .45}), ("lanjut besok", {"OBROLAN": .6, "CONT": .4}), ("menunggu part {barang}", {"CONT": .8, "TUGAS": .2}),
    ("{rusaks}", {"BD": .75, "OBROLAN": .25}), ("{rusaks} {jamt}", {"BD": .85, "OBROLAN": .15}), ("{kerjas}", {"RFU": .5, "TUGAS": .25, "CONT": .25}), ("{kerjas} selesai", {"RFU": .75, "OBROLAN": .25}), ("{kerjas} selesai {jam}", {"RFU": .85, "OBROLAN": .15}),
    ("{unit} {rusaks}?", {"TUGAS": .5, "BD": .5}), ("{unit} {rusaks} bisa ditangani?", {"BD": .65, "TUGAS": .35}), ("{unit} RFU {jam} {kerja}\\n{unit} BD {rusaks}", {"RFU": .5, "BD": .5}), ("{unit} BD {rusaks}\\n{unit} RFU {kerjas}", {"RFU": .5, "BD": .5}),
    ("{unit} RFU {kerja}\\n{unit} continue {kerja}\\n{unit} BD {rusak}", {"RFU": .4, "BD": .3, "CONT": .3}), ("{unit} (material|muatan) lengket di (vessel|bak)", {"INFO": .6, "BD": .4}), ("{unit} ban (kotor|berlumpur) harap dicuci", {"INFO": .5, "HSE": .5}), ("{unit} {rusak} nanti (dicek|diperbaiki) setelah (rit ini|pulang|istirahat)", {"RUN": .5, "BD": .5}),
    ("{unit} keluar workshop [{jamt}]", {"RFU": .65, "INFO": .35}), ("{unit} (sudah|baru) keluar dari workshop", {"RFU": .65, "INFO": .35}), ("{unit} kehabisan solar", {"BD": .55, "INFO": .45}), ("{unit} (nyangkut|tersangkut) di {lokasi}", {"BD": .5, "INFO": .5}), ("{unit} (cek|periksa) unit dulu", {"INFO": .5, "BD": .5}),
    ("ban serep {unit} (jatuh|hilang|bocor)", {"BD": .85, "INFO": .15}), ("{unit} mati (di {lokasi}|{jamt})", {"BD": .9, "INFO": .1}), ("{unit} mati lampu di {lokasi}", {"BD": .7, "INFO": .3}), ("{unit} tidak bisa (muat|dumping) [di {lokasi}]", {"BD": .5, "INFO": .5}),
    ("{unit} {verba} {partasing}", {"BD": .35, "RFU": .4, "CONT": .25}), ("{unit} {verba} {partasing}", {"BD": .35, "RFU": .4, "CONT": .25}), ("{unit} {verba} {partasing} {kerja}", {"BD": .3, "RFU": .45, "CONT": .25}), ("{verba} {partasing} {unit}", {"BD": .35, "RFU": .4, "CONT": .25}),
    ("{unit} schedule {verba} {partasing}", {"BD": .5, "TUGAS": .3, "SERV": .2}), ("schedule {verba} {barang} {unit}", {"BD": .4, "TUGAS": .4, "SERV": .2}), ("{unit} plan {verba} {barang}", {"TUGAS": .5, "CONT": .5}), ("{unit} pengecekan {barang}", {"BD": .6, "RFU": .2, "CONT": .2}), ("{unit} cek by team {asing}", {"BD": .5, "CONT": .3, "TUGAS": .2}),
    ("{rusaks}", {"BD": .8, "OBROLAN": .2}), ("{rusaks}", {"BD": .8, "OBROLAN": .2}), ("{rusaks}", {"BD": .8, "OBROLAN": .2}), ("{rusak} {lokasi}", {"BD": .8, "OBROLAN": .2}), ("ada {rusak}", {"BD": .8, "OBROLAN": .2}), ("{asing} {sisi} (bocor|patah|aus|retak|lepas)", {"BD": .7, "OBROLAN": .3}),
    ("{rusaks} mohon mekanik", {"BD": .9, "OBROLAN": .1}), ("unit saya {rusaks}", {"BD": .95, "OBROLAN": .05}), ("{rusaks}, unit parkir di {lokasi}", {"BD": .97, "OBROLAN": .03}), ("{kerjas}", {"RFU": .5, "TUGAS": .2, "CONT": .3}), ("{kerjas} {mp}", {"RFU": .7, "CONT": .3}),
    ("(schedule|sch) {servis} {unit}", {"SERV": .7, "TUGAS": .3}), ("(schedule|sch) {grease} {unit}", {"GREAS": .7, "TUGAS": .3}), ("(schedule|sch) {servis}", {"SERV": .7, "TUGAS": .3}), ("(schedule|sch) {grease}", {"GREAS": .7, "TUGAS": .3}),
    ("lampu jalan (km {satu}|{lokasi}) mati", {"INFO": .6, "HSE": .3, "BD": .1}), ("lampu (jalan|penerangan|tower) di {lokasi} (mati|padam|rusak)", {"INFO": .6, "HSE": .3, "BD": .1}),
    ("{unit} tolong ganti ban", {"BD": .5, "TUGAS": .5}), ("tolong {unit} di{kerja}", {"TUGAS": .5, "BD": .5}), ("{unit} ganti ban", {"BD": .55, "RFU": .45}), ("{unit} {kerja}", {"BD": .35, "RFU": .45, "CONT": .2}),
]

BOBOT = {"BD": 24, "RFU": 13, "CONT": 11, "RUN": 4, "SERV": 6, "GREAS": 7, "INFO": 34, "HSE": 13, "TUGAS": 17, "OBROLAN": 16, "CAMPUR": 14, "FORMAT": 8, "GABUNG": 10, "ACAK": 14}


def kalimat(k):
    return gangguan(isi(pilih(TEMPLAT[k])), pilih([0, 0.6, 1, 1, 1.6]))


def gabungan():
    """Beberapa kalimat dalam satu pesan; satu laporan di antara info tetap laporan."""
    sambung = pilih([". ", ", ", "\n", "\n", ".. ", " "])
    k = R.choices(KELAS, [16, 8, 9, 2, 4, 5, 24, 14, 9, 9])[0]
    if R.random() < 0.25:
        lap, lain = pilih(KELAS[:6]), pilih(KELAS[6:])
        xs = [kalimat(lap), kalimat(lain)]
        R.shuffle(xs)
        return {lap: 0.85, lain: 0.15}, sambung.join(xs)
    return {k: 1.0}, sambung.join(kalimat(k) for _ in range(R.choice([2, 2, 3, 4])))


def satu():
    k = R.choices(list(BOBOT), list(BOBOT.values()))[0]
    if k == "GABUNG":
        return gabungan()
    if k == "ACAK":
        y, t = acak()
        return y, bungkus(gangguan(t, 1), k)
    if k == "CAMPUR":
        t, y = pilih(CAMPUR)
        return y, bungkus(gangguan(isi(t), 1), k)
    if k == "FORMAT":
        k = R.choices(["BD", "RFU", "CONT", "SERV", "GREAS", "RUN"], [30, 25, 10, 12, 20, 3])[0]
        t = judul_aplikasi(k) if R.random() < 0.2 else berformat(k)
        return {k: 1.0}, gangguan(t, 0.4)
    t = isi(pilih(TEMPLAT[k]))
    if R.random() < 0.15:
        t = selip(t)
    return {k: 1.0}, bungkus(gangguan(t, pilih([0, 0.6, 1, 1, 1.6])), k)


def main():
    n, benih = int(sys.argv[1]), int(sys.argv[2])
    R.seed(benih)
    lihat = set()
    out = []
    while len(out) < n:
        y, t = satu()
        t = t.strip()
        if not t:
            continue
        kunci = t.lower()
        if kunci in lihat and R.random() < 0.8:
            continue
        lihat.add(kunci)
        out.append(",".join(f"{k}:{v}" for k, v in y.items()) + "\t" + t.replace("\t", " ").replace("\n", "\\n"))
    sys.stdout.write("\n".join(out) + "\n")


if __name__ == "__main__":
    main()
