"""
Server Base Control tiruan untuk uji APK rilis: berjalan di komputer CI, dan emulator mencapainya di 127.0.0.1 lewat `adb reverse`.
Kontraknya di docs/KIRIM_BASE_CONTROL.md, docs/PANTAUAN.md, dan docs/LAPORAN_SHEET.md. Semua akun dan laporannya fiktif; isi Pantauan-nya jawaban server yang sebenarnya atas
sheet karangan (app/src/sharedTest/resources/sheet), sama dengan yang dipakai tes instrumentasinya.
"""
import json
import pathlib
import re
import threading
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

SANDI = "sandi-uji-7"
MENUNGGU = {"AWAL": "Temuan awal", "MEKANIK": "Menunggu info mekanik", "GL": "Menunggu info GL", "INFO": "Menunggu informasi tambahan", "RUNNING": "Unit masih running", "ULANG": "Perlu diperiksa ulang"}
CONTOH_SHEET = pathlib.Path(__file__).resolve().parents[2] / "app/src/sharedTest/resources/sheet"


def contoh(nama):
    return json.loads((CONTOH_SHEET / f"{nama}.json").read_text(encoding="utf-8"))


class Kotak:
    def __init__(self, port=8799):
        self.port = port
        self.permintaan = []  # (jalur, token, isi)
        self.isi = {}  # id -> pesan terakhir
        self.batal = set()
        self.diambil = []
        self.token = set()
        self.ada_sheet = False  # True = server yang sudah punya Cek sheet
        self.token_sheet = set()
        self.sheet = json.loads((CONTOH_SHEET / "cek.json").read_text(encoding="utf-8"))
        self.ada_pantau = False  # True = server yang sudah punya Pantauan, lihat pasang_pantauan
        self.pantau = json.loads((CONTOH_SHEET / "pantau.json").read_text(encoding="utf-8"))
        self.per_tanggal = False  # True = website 30 Desember, lihat pasang_per_tanggal
        self.semua_unit = False  # True = website 31 Desember, lihat pasang_unit
        self.tanya = {}  # id pesan -> pesan yang belum pasti
        self.bukan = {}  # id pesan -> yang dinyatakan bukan laporan
        self.jam_pesan = {}  # tulisan pesan -> jam notifikasinya di emulator
        self.yakin = {}  # baris RFU -> 1 benar Ready, -1 belum
        self.awal = {}  # nomor laporan -> Temuan awal yang masih menunggu
        self.di_baris = {}  # unit -> baris sheet yang ditempati laporannya
        self.laporan = json.loads((CONTOH_SHEET / "laporan.json").read_text(encoding="utf-8"))  # isi sheet untuk menu Laporan
        self.baris_sheet = {b[0]: b[2] for b in self.laporan["baris"]}
        self.versi_laporan = 1
        self.terpasang = True
        self.tiba = {}  # id -> jam pertama kali diterima
        self._n = 0
        self._kunci = threading.Lock()
        luar = self

        class Penjawab(BaseHTTPRequestHandler):
            def do_GET(self):
                self.do_POST()

            def do_POST(self):
                mentah = self.rfile.read(int(self.headers.get("Content-Length") or 0)).decode()
                token = (self.headers.get("Authorization") or "").replace("Bearer ", "")
                with luar._kunci:
                    luar.permintaan.append((self.path, token, mentah))
                    status, jawab = luar.jawab(self.path, token, json.loads(mentah or "{}"))
                isi = json.dumps(jawab).encode()
                self.send_response(status)
                self.send_header("Content-Type", "application/json; charset=utf-8")
                self.send_header("Content-Length", str(len(isi)))
                self.end_headers()
                self.wfile.write(isi)

            def log_message(self, *_):
                pass

        self.server = ThreadingHTTPServer(("127.0.0.1", port), Penjawab)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()

    def pasang_pantauan(self):
        """Websitenya diganti ke versi yang punya Pantauan; sheet dan sambungannya tetap."""
        with self._kunci:
            self.ada_sheet = self.ada_pantau = True
            self.sheet = self.pantau["cek"]
            self.awal = {a["no"]: a for a in self.pantau["awal"]}

    def pasang_per_tanggal(self):
        """Websitenya diganti ke versi 30 Desember: temuan per tanggal, RFU dengan pesannya, UPDATE UNIT, pencarian, dan pesan yang belum pasti."""
        with self._kunci:
            self.ada_sheet = self.ada_pantau = self.per_tanggal = True
            self.pantau = contoh("pantauan")
            self.sheet = self.pantau["cek"]
            self.awal = {a["no"]: a for a in self.pantau["awal"]}
            self.tanya = {t["id"]: t for t in contoh("tanya")}

    def pasang_unit(self):
        """Websitenya diganti ke versi 31 Desember: juga keadaan semua unit (BD, CONTINUE, READY) dengan patokan sheet."""
        with self._kunci:
            self.ada_sheet = self.ada_pantau = self.per_tanggal = self.semua_unit = True
            self.pantau = contoh("unit")
            self.sheet = self.pantau["cek"]
            self.awal = {}
            self.tanya = {t["id"]: t for t in contoh("unit-tanya")}

    def ketik_sheet(self):
        """Base Control mengetik yang kurang di sheet: kejadian kedua DT-920, RFU DT-921, dan baris lama DT-933."""
        with self._kunci:
            self.pantau = contoh("unit-sesudah")
            self.sheet = self.pantau["cek"]

    def dari_hp(self, o):
        """
        Pesan yang dikutip dan memang dikirim HP ini memakai pengenal pesannya, seperti jawaban website yang sebenarnya. Yang dikirim dari HP lain hanya
        punya grup, jam, dan bunyinya; [jam_pesan] berisi jam sungguhan pesan contoh yang tadi masuk lewat notifikasi.
        """
        punya = {m["teks"]: i for i, m in self.isi.items() if i not in self.batal}

        def ganti(x):
            if isinstance(x, list):
                return [ganti(y) for y in x]
            if not isinstance(x, dict):
                return x
            x = {k: ganti(v) for k, v in x.items()}
            if "g" in x and x.get("t") in self.jam_pesan:
                x["w"] = self.jam_pesan[x["t"]]
            return {**x, "id": punya[x["t"]]} if "g" in x and "id" in x and x.get("t") in punya else x

        return ganti(o)

    def jawab(self, jalur, token, o):
        if jalur == "/api/login":
            if o.get("id") != "BC01" or o.get("password") != SANDI:
                return 401, {"galat": "ID karyawan, nomor HP, atau password salah"}
            self._n += 1
            kirim = f"kirim-{self._n}"
            self.token.add(kirim)
            akun = {"id": "BC01", "nama": "Base Control Uji", "peran": "basecontrol"}
            return 200, {"token": f"sesi-{self._n}", "habis": 1, "akun": akun, "wajib_ganti": False, "kirim": {"token": kirim, "habis": int(time.time() * 1000) + 7 * 86400000}}
        if jalur == "/api/kirim-token" and self.ada_sheet:
            nomor = token.replace("sesi-", "")
            if f"kirim-{nomor}" not in self.token:
                return 401, {"galat": "Sesi habis. Masuk lagi"}
            self.token.discard(f"kirim-{nomor}")
            self.token.add(f"kirim-{nomor}-b")
            if o.get("sheet") is True:
                self.token_sheet.add(f"kirim-{nomor}-b")
            return 200, {"token": f"kirim-{nomor}-b", "habis": int(time.time() * 1000) + 7 * 86400000, "sheet": o.get("sheet") is True}
        if jalur.startswith("/api/bc/sheet/") and self.ada_sheet:
            if token not in self.token or token not in self.token_sheet:
                return 401, {"galat": "Sesi habis. Masuk lagi"}
            return self.jawab_sheet(jalur[len("/api/bc/sheet/"):], o)
        if self.ada_pantau and jalur.startswith(("/api/bc/pantau", "/api/bc/chat", "/api/bc/temuan")):
            if token not in self.token or token not in self.token_sheet:
                return 401, {"galat": "Sesi habis. Masuk lagi"}
            return self.jawab_pantauan(jalur.partition("?")[0], o)
        if self.per_tanggal and jalur.startswith(("/api/bc/rfu", "/api/bc/semua", "/api/bc/cari", "/api/bc/kotak/")):
            if token not in self.token or token not in self.token_sheet:
                return 401, {"galat": "Sesi habis. Masuk lagi"}
            return self.jawab_per_tanggal(*jalur.partition("?")[::2], o)
        if jalur == "/api/logout":
            self.token.discard(token)
            return 200, {}
        if jalur == "/api/bc/kotak" and self.terpasang:
            if token not in self.token:
                return 401, {"galat": "Sesi habis. Masuk lagi"}
            r = {"diterima": 0, "sudah_ada": 0, "diperbarui": 0, "dibatalkan": 0, "ditolak": [], "diambil": self.diambil, "sekarang": int(time.time() * 1000)}
            if token in self.token_sheet:
                temuan = self.sheet["hasil"]["temuan"]
                r["sheet"] = {"waktu": r["sekarang"], "baca": r["sekarang"] - 60000, "galat": "", "jumlah": {k: sum(t["k"] == k for t in temuan) for k in {t["k"] for t in temuan}},
                              "masih": 3, "tab": "DESEMBER", "salah": [t["id"] for t in temuan if t["k"] == "salah"], "v": 1000}
                if self.ada_pantau:
                    r["sheet"]["awal"] = len(self.awal)
            for m in o["pesan"]:
                if m["hasil"] == "batal":
                    r["dibatalkan"] += m["id"] in self.isi and m["id"] not in self.batal
                    self.batal.add(m["id"])
                    continue
                r["diperbarui" if m["id"] in self.isi else "diterima"] += 1
                if self.isi.get(m["id"], m) != m and m["id"] in self.diambil:
                    self.diambil.remove(m["id"])  # yang disalin isi lamanya
                self.tiba.setdefault(m["id"], time.time())
                self.isi[m["id"]] = m
                self.batal.discard(m["id"])
            return 200, r
        return 404, {"galat": "Alamat tidak dikenal"}

    def jawab_pantauan(self, rute, o):
        if rute == "/api/bc/pantau":
            _, cek = self.jawab_sheet("cek", {})
            punya = [(re.search(r"\b(DT|EX)[ -]?(\d+)", m["teks"]), i, m) for i, m in self.isi.items() if i not in self.batal]
            laporan = [[f"WA-UJI-{u[1]}-{u[2]}", f"{u[1]}-{u[2]}", m["status"], self.di_baris.get(f"{u[1]}-{u[2]}", 0), "", [i]] for u, i, m in punya if u]
            lain = {"segar": {**self.pantau["segar"], "cek": len(self.tanya)}, "lain": {"cek": list(self.tanya), "bukan": list(self.bukan)}} if self.per_tanggal else {}
            return 200, self.dari_hp({**self.pantau, **lain, "cek": cek, "awal": list(self.awal.values()), "laporan": self.pantau["laporan"] + laporan})
        if rute == "/api/bc/chat":
            return 200, json.loads((CONTOH_SHEET / "chat.json").read_text(encoding="utf-8"))
        if rute == "/api/bc/temuan" and o.get("no") in self.awal:
            a = self.awal[o["no"]]
            if o["jadi"] in MENUNGGU:
                a.update(status=o["jadi"], nama=MENUNGGU[o["jadi"]], ditanya=o.get("ditanya", ""), alasan=o.get("alasan", ""), ingat=o.get("ingat", 60))
                return 200, {"ok": True, "teks": a["nama"]}
            del self.awal[o["no"]]
            return 200, {"ok": True, "teks": f"Jadi BD mulai {a['tanggal'][:5]} jam {(o.get('jam') or a['jam']).replace(':', '.')}" if o["jadi"] == "BD" else "Bukan BD"}
        return 409, {"galat": "Temuan ini sudah diputuskan"}

    def jawab_per_tanggal(self, rute, tanya, o):
        if rute == "/api/bc/rfu":
            r = contoh("rfu")
            r["baris"] = [{**b, "ya": self.yakin.get(b["id"], 0)} for b in r["baris"]]
            r = self.dari_hp(r)
            return 200, {**r, "belum": [b for b in r["belum"] if b["id"] not in self.bukan]}
        if rute == "/api/bc/semua":
            return 200, {**contoh("semua"), "bukan": list(self.bukan.values())}
        if rute == "/api/bc/cari":
            q = urllib.parse.parse_qs(tanya).get("q", [""])[0]
            if self.semua_unit and "920" in q:
                return 200, contoh("unit-cari")
            return 200, contoh("cari") if "902" in q else {"q": q, "unit": [], "hasil": [], "hari": 14, "penuh": False}
        if rute == "/api/bc/kotak/cek":
            return 200, list(self.tanya.values())
        if rute == "/api/bc/kotak/jawab":
            if (o.get("j") or {}).get("ulang") is not None:
                self.bukan.pop(o["id"], None)
                return 200, {"ok": True, "tempat": "masuk"}
            t = self.tanya.pop(o["id"], None)
            if o.get("bukan") is True:
                self.bukan[o["id"]] = {"id": o["id"], "versi": 1, "w": (t or {}).get("waktu", 0), "p": (t or {}).get("pengirim", ""), "g": (t or {}).get("grup", ""), "t": (t or {}).get("teks", ""), "u": []}
            elif t is None:
                return 409, {"galat": "Pesannya sudah berubah. Muat ulang halamannya"}
            return 200, {"ok": True, "tempat": "masuk"}
        return 404, {"galat": "Alamat tidak dikenal"}

    def jawab_sheet(self, rute, o):
        temuan = self.sheet["hasil"]["temuan"]
        rute, _, tanya = rute.partition("?")
        if rute == "cek":
            kini = int(time.time() * 1000)
            self.sheet["hasil"]["t"] = kini
            self.sheet["atur"]["jembatan"].update(pernah=kini - 60000, waktu=kini - 60000, baca=kini - 60000)
            return 200, self.sheet
        if rute == "laporan":
            return 200, self.isi_laporan(dict(x.partition("=")[::2] for x in tanya.split("&")))
        if rute == "atur":
            if o:
                self.sheet["atur"].update({k: o[k] for k in ("link", "mode", "tab") if k in o})
                self.sheet["atur"]["dibaca"] = [o["tab"] if o.get("mode") == "tetap" else "DESEMBER"]
            return 200, self.sheet["atur"]
        if rute == "jawab" and o.get("jawab") == "rfu":
            self.yakin[o["id"]] = int(o["ya"])
            return 200, {"ok": True}
        if rute == "jawab":
            self.sheet["hasil"]["temuan"] = [t for t in temuan if t["id"] != o["id"]]
            if o["jawab"] == "awal":
                t = next(t for t in temuan if t["id"] == o["id"])
                l, kini = t["l"], int(time.time() * 1000)
                self.awal[l["no"]] = {"no": l["no"], "unit": t["unit"], "status": o["jadi"], "nama": MENUNGGU[o["jadi"]], "buka": True, "ditanya": o.get("ditanya", ""), "alasan": o.get("alasan", ""), "sejak": kini, "ingat": o.get("ingat", 60),
                                      "ingat_lagi": 0, "tanggal": l["tanggal"], "shift": l["shift"], "jam": l["mulai"], "hm": l["hm"], "posisi": l["posisi"], "problem": l["problem"], "teks": ""}
                return 200, {"ok": True}
            return 200, {"ok": True, "ubah": ["RFU jam 10.15"]}
        if rute == "pelajaran" and "sesudah=" in tanya:
            return 200, {"sampai": tanya.split("sesudah=")[1].split("&")[0], "lagi": False, "baris": [], "akhir": {"DESEMBER": 13}, "unit": []}
        if rute == "pelajaran":
            return 200, json.loads((CONTOH_SHEET / "pelajaran.json").read_text(encoding="utf-8"))
        return 200, {"ok": True}

    def tulis(self, nomor, **sel):
        """Seperti mengetik di sheet: sel yang tidak disebut tetap, nomor yang belum ada = baris baru dengan tanggal baris terakhir."""
        kolom = self.laporan["kolom"]
        with self._kunci:
            akhir = self.baris_sheet[max(self.baris_sheet)][1]
            isi = list(self.baris_sheet.get(nomor) or [{"shift": "DAY", "tanggal": akhir, "bd_date": akhir}.get(k, "") for k in kolom])
            for k, v in sel.items():
                isi[kolom.index(k)] = v
            self.baris_sheet[nomor] = isi
            self.versi_laporan += 1

    def isi_laporan(self, tanya):
        def hari(t):
            return "".join(reversed(t.split("/")))

        status = self.laporan["kolom"].index("status")
        semua = sorted({b[1] for b in self.baris_sheet.values()}, key=hari, reverse=True)
        if tanya.get("daftar") == "1":
            return {"hari": [[t, sum(b[1] == t for b in self.baris_sheet.values())] for t in semua]}
        baru, kini = semua[0], int(time.time() * 1000)
        tanggal = tanya.get("tanggal") or baru
        v = f"{self.versi_laporan}.{hari(baru)}.{hari(tanya.get('tanggal', ''))}"
        atur = {**self.laporan["atur"], "jembatan": {**self.laporan["atur"]["jembatan"], "pernah": kini - 20000, "waktu": kini - 20000, "baca": kini - 20000}}
        if tanya.get("v") == v:
            return {"v": v, "t": kini, "sama": True, "atur": atur}
        baris = [[n, "", b] for n, b in sorted(self.baris_sheet.items()) if b[1] == tanggal]
        jam = 3600000
        jalan = {str(n): [kini - jam, kini - jam if b[4] == b[1] else kini - 25 * jam] for n, _, b in baris if b[status] != "RFU"} if tanggal == baru else {}
        return {**self.laporan, "v": v, "t": kini, "tanggal": tanggal, "baru": baru, "baris": baris, "jalan": jalan, "lain": [], "atur": atur}

    def teks(self):
        """Laporan yang tampil di alatnya sekarang."""
        with self._kunci:
            return [m["teks"] for i, m in self.isi.items() if i not in self.batal]

    def tunggu(self, potongan, detik=40):
        """Detik sampai laporan yang memuat [potongan] tiba; None bila tidak pernah."""
        mulai = time.time()
        while time.time() - mulai < detik:
            if any(potongan in t for t in self.teks()):
                return time.time() - mulai
            time.sleep(0.1)
        return None

    def jumlah(self, jalur):
        with self._kunci:
            return sum(p[0].partition("?")[0] == jalur for p in self.permintaan)
