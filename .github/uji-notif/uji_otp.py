#!/usr/bin/env python3
"""
Percobaan: apa yang diterima pendengar notifikasi biasa bila isi pesannya berformat laporan BD?
Sejak Android 15, sistem bisa menyembunyikan isi notifikasi yang dikira berisi kode OTP dari pendengar biasa.
Semua data di sini fiktif. Pemakaian: uji_otp.py <folder berisi pengirim.apk dan pendengar.apk>
"""
import base64
import re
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

def ringkas(baris):
    """tag → yang benar-benar diterima pendengar biasa."""
    out = {}
    for l in baris:
        if not l.startswith("TERIMA|") or "ringkasan=true" in l:
            continue
        d = dict(x.split("=", 1) for x in l[7:].split("|") if "=" in x)
        out[d.get("tag", "?") + "#" + str(sum(1 for k in out if k.startswith(d.get("tag", "?") + "#")) + 1)] = l
    return out


def putaran(judul):
    print(f"\n################ {judul}")
    print("Asisten aktif:", sh("settings get secure enabled_notification_assistant").strip())
    sh("am force-stop com.whatsapp; cmd notification cancel_all >/dev/null 2>&1; logcat -c")
    sh(f"cmd notification disallow_listener {PENDENGAR}/{PENDENGAR}.Dengar")
    time.sleep(2)
    sh(f"cmd notification allow_listener {PENDENGAR}/{PENDENGAR}.Dengar")
    time.sleep(4)
    tanda = judul.split()[0].lower()
    for k, t in FORMAT.items():
        kirim(f"{tanda}-{k}", "Grup " + k, "Tono Uji", t)
        time.sleep(2.5)
    time.sleep(6)
    for k in ("ketikan", "greasing", "rni"):
        kirim(f"{tanda}-tumpuk", "Grup Tumpuk", "Tono Uji", FORMAT[k])
        time.sleep(3)
    time.sleep(3)
    semua = log()
    for k, t in FORMAT.items():
        punya = [l for l in semua if f"tag={tanda}-{k}|" in l]
        utuh = [l for l in punya if t.splitlines()[-1][:12] in l or t[:20].replace("\n", "\\n") in l]
        akhir = punya[-1][:300] if punya else "TIDAK ADA PANGGILAN"
        print(f"{'UTUH   ' if punya and len(utuh) == len(punya) else 'BERUBAH' if punya else 'KOSONG '} {k:14s} panggilan={len(punya)} | {akhir if len(utuh) != len(punya) or not punya else ''}")
    print("-- tumpukan (ketikan → greasing → rni):")
    for l in semua:
        if f"tag={tanda}-tumpuk|" in l:
            print("  ", l[:700])
    d = sh("dumpsys notification --noredact", 90)
    key = None
    for l in d.splitlines():
        if "NotificationRecord(" in l and "com.whatsapp" in l:
            key = re.search(r"tag=(\S+)", l)
            key = key.group(1) if key else l.strip()[:80]
        if key and "ensitiveContent" in l:
            print("   tanda sistem:", key, "->", l.strip()[:60])
            key = None


putaran("A tanpa asisten (bawaan emulator)")
calon = [
    ("B layanan Google (ext.services)", "com.google.android.ext.services/android.ext.services.notification.Assistant"),
    ("C Android System Intelligence", "com.google.android.as/com.google.android.apps.miphone.aiai.common.notification.service.AiAiNotificationAssistantService"),
]
for nama, komponen in calon:
    print("\nMengaktifkan", komponen, "->", sh(f"cmd notification allow_assistant {komponen}").strip() or "ok")
    time.sleep(8)
    print("terpasang:", sh("settings get secure enabled_notification_assistant").strip())
    putaran(nama)
    print(sh("dumpsys notification | grep -iA6 'assistant' | head -40"))
    sh(f"cmd notification disallow_assistant {komponen}")
print("\nAda di sistem:", sh("dumpsys package com.google.android.ext.services | grep -iE 'Assistant' | head -5").strip())
