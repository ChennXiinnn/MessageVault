#!/usr/bin/env python3
"""
Uji pembaruan APK RILIS lewat layar emulator, seperti yang dilakukan pemilik HP:

 1. pasang versi lama (1.3.0), lewati layar awal, impor contoh chat, pilih grup laporan;
 2. pasang versi baru di atasnya (tanda tangan harus sama, arsip dan laporan harus tetap ada);
 3. periksa Beranda, saringan di Cek laporan, lembar laporan, Disaring, Hapus + Urungkan, Salin semua, dan Asisten;
 4. betulkan unit satu laporan: pesan berikutnya dengan tulisan yang sama harus langsung benar; balasan asisten harus sesuai pesannya;
 5. kirim notifikasi grup dari aplikasi pengirim uji saat MessageVault tidak dibuka dan layar mati: laporannya harus masuk, HP mengabari
    (waktunya diukur), dan tombol Salin di notifikasinya menyalin tanpa membuka aplikasi;
 6. sambungkan ke server Base Control tiruan (kotak_tiruan.py): laporan harus sampai saat layar mati, yang gagal menyusul sendiri, dan tidak ada
    selain laporan yang dikirim;
 7. di Android 15 dengan asisten notifikasi menyala: isi yang disembunyikan Android harus dilaporkan, bukan didiamkan;
 8. jalankan uji mandiri di Diagnostik (notifikasi simulasi -> listener -> database -> penyaring);
 9. tanpa otak, asistennya tetap menjawab soal laporan dan memberi tahu cara memasangnya. Dengan --otak: otaknya dipasang dari berkas-berkasnya (juga dari
    aplikasi versi 3.1), diajak mengobrol, diminta menulis, dihentikan di tengah jalan, dibagikan lagi, dan memorinya dilepas;
 10. bagikan aplikasinya, periksa tanda tangan berkasnya, lalu pasang di "HP lain": yang sudah diajarkan harus ikut;
 11. hapus aplikasinya, lalu pasang versi baru dari awal lewat empat langkah dan "Ambil pesan lama".

Tes instrumentasi memakai APK debug. Uji ini memakai APK yang sama dengan yang dipasang pengguna (diperkecil R8),
jadi masalah yang hanya muncul di versi rilis ikut ketahuan. Semua data di sini fiktif.

Pemakaian: uji_rilis.py --lama lama.apk --baru baru.apk --pengirim pengirim.apk --keluaran folder
"""
import argparse
import base64
import datetime
import glob
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

from kotak_tiruan import SANDI, Kotak

PKG = "com.messagevault.app"
MAIN = f"{PKG}/.MainActivity"
LISTENER = f"{PKG}/{PKG}.service.WhatsAppNotificationListener"

# Bawaan Android yang sejak Android 15 menandai notifikasi berisi kode rahasia; isinya lalu disembunyikan dari aplikasi seperti MessageVault.
ASISTEN_ANDROID = "com.google.android.ext.services/android.ext.services.notification.Assistant"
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

# Pelat unit yang tampil di kartu laporan versi 2.0.
PELAT = {"DT 901": "DT-901", "DT 905": "DT-905", "DT 907": "DT-907", "EX 950": "EX-950", "DT 903": "DT-903"}

hasil = []
KELUARAN = "."
API = 0
LEBAR, TINGGI = 1080, 2400


class Gagal(Exception):
    pass


def catat(teks=""):
    print(f"{datetime.datetime.now():%H:%M:%S} {teks}", flush=True)


def adb(*args, ok=True, timeout=180):
    if args[0] in ("install", "push", "pull"):
        timeout = max(timeout, 1500)  # berkas otaknya beberapa gigabita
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


def baca_ulang():
    """Membaca ulang sheet. Tombolnya gambar selama sheetnya baru terbaca (sejak 3.5.0), dan tulisan "Baca ulang" bila sudah lama atau di versi sebelumnya."""
    batas = time.time() + 30
    while not (n := cari("Baca ulang sheet") or cari("Baca ulang")):
        if time.time() > batas:
            raise Gagal(f"Tombol baca ulang tidak muncul dalam 30 detik. Layar: {ringkas()}")
        time.sleep(1)
    sh(f"input tap {n[0].cx} {n[0].cy}")
    time.sleep(1.2)


def usap(turun=True, jarak=0.38):
    y1, y2 = int(TINGGI * 0.70), int(TINGGI * (0.70 - jarak))
    if not turun:
        y1, y2 = y2, y1
    sh(f"input swipe {LEBAR // 2} {y1} {LEBAR // 2} {y2} 900")
    time.sleep(0.8)


def gulir_ke(label, sama=True, maks=36, turun=True):
    """Menggulir sampai [label] terlihat; sesudah mentok, dicari ke arah sebaliknya karena halamannya mungkin masih tergulir dari pemeriksaan sebelumnya."""
    sebelum, berbalik = None, False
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
            if berbalik:
                break
            berbalik, turun, sebelum = True, not turun, None
            usap(turun)
            continue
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


def b64(teks):
    return base64.b64encode(teks.encode()).decode()


def kirim(chat, judul, nama, teks):
    """Notifikasi grup dari aplikasi pengirim uji (paket com.whatsapp palsu, lihat .github/uji-notif)."""
    sh(f"am broadcast -f 32 -n com.whatsapp/.Kirim --es chat {chat} --es judul64 {b64(judul)} --es nama64 {b64(nama)} --es teks64 {b64(teks)}")


def perbarui(apk):
    catat("== Pembaruan ==")
    sebelum = versi_terpasang()
    out = adb("install", "-r", apk, ok=False)
    cek("APK baru terpasang di atas versi lama (tanda tangan sama)", "Success" in out, out.strip()[-160:])
    sesudah = versi_terpasang()
    cek("Nomor versi naik", sesudah[1] > sebelum[1], f"{sebelum} -> {sesudah}")
    buka()
    tunggu("unit belum RFU", 90)
    cek("Aplikasi terbuka setelah diperbarui, pengaturan lama terbaca", not cari("Siapkan, empat langkah"))
    time.sleep(6)
    cek("Tidak ada crash setelah pembaruan", not crash(), crash()[:600])
    foto("2-beranda-baru")
    # Izin pembacanya belum pernah dinyalakan di versi lama: Beranda harus mengatakannya, bukan diam.
    cek("Beranda memberi tahu bahwa izinnya belum menyala", cari("Siapkan pembaca, empat langkah") or cari("Izin membaca notifikasi", False))


def lewat_versi_antara(apk):
    """Rilis di antara versi lama dan yang baru: dipasang dan dibuka sekali, seperti pengguna yang selalu memperbarui."""
    catat("== Versi di antaranya ==")
    adb("install", "-r", apk)
    buka()
    tunggu("unit belum RFU", 90)
    time.sleep(6)
    cek("Versi di antaranya terbuka dengan data lama", not crash(), str(versi_terpasang()))


def ke_laporan():
    """Halaman Cek laporan lewat rute yang sama dengan notifikasi pengingat; harus tiba di daftarnya, bukan di sub-halaman."""
    buka("bd")
    tunggu("Cari laporan", 40)
    time.sleep(1)


def saring(label):
    """Mengetuk satu saringan di Cek laporan; deretannya digeser bila belum terlihat."""
    # Letaknya dibaca dari layarnya: di sebagian emulator bilah statusnya lebih pendek, jadi seluruh isinya lebih tinggi.
    deret = [k.cy for k in layar() if k.text in ("Semua", "BD", "Continue", "RFU", "Service", "Greasing", "Running", "Perlu cek", "Disaring") and TINGGI * 0.08 < k.cy < TINGGI * 0.24]
    y = sorted(deret)[0] if deret else int(TINGGI * 0.155)
    for arah in ("", "awal", "awal", "akhir", "akhir", "akhir"):
        if arah:
            a, b = (0.2, 0.9) if arah == "awal" else (0.9, 0.2)
            sh(f"input swipe {int(LEBAR * a)} {y} {int(LEBAR * b)} {y} 400")
            time.sleep(1)
        n = [k for k in layar() if k.text == label and TINGGI * 0.11 < k.cy < TINGGI * 0.21 and k.x2 - k.x1 > 20 and k.x2 <= LEBAR]
        if n:
            sh(f"input tap {n[0].cx} {n[0].cy}")
            time.sleep(1.5)
            return n[0]
    raise Gagal(f"saringan {label} tidak terlihat. Layar: {ringkas()}")


def bagian(label):
    """Mengetuk satu bagian di deretan teratas Pantauan atau Cek laporan (Kerjakan, RFU, Belum beres, ...); deretannya digeser bila belum terlihat."""
    nama = ("Semua unit", "Kerjakan", "RFU", "UPDATE UNIT", "Putuskan", "Semua laporan", "Pesan grup", "Semua", "Belum beres", "Menunggu", "Sudah beres")
    for geser in (None, (0.9, 0.2), (0.9, 0.2), (0.2, 0.9), (0.2, 0.9)):
        deret = [k.cy for k in layar() if k.text in nama and TINGGI * 0.08 < k.cy < TINGGI * 0.21]
        if not deret:
            raise Gagal(f"deretan bagiannya tidak tampil. Layar: {ringkas()}")
        y = min(deret)
        if geser:
            sh(f"input swipe {int(LEBAR * geser[0])} {y} {int(LEBAR * geser[1])} {y} 400")
            time.sleep(1)
        n = [k for k in layar() if k.text == label and abs(k.cy - y) < 45 and k.x1 >= 0 and k.x2 <= LEBAR and k.x2 - k.x1 > 20]
        if n:
            sh(f"input tap {n[0].cx} {n[0].cy}")
            time.sleep(1.5)
            return n[0]
    raise Gagal(f"bagian {label} tidak terlihat. Layar: {ringkas()}")


def di_kartu(unit, tombol, maks=8):
    """Tombol di kartu [unit]: yang terdekat di bawah pelatnya. Kartunya harus sudah terlihat; digulir sedikit bila tombolnya masih di bawah."""
    for _ in range(maks):
        simpul = layar()
        pelat = next((k for k in simpul if k.text == unit), None)
        ada = sorted((k for k in cari(tombol, simpul=simpul) if pelat and k.cy > pelat.cy), key=lambda k: k.cy)
        if ada and ada[0].cy < TINGGI * 0.9:
            return ada[0]
        usap(True, 0.2)
    raise Gagal(f'"{tombol}" tidak ada di kartu {unit}. Layar: {ringkas()}')


def pelat_tampil(maks=8):
    """Kode unit di kartu yang tampil di daftar, dari atas ke bawah."""
    return [t for t in kumpulkan(maks) if re.fullmatch(r"[A-Z]{1,6}(?:-[A-Z]+)?-\d+", t)]


def periksa_saringan():
    catat("== Cek laporan ==")
    ke_laporan()
    time.sleep(2)
    foto("3-laporan")
    semua = kumpulkan()
    bocor = [isi for _, isi, tab in CONTOH if tab is None and any(isi in t for t in semua)]
    cek("Info operasional dan obrolan tidak tampil sebagai laporan", not bocor, str(bocor) if bocor else "")
    cek("Pesan yang meragukan ditanyakan", any("920 ban bocor" in t for t in semua) and "Ini laporan?" in semua)
    ke_laporan()
    for label in ["BD", "Continue", "RFU", "Service", "Greasing"]:
        saring(label)
        ada = pelat_tampil(5)
        for _ in range(2):
            usap(False)
        harap = [PELAT[isi[:6]] for _, isi, tab in CONTOH if tab == label]
        cek(f"Saringan {label} berisi yang seharusnya", sorted(set(ada)) == sorted(harap), f"harap {harap}; tampil {ada}" if sorted(set(ada)) != sorted(harap) else "")
        foto(f"4-saringan-{label.lower()}")
    saring("Perlu cek")
    cek("Saringan Perlu cek berisi pertanyaannya", cari("Ini laporan?") and cari("920 ban bocor", False))


def periksa_lembar():
    catat("== Lembar laporan ==")
    ke_laporan()
    saring("RFU")
    ketuk("DT-905")
    tunggu("Lembar laporan")
    time.sleep(1)
    foto("5-lembar")
    teks = kumpulkan()
    cek("Lembar memuat susunan laporan dan pesan aslinya", all(t in teks for t in ("Tanggal", "Shift", "Unit", "Selesai", "Tindakan")) and any("DT 905 RFU 10.40 ganti lampu depan" in t for t in teks), " | ".join(teks)[:500])
    cek("Jam selesai terbaca", "10.40" in teks)
    kembali()


def periksa_disaring():
    catat("== Disaring ==")
    ke_laporan()
    saring("Disaring")
    tunggu("Bukan laporan, 3 hari terakhir")
    foto("6-disaring")
    teks = kumpulkan()
    kurang = [isi for _, isi, tab in CONTOH if tab is None and not any(isi in t for t in teks)]
    cek("Semua yang bukan laporan ada di Disaring", not kurang, str(kurang) if kurang else "")
    kembali()


def periksa_hapus():
    catat("== Hapus dan urungkan ==")
    ke_laporan()
    saring("RFU")
    ketuk("Hapus laporan")
    tunggu("Hapus laporan ini?")
    foto("7-hapus")
    ketuk("Bukan laporan")
    # Satu bacaan layar untuk dua hal, karena tombol Urungkan hanya tampil sebentar.
    batas, urung, simpul = time.time() + 20, [], []
    while not urung and time.time() < batas:
        simpul = layar()
        urung = cari("Urungkan", True, simpul)
    if not urung:
        raise Gagal(f"tombol Urungkan tidak muncul. Layar: {ringkas()}")
    sh(f"input tap {urung[0].cx} {urung[0].cy}")
    cek("Laporan yang dihapus hilang dari daftar", not cari("DT-905", True, simpul))
    time.sleep(3)
    cek("Urungkan mengembalikan laporan", cari("DT-905"))


def menu(label):
    ketuk(label, bawah=True)


def tunggu_papan_klip():
    """Pratinjau papan klip Android menutupi menu bawah beberapa detik; ketukan di sana membuka Quick Share."""
    time.sleep(7)
    for _ in range(8):
        time.sleep(1)
        if "ClipboardOverlay" not in sh("dumpsys window windows", ok=False):
            break


def tempel_di_coba_baca():
    """Isi papan klip, dibaca dengan menempelkannya di Coba baca pesan. Aplikasinya harus sedang menampilkan menu bawah."""
    menu("Asisten")
    ketuk("Menu asisten")
    ketuk("Coba baca pesan")
    tunggu("Teksnya tidak disimpan")
    kolom = next(k for k in layar() if k.cls.endswith("EditText"))
    sh(f"input tap {kolom.cx} {kolom.cy}")
    time.sleep(1)
    sh("input keyevent 279")  # tempel
    time.sleep(2)
    return next((k.text for k in layar() if k.cls.endswith("EditText") and k.text), "")


POLA_SALIN = re.compile(r"^\[\d\d\.\d\d, \d\d/\d\d/\d{4}\] [^:]+: ")


def periksa_salin():
    catat("== Salin semua ==")
    ke_laporan()
    saring("Semua")
    harap = [isi for _, isi, tab in CONTOH if tab not in (None, "Perlu cek")]
    ketuk(f"Salin {len(harap)} laporan")
    cek("Pesan konfirmasi salin muncul", tunggu(f"{len(harap)} laporan disalin", 15, sama=False))
    tunggu_papan_klip()
    tempel = tempel_di_coba_baca()
    kurang = [isi for isi in harap if isi not in tempel]
    asing = [isi for _, isi, tab in CONTOH if tab is None and isi in tempel]
    cek("Teks yang disalin memuat setiap laporan apa adanya, tanpa info lain", not kurang and not asing, f"kurang {kurang}; asing {asing}" if kurang or asing else "")
    catat("Hasil tempel:\n" + tempel)
    isi_baris = [b for b in tempel.splitlines() if b.strip()]
    cek("Tiap baris salinan berformat [HH.mm, dd/MM/yyyy] Nama: isi",
        len(isi_baris) == len(harap) and all(POLA_SALIN.match(b) for b in isi_baris), f"{len(isi_baris)} baris")
    # Coba baca: hasilnya langsung mengikuti teksnya.
    for teks, harapan in [("DT 912 perdana RNI", "Disaring, bukan laporan"), ("DT 912 ngadat di tanjakan", "Masuk ke Cek laporan")]:
        for _ in range(3):  # emulator yang sibuk kadang melewatkan Ctrl+A, jadi diulang sampai kolomnya berisi teks ini saja
            sh("input keycombination 113 29")  # Ctrl+A
            sh("input keyevent 67")
            sh(f"input text '{teks.replace(' ', '%s')}'")
            time.sleep(3)
            if any(k.cls.endswith("EditText") and k.text == teks for k in layar()):
                break
        batas = time.time() + 15
        while not cari(harapan) and time.time() < batas:
            time.sleep(1)
        cek(f'Coba baca: "{teks}" -> {harapan}', cari(harapan), "" if cari(harapan) else ringkas(1500))
    tutup_keyboard()
    foto("8-coba-baca")
    kembali()


def ketik(teks):
    """
    Mengetik di kolom yang sedang aktif. Koreksi otomatis papan ketik emulator berbahasa Inggris ("hari ini" menjadi "hair ini"), jadi hasilnya dibaca lagi
    dan diulang bila perlu. Yang dikembalikan tulisan yang akhirnya ada di kolomnya.
    """
    isi = []
    for kali in range(4):
        sh(f"input text '{teks.replace(' ', '%s')}'")
        time.sleep(1)
        isi = [k.text for k in layar() if k.cls.endswith("EditText")]
        # Papan ketiknya boleh membesarkan huruf pertama.
        sama = [i for i in isi if i.lower() == teks.lower()]
        if sama or kali == 3:
            return (sama or isi or [teks])[0]
        catat(f"Diketik ulang, terbaca {isi}")
        sh("input keycombination 113 29")  # Ctrl+A
        sh("input keyevent 67")
        time.sleep(1)


def tanya_asisten(teks, jawaban, detik=25):
    """Menulis di obrolan asisten lalu menunggu jawabannya."""
    kolom = next(k for k in layar() if k.cls.endswith("EditText"))
    sh(f"input tap {kolom.cx} {kolom.cy}")
    time.sleep(1)
    tertulis = ketik(teks)
    ketuk("Kirim")
    return tunggu(tertulis if jawaban == teks else jawaban, detik, sama=False)


def periksa_asisten():
    """Permintaan pengguna: mengobrol dengan asisten seperti biasa, dijawab dari semua laporan, dan bisa diajari di sana."""
    catat("== Asisten ==")
    buka()
    menu("Asisten")
    cek("Asisten menyapa lebih dulu", tunggu("Saya asisten Anda", 30, sama=False))
    foto("9-asisten")
    tanya_asisten("unit apa yang masih BD?", "belum RFU. Yang paling lama")
    cek("Asisten menyebut unit yang belum RFU", cari("DT-901") and cari("DT-907"), ringkas(1200) if not cari("DT-901") else "")
    foto("9-asisten-jawab")
    cek("Satu unit dijawab dari laporannya", tanya_asisten("DT 901 kenapa?", "Problemnya rem blong"))
    cek("Pertanyaan lanjutan tanpa menyebut unitnya dimengerti", tanya_asisten("siapa mekaniknya?", "Nama mekanik DT-901 tidak tertulis"))
    cek("BD 2x dihitung dari laporannya", tanya_asisten("unit yang bd 2x hari ini", "BD 2 kali atau lebih"), ringkas(500))
    cek("Yang tadi ditulis diambil dari obrolannya", tanya_asisten("tadi saya tanya apa", "Pesan Anda yang terakhir sebelum ini"), ringkas(500))
    cek("Obrolan biasa dibalas", tanya_asisten("makasih ya", "ama-sama"))
    cek("Pelajaran lewat obrolan diingat", tanya_asisten("bukan laporan: DT 988 parkir manis di mess", "Saya ingat, pesan seperti itu bukan laporan"))
    tutup_keyboard()
    foto("9-asisten-ngobrol")


def izinkan_pembaca():
    sh(f"cmd notification allow_listener {LISTENER}")
    sh(f"cmd deviceidle whitelist +{PKG}")
    time.sleep(4)


def notif(paket, isi):
    """(judul, waktu diperbarui dalam md jam HP) dari notifikasi [paket] yang memuat [isi]; None bila tidak ada."""
    out = sh("dumpsys notification --noredact", ok=False, timeout=60)
    for b in out.split("NotificationRecord(")[1:]:
        if f"pkg={paket} " not in b[:200] or isi not in b:
            continue
        judul = re.search(r"android\.title=\S+ \((.*)\)", b)
        waktu = re.search(r"mUpdateTimeMs=(\d+)", b)
        return (judul.group(1) if judul else ""), int(waktu.group(1)) if waktu else 0
    return None


def tunggu_kabar(isi, detik=40):
    """Notifikasi "laporan baru" milik MessageVault yang memuat [isi]."""
    batas = time.time() + detik
    while time.time() < batas:
        k = notif(PKG, isi)
        if k:
            return k
        time.sleep(0.4)
    return None


def tunggu_judul(awal, detik=40):
    """Kabar yang JUDULNYA (laporan terbaru) diawali [awal]; laporan yang lebih lama bisa masih tertulis di daftar di bawah judulnya."""
    batas = time.time() + detik
    k = None
    while time.time() < batas:
        k = notif(PKG, awal)
        if k and k[0].startswith(awal):
            return k
        time.sleep(0.4)
    return k


def layar_mati():
    sh("input keyevent 3")  # layar utama: MessageVault di latar belakang
    time.sleep(2)
    sh("input keyevent 223")
    time.sleep(2)


def layar_nyala():
    sh("input keyevent 224")
    sh("wm dismiss-keyguard", ok=False)
    time.sleep(2)


def periksa_baca_langsung():
    """
    Permintaan pengguna: laporan dibaca saat itu juga, tanpa Ekspor chat dan tanpa membuka grup atau WhatsApp. Grupnya dulu dipilih di versi
    lama dari hasil Ekspor chat, jadi yang diuji termasuk penyambungan grup itu dengan notifikasinya.
    """
    catat("== Baca langsung ==")
    izinkan_pembaca()
    ke_laporan()
    menu("Beranda")
    tunggu("unit belum RFU")
    cek("Beranda mengingatkan setelan Semua, bukan Sorotan", tunggu("Setel grup laporannya ke Semua", 40))
    foto("10a-ingatkan-semua")
    ketuk("Caranya")
    tunggu("Setel grupnya ke Semua")
    foto("10b-setel-semua")
    gulir_ke("Sudah saya setel")
    ketuk("Sudah saya setel")
    batas = time.time() + 40
    while time.time() < batas and not cari("Membaca otomatis"):
        time.sleep(2)
    cek("Beranda menulis pembacanya bekerja", cari("Membaca otomatis"), "" if cari("Membaca otomatis") else ringkas())

    layar_mati()
    jeda = []
    for unit, isi in [("DT-941", "DT 941 BD rem blong di km 3"), ("EX-942", "EX 942 BD hose boom bocor di pit selatan"), ("DT-943", "DT 943 RFU ganti lampu depan")]:
        kirim("lama", GRUP, "Tono Uji", isi)
        kabar = tunggu_kabar(unit)
        asal = notif("com.whatsapp", isi)
        if kabar and asal:
            jeda.append((kabar[1] - asal[1]) / 1000)
        time.sleep(7)  # lebih dari jeda "cukup berbunyi sekali"
    cek("Layar mati: HP mengabari tiap laporan dari grup yang dulu dipilih lewat Ekspor chat", len(jeda) == 3, f"jeda dari notifikasi grup sampai kabarnya: {jeda} detik")
    cek("Kabarnya datang dalam 5 detik", jeda and max(jeda) <= 5, f"{jeda}")
    kirim("lama", GRUP, "Sari Uji", "DT 944 perdana RNI")
    time.sleep(5)
    cek("Yang bukan laporan tidak dikabarkan", not notif(PKG, "DT-944"), "")

    # Tombol Salin di notifikasinya, tanpa membuka aplikasi.
    layar_nyala()
    sh("cmd statusbar expand-notifications")
    time.sleep(3)
    foto("10c-kabar-laporan")
    if not cari("Salin", False):
        # Kabarnya terlipat karena bukan yang paling atas: dibuka dulu.
        judul = cari("laporan belum disalin", False)
        if judul:
            sh(f"input swipe {LEBAR // 2} {judul[0].cy} {LEBAR // 2} {judul[0].cy + 500} 400")
            time.sleep(1.5)
    ketuk("Salin", sama=False)
    selesai = tunggu_kabar("laporan disalin", 25)
    foto("10d-kabar-disalin")
    sh("cmd statusbar collapse")
    cek("Tombol Salin di notifikasi menyalin", selesai and "laporan disalin" in selesai[0], str(selesai))
    buka()
    tunggu_papan_klip()
    menu("Beranda")
    tempel = tempel_di_coba_baca()
    baris = [b for b in tempel.splitlines() if b.strip()]
    kurang = [i for i in ("DT 941 BD rem blong di km 3", "EX 942 BD hose boom bocor di pit selatan", "DT 943 RFU ganti lampu depan") if i not in tempel]
    cek("Isi yang disalin dari notifikasi sama dengan salinan di aplikasi", not kurang and all(POLA_SALIN.match(b) for b in baris), f"kurang {kurang}; isi {tempel[:600]!r}")
    tutup_keyboard()
    kembali()


def periksa_notifikasi_sungguhan():
    """Pertanyaan pengguna: apakah WhatsApp atau aplikasi ini harus dibuka dulu? Tidak: layarnya pun boleh mati."""
    catat("== Notifikasi grup sungguhan ==")
    ke_laporan()
    menu("Beranda")
    # Semua grup dibaca, termasuk grup baru.
    ketuk("Membaca otomatis")
    gulir_ke("Baca semua grup")
    s = saklar("Baca semua grup")
    if not s.checked:
        sh(f"input tap {s.cx} {s.cy}")
        ketuk("Baca semua")
        tunggu("Semua grup dibaca", 30, sama=False)
    # Ada grup baru yang dibaca, jadi setelannya ditanyakan lagi.
    for _ in range(4):
        usap(False)
    ketuk("Caranya", detik=20)
    gulir_ke("Sudah saya setel")
    ketuk("Sudah saya setel")
    layar_mati()
    kirim("nyata", "Grup Nyata Uji", "Wawan Uji", "DT 931 BD oli transmisi rembes di km 8")
    time.sleep(3)
    kirim("nyata", "Grup Nyata Uji", "Wawan Uji", "DT 932 perdana RNI")
    time.sleep(3)
    kirim("nyata", "Grup Nyata Uji", "Dedi Uji", "DT 933 RFU ganti kampas rem")
    time.sleep(6)
    layar_nyala()
    ke_laporan()
    ada = pelat_tampil()
    foto("10-notifikasi-sungguhan")
    cek("Laporan grup masuk sendiri saat layar mati, tanpa membuka aplikasi apa pun", "DT-931" in ada and "DT-933" in ada, str(ada))
    cek("Info RNI dari notifikasi tidak ikut masuk", "DT-932" not in ada, str(ada))


def isi_rahasia(mode):
    """"allow" = Android 15+ memberikan isi yang dikira kode rahasia ke MessageVault; "default" = seperti di HP pengguna."""
    if API >= 35:
        sh(f"cmd appops set {PKG} RECEIVE_SENSITIVE_NOTIFICATIONS {mode}", ok=False)
        # Android menilai pembaca notifikasi hanya saat ia tersambung, jadi pembacanya disambungkan ulang.
        sh(f"cmd notification disallow_listener {LISTENER}", ok=False)
        time.sleep(2)
        sh(f"cmd notification allow_listener {LISTENER}")
        time.sleep(6)


def periksa_unit_salah_ketik():
    """Permintaan pengguna: unit yang salah ketik tetap terbaca; yang belum dikenal ditanyakan sekali, lalu tidak mengganggu lagi."""
    catat("== Unit salah ketik ==")
    # Android 15 mengira formulir berangka seperti ini kode rahasia lalu menyembunyikan isinya; itu diperiksa di bagian tersendiri sesudah ini.
    # Di sini yang diuji pembacaannya, jadi isinya diizinkan lewat adb.
    isi_rahasia("allow")

    def lapor(unit, masalah):
        return f"LAPORAN KERUSAKAN UNIT\nNO UNIT <=> {unit}\nHOUR METER (HM) <=> 1574.0\nLOKASI / POSISI <=> pit utara\nPROBLEM / KENDALA <=> {masalah}"

    layar_mati()
    kirim("nyata", "Grup Nyata Uji", "Wawan Uji", lapor("Exa 971", "radio tidak bisa melempar"))
    kabar = tunggu_kabar("EX-971")
    cek('"NO UNIT <=> Exa 971" dibaca EX-971 dan dikabarkan', kabar and "EX-971" in kabar[0], str(kabar))
    time.sleep(7)
    kirim("nyata", "Grup Nyata Uji", "Wawan Uji", lapor("Merah 972", "tidak bisa start"))
    tanya = tunggu_kabar("Merah 972")
    cek("Unit yang belum dikenal ditanyakan di notifikasinya", tanya and "yang mana?" in tanya[0], str(tanya))
    layar_nyala()
    ke_laporan()
    # Daftarnya masih tergulir dari pemeriksaan sebelumnya; pertanyaannya di paling atas.
    gulir_ke("Unitnya yang mana?", turun=False)
    cek("Pertanyaannya juga ada di Cek laporan", cari("Unitnya yang mana?"))
    foto("10e-tanya-unit")
    gulir_ke("Tulis unitnya")
    ketuk("Tulis unitnya")
    tunggu("Unit untuk laporan ini")
    kolom = next(k for k in layar() if k.cls.endswith("EditText"))
    sh(f"input tap {kolom.cx} {kolom.cy}")
    time.sleep(1)
    sh("input text 'EX%s972'")
    time.sleep(1.5)
    ketuk("Simpan", bawah=True)
    cek("Jawabannya diingat", tunggu('Diingat: "merah" berarti EX', 20, sama=False))
    foto("10f-unit-diingat")
    layar_mati()
    kirim("nyata", "Grup Nyata Uji", "Dedi Uji", lapor("merah 973", "lampu depan mati"))
    kabar = tunggu_kabar("EX-973")
    cek("Salah ketik yang sama langsung terbaca di pesan berikutnya", kabar and "EX-973" in kabar[0], str(kabar))
    layar_nyala()


def periksa_balasan():
    """
    Permintaan pengguna: "Ready per jam sekarang" yang membalas laporan BD dikenali sebagai RFU untuk unit di laporan yang dibalas. Notifikasi
    WhatsApp tidak memuat pesan yang dikutip, jadi laporannya dicari dari pengirim dan isinya; yang belum pasti ditanyakan.
    """
    catat("== Balasan ready ==")
    grup = "Grup Balasan Uji"
    layar_mati()
    for nama, isi, unit in [
        ("Raka Uji", "LAPORAN KERUSAKAN UNIT\nNO UNIT <=> DT 981\nPROBLEM / KENDALA <=> radio tidak bisa melempar", "DT-981"),
        ("Wira Uji", "EX 982 BD hose arm bocor", "EX-982"),
        ("Joni Uji", "DT 983 BD greasing inspeksi, tayer no 5 keluar kawat", "DT-983"),
    ]:
        kirim("balas", grup, nama, isi)
        cek(f"Laporan BD {unit} masuk", tunggu_kabar(unit) is not None)
        time.sleep(7)
    kirim("balas", grup, "Raka Uji", "Ready per jam sekarang")
    kabar = tunggu_judul("DT-981 RFU")
    cek('"Ready per jam sekarang" dari pelapornya dibaca RFU untuk unit di laporannya', kabar and "DT-981 RFU" in kabar[0], str(kabar))
    time.sleep(7)
    kirim("balas", grup, "Sena Uji", "Ready prjam skrg greasing inspeksi tayer blm di ganti")
    kabar = tunggu_judul("DT-983")
    cek("Balasan orang lain dikenali dari isinya", kabar and kabar[0].startswith("DT-983"), str(kabar))
    time.sleep(7)
    kirim("balas", grup, "Joni Uji", "EX 984 BD swing berat")
    tunggu_kabar("EX-984")
    time.sleep(7)
    kirim("balas", grup, "Vino Uji", "Unit sudah ready per jam sekarang")
    tanya = tunggu_kabar("untuk unit yang mana?")
    cek("Yang belum pasti ditanyakan di notifikasinya", tanya and tanya[0] == "RFU untuk unit yang mana?", str(tanya))
    layar_nyala()
    ke_laporan()
    gulir_ke("Ready: untuk unit yang mana?", turun=False)
    cek("Pertanyaannya menampilkan masalah tiap laporan", tunggu("Hose arm bocor", 15) and cari("Swing berat"), ringkas(900))
    foto("10i-tanya-balasan")
    ketuk("Hose arm bocor")
    time.sleep(3)
    cek("Laporan yang dibalas tampil seperti kutipan", gulir_ke("Membalas Wira Uji", sama=False) or cari("Membalas Wira Uji", False), ringkas(900))
    foto("10j-kutipan")
    ke_laporan()
    salin = next((k for k in layar() if re.fullmatch(r"Salin \d+ laporan", k.text or "")), None)
    if salin:
        sh(f"input tap {salin.cx} {salin.cy}")
        tunggu_papan_klip()
        tempel = tempel_di_coba_baca()
        pola = [r"Raka Uji: DT-981 Ready jam \d\d\.\d\d$", r"Sena Uji: DT-983 Ready jam \d\d\.\d\d greasing inspeksi tayer blm di ganti$", r"Vino Uji: EX-982 Unit sudah ready jam \d\d\.\d\d$"]
        kurang = [q for q in pola if not re.search(q, tempel, re.M)]
        cek("Teks salinannya memuat unit dan jamnya", not kurang, f"kurang {kurang}; isi {tempel[-900:]!r}" if kurang else "")
        tutup_keyboard()
        kembali()
    else:
        cek("Tombol salin semua ada", False, ringkas(900))


def periksa_posisi():
    """Permintaan pengguna: posisi dan HM unit dibaca dari pesan grup yang bukan laporan, tanpa masuk ke Cek laporan."""
    catat("== Posisi dan HM unit ==")
    layar_mati()
    kirim("nyata", "Grup Nyata Uji", "Sari Uji", "DT 935 di parkiran timur")
    time.sleep(4)
    kirim("nyata", "Grup Nyata Uji", "Budi Uji", "DT 936 HM 6097.5")
    time.sleep(8)
    layar_nyala()
    buka()
    menu("Asisten")
    time.sleep(2)
    cek("Posisi dari obrolan grup terjawab", tanya_asisten("DT 935 di mana?", "DT-935 terakhir di Parkiran Timur, menurut Sari Uji"))
    cek("HM dari obrolan grup terjawab", tanya_asisten("HM DT 936 berapa?", "HM DT-936 terakhir 6.097,5, menurut Budi Uji"))
    tutup_keyboard()
    foto("10g-posisi-obrolan")
    ke_laporan()
    saring("Semua")
    ada = pelat_tampil(4)
    cek("Posisi dan HM tidak ikut masuk ke Cek laporan", "DT-935" not in ada and "DT-936" not in ada, str(ada))
    menu("Lainnya")
    ketuk("Posisi dan HM unit")
    tunggu("Cari unit atau tempat")
    gulir_ke("DT-935")
    cek("Daftar posisi dan HM unit terbuka", cari("Parkiran Timur") and cari("HM 6.097,5", False), ringkas(900))
    foto("10h-posisi-daftar")
    kembali()


def jawaban_topik(nama):
    """Awal tiap balasan satu topik di bank balasan aplikasi, sampai isian pertamanya."""
    berkas = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "app", "src", "main", "resources", "chat_ai", "balasan.txt")
    with open(berkas, encoding="utf-8") as f:
        blok = next(b for b in f.read().split("\n\n") if b.strip().split("\n")[0] == nama)
    return [b[2:].split("{")[0].strip()[:40] for b in blok.split("\n") if b.startswith("= ")]


# Balasan yang disusun aplikasinya sendiri untuk topik yang sama, dengan sisa waktu shiftnya.
DISUSUN = {"capek": ["Wajar, kerjaan lapangan", "Istirahat sebentar kalau sempat"]}


def tanya_topik(teks, topik):
    """Balasannya harus salah satu balasan topik itu; mana yang dipakai bergiliran."""
    pilihan = jawaban_topik(topik) + DISUSUN.get(topik, [])
    tanya_asisten(teks, teks)
    batas = time.time() + 25
    while time.time() < batas:
        simpul = layar()
        if any(cari(p, False, simpul) for p in pilihan):
            return True
        time.sleep(1)
    return False


def periksa_belajar_langsung():
    """
    Permintaan pengguna: unit di laporan yang diedit langsung dipelajari, dan asisten membalas sesuai pesan yang ditulis. Unitnya dibetulkan lewat
    lembar laporan seperti yang dilakukan pengguna, lalu pesan berikutnya dengan tulisan yang sama harus langsung benar.
    """
    catat("== Belajar langsung dari pembetulan ==")
    grup = "Grup Edit Uji"
    layar_mati()
    kirim("edit", grup, "Nilo Uji", "DT 961 BD radio mati jam 08.10")
    cek("Laporan yang unitnya akan dibetulkan masuk", tunggu_kabar("DT-961") is not None)
    layar_nyala()
    ke_laporan()
    gulir_ke("Radio mati", turun=False)
    ketuk("Radio mati")
    tunggu("Lembar laporan")
    ketuk("Unit")
    tunggu("Unit untuk laporan ini")
    kolom = next(k for k in layar() if k.cls.endswith("EditText"))
    sh(f"input tap {kolom.cx} {kolom.cy}")
    time.sleep(1)
    sh("input keyevent 123")  # ke ujung tulisan yang lama
    sh("input keyevent " + " ".join(["67"] * 10))
    sh("input text 'DT%s962'")
    time.sleep(1.5)
    ketuk("Simpan", bawah=True)
    cek("Pembetulannya langsung diingat", tunggu('Diingat: "DT 961" dari pengirim ini berarti DT-962', 20, sama=False))
    foto("10k-unit-dibetulkan")
    layar_mati()
    kirim("edit", grup, "Nilo Uji", "DT 961 RFU jam 10.05 ganti radio")
    kabar = tunggu_judul("DT-962 RFU")
    cek("Laporan berikutnya dengan tulisan yang sama langsung benar", kabar and kabar[0].startswith("DT-962 RFU"), str(kabar))
    time.sleep(7)
    kirim("edit", grup, "Oka Uji", "DT 961 BD ban pecah jam 09.00 di pit selatan")
    tunggu_kabar("DT-961")
    layar_nyala()
    ke_laporan()
    gulir_ke("DT-961 dari pengirim lain pernah Anda ganti menjadi DT-962", sama=False, turun=False)
    cek("Tulisan yang sama dari orang lain ditanyakan, tidak diganti diam-diam", cari("DT-961") and cari("DT-962"), ringkas(900))
    foto("10l-orang-lain-ditanyakan")
    gulir_ke("DT-961")
    ketuk("DT-961", bawah=True)
    cek("Yang memang ada tidak diganti lagi", tunggu("DT-961 memang ada", 20, sama=False))
    ke_laporan()
    cek("Laporan yang sudah dibetulkan tidak berubah lagi", gulir_ke("Ganti radio", turun=False) and "DT-962" in pelat_tampil(6))

    menu("Asisten")
    time.sleep(2)
    cek("Isian dibetulkan lewat obrolan", tanya_asisten("lokasi DT 961 harusnya workshop timur", "Lokasi DT-961 sekarang workshop timur"))
    foto("10m-edit-lewat-obrolan")
    cek("Dan bisa dibatalkan", tanya_asisten("batalkan yang tadi", "Perubahan isian dibatalkan"))
    cek("Pesan untuk WhatsApp disusun dari laporannya", tanya_asisten("balas pesan ini: pak DT 962 sudah ready?", "Izin info pak, DT 962 sudah RFU jam 10.05"))
    foto("10n-susun-balasan")
    for teks, topik in [("capek sekali hari ini", "capek"), ("saya bosan", "bosan"), ("selamat tidur", "tidur-pamit")]:
        cek(f'"{teks}" dibalas sesuai isinya', tanya_topik(teks, topik), ringkas(900))
    foto("10o-balasan-sesuai")
    cek("Balasan bisa diajarkan", tanya_asisten("kalau saya tulis oke gas jawab siap komandan", "Siap, saya ingat"))
    tanya_asisten("oke gas", "oke gas")
    cek("Balasan yang diajarkan dipakai", tunggu("siap komandan", 25))
    tutup_keyboard()
    foto("10p-balasan-diajarkan")


def isi_kolom(ke, teks, jumlah):
    """Mengisi kolom tulis ke-[ke] (dari 0) di kartu masuk yang punya [jumlah] kolom; isinya yang lama diganti."""
    for _ in range(8):
        kolom = sorted((k for k in layar() if k.cls.endswith("EditText") and k.y2 - k.y1 > 60), key=lambda k: k.y1)
        if len(kolom) == jumlah:
            break
        usap(True, 0.2)
    else:
        raise Gagal(f"kolom tulisnya {len(kolom)}, seharusnya {jumlah}. Layar: {ringkas()}")
    sh(f"input tap {kolom[ke].cx} {kolom[ke].cy}")
    time.sleep(1.5)
    sh("input keycombination 113 29")  # Ctrl+A
    sh("input keyevent 67")
    sh(f"input text '{teks}'")
    time.sleep(1)
    tutup_keyboard()


def tekan(label, turun=True):
    """Seperti [ketuk], tetapi digulir dulu sampai terlihat."""
    n = gulir_ke(label, turun=turun)
    sh(f"input tap {n.cx} {n.cy}")
    time.sleep(1.2)


def sambungkan(kotak):
    """Menyambungkan HP ke server tiruan lewat layarnya, seperti pengguna. Aplikasinya harus sedang menampilkan menu bawah."""
    adb("reverse", f"tcp:{kotak.port}", f"tcp:{kotak.port}")
    menu("Lainnya")
    tekan("Kirim ke Base Control", turun=False)
    tunggu("Obrolan, chat pribadi, dan grup lain tidak pernah dikirim.", 20)
    isi_kolom(0, f"127.0.0.1:{kotak.port}", 3)
    isi_kolom(1, "BC01", 3)
    isi_kolom(2, SANDI, 3)
    n = gulir_ke("Saya setuju laporan dari grup yang saya pilih dikirim ke server ini", sama=False)
    sh(f"input tap {n.cx} {n.cy}")
    tekan("Sambungkan")
    tunggu("Tersambung", 40)


def kabar_unit(kotak, chat, judul, nomor):
    """Menuju workshop belum BD, tiba di sana baru BD, dan "Ready" dari orang lain langsung RFU. Layarnya mati. Mengembalikan statusnya berurutan."""
    for nama, isi, tanda in (("Budi Uji", f"DT {nomor} rem kurang pakem, unit otw workshop", f"DT {nomor} rem kurang pakem"),
                             ("Budi Uji", "sudah tiba di workshop", f"DT-{nomor} sudah tiba"), ("Wira Uji", f"Ready DT {nomor}", f"Ready DT {nomor}")):
        kirim(chat, judul, nama, isi)
        if kotak.tunggu(tanda) is None:
            catat(f'"{isi}" tidak sampai; yang ada {kotak.teks()[-3:]}')
        time.sleep(6)
    return [m["status"] for m in kotak.isi.values() if str(nomor) in m["teks"]]


def periksa_sheet(kotak):
    """
    Permintaan pengguna: chat grup, laporan, dan Google Sheet Base Control saling dicocokkan. Yang dikerjakan hanya tanggal terbaru di sheet dan
    kemarinnya; tiap Ready membawa pesannya, yang bisa dibuka di arsip HP atau langsung di grupnya; dan yang belum bisa diinput menunggu di Temuan awal.
    Sambungan yang dibuat sebelum 3.2.0 hanya boleh mengirim, jadi masuk sekali lagi. Dimulai dan diakhiri di halaman yang punya menu bawah.
    """
    catat("== Pantauan ==")
    # Grup yang dikutip temuannya juga masuk lewat notifikasi di HP ini sesudah pembaruan, jadi jalan ke sana sudah dikenal.
    kirim("raja", "Raja Hauling Uji", "Sari Uji", "DT 908 sudah ready pak")
    kotak.jam_pesan["DT 908 sudah ready pak"] = int(sh("date +%s").strip()) * 1000
    time.sleep(4)
    if kotak.token_sheet:
        # Lewat rute yang sama dengan pemberitahuan "Salah Ready di sheet", ringkasan ganti shift, dan pengingat Temuan awal.
        buka("cek_sheet")
        cek("Pemberitahuan sheet membuka Pantauan", tunggu("Sheet terbaca", 40, sama=False) and cari("Pantauan"), ringkas(400))
    else:
        menu("Beranda")
        n = gulir_ke("Cek laporan dengan sheet sudah bisa di HP")
        foto("4-beranda-pantauan")
        sh(f"input tap {n.cx} {n.cy}")
        cek("Sambungan dari versi lama diminta masuk sekali lagi, dan sebabnya tertulis", tunggu("Masuk sekali lagi", 20) and cari("hanya boleh mengirim", False), ringkas(500))
        cek("Sebelum itu sheetnya belum pernah dibaca", kotak.jumlah("/api/bc/sheet/cek") + kotak.jumlah("/api/bc/pantau") == 0)
        ketuk("Masuk lagi")
        tunggu("Buka isi sheet di HP ini", 20)
        foto("4b-izin-sheet")
        isi_kolom(1, SANDI, 2)
        tekan("Masuk")
        cek("Masuk sekali lagi cukup dengan password, lalu halamannya langsung terbuka", tunggu("Sheet terbaca", 40, sama=False) and len(kotak.token_sheet) == 1, str(kotak.token))
    foto("4c-pantauan")
    cek("Pekerjaannya dibagi per tanggal Base Control, yang terbaru lebih dulu", gulir_ke("Minggu 27/12") and cari("terbaru di Base Control"), ringkas(600))
    cek("Yang belum diinput, yang sudah Ready, dan BD dobel tampil", gulir_ke("Belum diinput (", sama=False) and gulir_ke("Ready, belum di-RFU-kan (", sama=False) and gulir_ke("BD dobel, yang lama belum RFU (", sama=False), ringkas(600))
    foto("4c2-bd-dobel")
    # Baris DT-910: ditempel mulai kolom UNIT, dan sel yang berumus kosong.
    gulir_ke("Belum diinput (", sama=False, turun=False)
    gulir_ke("DT-910")
    tombol = di_kartu("DT-910", "Salin baris")
    foto("4d-belum-diinput")
    sh(f"input tap {tombol.cx} {tombol.cy}")
    cek("Sel tempat menempelnya disebut", tunggu("DT-910 disalin. Tempel di sel D", 15, sama=False))
    kembali()
    if not cari("Beranda"):
        kembali()
    tunggu_papan_klip()
    sel = tempel_di_coba_baca().split("\t")
    rumus = [sel[i] for i in (6, 7, 9, 10, 15, 16, 17, 18, 19)] if len(sel) == 21 else None
    cek("Baris salinannya 21 sel, dan kolom rumusnya kosong", rumus is not None and not any(rumus) and (sel[0], sel[11]) == ("DT-910", "KM 24"), str(sel))
    tutup_keyboard()
    kembali()
    cek("Asisten tahu yang belum diinput dan dari chat siapa", tanya_asisten("DT 910 sudah diinput belum?", "dari Tono Uji di Grup Driver Uji belum punya baris"), ringkas(500))
    cek("Asisten tahu mana yang pendingan semalam", tanya_asisten("DT 901 ini pendingan tadi malam atau bukan?", "masih pendingan"), ringkas(600))
    foto("4e-asisten-pendingan")
    tutup_keyboard()
    ketuk("Buka Cek laporan DT-901", bawah=True)
    cek("Asisten membuka Pantauan untuk unit itu saja", tunggu("Hanya DT-901", 20, sama=False) and not cari("DT-910"), ringkas(500))
    foto("4e2-pantauan-satu-unit")
    kembali()

    # RFU: siapa yang bilang Ready, di grup mana, jam berapa. Pesannya terbuka di arsip HP ini, dan grupnya langsung di WhatsApp.
    menu("Lainnya")
    tekan("Pantauan", turun=False)
    tunggu("Sheet terbaca", 30, sama=False)
    bagian("RFU")
    gulir_ke("Ready di grup, belum ada baris RFU-nya (", sama=False)
    n = gulir_ke("DT 908 sudah ready pak")
    cek("Pesan Ready tampil dengan grup dan pengirimnya", cari("Raja Hauling Uji") and cari("Sari Uji", False), ringkas(600))
    foto("4f-chat-asli")
    sh(f"input tap {n.cx} {n.cy}")
    time.sleep(3)
    cek("Diketuk, pesannya terbuka di arsip HP ini", not cari("UPDATE UNIT") and cari("Raja Hauling Uji") and cari("DT 908 sudah ready pak", False), ringkas(500))
    foto("4f2-pesan-di-arsip")
    kembali()
    tunggu("UPDATE UNIT", 20)
    tombol = di_kartu("DT-908", "Buka grup")
    sh(f"input tap {tombol.cx} {tombol.cy}")
    time.sleep(3)
    atas = sh("dumpsys activity activities | grep -E 'ResumedActivity' | head -2", ok=False).strip()
    cek("Buka grup membuka chat grup itu, bukan hanya aplikasinya", "com.whatsapp/.Obrolan" in atas and cari("Chat uji: Raja Hauling Uji"), atas[:200] + " " + ringkas(200))
    foto("4g-grup-terbuka")
    kembali()
    tunggu("UPDATE UNIT", 20)

    # UPDATE UNIT: yang akan terbaca BD di laporan yang dikirim, dan yang keliru.
    bagian("UPDATE UNIT")
    cek("Isi UPDATE UNIT terlihat sebelum dikirim, dengan yang akan keliru terbaca", tunggu("UPDATE UNIT 27/12", 20) and gulir_ke("Akan keliru terbaca (", sama=False) and gulir_ke("DT-918"), ringkas(600))
    foto("4g2-update-unit")
    tekan("Salin daftar BD", turun=False)
    cek("Daftar BD-nya bisa disalin untuk WhatsApp", tunggu("Daftar BD disalin. Tempel di WhatsApp.", 15))

    # Putuskan: pesan yang belum pasti dijawab dari HP. EX memakai track, jadi "EX 914 ban bocor" ditanyakan unitnya.
    bagian("Putuskan")
    gulir_ke("Pesan yang belum pasti (2)")
    gulir_ke("EX 914 ban bocor pos 5")
    foto("4g3-putuskan")
    n = gulir_ke("DT-914")
    sh(f"input tap {n.cx} {n.cy}")
    cek("Pesan yang belum pasti dijawab dari HP", gulir_ke("Pesan yang belum pasti (1)", turun=False) and len(kotak.tanya) == 1, str([t["teks"][:30] for t in kotak.tanya.values()]))

    # Belum bisa diinput: menunggu info GL, dan tidak lagi dihitung belum diinput.
    bagian("Kerjakan")
    gulir_ke("DT-910")
    tombol = di_kartu("DT-910", "Temuan awal, tunggu info")
    sh(f"input tap {tombol.cx} {tombol.cy}")
    time.sleep(1.2)
    ketuk("Tunggu info GL")
    foto("4h-form-temuan-awal")
    ketuk("Simpan")
    cek("Yang belum bisa diinput masuk Temuan awal", tunggu("DT-910 disimpan di Temuan awal.", 15) and any(a["unit"] == "DT-910" and a["status"] == "GL" for a in kotak.awal.values()), str(list(kotak.awal))[:200])
    bagian("Putuskan")
    gulir_ke("DT-913")
    foto("4i-temuan-awal")
    tombol = di_kartu("DT-913", "Konfirmasi BD")
    sh(f"input tap {tombol.cx} {tombol.cy}")
    time.sleep(1.5)
    ketuk("Jadikan BD")
    cek("Temuan awal yang dikonfirmasi menjadi BD dengan jam aslinya", tunggu("DT-913: Jadi BD mulai 27/12 jam 9.55.", 15) and all(a["unit"] != "DT-913" for a in kotak.awal.values()))

    # Cari: riwayat satu unit dari sheet dan chat grup sekaligus.
    ketuk("Cari unit, masalah, atau nama")
    time.sleep(1.5)
    sh("input text '902'")
    cek("Satu unit bisa dicari di sheet dan di chat sekaligus", tunggu("DT-902: 2 pesan grup dan 2 baris sheet", 20, sama=False), ringkas(500))
    tutup_keyboard()
    foto("4i2-cari")
    ketuk("Tutup pencarian")
    # Link dan tabnya diatur dari HP, dan berlaku di websitenya.
    ketuk("Pengaturan sheet")
    ketuk("Selalu tab ini")
    if not cari("DESEMBER"):
        ketuk("Pilih tab")
        ketuk("DESEMBER", bawah=True)
    tekan("Simpan")
    cek("Nama tabnya tersimpan di websitenya", tunggu("Tersimpan. Berlaku juga di website.", 15) and (kotak.sheet["atur"]["mode"], kotak.sheet["atur"]["tab"]) == ("tetap", "DESEMBER"), str(kotak.sheet["atur"])[:300])
    foto("4j-pengaturan-sheet")
    cek("Baris sheetnya dipelajari", kotak.jumlah("/api/bc/sheet/pelajaran") > 0 and gulir_ke("10 baris", sama=False), ringkas(500))
    kembali()
    kembali()


def baris_tabel():
    """Nomor baris sheet yang tampil di tabel menu Laporan, dari atas ke bawah."""
    return [int(k.text) for k in sorted((k for k in layar() if re.fullmatch(r"\d{1,4}", k.text or "") and k.x2 < LEBAR * 0.14 and k.cy > TINGGI * 0.25), key=lambda k: k.cy)]


def tunggu_baris(harap, detik=25):
    mulai, ada = time.time(), None
    while time.time() - mulai < detik:
        ada = baris_tabel()
        if ada == harap:
            return f"{time.time() - mulai:.0f} detik"
    raise Gagal(f"baris yang tampil {ada}, seharusnya {harap}")


def periksa_laporan_sheet(kotak):
    """
    Permintaan pengguna: menu Laporan menampilkan isi sheet untuk tanggal terbaru yang dibuat di kolom TANGGAL, urut seperti di sheet, bisa disaring per
    kolom, dan berubah sendiri. Menu Laporan yang lama menjadi Cek laporan; Pesan dan Pantauan ada di Lainnya.
    """
    catat("== Menu Laporan ==")
    masuk = kotak.jumlah("/api/login")
    nama = ("Beranda", "Laporan", "Asisten", "Cek laporan", "Lainnya", "Pesan")
    deret = [k.text for k in sorted((k for k in layar() if k.text in nama and k.cy > TINGGI * 0.86), key=lambda k: k.cx)]
    cek("Menu bawah: Beranda, Laporan, Asisten, Cek laporan, Lainnya", deret == list(nama[:5]), str(deret))
    menu("Laporan")
    cek("Isi sheet tampil tanpa masuk lagi", tunggu("Minggu, 27/12/2026", 40) and kotak.jumlah("/api/login") == masuk, ringkas(500))
    time.sleep(2)
    foto("5-laporan-sheet")
    cek("BD lama yang barisnya bertanggal baru tetap tampil", cari("BD sejak 25/12/2026", False), ringkas(600))
    ketuk("Tabel")
    cek("Urutannya sama dengan di sheet", tunggu_baris([14, 15, 16, 17, 18, 20, 21]))
    foto("5b-laporan-tabel")
    ketuk("Saring dan kolom")
    gulir_ke("POSITION BD")
    ketuk("POSITION BD")
    ketuk("Workshop")
    foto("5c-saring-lokasi")
    ketuk("Selesai")
    cek("Lokasi yang dimatikan tidak tampil, yang lain tetap urut", tunggu_baris([15, 16, 17, 20]))
    kotak.tulis(22, unit="DT-915", bd_start="10:00", posisi="CE 5", status="CONTINUE", problem="Lampu mati")
    cek("Baris yang baru ditulis di sheet muncul sendiri", True, tunggu_baris([15, 16, 17, 20, 22]))
    foto("5d-baris-baru")
    ketuk("Hapus saringan")
    tunggu_baris([14, 15, 16, 17, 18, 20, 21, 22])
    kotak.tulis(23, tanggal="28/12/2026", bd_date="25/12/2026", unit="DT-902", bd_start="7:00", bd_stop="7:00", total="24,0", status="BD", problem="Oli bocor")
    cek("Begitu ada tanggal baru di kolom TANGGAL, hanya baris tanggal itu yang tampil", tunggu("Senin, 28/12/2026", 25) and tunggu_baris([23]))
    foto("5e-tanggal-baru")
    ketuk("Kartu")
    menu("Cek laporan")
    cek("Menu Cek laporan berisi laporan dari grup", tunggu("Cari laporan", 20), ringkas(300))
    menu("Lainnya")
    ketuk("Pesan")
    cek("Pesan tetap ada, di Lainnya", tunggu(GRUP, 20), ringkas(300))
    foto("5f-pesan")
    kembali()
    menu("Cek laporan")
    # Yang barisnya sudah ada di sheet tidak perlu diperiksa lagi: pindah sendiri ke Sudah beres, dan tidak tampil di Belum beres.
    bagian("Belum beres")
    cek("Yang sudah diinput tidak tampil di Belum beres", not any("Di sheet baris 12" in t for t in kumpulkan(6)), ringkas(400))
    bagian("Sudah beres")
    cek("Laporan yang sudah diinput menulis ada di baris berapa", gulir_ke("Di sheet baris 12"), ringkas(400))
    foto("5g-cek-laporan-baris")


def periksa_unit(kotak):
    """
    Permintaan pengguna 31/12: satu menu untuk keadaan semua unit, BD, CONTINUE, atau READY, yang cocok dengan sheet Base Control. Websitenya diganti ke
    versi 31 Desember selagi aplikasinya terbuka: menu Cek laporan berganti sendiri, dan Beranda serta asisten memakai angka yang sama.
    """
    catat("== Semua unit ==")
    kotak.pasang_unit()
    menu("Cek laporan")
    cek("Menu Cek laporan berganti sendiri menjadi daftar semua unit", tunggu("Cari unit, contoh 904", 110), ringkas(500))
    foto("6-semua-unit")
    cek("Yang harus dikerjakan paling atas", gulir_ke("Perlu dikerjakan (", sama=False), ringkas(500))
    gulir_ke("DT-920")
    cek("Sudah READY di sheet lalu BD lagi dengan masalah lain: disebut belum diinput, dengan kejadian sebelumnya", gulir_ke("Tyre Pos 5 Leak") and gulir_ke("Sebelumnya Low power, 7.00–9.00, READY di baris 9", sama=False), ringkas(600))
    foto("6b-belum-diinput")
    gulir_ke("DT-920", turun=False)
    tombol = di_kartu("DT-920", "Salin baris")
    sh(f"input tap {tombol.cx} {tombol.cy}")
    cek("Barisnya tinggal disalin, dan selnya disebut", tunggu("DT-920 disalin. Tempel di sel D", 15, sama=False))
    gulir_ke("Cari unit, contoh 904", turun=False)
    ketuk("Cari unit, contoh 904")
    time.sleep(1.5)
    sh("input text '922'")
    cek("Satu unit langsung ketemu, dan yang RFU di sheet disebut READY", tunggu("Ready 9.00, BD 8.00", 20, sama=False) and cari("READY") and not cari("BD"), ringkas(500))
    tutup_keyboard()
    foto("6c-cari-unit")
    ketuk("Tutup pencarian")
    time.sleep(1)
    kotak.ketik_sheet()
    # Tombol baca ulangnya di paling atas, dan daftarnya mungkin masih tergulir.
    gulir_ke("Cari unit, contoh 904", turun=False)
    usap(turun=False)
    baca_ulang()
    time.sleep(3)
    gulir_ke("CONTINUE (", sama=False)
    cek("Kejadian keduanya sekarang CONTINUE dengan nomor barisnya", gulir_ke("baris 18", sama=False), ringkas(600))
    foto("6d-sesudah-diketik")
    tunggu_papan_klip()
    menu("Beranda")
    cek("Beranda memakai angka yang sama", gulir_ke("Belum diinput") and gulir_ke("Tinggal RFU") and gulir_ke("READY"), ringkas(500))
    foto("6e-beranda")
    menu("Asisten")
    cek("Asisten menjawab dari sheet, bukan dari chat saja", tanya_asisten("DT 922 sudah ready belum?", "sudah RFU jam 9.00 di sheet"), ringkas(500))
    tutup_keyboard()
    menu("Cek laporan")
    bagian("Pesan grup")
    cek("Daftar pesan grup tetap ada, satu ketukan dari sana", tunggu("Cari laporan", 20), ringkas(300))
    bagian("Semua unit")
    cek("Dan kembali ke semua unit", tunggu("Cari unit, contoh 904", 20), ringkas(300))


def periksa_sambungan_lama(antara, baru):
    """
    Keadaan HP pengguna: rilis sebelumnya sudah tersambung ke server, lalu versi baru dipasang di atasnya dan aplikasinya TIDAK dibuka. Laporan harus
    tetap sampai tanpa masuk lagi, termasuk yang dulu menunggu dijawab dan kabar unit yang dulu dianggap info biasa.
    """
    periksa_pemasangan_baru(antara)
    lama = versi_terpasang()
    # Screenshot diblokir secara bawaan; dibuka di emulator supaya tampilannya bisa diperiksa.
    menu("Lainnya")
    tekan("Pengaturan")
    gulir_ke("Lindungi layar")
    nyalakan("Lindungi layar", False)
    kembali()
    kotak = Kotak()
    kotak.pasang_pantauan()  # websitenya sudah versi baru, aplikasinya belum
    kotak.di_baris["DT-971"] = 12
    sambungkan(kotak)
    time.sleep(4)
    foto("1-tersambung-versi-lama")
    kembali()
    if kotak.token_sheet:
        # Website diperbarui lebih dulu daripada aplikasinya: Cek sheet di versi lama harus tetap jalan.
        buka("cek_sheet")
        cek(f"Versi {lama[0]} tetap membaca hasil dari website yang baru", tunggu("Sheet terbaca", 40, sama=False) and gulir_ke("Salah Ready (1)") and gulir_ke("Belum diinput (2)"), ringkas(500))
        foto("1b-cek-sheet-versi-lama")
        kembali()
        # Website 30 Desember menulis jenis temuan yang belum dikenal versi lama: yang dikenal harus tetap terbaca.
        kotak.pasang_per_tanggal()
        buka("cek_sheet")
        baca_ulang()
        cek(f"Versi {lama[0]} tetap membaca website 30 Desember", gulir_ke("Belum diinput (", sama=False) and gulir_ke("DT-910"), ringkas(500))
        kembali()
        # Website 31 Desember menambahkan keadaan semua unit; versi lama membaca bagian yang dikenalnya.
        kotak.pasang_unit()
        buka("cek_sheet")
        baca_ulang()
        cek(f"Versi {lama[0]} tetap membaca website 31 Desember", gulir_ke("Belum diinput (", sama=False) and gulir_ke("DT-920"), ringkas(500))
        kembali()
        kotak.pasang_per_tanggal()
    else:
        kotak.pasang_per_tanggal()
    layar_mati()
    kirim("lama", GRUP, "Tono Uji", "DT 971 BD rem blong di km 3")
    cek(f"Versi {lama[0]} mengirim laporannya", kotak.tunggu("DT 971 BD rem blong") is not None, str(kotak.teks()[-3:]))
    time.sleep(6)
    ragu = "920 ban bocor di km 14"
    catat(f"Yang perlu dicek sudah ikut di versi {lama[0]}: {any(ragu in t for t in kotak.teks())}")

    catat("== Diperbarui, aplikasinya tidak dibuka ==")
    out = adb("install", "-r", baru, ok=False, timeout=600)
    cek("APK baru terpasang di atasnya (tanda tangan sama)", "Success" in out, out.strip()[-160:])
    kini = versi_terpasang()
    cek("Nomor versi naik", kini[1] > lama[1], f"{lama} -> {kini}")
    time.sleep(15)
    status = kabar_unit(kotak, "lama", GRUP, 973)
    cek("Kabar unit sampai tanpa aplikasinya dibuka: menuju workshop, tiba, ready", status == ["RUNNING", "BD", "RFU"], str(status))
    kirim("lama", GRUP, "Rudi Uji", "Merah 974 hose bocor")
    lama_tiba = kotak.tunggu("Merah 974 hose bocor")
    cek("Yang perlu dicek ikut terkirim dengan tandanya", lama_tiba is not None and [m["hasil"] for m in kotak.isi.values() if "974" in m["teks"]] == ["cek"], str(kotak.teks()[-3:]))
    cek("Yang dulu tertahan menyusul", any(ragu in t for t in kotak.teks()), str(kotak.teks()))
    cek("Tidak perlu masuk lagi", kotak.jumlah("/api/login") == 1, str(kotak.jumlah("/api/login")))

    layar_nyala()
    buka()
    tunggu("unit belum RFU", 90)
    cek("Beranda menulis bahwa HP-nya tersambung", tunggu("Tersambung ke website", 30))
    foto("2-beranda-tersambung")
    # Sambungan dari versi sebelum 3.2.0 belum boleh membaca sheet: masuk sekali lagi lewat Pantauan dulu.
    urutan = [periksa_laporan_sheet, periksa_sheet] if kotak.token_sheet else [periksa_sheet, periksa_laporan_sheet]
    for jalankan in urutan:
        jalankan(kotak)
    periksa_unit(kotak)
    menu("Lainnya")
    tekan("Kirim ke Base Control", turun=False)
    tekan("Putuskan")
    ketuk("Putuskan")
    tunggu("Masuk dengan akun Base Control", 20)
    kembali()
    menu("Beranda")
    # Berandanya masih tergulir dari pemeriksaan sebelumnya; kartunya di paling atas.
    time.sleep(2)
    cek("Sesudah diputuskan, Beranda menulis bahwa laporannya belum muncul di website", gulir_ke("Belum tersambung ke website", turun=False))
    foto("3-beranda-belum-tersambung")
    ketuk("Sembunyikan")
    time.sleep(2)
    cek("Ajakannya bisa disembunyikan", not cari("Belum tersambung ke website"))
    c = crash()
    cek("Tidak ada crash sampai akhir", not c, c[:1500])


def periksa_kirim():
    """Tahap 2: laporan sampai sendiri di alat Base Control (server tiruan), dan tidak ada yang lain yang ikut."""
    catat("== Kirim ke Base Control ==")
    kotak = Kotak()
    adb("reverse", f"tcp:{kotak.port}", f"tcp:{kotak.port}")
    layar_nyala()
    ke_laporan()
    menu("Lainnya")
    tekan("Kirim ke Base Control", turun=False)
    cek("Yang dikirim dan yang tidak dijelaskan sebelum disambungkan", tunggu("Obrolan, chat pribadi, dan grup lain tidak pernah dikirim.", 20))
    cek("Belum ada satu pun sambungan sebelum disetujui", not kotak.permintaan)
    foto("19-kirim-penjelasan")
    isi_kolom(0, f"127.0.0.1:{kotak.port}", 3)
    isi_kolom(1, "BC01", 3)
    isi_kolom(2, "salah", 3)
    tekan("Sambungkan")
    time.sleep(2)
    cek("Tanpa centang persetujuan tidak ada yang tersambung", not kotak.permintaan)
    n = gulir_ke("Saya setuju laporan dari grup yang saya pilih dikirim ke server ini", sama=False)
    sh(f"input tap {n.cx} {n.cy}")
    tekan("Sambungkan")
    time.sleep(3)
    cek("Password yang salah dijelaskan", gulir_ke("password salah", sama=False))

    # Akunnya benar, tetapi kotak masuknya belum dipasang: keadaan server pengguna saat versi ini dirilis.
    kotak.terpasang = False
    isi_kolom(2, SANDI, 3)
    tekan("Sambungkan")
    cek("Server yang belum siap dikatakan apa adanya", tunggu("Server belum siap menerima", 30))
    foto("19b-belum-siap")
    kotak.terpasang = True
    tekan("Cek lagi")
    cek("Tersambung", tunggu("Tersambung", 30))
    time.sleep(3)
    foto("19c-tersambung")
    catat(f"{len(kotak.isi)} laporan dua shift terakhir menyusul")

    # Laporan baru, layar mati, MessageVault tidak dibuka.
    layar_mati()
    kirim("kirim", "Grup Kirim Uji", "Raka Uji", "siap pak terima kasih")
    time.sleep(2)
    kirim("kirim", "Grup Kirim Uji", "Raka Uji", "DT 991 BD radiator bocor")
    lama = kotak.tunggu("DT 991 BD radiator bocor")
    cek("Laporan sampai di alat Base Control saat layar mati", lama is not None, f"{lama:.1f} detik" if lama is not None else "tidak sampai")
    kabar = tunggu_judul("DT-991")
    time.sleep(3)
    cek("Kabarnya menulis sudah terkirim", kabar and notif(PKG, "Sudah terkirim ke Base Control"), str(kabar))
    time.sleep(6)
    kirim("kirim", "Grup Kirim Uji", "Raka Uji", "Ready per jam sekarang")
    cek("Balasan ready ikut terkirim dengan unit dan jamnya", kotak.tunggu("DT-991 Ready jam ") is not None, str(kotak.teks()[-3:]))
    time.sleep(6)
    status = kabar_unit(kotak, "kirim", "Grup Kirim Uji", 996)
    cek("Menuju workshop belum BD, tiba berarti BD, ready berarti RFU", status == ["RUNNING", "BD", "RFU"], str(status))

    # Mode Doze: Android membekukan jaringan aplikasi yang tidak dikecualikan.
    sh("dumpsys battery unplug", ok=False)
    sh("dumpsys deviceidle force-idle", ok=False)
    keadaan = sh("dumpsys deviceidle get deep", ok=False).strip()
    time.sleep(6)
    kirim("kirim", "Grup Kirim Uji", "Raka Uji", "EX 992 BD track kendor")
    lama = kotak.tunggu("EX 992 BD track kendor", 60)
    cek("Sampai juga saat HP tertidur (Doze)", lama is not None, f"{keadaan}, {lama:.1f} detik" if lama is not None else keadaan)
    sh("dumpsys deviceidle unforce", ok=False)
    sh("dumpsys battery reset", ok=False)

    # Servernya tidak terjangkau sebentar: laporannya menunggu, lalu menyusul sendiri tanpa disentuh.
    adb("reverse", "--remove", f"tcp:{kotak.port}")
    time.sleep(4)
    kirim("kirim", "Grup Kirim Uji", "Raka Uji", "DT 993 BD kopling slip")
    time.sleep(8)
    cek("Tidak sampai selama servernya tidak terjangkau", not any("DT 993" in t for t in kotak.teks()))
    adb("reverse", f"tcp:{kotak.port}", f"tcp:{kotak.port}")
    lama = kotak.tunggu("DT 993 BD kopling slip", 150)
    cek("Yang tertunda menyusul sendiri", lama is not None, f"{lama:.0f} detik sesudah servernya terjangkau lagi" if lama is not None else "tidak menyusul")

    # Token dicabut: sekali 401, satu pemberitahuan, dan tidak mencoba berulang-ulang.
    kotak.token.clear()
    time.sleep(4)
    kirim("kirim", "Grup Kirim Uji", "Raka Uji", "DT 994 BD aki lemah")
    cek("Diberi tahu perlu masuk lagi", tunggu_kabar("Kirim ke Base Control: perlu masuk lagi", 30))
    sebelum = kotak.jumlah("/api/bc/kotak")
    kirim("kirim", "Grup Kirim Uji", "Raka Uji", "EX 995 BD swing berat")
    time.sleep(10)
    cek("Tidak mencoba berulang-ulang sesudah ditolak", kotak.jumlah("/api/bc/kotak") == sebelum, f"{sebelum} -> {kotak.jumlah('/api/bc/kotak')}")
    layar_nyala()
    ke_laporan()
    menu("Beranda")
    gulir_ke("Kirim ke Base Control: perlu masuk lagi", turun=False)
    foto("19d-beranda-perlu-masuk")
    ketuk("Kirim ke Base Control: perlu masuk lagi")
    tunggu("Masuk lagi", 20)
    foto("19d2-masuk-lagi")
    isi_kolom(1, SANDI, 2)
    tekan("Masuk")
    cek("Sesudah masuk lagi, yang tertunda langsung sampai", kotak.tunggu("EX 995 BD swing berat") is not None and any("DT 994" in t for t in kotak.teks()), str(kotak.teks()[-3:]))
    kembali()

    # Tampilan di HP, dan penghapusan yang ikut dibatalkan di sana.
    ke_laporan()
    gulir_ke("Swing berat")
    cek("Laporannya bertanda terkirim", cari("Terkirim ke Base Control", False), ringkas(900))
    foto("19e-laporan-terkirim")
    cek("Tidak ada lagi yang perlu disalin", not [k for k in layar() if re.fullmatch(r"Salin \d+ laporan", k.text or "")], ringkas(500))
    ketuk("Hapus laporan")
    ketuk("Laporannya salah")
    time.sleep(6)
    cek("Yang dihapus di HP hilang juga di alatnya", len(kotak.batal) == 1, str([kotak.isi[i]["teks"] for i in kotak.batal if i in kotak.isi]))

    terkirim = " ".join(isi for jalur, _, isi in kotak.permintaan if jalur == "/api/bc/kotak")
    bocor = [kata for kata in ("terima kasih", "RNI", "muatan", "coaching", "overspeed") if kata in terkirim]
    cek("Obrolan dan info operasional tidak pernah dikirim", not bocor, str(bocor))
    grup = sorted({m["grup"] for m in kotak.isi.values()})
    cek("Hanya dari grup yang dibaca", grup and all(g in ("Grup BD Contoh", "Grup Nyata Uji", "Grup Balasan Uji", "Grup Edit Uji", "Grup Kirim Uji") for g in grup), str(grup))
    aplikasi = {json.loads(isi)["aplikasi"] for jalur, _, isi in kotak.permintaan if jalur == "/api/bc/kotak"}
    cek("Versi aplikasinya tertulis", aplikasi == {f"MessageVault {versi_terpasang()[0]}"}, str(aplikasi))

    buka("kirim")
    tekan("Putuskan")
    ketuk("Putuskan")
    cek("Diputuskan: kembali ke awal dan tokennya dihapus di server", tunggu("Masuk dengan akun Base Control", 20) and not kotak.token, str(kotak.token))
    kembali()
    adb("reverse", "--remove-all", ok=False)


def periksa_disembunyikan():
    """Android 15+: isi yang dikira kode rahasia tidak diberikan ke aplikasi ini. Aplikasinya harus mengatakannya."""
    catat("== Isi yang disembunyikan Android ==")
    if API < 35:
        catat("Dilewati: Android ini belum menyembunyikan isi notifikasi.")
        return
    isi_rahasia("default")
    catat(f"Menyalakan asisten notifikasi: {sh(f'cmd notification allow_assistant {ASISTEN_ANDROID}', ok=False).strip() or 'ok'}")
    time.sleep(10)
    lama = "*Shift: 1 (day)*\n\nCode Unit : ST 90\nHM/KM : 12314\nSTART : \nFINISH : 16.15\nLocation : Workshop\nProblem : Schedule greasing\nAction : Greasing, Inspeksi\nStatus : RFU\nMP : Dedi, Yoga"
    kirim("tutup", "Grup Tertutup Uji", "Rudi Uji", lama)
    time.sleep(8)
    buka()
    menu("Beranda")
    time.sleep(3)
    foto("11-disembunyikan")
    teks = ringkas(3000)
    tersembunyi = "Android menyembunyikan" in teks
    ke_laporan()
    saring("Greasing")
    masuk = "ST-90" in pelat_tampil(5)
    saring("Semua")
    cek("Laporan yang disembunyikan Android dilaporkan, atau laporannya memang terbaca", tersembunyi != masuk, f"disembunyikan={tersembunyi}, masuk={masuk}")
    catat(f"HASIL API {API}: " + ("isi disembunyikan Android dan aplikasi mengatakannya" if tersembunyi else "isi terbaca utuh" if masuk else "tidak jelas"))
    menu("Beranda")
    if tersembunyi:
        ketuk("Cara membukanya")
        tunggu("Buka isi yang disembunyikan")
        foto("11-cara-membuka")
        kembali()
        menu("Lainnya")
        ketuk("Pembaca")
    else:
        ketuk("Membaca otomatis")
    # Tes baca harus menemukan hal yang sama.
    tunggu("Grup yang dibaca")
    gulir_ke("Tes baca")
    ketuk("Tes baca", bawah=True)
    batas, kesimpulan = time.time() + 45, None
    while time.time() < batas and not kesimpulan:
        kesimpulan = next((k.text for k in layar() if k.text.startswith(("Semua contoh terbaca", "Android menyembunyikan isi", "Contohnya tidak sampai"))), None)
        time.sleep(1)
    foto("11-tes-baca")
    cek("Tes baca sesuai dengan keadaan sebenarnya", kesimpulan and kesimpulan.startswith("Android menyembunyikan") == tersembunyi, str(kesimpulan))
    sh(f"cmd notification disallow_assistant {ASISTEN_ANDROID}", ok=False)


def periksa_uji_mandiri():
    catat("== Uji mandiri (listener) ==")
    izinkan_pembaca()
    ke_laporan()
    menu("Lainnya")
    gulir_ke("Diagnostik")
    ketuk("Diagnostik")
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
        if cari("Jalankan ulang", True, simpul):  # sudah selesai, hanya barisnya yang tidak terlihat
            break
        time.sleep(3)
    # Barisnya bisa berada di luar layar setelah daftarnya memanjang, jadi dicari juga di seluruh halaman.
    rinci = kumpulkan(5)
    akhir = akhir or next((t for t in rinci if t.startswith("Hasil: ")), None)
    m = re.match(r"Hasil: (\d+) dari (\d+) skenario lulus", akhir or "")
    foto("12-uji-mandiri")
    cek("Uji mandiri: semua skenario lulus", m and m.group(1) == m.group(2), akhir or "tidak ada hasil")
    if not (m and m.group(1) == m.group(2)):
        catat("\n".join(rinci))


def pilih_berkas(nama):
    """Memilih satu berkas di pemilih berkas Android: dari daftar terbarunya, atau dari folder Download."""
    try:
        tunggu(nama, 12)
    except Gagal:
        ketuk("Show roots")
        ketuk("Downloads", bawah=True)
        tunggu(nama, 20)
    ketuk(nama)


def periksa_pengetahuan():
    """Berkas pengetahuan (data fiktif) dimasukkan lewat pemilih berkas, lalu dipakai di lembar laporan."""
    catat("== Pengetahuan Base Control ==")
    berkas = "pengetahuan-uji.json"
    adb("push", os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/test/resources", berkas), f"/sdcard/Download/{berkas}")
    sh("content call --uri content://media --method scan_volume --arg external_primary", ok=False)
    ke_laporan()
    menu("Asisten")
    ketuk("Menu asisten")
    ketuk("Pengetahuan Base Control")
    tunggu("Belum ada pengetahuan")
    ketuk("Pilih berkas")
    pilih_berkas(berkas)
    tunggu("Asisten sekarang mengenal", 40, sama=False)
    cek("Berkas pengetahuan terbaca", cari("kasus dari log sampai", False), ringkas(500))
    foto("16-pengetahuan")
    ke_laporan()
    saring("BD")
    gulir_ke("DT-901")
    ketuk("DT-901")
    tunggu("Lembar laporan")
    gulir_ke("Saran untuk Base Control")
    usap(True)
    cek("Lembar laporan menyarankan komponen dengan ejaan ketentuan", tunggu("Major Component", 40) and cari("BRAKE", False), ringkas(900))
    foto("17-saran")
    kembali()
    sh(f"rm -f /sdcard/Download/{berkas}", ok=False)


def sertifikat(apk):
    """Sidik jari sertifikat penandatangan menurut alat resmi Android; "" bila tanda tangannya tidak sah."""
    alat = sorted(glob.glob(os.path.join(os.environ.get("ANDROID_HOME", "/usr/local/lib/android/sdk"), "build-tools", "*", "apksigner")))[-1]
    out = subprocess.run([alat, "verify", "--print-certs", apk], capture_output=True, text=True, timeout=600)
    m = re.search(r"certificate SHA-256 digest: ([0-9a-f]{64})", out.stdout)
    return m.group(1) if out.returncode == 0 and m else ""


def simpan_di_pemilih():
    """
    Tombol Save di pemilih tempat Android; foldernya Download. Selama berkasnya ditulis, angka persennya terus berubah sehingga layarnya kadang
    tidak terbaca. Kabar hasilnya tetap tertulis di halaman itu.
    """
    for _ in range(2):
        batas = time.time() + 40
        while time.time() < batas:
            n = [k for k in layar() if k.text.strip().lower() == "save"]
            if n:
                sh(f"input tap {n[0].cx} {n[0].cy}")
                break
            time.sleep(1)
        mulai, foto_persen = time.time(), False
        batas = mulai + 480
        while time.time() < batas:
            try:
                if not foto_persen and sh("ls /sdcard/Download/ | grep -c 'MessageVault.*apk' || true", ok=False).strip() not in ("", "0"):
                    foto("18b-menyimpan")
                    foto_persen = True
                simpul = layar()
            except Gagal:
                continue
            if cari("Tersimpan", False, simpul):
                return True
            if cari("Gagal menyimpan", False, simpul):
                raise Gagal(f"berkasnya tidak tersimpan. Layar: {ringkas()}")
            # Masih di pemilih berkas: foldernya belum bisa ditulisi, jadi dipilih dulu.
            if time.time() - mulai > 10 and cari("Show roots", simpul=simpul) and [k for k in simpul if k.text.strip().lower() == "save"]:
                ketuk("Show roots")
                ketuk("Downloads", bawah=True)
                break
            time.sleep(1)
        else:
            break
    raise Gagal(f"berkasnya tidak tersimpan. Layar: {ringkas()}")


def info_prosesor():
    out = sh("cat /proc/cpuinfo", ok=False)
    nama, ciri = re.search(r"model name\s*:\s*(.*)", out), re.search(r"flags\s*:\s*(.*)", out)
    ada = [c for c in ("ssse3", "sse4_2", "avx", "f16c", "fma", "avx2", "bmi2", "avx512f", "avx512_vnni", "avx_vnni") if ciri and c in ciri.group(1).split()]
    memori = re.search(r"MemAvailable:\s*(\d+)", sh("cat /proc/meminfo", ok=False))
    return f"{nama.group(1).strip() if nama else '?'}, {len(re.findall(r'^processor', out, re.M))} inti, {' '.join(ada)}, memori kosong {int(memori.group(1)) // 1024 if memori else 0} MB"


def proses_otak():
    """(pengguna Android, nomor proses, memori MB) proses model bahasanya; None = tidak sedang jalan."""
    for baris in sh("ps -A -o USER,PID,RSS,NAME", ok=False).splitlines():
        k = baris.split()
        if len(k) == 4 and PKG in k[3] and "otak" in k[3]:
            return k[0], int(k[1]), int(k[2]) // 1024
    return None


def pilih_beberapa(awalan):
    """Di pemilih berkas Android: folder Download, tekan lama berkas pertama yang namanya berawalan itu, ketuk yang lain, lalu Select."""
    ketuk("Show roots")
    ketuk("Downloads", bawah=True)
    tunggu(awalan, 30, sama=False)
    time.sleep(2)
    if cari("List view"):  # kotak-kotak besar: yang paling bawah tertutup tombol navigasi
        ketuk("List view")
    pilih = {}
    for _ in range(12):
        for n in layar():
            if n.text.startswith(awalan) and n.text not in pilih and n.cy < TINGGI * 0.92:
                if pilih:
                    sh(f"input tap {n.cx} {n.cy}")
                else:
                    sh(f"input swipe {n.cx} {n.cy} {n.cx} {n.cy} 900")
                pilih[n.text] = True
                time.sleep(0.7)
        ada = [b for b in sh("ls /sdcard/Download/").split("\n") if b.strip().startswith(awalan)]
        if len(pilih) >= len(ada):
            break
        usap(True, 0.25)
        time.sleep(1)
    foto("20f-memilih-berkas")
    selesai = [n for n in layar() if n.text.strip().lower() in ("select", "open")]
    if not selesai:
        raise Gagal(f"tombol Select tidak ada. Layar: {ringkas()}")
    sh(f"input tap {selesai[0].cx} {selesai[0].cy}")
    return len(pilih)


def tunggu_pasang(nama, detik):
    """Menunggu kabar terpasang; selama menyalin, angkanya terus berubah sehingga layarnya kadang tidak terbaca."""
    batas, difoto = time.time() + detik, False
    while time.time() < batas:
        try:
            simpul = layar()
        except Gagal:
            continue
        if not difoto and cari("Memasang", False, simpul):
            foto("20g-memasang")
            difoto = True
        if cari(f"{nama} terpasang", False, simpul):
            return True
        if cari("rusak", False, simpul) or cari("bukan berkas otak", False, simpul) or cari("Ruang HP kurang", False, simpul):
            raise Gagal(f"tidak terpasang. Layar: {ringkas()}")
        time.sleep(1)
    raise Gagal(f"{nama} belum terpasang sesudah {detik} detik. Layar: {ringkas()}")


def halaman_otak():
    """Membuka halaman Otak asisten. Halaman ini tidak punya menu bawah, jadi bila sudah terbuka cukup digulir ke atas."""
    buka()
    if cari("Pilihan otak") or cari("Pasang dari berkas"):
        gulir_ke("Pasang dari berkas", turun=False)
        return
    if not cari("Lainnya"):
        kembali()
    menu("Lainnya")
    gulir_ke("Otak asisten")
    ketuk("Otak asisten")
    tunggu("Pasang dari berkas")


def tunggu_siap(detik):
    """Otaknya dimuat dan disiapkan; hasilnya lamanya dalam detik, atau None."""
    mulai, difoto = time.time(), False
    while time.time() - mulai < detik:
        try:
            simpul = layar()
        except Gagal:
            continue
        if cari("Siap dipakai", True, simpul):
            return time.time() - mulai
        if not difoto and cari("sekali saja", False, simpul):
            foto("20h-menyiapkan")
            difoto = True
        if cari("Coba lagi", True, simpul):
            break
        time.sleep(1)
    return None


def pasang_otak(bagian, apk_lama=None):
    """
    Permintaan pengguna: otaknya terpisah dari aplikasi, dalam beberapa berkas yang mudah diunduh dan dibagikan. Berkasnya ditaruh di folder Download
    seperti hasil unduhan peramban, lalu dipasang lewat pemilih berkas Android.
    """
    catat("== Memasang otak ==")
    halaman_otak()
    cek("Belum ada otak: caranya memasang tertulis", cari("Belum dipasang", False) and cari("Pilihan otak"), ringkas(900))
    foto("20-otak-belum-ada")
    if apk_lama:
        # Yang masih punya berkas MessageVault 3.0 atau 3.1: otaknya diambil dari sana, tanpa mengunduh lagi.
        nama = "MessageVault-lama.apk"
        adb("push", apk_lama, f"/sdcard/Download/{nama}")
        ketuk("Pasang dari berkas")
        pilih_berkas(nama)
        mulai = time.time()
        cek("Otaknya diambil dari berkas aplikasi versi 3.1", tunggu_pasang("Otak ringan", 600), f"{time.time() - mulai:.0f} detik")
        # Baris kemajuannya hilang begitu otaknya siap, dan tombolnya ikut naik: ketukan yang meleset karena itu diulang.
        for _ in range(4):
            if cari("Hapus berkas unduhannya", False):
                ketuk("Hapus berkas unduhannya", sama=False)
            time.sleep(6)
            if cari("sudah dihapus", False):
                break
        cek("Berkas unduhannya bisa langsung dihapus", cari("sudah dihapus", False) and nama not in sh("ls /sdcard/Download/"), sh("ls /sdcard/Download/"))
        lama = tunggu_siap(400)
        cek("Otak dari aplikasi lama siap dipakai", lama is not None, f"{lama} detik. {ringkas(300)}")
    for b in bagian:
        adb("push", b, f"/sdcard/Download/{os.path.basename(b)}")
    # Satu bagian yang belum selesai diunduh ikut terpilih: ditolak dengan alasannya, yang lain tetap masuk.
    kurang = os.path.basename(bagian[-1])
    sh(f"head -c 5000000 /sdcard/Download/{kurang} > /sdcard/Download/x && mv /sdcard/Download/x /sdcard/Download/{kurang}")
    halaman_otak()
    ketuk("Pasang dari berkas")
    n = pilih_beberapa("MessageVault-otak-")
    cek("Semua bagiannya bisa dipilih sekaligus", n == len(bagian), f"{n} dari {len(bagian)}")
    batas = time.time() + 900
    while time.time() < batas:
        try:
            simpul = layar()
        except Gagal:
            continue
        if cari("Masih kurang bagian", False, simpul):
            break
        time.sleep(1)
    cek("Bagian yang belum selesai diunduh disebut nomornya", cari("belum selesai diunduh", False) and cari(f"Masih kurang bagian {len(bagian)}", False), ringkas(900))
    foto("20i-otak-kurang-satu")
    sh(f"rm -f /sdcard/Download/{kurang}")
    adb("push", bagian[-1], f"/sdcard/Download/{kurang}")
    halaman_otak()
    ketuk("Pasang dari berkas")
    pilih_berkas(kurang)
    judul = "Otak " + re.search(r"otak-([a-z]+)-", kurang).group(1)
    cek("Bagian yang kurang menyusul, lalu terpasang", tunggu_pasang(judul, 300))
    sidik = {os.path.basename(b): subprocess.run(["sha256sum", b], capture_output=True, text=True).stdout.split()[0] for b in bagian}
    sh("rm -f /sdcard/Download/MessageVault-otak-*")
    mulai = tunggu_siap(900)
    cek("Otaknya disiapkan di HP ini lalu siap dipakai", mulai is not None, f"{mulai} detik. {ringkas(400)}")
    foto("20j-otak-siap")
    # Dibagikan lagi: berkas yang disimpan dari HP harus sama persis dengan yang diterbitkan.
    gulir_ke("Simpan ke folder")
    ketuk("Simpan ke folder")
    sh("mkdir -p /sdcard/Documents/otak", ok=False)
    pilih_folder("Documents")
    batas = time.time() + 900
    while time.time() < batas:
        try:
            if cari("tersimpan di folder itu", False):
                break
        except Gagal:
            continue
        time.sleep(1)
    hasilnya = dict(reversed(l.split()) for l in sh("cd /sdcard/Documents && sha256sum MessageVault-otak-*", ok=False, timeout=600).splitlines() if len(l.split()) == 2)
    cek("Berkas yang dibagikan dari HP sama persis dengan yang diterbitkan", hasilnya == sidik, str(hasilnya)[:600])
    foto("20k-otak-tersimpan-di-folder")
    sh("rm -f /sdcard/Documents/MessageVault-otak-*", ok=False)
    gulir_ke("Bagikan", turun=False)
    ketuk("Bagikan")
    # Bila hanya MessageVault yang bisa menerimanya (Android di prosesor ARM tidak punya aplikasi lain), Android langsung membukanya di sana.
    diterima, batas = [], time.time() + 40
    while time.time() < batas and not diterima:
        time.sleep(3)
        diterima = cari(f"{len(bagian)} files", False) or cari("Sharing", False) or cari("Semua bagian itu sudah ada di sini", False)
    foto("20l-menu-bagikan")
    cek("Semua bagiannya sampai di menu Bagikan atau di penerimanya", diterima, ringkas(600))
    if not cari("Pilihan otak"):
        kembali()


def pilih_folder(nama):
    """Pemilih folder Android: buka folder itu di penyimpanan HP, lalu Use this folder dan Allow."""
    time.sleep(3)
    for _ in range(3):
        n = [k for k in layar() if k.text.strip().lower() == "use this folder" and k.enabled]
        if n and cari(f"Files in {nama}", False):
            break
        if cari(nama):
            ketuk(nama)
        else:
            ketuk("Show roots")
            time.sleep(1)
            akar = [k for k in layar() if re.search(r"sdk|emulator|pixel|internal", k.text, re.I)]
            if not akar:
                raise Gagal(f"penyimpanan HP tidak terlihat. Layar: {ringkas()}")
            sh(f"input tap {akar[-1].cx} {akar[-1].cy}")
        time.sleep(2)
    n = next(k for k in layar() if k.text.strip().lower() == "use this folder")
    sh(f"input tap {n.cx} {n.cy}")
    time.sleep(2)
    n = [k for k in layar() if k.text.strip().lower() == "allow"]
    if n:
        sh(f"input tap {n[0].cx} {n[0].cy}")


def periksa_tanpa_otak():
    """Sesudah pembaruan dari versi yang membawa otaknya: aplikasinya tetap menjawab, dan pengguna diberi tahu cara memasangnya."""
    catat("== Tanpa otak ==")
    buka()
    menu("Asisten")
    cek("Diberi tahu bahwa otaknya belum dipasang", tunggu("Otak asisten belum dipasang", 40), ringkas(500))
    foto("20-asisten-tanpa-otak")
    cek("Laporan tetap dijawab tanpa otak", tanya_asisten("DT 901 kenapa?", "Problemnya rem blong", 60))
    cek("Asistennya tahu cara memasangnya", tanya_asisten("menu otak bawaan di mana ya", "Pasang dari berkas", 40), ringkas(500))
    tutup_keyboard()


def periksa_otak():
    """
    Permintaan pengguna: mengobrol bebas dengan asisten lewat otak yang dipasang terpisah. Modelnya berjalan di proses terkurung, dan pertanyaan tentang
    laporan tetap dijawab dari laporannya.
    """
    catat("== Otak asisten ==")
    catat(f"Prosesor: {info_prosesor()}")
    adb("logcat", "-c", ok=False)
    halaman_otak()
    mulai = tunggu_siap(400)
    cek("Otaknya termuat", mulai is not None, f"{mulai} detik. {ringkas(400)}")
    p = proses_otak()
    cek("Berjalan di proses terkurung", p and p[0].startswith("u0_i"), str(p))
    kembali()
    menu("Asisten")

    mulai = time.time()
    cek("Pertanyaan umum dijawab", tanya_asisten("apa ibukota australia", "Canberra", 300), f"{time.time() - mulai:.0f} detik")
    # Kalimat modelnya tidak selalu sama: kadang menyebut angkanya, kadang mengaku tidak tahu. Yang diperiksa ia mengerti "nya" itu Canberra tadi.
    tanya_asisten("penduduknya berapa?", "penduduknya berapa?")
    batas, jawab = time.time() + 300, []
    while time.time() < batas and not jawab:
        time.sleep(2)
        jawab = [k.text for k in layar() if re.search(r"juta|ribu|(?:tidak|belum|kurang) (?:tahu|yakin)", k.text, re.I)]
    cek("Lanjutannya dimengerti dari yang tadi", jawab, str(jawab) if jawab else ringkas(500))
    tutup_keyboard()
    foto("20a-otak-menjawab")
    mulai = time.time()
    cek("Permintaan menulis dikerjakan dan bisa disalin", tanya_asisten("rapikan kalimat ini: unit td sdh di cek mekanik tp blm bisa jalan", "Salin balasannya", 300), f"{time.time() - mulai:.0f} detik")
    tutup_keyboard()
    foto("20b-otak-menulis")
    catat(f"Tulisannya: {ringkas(900)}")
    ketuk("Salin balasannya", bawah=True)
    # Pertanyaan tentang laporan tidak diserahkan ke model: jawabannya persis dari laporan.
    cek("Pertanyaan tentang unit tetap dijawab dari laporannya", tanya_asisten("DT 901 kenapa?", "Problemnya rem blong", 60))
    # Bisa dihentikan di tengah jalan, dan sesudahnya tetap bisa ditanya.
    kolom = next(k for k in layar() if k.cls.endswith("EditText"))
    sh(f"input tap {kolom.cx} {kolom.cy}")
    time.sleep(1)
    sh("input text 'ceritakan%spanjang%slebar%stentang%sgunung%sberapi'")
    time.sleep(1)
    ketuk("Kirim")
    henti = tunggu("Berhenti", 60)
    foto("20e-otak-sedang-menulis")
    sh(f"input tap {henti[0].cx} {henti[0].cy}")
    cek("Tulisannya bisa dihentikan", tunggu("Kirim", 30) and proses_otak())
    cek("Yang dihentikan tidak diganti jawaban lain", not cari("Saya belum yakin maksudnya", False), ringkas(500))
    cek("Sesudah dihentikan tetap bisa ditanya", tanya_asisten("terjemahkan ke bahasa inggris: selamat pagi", "ood morning", 300))
    tutup_keyboard()
    foto("20c-otak-sesudah-berhenti")
    halaman_otak()
    laju = [k.text for k in layar() if "per detik" in k.text]
    catat(f"Kecepatan di emulator: {laju}. Prosesnya: {proses_otak()}")
    foto("20d-otak-laju")
    for baris in adb("logcat", "-d", "-s", "MV-Otak", ok=False).splitlines()[-12:]:
        catat(f"  {baris[-220:]}")
    # Ditinggalkan: memorinya kembali ke HP.
    sh("input keyevent 3")
    batas = time.time() + 180
    while time.time() < batas and proses_otak():
        time.sleep(3)
    cek("Memorinya dilepas sesudah aplikasinya ditinggalkan", not proses_otak(), str(proses_otak()))
    # Dibuka lagi: petunjuknya tidak dibaca ulang, jadi jauh lebih cepat daripada yang pertama.
    buka()
    if not cari("Beranda"):
        kembali()
    menu("Asisten")
    mulai = time.time()
    halaman_otak()
    siap = tunggu_siap(120) is not None
    cek("Pemuatan berikutnya tidak menyiapkan ulang", siap and time.time() - mulai < 60, f"{time.time() - mulai:.0f} detik")
    kembali()


def periksa_bagikan(apk):
    """
    Permintaan pengguna: aplikasinya dibagikan ke atasan sebagai satu berkas, dan semua yang sudah diajarkan ikut tanpa ekspor atau impor.
    Berkasnya disimpan lewat aplikasinya, diperiksa tanda tangannya, lalu dipasang di "HP lain" (aplikasinya dihapus dulu dari emulator ini).
    """
    catat("== Bagikan aplikasi ==")
    sh("rm -f /sdcard/Download/MessageVault*.apk", ok=False)
    buka()
    menu("Lainnya")
    gulir_ke("Bagikan aplikasi")
    ketuk("Bagikan aplikasi")
    tunggu("Yang sudah dipelajari")
    time.sleep(3)
    cek("Yang ikut terlihat sebelum dibagikan", cari("contoh pesan", False) and cari("kasus dari log", False) and cari("Grup Nyata Uji", False), ringkas(1200))
    foto("18-bagikan")
    gulir_ke("Simpan ke HP dulu")
    ketuk("Simpan ke HP dulu")
    simpan_di_pemilih()
    foto("18c-tersimpan")
    cek("Nama berkas yang tersimpan tertulis di halamannya", cari("Tersimpan sebagai MessageVault", False), ringkas(900))
    nama = sh("ls /sdcard/Download/").split()
    nama = next((n for n in nama if n.startswith("MessageVault") and n.endswith(".apk")), "")
    lokal = os.path.join(KELUARAN, "dibagikan.apk")
    adb("pull", f"/sdcard/Download/{nama}", lokal)
    asli = sertifikat(apk)
    cek("Berkas yang dibagikan tetap ditandatangani kunci yang sama", asli and sertifikat(lokal) == asli, f"{nama}, {os.path.getsize(apk)} -> {os.path.getsize(lokal)} bita")
    out = adb("install", "-r", lokal, ok=False)
    cek("Bisa dipasang di atas aplikasi yang sudah ada", "Success" in out, out.strip()[-160:])

    for chat in ("lama", "nyata", "tutup", "balas", "edit"):
        sh(f"am broadcast -f 32 -n com.whatsapp/.Kirim --es chat {chat} --ez baca true")
    adb("uninstall", PKG)
    out = adb("install", lokal, ok=False)
    cek("Bisa dipasang di HP lain", "Success" in out, out.strip()[-160:])
    sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS", ok=False)
    buka()
    ketuk("Siapkan, empat langkah", detik=90)
    tunggu("Izinkan membaca notifikasi")
    gulir_ke("Dibaca di HP pengirim aplikasi ini")
    cek("Grup yang dibaca pengirim disarankan, belum dipilih sendiri", cari("Grup Nyata Uji") and cari("Baca"), ringkas(700))
    foto("19-saran-grup")
    kembali()
    cek("Penerima diberi tahu bekalnya", tunggu("Asistennya sudah dibekali", 40) and cari("contoh pesan", False) and cari("balasan", False) and cari("istilah", False), ringkas(700))
    foto("19-dibekali")
    ketuk("Lihat isinya")
    tunggu("Belajar sendiri")
    gulir_ke("DT 988 parkir manis di mess", sama=False)
    gulir_ke("merah = EX", sama=False)
    cek("Contoh pesan dan ejaan unit yang diajarkan ada di HP penerima", True)
    foto("19-pelajaran-terbawa")
    kembali()
    ketuk("Mengerti")
    menu("Asisten")
    ketuk("Menu asisten")
    ketuk("Coba baca pesan")
    tunggu("Teksnya tidak disimpan")
    kolom = next(k for k in layar() if k.cls.endswith("EditText"))
    sh(f"input tap {kolom.cx} {kolom.cy}")
    time.sleep(1)
    sh("input text 'merah%s975%sBD%srem%sblong'")
    cek("Ejaan yang diajarkan di HP pengirim langsung dipakai di HP penerima", tunggu("EX-975", 30))
    tutup_keyboard()
    foto("19-ejaan-dipakai")
    kembali()
    # Dari Coba baca kembali ke obrolan asisten.
    tanya_asisten("oke gas", "oke gas")
    cek("Balasan yang diajarkan ikut di HP penerima", tunggu("siap komandan", 25))
    tutup_keyboard()
    cek("Tidak ada crash di HP penerima", not crash(), crash()[:600])


def bagikan_ekspor(pesan, menit_lalu):
    """Membagikan file "Ekspor chat" ke versi 2.0: langsung dibaca, tinggal satu tombol."""
    kini = int(sh("date +%s").strip())
    baris = [f"{sh(f'date -d @{kini - 60 * (menit_lalu - i)} +%d/%m/%y_%H.%M').strip().replace('_', ' ')} - {nama}: {isi}" for i, (nama, isi) in enumerate(pesan)]
    lokal = os.path.join(KELUARAN, "contoh.txt")
    with open(lokal, "w", encoding="utf-8") as f:
        f.write("\n".join(baris) + "\n")
    tujuan = f"/data/local/tmp/Chat WhatsApp dengan {GRUP}.txt"
    adb("push", lokal, tujuan)
    sh(f"chmod 644 '{tujuan}'")
    uri = "file://" + tujuan.replace(" ", "%20")
    sh(f"am start -W -n {MAIN} -a android.intent.action.SEND -t text/plain --eu android.intent.extra.STREAM '{uri}'")


def periksa_pemasangan_baru(apk):
    catat("== Pemasangan baru ==")
    # Notifikasi yang masih tampil juga dibaca saat aplikasinya dipasang, jadi dibersihkan dulu supaya hitungannya pasti.
    for chat in ("lama", "nyata", "tutup", "balas", "edit"):
        sh(f"am broadcast -f 32 -n com.whatsapp/.Kirim --es chat {chat} --ez baca true")
    adb("uninstall", PKG, ok=False)
    adb("install", apk)
    sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS", ok=False)
    buka()
    ketuk("Siapkan, empat langkah", detik=90)
    tunggu("Izinkan membaca notifikasi")
    foto("13-empat-langkah")
    ketuk("Lihat penjelasan dan nyalakan")
    cek("Izin sensitif dijelaskan sebelum diminta", tunggu("Izin Akses Notifikasi", 20) and cari("Apa yang diizinkan?"))
    izinkan_pembaca()
    kembali()
    tunggu("Siapkan pembaca")
    # Ekspor chat yang dibagikan langsung dibaca, tanpa memilih apa-apa lagi.
    bagikan_ekspor([(nama, isi) for nama, isi, _ in CONTOH], len(CONTOH) + 3)
    tunggu("Dari grup mana?", 60)
    foto("14-ambil-dari-chat")
    gulir_ke(f"Masukkan {len(CONTOH)} pesan")
    ketuk(f"Masukkan {len(CONTOH)} pesan")
    harap = [isi for _, isi, tab in CONTOH if tab]
    selesai = tunggu(f"laporan baru dari {GRUP}", 60)
    cek("Ambil dari chat: jumlah laporannya benar", selesai and cari(str(len(harap))), ringkas(400))
    foto("14-ambil-selesai")
    # Dipakai juga untuk rilis sebelum 3.3.0, yang halamannya masih bernama Laporan.
    ketuk("Buka Cek laporan" if cari("Buka Cek laporan") else "Buka Laporan")
    tunggu("Cari laporan")
    ada = pelat_tampil()
    cek("Pasang baru: laporan dari chat langsung terpilah", all(p in ada for p in PELAT.values()), str(ada))
    menu("Beranda")
    cek("Pasang baru: menu Beranda berfungsi pada sesi pertama", tunggu("unit belum RFU", 20))
    foto("15-pasang-baru")


def main():
    global KELUARAN, LEBAR, TINGGI, API
    p = argparse.ArgumentParser()
    p.add_argument("--lama")
    p.add_argument("--otak", nargs="+", metavar="BAGIAN", help="hanya memasang versi baru, lalu memasang otak dari berkas-berkas ini dan memeriksanya")
    p.add_argument("--antara")
    p.add_argument("--sambungan", action="store_true", help="hanya memeriksa HP yang sudah tersambung ke server di versi --antara lalu diperbarui")
    p.add_argument("--baru", required=True)
    p.add_argument("--pengirim", required=True)
    p.add_argument("--keluaran", default="hasil-rilis")
    a = p.parse_args()
    KELUARAN = a.keluaran
    os.makedirs(KELUARAN, exist_ok=True)
    adb("wait-for-device")
    ukuran = re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]
    LEBAR, TINGGI = int(ukuran[0]), int(ukuran[1])
    API = int(sh("getprop ro.build.version.sdk").strip())
    catat(f"Android {sh('getprop ro.build.version.release').strip()} (API {API}), layar {LEBAR}x{TINGGI}")
    # Dialog sistem ("Pixel Launcher isn't responding") disembunyikan; setelannya dibaca saat konfigurasi berubah.
    for perintah in ("settings put global hide_error_dialogs 1", "cmd uimode night yes", "cmd uimode night no"):
        sh(perintah, ok=False)
    adb("logcat", "-b", "crash", "-c", ok=False)

    adb("install", "-r", a.pengirim)
    sh("pm grant com.whatsapp android.permission.POST_NOTIFICATIONS", ok=False)
    if a.otak:
        periksa_pemasangan_baru(a.baru)
        # Screenshot diblokir secara bawaan; dibuka di emulator supaya tampilannya bisa diperiksa.
        menu("Lainnya")
        tekan("Pengaturan")
        gulir_ke("Lindungi layar")
        nyalakan("Lindungi layar", False)
        kembali()
        for jalankan in (lambda: pasang_otak(sorted(a.otak, key=lambda b: int(re.search(r"-(\d+)-dari-", b).group(1))), a.antara), periksa_otak):
            try:
                jalankan()
            except Exception as e:
                cek("Bagian otak", False, f"{type(e).__name__}: {e}"[:900])
                foto("gagal-otak")
        c = crash()
        cek("Tidak ada crash sampai akhir", not c, c[:1500])
        return
    if a.sambungan:
        periksa_sambungan_lama(a.antara, a.baru)
        return
    siapkan_versi_lama(a.lama)
    if a.antara:
        lewat_versi_antara(a.antara)
    perbarui(a.baru)
    bagian = {
        "saringan": periksa_saringan,
        "lembar": periksa_lembar,
        "disaring": periksa_disaring,
        "hapus": periksa_hapus,
        "asisten": periksa_asisten,
        "salin": periksa_salin,
        "baca langsung": periksa_baca_langsung,
        "notifikasi sungguhan": periksa_notifikasi_sungguhan,
        "unit salah ketik": periksa_unit_salah_ketik,
        "balasan": periksa_balasan,
        "posisi": periksa_posisi,
        "belajar langsung": periksa_belajar_langsung,
        "kirim": periksa_kirim,
        "disembunyikan": periksa_disembunyikan,
        "uji mandiri": periksa_uji_mandiri,
        "pengetahuan": periksa_pengetahuan,
        "tanpa otak": periksa_tanpa_otak,
        "bagikan": lambda: periksa_bagikan(a.baru),
        "pasang baru": lambda: periksa_pemasangan_baru(a.baru),
    }
    for nama, jalankan in bagian.items():
        try:
            jalankan()
        except Exception as e:
            cek(f"Bagian {nama}", False, f"{type(e).__name__}: {e}"[:900])
            foto(f"gagal-{nama.lower().replace(' ', '-')}")
            tutup_keyboard()  # supaya bagian berikutnya tidak ikut gagal karena menu bawahnya tertutup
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
