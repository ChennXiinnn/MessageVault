#!/usr/bin/env python3
"""Sementara: memasang APK seperti pengguna (mengetuk berkasnya di pengelola file), lalu mencatat kalimat yang ditampilkan Android."""
import re, subprocess, sys, time, xml.etree.ElementTree as ET
LAMA, BARU, KELUAR = sys.argv[1:4]
PKG = "com.messagevault.app"
MAP = "/sdcard/Download/MessageVault-apk"


def adb(*a, t=600, ok=True):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, timeout=t)
    out = (r.stdout + r.stderr).strip()
    if ok and r.returncode:
        print("   adb", " ".join(a)[:120], "->", out[-300:], flush=True)
    return out


def sh(c, t=600, ok=True):
    return adb("shell", c, t=t, ok=ok)


def layar():
    for _ in range(4):
        sh("uiautomator dump /sdcard/u.xml", ok=False)
        x = adb("exec-out", "cat", "/sdcard/u.xml", ok=False)
        i = x.find("<?xml")
        if i >= 0:
            try:
                return [(n.get("text") or n.get("content-desc") or "", n.get("bounds"), n.get("package")) for n in ET.fromstring(x[i:]).iter("node")]
            except ET.ParseError:
                pass
        time.sleep(1)
    return []


def ketuk(teks, tunggu=40):
    akhir = time.time() + tunggu
    while time.time() < akhir:
        for t, b, _ in layar():
            if re.fullmatch(teks, t.strip()):
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", b))
                sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
                return t
        time.sleep(1)
    return None


def foto(nama):
    with open(f"{KELUAR}/{nama}.png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def versi():
    return re.findall(r"versionCode=(\d+)", sh(f"dumpsys package {PKG}", ok=False))[:1]


def bebas():
    return sh("df -k /data | tail -1").split()[3]


def coba(nama, berkas):
    """Buka berkasnya dari aplikasi Files, setujui, lalu tunggu jawaban Android."""
    adb("logcat", "-c")
    print(f"== {nama} | terpasang: {versi()} | ruang kosong {int(bebas()) / 1048576:.2f} GiB", flush=True)
    sh("am force-stop com.google.android.documentsui; am force-stop com.google.android.packageinstaller; am force-stop com.android.documentsui", ok=False)
    sh("am start -a android.intent.action.VIEW -t vnd.android.document/directory -d 'content://com.android.externalstorage.documents/document/primary%3ADownload%2FMessageVault-apk'", ok=False)
    time.sleep(4)
    if not ketuk(re.escape(berkas), 40):
        print("   berkasnya tidak terlihat:", [t for t, _, _ in layar() if t][:25]); foto(nama + "-files"); return
    mulai = time.time()
    setuju = ketuk(r"(?i)update|install|perbarui|instal", 240)
    print(f"   tombol yang ditekan: {setuju} (sesudah {time.time() - mulai:.0f} detik)", flush=True)
    if not setuju:
        print("   layar:", [t for t, _, p in layar() if t][:20]); foto(nama + "-setuju")
    hasil = None
    while time.time() - mulai < 420:
        s = [t for t, _, p in layar() if t and "packageinstaller" in (p or "")]
        g = " | ".join(s)
        if re.search(r"(?i)app installed|not installed|out of space|storage|problem|parsing|can.t install|blocked|diinstal\.|tidak diinstal", g):
            hasil = g
            break
        if not s:
            hasil = "(jendelanya tertutup) versi " + str(versi())
            time.sleep(3)
            if versi() and int(versi()[0]) >= 48:
                break
        time.sleep(2)
    foto(nama)
    print(f"   JAWABAN: {hasil} | {time.time() - mulai:.0f} detik | terpasang sekarang: {versi()}", flush=True)
    log = adb("logcat", "-d", ok=False).splitlines()
    for b in [x for x in log if re.search(r"INSTALL_|PackageInstallerSession|PackageManager.*(ail|xception)|InstallStaging|InstallInstalling|verity|not enough|allocat", x)][-14:]:
        print("     ", b[:330])
    ketuk(r"(?i)done|ok|close|selesai", 4)


adb("root"); time.sleep(3); adb("wait-for-device")
print(sh("getprop ro.build.fingerprint"), "|", sh("getprop ro.product.cpu.abilist"))
for p in ("com.google.android.documentsui", "com.android.documentsui"):
    sh(f"appops set {p} REQUEST_INSTALL_PACKAGES allow", ok=False)
sh("settings put global package_verifier_enable 0; settings put global verifier_verify_adb_installs 0")
sh(f"mkdir -p {MAP}")
print("pasang 2.4.0:", adb("install", "-r", LAMA))
adb("push", BARU, f"{MAP}/MessageVault-3.0.0.apk"); adb("push", LAMA, f"{MAP}/MessageVault-2.4.0.apk")
coba("1-pembaruan-biasa", "MessageVault-3.0.0.apk")
coba("2-versi-lebih-lama", "MessageVault-2.4.0.apk")
adb("uninstall", PKG); adb("install", LAMA)
# Satu bita di tengah modelnya diubah: ukurannya tetap, ikon dan versinya tetap terbaca.
sh(f"mv {MAP}/MessageVault-3.0.0.apk {MAP}/rusak.apk; printf '\\001\\002\\003\\004' | dd of={MAP}/rusak.apk bs=1 seek=800000000 conv=notrunc 2>/dev/null")
coba("3-isi-rusak", "rusak.apk")
sh(f"rm {MAP}/rusak.apk"); adb("push", BARU, f"{MAP}/MessageVault-3.0.0.apk")
for nama, sisa in (("4-ruang-3GB", 3.0), ("5-ruang-2GB", 2.0), ("6-ruang-1GB", 1.0)):
    adb("uninstall", PKG, ok=False); adb("install", LAMA); sh("rm -f /data/local/tmp/isi")
    kb = int(bebas()) - int(sisa * 1048576)
    if kb > 0:
        sh(f"fallocate -l {kb * 1024} /data/local/tmp/isi || dd if=/dev/zero of=/data/local/tmp/isi bs=1048576 count={kb // 1024}")
    coba(nama, "MessageVault-3.0.0.apk")
