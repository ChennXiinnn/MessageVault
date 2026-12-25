"""
Server Base Control tiruan untuk uji APK rilis: berjalan di komputer CI, dan emulator mencapainya di 127.0.0.1 lewat `adb reverse`.
Kontraknya di docs/KIRIM_BASE_CONTROL.md. Semua akun dan laporannya fiktif.
"""
import json
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

SANDI = "sandi-uji-7"


class Kotak:
    def __init__(self, port=8799):
        self.port = port
        self.permintaan = []  # (jalur, token, isi)
        self.isi = {}  # id -> pesan terakhir
        self.batal = set()
        self.diambil = []
        self.token = set()
        self.terpasang = True
        self.tiba = {}  # id -> jam pertama kali diterima
        self._n = 0
        self._kunci = threading.Lock()
        luar = self

        class Penjawab(BaseHTTPRequestHandler):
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

    def jawab(self, jalur, token, o):
        if jalur == "/api/login":
            if o.get("id") != "BC01" or o.get("password") != SANDI:
                return 401, {"galat": "ID karyawan, nomor HP, atau password salah"}
            self._n += 1
            kirim = f"kirim-{self._n}"
            self.token.add(kirim)
            akun = {"id": "BC01", "nama": "Base Control Uji", "peran": "basecontrol"}
            return 200, {"token": f"sesi-{self._n}", "habis": 1, "akun": akun, "wajib_ganti": False, "kirim": {"token": kirim, "habis": int(time.time() * 1000) + 7 * 86400000}}
        if jalur == "/api/logout":
            self.token.discard(token)
            return 200, {}
        if jalur == "/api/bc/kotak" and self.terpasang:
            if token not in self.token:
                return 401, {"galat": "Sesi habis. Masuk lagi"}
            r = {"diterima": 0, "sudah_ada": 0, "diperbarui": 0, "dibatalkan": 0, "ditolak": [], "diambil": self.diambil, "sekarang": int(time.time() * 1000)}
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
        return 404, {"galat": "Tidak ada"}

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
            return sum(p[0] == jalur for p in self.permintaan)
