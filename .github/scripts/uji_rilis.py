#!/usr/bin/env python3
"""
Uji pembaruan APK RILIS lewat layar emulator, seperti yang dilakukan pemilik HP:

 1. pasang versi lama, lewati layar awal, impor contoh chat, pilih grup laporan;
 2. pasang versi baru di atasnya (tanda tangan harus sama, arsip harus tetap ada);
 3. periksa tab Laporan BD, Disaring, Hapus + Urungkan, Salin semua, dan Coba AI;
 4. jalankan uji mandiri di Diagnostik (notifikasi simulasi -> listener -> database -> penyaring);
 5. hapus aplikasinya, lalu pasang versi baru dari awal.

Tes instrumentasi memakai APK debug. Uji ini memakai APK yang sama dengan yang dipasang pengguna (diperkecil R8),
jadi masalah yang hanya muncul di versi rilis ikut ketahuan. Semua data di sini fiktif.

Pemakaian: uji_rilis.py --lama lama.apk --baru baru.apk --keluaran folder
"""
import argparse
import datetime
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.messagevault.app"
MAIN = f"{PKG}/.MainActivity"
LISTENER = f"{PKG}/{PKG}.service.WhatsAppNotificationListener"
GRUP = "Grup BD Contoh"

# (pengirim, isi, tab yang diharapkan; None = harus disaring)
CONTOH = [
    ("Tono Uji", "DT 901 BD rem blong di km 12", "BD"),
    ("Rudi Uji", "DT 905 RFU 10.40 ganti lampu depan", "RFU"),
    ("Budi Uji", "DT 907 lanjut perbaikan kopling", "Continue"),
    ("Rudi Uji", "EX 950 greasing selesai 10.20", "Greasing"),
    ("Tono Uji", "DT 903 service 250 selesai", "Service"),
    ("Budi Uji", "920 ban bocor di km 14", "Perlu cek"),
    ("Sari Uji", "DT 912 perdana RNI", None),
    ("Sari Uji", "Dt 913 RNI per jam sekarang", None),
    ("Sari Uji", "Info muatan 914", None),
    ("Sari Uji", "Pak pengawas tolong di coaching DT 915 terkait overspeed malam ini dengan keadaan sedang ada muatan. terimakasih", None),
    ("Budi Uji", "siap pak, lanjut", None),
]

hasil = []
KELUARAN = "."
LEBAR, TINGGI = 1080, 2400


class Gagal(Exception):
    pass


def catat(teks=""):
    print(f"{datetime.datetime.now():%H:%M:%S} {teks}", flush=True)


def adb(*args, ok=True, timeout=180):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    out = (r.stdout + r.stderr).decode("utf-8", "replace")
    if ok and r.returncode != 0:
        raise Gagal(f"adb {' '.join(args)[:120]} -> {r.returncode}: {out[-500:]}")
    return out


def sh(perintah, ok=True, timeout=120):
    return adb("shell", perintah, ok=ok, timeout=timeout)


class Node:
    def __init__(self, e):
        self.text = e.get("text") or ""
        self.desc = e.get("content-desc") or ""
        self.cls = e.get("class") or ""
        self.checkable = e.get("checkable") == "true"
        self.checked = e.get("checked") == "true"
        self.enabled = e.get("enabled") == "true"
        a = [int(n) for n in re.findall(r"-?\d+", e.get("bounds") or "[0,0][0,0]")]
        self.x1, self.y1, self.x2, self.y2 = a

    @property
    def cx(self):
        return (self.x1 + self.x2) // 2

    @property
    def cy(self):
        return (self.y1 + self.y2) // 2

    def cocok(self, label, sama):
        return any((v == label) if sama else (label in v) for v in (self.text, self.desc) if v)


def layar():
    """Isi layar saat ini (teks aksesibilitas; tetap terbaca walau screenshot diblokir)."""
    for _ in range(10):
        out = sh("uiautomator dump /sdcard/ui.xml", ok=False, timeout=90)
        if "dumped" in out:
            xml = adb("exec-out", "cat", "/sdcard/ui.xml", ok=False)
            mulai = xml.find("<?xml")
            try:
                simpul = [Node(e) for e in ET.fromstring(xml[mulai:]).iter("node")]
            except ET.ParseError:
                time.sleep(1)
                continue
            macet = [n for n in simpul if "isn't responding" in n.text or "keeps stopping" in n.text]
            if macet:
                catat(f"Dialog sistem: {macet[0].text}")
                if PKG in macet[0].text or "MessageVault" in macet[0].text:
                    raise Gagal(f"aplikasi bermasalah: {macet[0].text}")
                for n in simpul:
                    if n.text in ("Wait", "Close app"):
                        sh(f"input tap {n.cx} {n.cy}")
                        break
                time.sleep(2)
                continue
            return simpul
        time.sleep(1.5)
    raise Gagal("layar tidak terbaca")


def cari(label, sama=True, simpul=None):
    return [n for n in (simpul or layar()) if n.cocok(label, sama) and n.x2 > n.x1 and n.y2 > n.y1]


def tunggu(label, detik=40, sama=True):
    batas = time.time() + detik
    while True:
        n = cari(label, sama)
        if n:
            return n
        if time.time() > batas:
            raise Gagal(f'"{label}" tidak muncul dalam {detik} detik. Layar: {ringkas()}')
        time.sleep(1)


def ringkas(maks=700):
    return " | ".join(n.text or n.desc for n in layar() if n.text or n.desc)[:maks]


def ketuk(label, sama=True, bawah=False, detik=30):
    n = tunggu(label, detik, sama)
    n = max(n, key=lambda k: k.cy) if bawah else n[0]
    sh(f"input tap {n.cx} {n.cy}")
    time.sleep(1.2)
    return n


def usap(turun=True, jarak=0.38):
    y1, y2 = int(TINGGI * 0.70), int(TINGGI * (0.70 - jarak))
    if not turun:
        y1, y2 = y2, y1
    sh(f"input swipe {LEBAR // 2} {y1} {LEBAR // 2} {y2} 900")
    time.sleep(0.8)


def gulir_ke(label, sama=True, maks=18, turun=True):
    sebelum = None
    for _ in range(maks):
        simpul = layar()
        n = cari(label, sama, simpul)
        nyaman = [k for k in n if TINGGI * 0.08 < k.cy < TINGGI * 0.90]
        if nyaman:
            return nyaman[0]
        kini = [(k.text, k.y1) for k in simpul if k.text]
        if kini == sebelum:  # sudah di ujung daftar
            if n:
                return n[0]
            break
        sebelum = kini
        usap(turun)
    raise Gagal(f'"{label}" tidak ditemukan setelah digulir. Layar: {ringkas()}')


def kumpulkan(maks=14):
    """Semua teks dari daftar yang bisa digulir, dari atas ke bawah."""
    semua, terakhir = [], None
    for _ in range(maks):
        teks = [n.text for n in layar() if n.text]
        for t in teks:
            if t not in semua:
                semua.append(t)
        if teks == terakhir:
            break
        terakhir = teks
        usap(True)
    return semua


def cek(nama, kondisi, detail=""):
    hasil.append((nama, bool(kondisi), detail))
    catat(f"{'LULUS' if kondisi else 'GAGAL'}  {nama}{f'  [{detail}]' if detail else ''}")
    return bool(kondisi)


def foto(nama):
    try:
        with open(os.path.join(KELUARAN, f"{nama}.png"), "wb") as f:
            f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
    except Exception as e:  # tangkapan layar hanya pelengkap
        catat(f"foto {nama} gagal: {e}")


def crash():
    out = adb("logcat", "-b", "crash", "-d", ok=False)
    return "\n".join(l for l in out.splitlines() if l.strip() and "beginning of crash" not in l) if PKG in out else ""


def buka(rute=None):
    tambahan = f" --es {PKG}.OPEN_ROUTE {rute}" if rute else ""
    sh(f"am start -W -n {MAIN}{tambahan}")
    time.sleep(2)


def ke_kotak():
    """Kotak Laporan BD lewat rute yang sama dengan notifikasi pengingat; harus tiba di daftarnya, bukan di sub-halaman."""
    buka("bd")
    tunggu("Kotak Laporan BD", 30)
    time.sleep(1)


def kembali():
    sh("input keyevent 4")
    time.sleep(1.2)


def tutup_keyboard():
    if "mInputShown=true" in sh("dumpsys input_method", ok=False):
        sh("input keyevent 4")
        time.sleep(1)


def saklar(label):
    """Saklar pada baris yang memuat [label]."""
    simpul = layar()
    baris = cari(label, True, simpul)
    if not baris:
        raise Gagal(f'baris "{label}" tidak ada')
    s = [n for n in simpul if n.checkable]
    if not s:
        raise Gagal(f'saklar untuk "{label}" tidak ada')
    return min(s, key=lambda n: abs(n.cy - baris[0].cy))


def pilih_tab(label):
    """Mengetuk satu tab Kotak Laporan BD; deretan tabnya digeser bila tab itu belum terlihat."""
    pola = re.compile(re.escape(label) + r"( · \d+)?")
    y = int(TINGGI * 0.15)
    for arah in ("", "awal", "awal", "akhir", "akhir", "akhir"):
        if arah:
            a, b = (0.2, 0.9) if arah == "awal" else (0.9, 0.2)
            sh(f"input swipe {int(LEBAR * a)} {y} {int(LEBAR * b)} {y} 400")
            time.sleep(1)
        # Hanya deretan tab di atas; label jenis yang sama juga ada di kartu laporan.
        n = [k for k in layar() if pola.fullmatch(k.text) and TINGGI * 0.12 < k.cy < TINGGI * 0.19 and k.x2 - k.x1 > 30]
        if n:
            sh(f"input tap {n[0].cx} {n[0].cy}")
            time.sleep(1.5)
            return n[0]
    raise Gagal(f"tab {label} tidak terlihat. Layar: {ringkas()}")


def nyalakan(label, nilai=True):
    s = saklar(label)
    if s.checked != nilai:
        sh(f"input tap {s.cx} {s.cy}")
        time.sleep(1.5)
    return saklar(label).checked == nilai


def impor(pesan, menit_lalu, gabung=False):
    """Membagikan file "Ekspor chat" WhatsApp (jam emulator, satu pesan per menit) ke MessageVault, lalu mengimpornya."""
    kini = int(sh("date +%s").strip())
    baris = []
    for i, (nama, isi) in enumerate(pesan):
        stempel = sh(f"date -d @{kini - 60 * (menit_lalu - i)} '+%d/%m/%y %H.%M'").strip()
        baris.append(f"{stempel} - {nama}: {isi}")
    lokal = os.path.join(KELUARAN, "contoh.txt")
    with open(lokal, "w", encoding="utf-8") as f:
        f.write("\n".join(baris) + "\n")
    tujuan = f"/data/local/tmp/Chat WhatsApp dengan {GRUP}.txt"
    adb("push", lokal, tujuan)
    sh(f"chmod 644 '{tujuan}'")
    uri = "file://" + tujuan.replace(" ", "%20")
    sh(f"am start -W -n {MAIN} -a android.intent.action.SEND -t text/plain --eu android.intent.extra.STREAM '{uri}'")
    tunggu("Pesan terbaca", 60)
    if gabung:
        gulir_ke("Gabungkan ke percakapan yang sudah ada…")
        ketuk("Gabungkan ke percakapan yang sudah ada…")
        ketuk(GRUP)
        tunggu(f"Gabungkan ke: {GRUP}")
    gulir_ke(f"Impor {len(pesan)} pesan")
    ketuk(f"Impor {len(pesan)} pesan")
    tunggu("Impor selesai", 60)


def pilih_grup():
    ketuk("Pilih grup", detik=60)
    tunggu("Penyaring BD")
    gulir_ke(GRUP)
    ok = nyalakan(GRUP)
    time.sleep(3)
    kembali()
    tunggu("Kotak Laporan BD")
    time.sleep(2)
    return ok


def yang_tampil():
    """Contoh pesan yang tampil di daftar yang sedang terbuka: (laporan, bukan laporan)."""
    teks = kumpulkan()
    ada = [(isi, tab) for _, isi, tab in CONTOH if any(isi in t for t in teks)]
    return [i for i, tab in ada if tab], [i for i, tab in ada if tab is None]


def versi_terpasang():
    out = sh(f"dumpsys package {PKG}", ok=False)
    nama = re.search(r"versionName=(\S+)", out)
    kode = re.search(r"versionCode=(\d+)", out)
    return (nama.group(1) if nama else "-"), int(kode.group(1)) if kode else 0


def lewati_layar_awal():
    buka()
    tunggu("Selamat datang di MessageVault", 90)
    gulir_ke("Nanti saja")
    ketuk("Nanti saja")
    tunggu("Arsip pesan WhatsApp pribadi")


def siapkan_versi_lama(apk):
    catat("== Versi lama ==")
    adb("install", "-r", apk)
    catat(f"terpasang: {versi_terpasang()}")
    sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS", ok=False)
    lewati_layar_awal()
    # Screenshot diblokir secara bawaan; dibuka di emulator supaya tampilannya bisa diperiksa.
    ketuk("Pengaturan")
    gulir_ke("Lindungi layar")
    nyalakan("Lindungi layar", False)
    kembali()

    # 1.2.0 hanya memilah pesan impor bila grupnya sudah dipilih: buat dulu percakapannya, pilih, baru impor contohnya.
    impor([("Tono Uji", "Selamat pagi"), ("Rudi Uji", "Pagi pak"), ("Budi Uji", "Pagi semua"), ("Sari Uji", "Pagi")], 200)
    sh(f"am force-stop {PKG}")  # 1.2.0 mengabaikan rute notifikasi pada sesi yang sama dengan layar selamat datang
    buka("bd")
    cek("Grup laporan dipilih di versi lama", pilih_grup())
    impor([(nama, isi) for nama, isi, _ in CONTOH], len(CONTOH) + 3, gabung=True)
    kembali()  # rute notifikasi 1.2.0 memulihkan sub-halaman terakhir, jadi kembali lewat tombol Kembali
    tunggu("Kotak Laporan BD")
    time.sleep(2)
    foto("1-versi-lama")
    laporan, bukan = yang_tampil()
    cek("Versi lama berisi laporan sebelum diperbarui", laporan, f"{len(laporan)} laporan")
    catat(f"Bukan laporan yang masih tampil di versi lama: {bukan}")


def perbarui(apk):
    catat("== Pembaruan ==")
    sebelum = versi_terpasang()
    out = adb("install", "-r", apk, ok=False)
    cek("APK baru terpasang di atas versi lama (tanda tangan sama)", "Success" in out, out.strip()[-160:])
    sesudah = versi_terpasang()
    cek("Nomor versi naik", sesudah[1] > sebelum[1], f"{sebelum} -> {sesudah}")
    buka()
    tunggu("Arsip pesan WhatsApp pribadi", 90)
    cek("Aplikasi terbuka setelah diperbarui, pengaturan lama terbaca", not cari("Selamat datang di MessageVault"))
    time.sleep(5)
    cek("Tidak ada crash setelah pembaruan", not crash(), crash()[:600])
    foto("2-dashboard")


def periksa_tab():
    catat("== Tab Laporan BD ==")
    ke_kotak()
    time.sleep(2)
    foto("3-semua")
    semua = kumpulkan()
    bocor = [isi for _, isi, tab in CONTOH if tab is None and any(isi in t for t in semua)]
    cek("Info operasional dan obrolan tidak tampil sebagai laporan", not bocor, str(bocor) if bocor else "")
    ke_kotak()
    for label in ["BD", "Continue", "RFU", "Service", "Greasing", "Running", "Perlu cek"]:
        pilih_tab(label)
        teks = kumpulkan(6)
        for _ in range(3):
            usap(False)
        harap = [isi for _, isi, tab in CONTOH if tab == label]
        lain = [isi for _, isi, tab in CONTOH if tab != label and any(isi in t for t in teks)]
        ada = all(any(isi in t for t in teks) for isi in harap)
        cek(f"Tab {label} berisi yang seharusnya", ada and not lain, f"harap {harap or 'kosong'}; tersasar {lain}" if not (ada and not lain) else "")
        foto(f"4-tab-{label.lower().replace(' ', '-')}")


def periksa_disaring():
    catat("== Disaring ==")
    ke_kotak()
    pilih_tab("Semua")
    gulir_ke("Disaring", turun=False)
    ketuk("Disaring")
    tunggu("Bukan laporan · 3 hari terakhir")
    foto("5-disaring")
    teks = kumpulkan()
    kurang = [isi for _, isi, tab in CONTOH if tab is None and not any(isi in t for t in teks)]
    cek("Semua yang bukan laporan ada di Disaring", not kurang, str(kurang) if kurang else "")
    kembali()


def periksa_hapus():
    catat("== Hapus dan urungkan ==")
    isi = next(i for _, i, tab in CONTOH if tab == "RFU")
    ke_kotak()
    pilih_tab("RFU")
    gulir_ke("Hapus")
    ketuk("Hapus")
    tunggu("Hapus laporan ini?")
    foto("6-hapus")
    ketuk("Bukan laporan")
    # Satu bacaan layar untuk dua hal, karena tombol Urungkan hanya tampil sebentar.
    batas, urung, simpul = time.time() + 20, [], []
    while not urung and time.time() < batas:
        simpul = layar()
        urung = cari("Urungkan", True, simpul)
    if not urung:
        raise Gagal(f"tombol Urungkan tidak muncul. Layar: {ringkas()}")
    sh(f"input tap {urung[0].cx} {urung[0].cy}")
    cek("Laporan yang dihapus hilang dari tab", not cari(isi, False, simpul))
    time.sleep(3)
    cek("Urungkan mengembalikan laporan", cari(isi, False))


def periksa_salin():
    catat("== Salin semua ==")
    ke_kotak()
    pilih_tab("Semua")
    harap = [isi for _, isi, tab in CONTOH if tab not in (None, "Perlu cek")]
    ketuk(f"Salin semua ({len(harap)})")
    cek("Pesan konfirmasi salin muncul", tunggu(f"{len(harap)} laporan disalin", 15, sama=False))
    ketuk("Pengaturan Penyaring BD")
    tunggu("Penyaring BD")
    gulir_ke("Nilai pesan ini")
    kolom = next(k for k in layar() if k.cls.endswith("EditText"))
    sh(f"input tap {kolom.cx} {kolom.cy}")
    time.sleep(1)
    sh("input keyevent 279")  # tempel
    time.sleep(2)
    tempel = next((k.text for k in layar() if k.cls.endswith("EditText") and k.text), "")
    kurang = [isi for isi in harap if isi not in tempel]
    asing = [isi for _, isi, tab in CONTOH if tab is None and isi in tempel]
    cek("Teks yang disalin memuat setiap laporan apa adanya, tanpa info lain", not kurang and not asing, f"kurang {kurang}; asing {asing}" if kurang or asing else "")
    catat("Hasil tempel:\n" + tempel)
    pola = re.compile(r"^\[\d\d\.\d\d, \d\d/\d\d/\d{4}\] [^:]+: ")
    isi_baris = [b for b in tempel.splitlines() if b.strip()]
    cek("Tiap baris salinan berformat [HH.mm, dd/MM/yyyy] Nama: isi",
        len(isi_baris) == len(harap) and all(pola.match(b) for b in isi_baris), f"{len(isi_baris)} baris")


def periksa_coba_ai():
    catat("== Coba AI ==")
    for teks, harap in [("DT 912 perdana RNI", "Disaring: bukan laporan"), ("DT 912 ngadat di tanjakan", "Masuk tab BD")]:
        ke_kotak()
        ketuk("Pengaturan Penyaring BD")
        tunggu("Penyaring BD")
        gulir_ke("Nilai pesan ini")
        kolom = next(k for k in layar() if k.cls.endswith("EditText"))
        sh(f"input tap {kolom.cx} {kolom.cy}")
        time.sleep(1)
        sh("input keycombination 113 29")  # Ctrl+A
        sh("input keyevent 67")
        sh(f"input text '{teks.replace(' ', '%s')}'")
        time.sleep(1)
        tutup_keyboard()
        gulir_ke("Nilai pesan ini")
        ketuk("Nilai pesan ini")
        time.sleep(2)
        usap(True, 0.15)
        isi = ringkas(6000)
        cek(f'Coba AI: "{teks}" -> {harap}', harap in isi and "AI:" in isi, "" if harap in isi and "AI:" in isi else isi)
        foto(f"7-coba-ai-{'bukan' if 'bukan' in harap else 'laporan'}")


def periksa_uji_mandiri():
    catat("== Uji mandiri (listener) ==")
    sh(f"cmd notification allow_listener {LISTENER}")
    time.sleep(3)
    ke_kotak()
    ketuk("Dashboard", bawah=True)
    tunggu("Arsip pesan WhatsApp pribadi", 60)
    ketuk("Pengaturan")
    gulir_ke("Diagnostik layanan")
    ketuk("Diagnostik layanan")
    tunggu("Kesehatan layanan pengarsipan")
    time.sleep(3)
    n = []
    for _ in range(14):
        n = [k for k in layar() if re.fullmatch(r"Jalankan \d+ skenario uji", k.text)]
        if n:
            break
        usap(True)
    if not n:
        cek("Uji mandiri", False, "tombol tidak ditemukan")
        return
    sh(f"input tap {n[0].cx} {n[0].cy}")
    batas, akhir = time.time() + 240, None
    while time.time() < batas:
        simpul = layar()
        akhir = next((k.text for k in simpul if k.text.startswith("Hasil: ")), None)
        if akhir:
            break
        blokir = [k.text for k in simpul if "Coba lagi" == k.text]
        if blokir:
            akhir = "terblokir: " + " | ".join(k.text for k in simpul if k.text)[-400:]
            break
        time.sleep(3)
    m = re.match(r"Hasil: (\d+) dari (\d+) skenario lulus", akhir or "")
    rinci = kumpulkan(5)
    foto("8-uji-mandiri")
    cek("Uji mandiri: semua skenario lulus", m and m.group(1) == m.group(2), akhir or "tidak ada hasil")
    if not (m and m.group(1) == m.group(2)):
        catat("\n".join(rinci))


def periksa_pemasangan_baru(apk):
    catat("== Pemasangan baru ==")
    adb("uninstall", PKG)
    adb("install", apk)
    lewati_layar_awal()
    impor([(nama, isi) for nama, isi, _ in CONTOH], len(CONTOH) + 3)
    kembali()  # halaman impor ditutup; tanpa ini menu Dashboard mengingatnya (perilaku wajar menu bawah)
    ke_kotak()  # juga pada sesi pertama, rute pengingat harus tiba di Kotak Laporan BD
    cek("Pasang baru: grup dipilih setelah riwayatnya diimpor", pilih_grup())
    laporan, bukan = yang_tampil()
    harap = [isi for _, isi, tab in CONTOH if tab]
    cek("Pasang baru: laporan dari riwayat impor langsung terpilah", sorted(laporan) == sorted(harap) and not bukan,
        f"{len(laporan)} dari {len(harap)} laporan; tersasar {bukan}")
    foto("9-pasang-baru")
    ketuk("Dashboard", bawah=True)
    cek("Pasang baru: menu Dashboard berfungsi pada sesi pertama", tunggu("Arsip pesan WhatsApp pribadi", 20))


def main():
    global KELUARAN, LEBAR, TINGGI
    p = argparse.ArgumentParser()
    p.add_argument("--lama", required=True)
    p.add_argument("--baru", required=True)
    p.add_argument("--keluaran", default="hasil-rilis")
    a = p.parse_args()
    KELUARAN = a.keluaran
    os.makedirs(KELUARAN, exist_ok=True)
    adb("wait-for-device")
    ukuran = re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]
    LEBAR, TINGGI = int(ukuran[0]), int(ukuran[1])
    catat(f"Android {sh('getprop ro.build.version.release').strip()} (API {sh('getprop ro.build.version.sdk').strip()}), layar {LEBAR}x{TINGGI}")
    # Dialog sistem ("Pixel Launcher isn't responding") disembunyikan; setelannya dibaca saat konfigurasi berubah.
    for perintah in ("settings put global hide_error_dialogs 1", "cmd uimode night yes", "cmd uimode night no"):
        sh(perintah, ok=False)
    adb("logcat", "-b", "crash", "-c", ok=False)

    siapkan_versi_lama(a.lama)
    perbarui(a.baru)
    bagian = {
        "tab": periksa_tab,
        "disaring": periksa_disaring,
        "hapus": periksa_hapus,
        "salin": periksa_salin,
        "Coba AI": periksa_coba_ai,
        "uji mandiri": periksa_uji_mandiri,
        "pasang baru": lambda: periksa_pemasangan_baru(a.baru),
    }
    for nama, jalankan in bagian.items():
        try:
            jalankan()
        except Exception as e:
            cek(f"Bagian {nama}", False, f"{type(e).__name__}: {e}"[:900])
            foto(f"gagal-{nama.lower().replace(' ', '-')}")
    c = crash()
    cek("Tidak ada crash sampai akhir", not c, c[:1500])


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        cek("Jalannya uji", False, str(e)[:1500])
        foto("gagal-akhir")
        c = crash()
        if c:
            catat("CRASH:\n" + c[:4000])
    gagal = [h for h in hasil if not h[1]]
    catat(f"RINGKASAN: {len(hasil) - len(gagal)} lulus, {len(gagal)} gagal")
    for nama, _, detail in gagal:
        catat(f"  GAGAL {nama}: {detail}")
    sys.exit(1 if gagal or not hasil else 0)
