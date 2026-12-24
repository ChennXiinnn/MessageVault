#!/usr/bin/env python3
"""
Percobaan: apa yang diterima pendengar notifikasi biasa bila isi pesannya berformat laporan BD?
Sejak Android 15, sistem bisa menyembunyikan isi notifikasi yang dikira berisi kode OTP dari pendengar biasa.
Semua data di sini fiktif. Pemakaian: uji_otp.py <folder berisi pengirim.apk dan pendengar.apk>
"""
import base64
import subprocess
import sys
import time

D = sys.argv[1]
PENDENGAR = "com.messagevault.ujipendengar"

FORMAT = {
    "operator": "🚨 LAPORAN KERUSAKAN UNIT / BREAKDOWN REPORT 🚨\n\n📅 Hari / Tanggal:kamis,03-12-2026\n\n👷‍♂️ DRIVER/OPERATOR:  Tono\n\n🚜 Unit No.: ADT 930\n\n⏱️ Hour Meter (HM): 14023.8\n\n📍 Lokasi / Posisi: CE3 depan mega tower\n\n👨‍💼 Pengawas Lapangan : Pak Budi\n\n❌ PROBLEM / KENDALA: ada rembesan di karter oil enggine",
    "greasing": "*Kamis, 03 Desember 2026*\n*Shift: 1 (day)*\n\nCode  Unit. : ST 90\nHM/KM : 12314\nSTART : \nFINISH : 16.15\nLocation : Workshop\nProblem : Schedule greasing\nAction : Greasing, Inspeksi\nStatus : RFU\nMP : Dedi, Yoga",
    "basecontrol": "🔴 *DT-901 · BREAKDOWN*\nKAMIS, 3 DESEMBER 2026\nSHIFT 1 (DAY)\n\nCODE UNIT : DT-901\nHM/KM : 6430\nSTART : 08.15\nLOCATION : Workshop\nPROBLEM : Rem blong\nSTATUS : BD",
    "ketikan": "DT 901 BD rem blong di km 12",
    "ketikan-hm": "Dt 901 hm 14023 rfu ganti ban pos 4",
    "rni": "DT 912 perdana RNI",
    "otp-inggris": "Your verification code is 482913. Do not share it with anyone.",
    "otp-indonesia": "Kode verifikasi Anda 482913. Jangan berikan kepada siapa pun.",
}


def sh(p, t=60):
    r = subprocess.run(["adb", "shell", p], capture_output=True, timeout=t)
    return (r.stdout + r.stderr).decode("utf-8", "replace")


def b64(s):
    return base64.b64encode(s.encode()).decode()


def kirim(chat, judul, nama, teks, extra=""):
    return sh(f"am broadcast -f 32 -n com.whatsapp/.Kirim --es chat {chat} --es judul64 {b64(judul)} --es nama64 {b64(nama)} --es teks64 {b64(teks)} {extra}")


def log():
    return [l.split("UJI     : ")[-1] for l in subprocess.run(["adb", "logcat", "-d", "-s", "UJI"], capture_output=True).stdout.decode("utf-8", "replace").splitlines() if "UJI" in l]


for a in ("pengirim", "pendengar"):
    print(subprocess.run(["adb", "install", "-r", f"{D}/{a}.apk"], capture_output=True).stdout.decode()[-60:].strip())
sh("pm grant com.whatsapp android.permission.POST_NOTIFICATIONS")
sh(f"cmd notification allow_listener {PENDENGAR}/{PENDENGAR}.Dengar")
time.sleep(4)
print("Android", sh("getprop ro.build.version.release").strip(), "API", sh("getprop ro.build.version.sdk").strip())
print("Asisten notifikasi:", sh("settings get secure enabled_notification_assistant").strip(), "| nas:", sh("cmd notification get_approved_assistant").strip())
print("Bahasa:", sh("getprop persist.sys.locale").strip() or sh("getprop ro.product.locale").strip())
print("Modul:", " ".join(l for l in sh("pm list packages -3; pm list packages --show-versioncode | grep -iE 'ext.services|google.android.as'").split() if "ext" in l or "android.as" in l or "version" in l))

print("\n== Satu pesan per grup ==")
for k, t in FORMAT.items():
    kirim("g-" + k, "Grup " + k, "Tono Uji", t)
    time.sleep(2.5)
time.sleep(4)
print("\n== Bertumpuk: ketikan, lalu greasing, lalu RNI ==")
for k in ("ketikan", "greasing", "rni"):
    kirim("tumpuk", "Grup Tumpuk", "Tono Uji", FORMAT[k])
    time.sleep(3)
for l in log():
    if "ringkasan=true" not in l:
        print(l[:420])
print("\n== Tanda sensitif menurut sistem ==")
d = sh("dumpsys notification --noredact", 90)
key = None
for l in d.splitlines():
    if "NotificationRecord(" in l and "com.whatsapp" in l:
        key = l.strip()[:120]
    if key and "ensitiveContent" in l:
        print(key[:110], "->", l.strip()[:80])
        key = None
