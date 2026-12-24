#!/usr/bin/env python3
"""Generator data latih pembaca isian (BdTagger): kalimat laporan dengan tanda peran tiap potongannya.

Kosakatanya sama dengan buat_data.py: umum, acak, atau fiktif. Tidak ada pesan, nama, atau nomor unit asli.
Pemakaian: python3 buat_isian.py <jumlah> <benih> > isian.tsv   (satu pesan per baris; "\\n" = baris baru)
Tanda: \\uE001 problem, \\uE002 tindakan, \\uE003 lokasi, \\uE004 mekanik, \\uE005 part yang ditunggu, \\uE006 operator/pengawas,
\\uE007 tidak dinilai, \\uE000 akhir; \\uE010 di awal = semua kata bertanda.
"""
import re
import sys

import buat_data as B
from buat_data import R, pilih

P, A, L, M, W, O, X = "\uE001\uE002\uE003\uE004\uE005\uE006\uE007"
Z = "\uE000"


def beri(tanda, f):
    return lambda: f" {tanda} {f()} {Z} "


ASLI = dict(B.SLOT)


def barang_ditunggu():
    return B.jadi(pilih(B.BARANG)) if R.random() < 0.85 else B.jadi("{partasing}")


def nama_orang():
    n = B.nama()
    if R.random() < 0.12:
        n = n + " " + B.nama()
    if R.random() < 0.15:
        n = pilih(["pak ", "bang ", "mas "]) + n
    return n


def namas():
    if R.random() < 0.05:
        return pilih(["tim service", "tim mekanik", "tim tyre", "tim welder", "tim elektrik", "team ", "tim ", "vendor "]) + pilih(["", "", B.asing(), pilih("ABCD")])
    return pilih([", ", ",", " ", " & ", " dan ", "/", " + "]).join(nama_orang() for _ in range(R.choice([1, 1, 2, 2, 3, 4])))


ARAH = ["depan", "belakang", "dekat", "samping", "sebelum", "sesudah", "atas", "bawah", "sebelah"]
TEMPAT = ["workshop", "ws", "kantin", "mess", "pos security", "gerbang", "fuel station", "mega tower", "tower {satu}", "kantor", "pencucian unit", "jembatan timbang", "timbangan", "jety", "jetty", "disposal", "disposal {satu}", "front loading", "front {satu}", "parkiran", "parkiran DT", "area parkir",
          "parkiran bawah", "pit {satu}", "pit stop", "pitstop", "km {satu}", "km {dua}", "KM {dua}", "km {dua}+{tiga}", "km{dua}", "CE{satu}", "CE {satu}", "CW {satu}", "BB{satu}", "stockpile", "stockpile {satu}", "rom {satu}", "ROM", "crusher", "quarry", "simpang tiga", "simpang {satu}", "tikungan {satu}",
          "tanjakan {satu}", "turunan {satu}", "jalan hauling", "jalan hauling km {dua}", "blok {satu}", "blok {huruf}", "area {huruf}", "sektor {satu}", "settling pond", "sediment pond {satu}", "nursery", "bengkel", "workshop {huruf}", "lay down", "laydown", "area dumping", "dumping area", "tempat dumping",
          "loading point", "checker {satu}", "pos checker", "pos jaga", "pos {huruf}", "bawah tower", "kampung {asing}", "{asing}", "{asing} {satu}", "area {asing}", "blok {asing}", "pit {asing}", "jembatan {asing}", "simpang {asing}"]
B.SLOT["huruf"] = lambda: pilih("ABCDEFGH")
B.BARANG += ["hose dump", "silinder dump", "cyl dump", "hose breaker", "cyl root blade", "liner", "liner pos {pos}", "king pin", "wheel hub", "bushing knuckle", "circle bearing", "input diff rear", "motor autolube", "selenoid pto", "stop lamp", "work lamp", "track link", "cutting edge",
             "tooth bucket", "pin bucket", "cincin pin bucket", "hand brake", "power window", "auto lube", "water coolant", "v-belt", "bohlam h{satu}", "rim", "bolt roda pos {pos}", "engine by metal scrap", "inner part transmisi", "brake chamber", "accu", "terminal accu", "alternator"]


def tempat():
    if R.random() < 0.35:
        return B.lokasi()
    t = B.jadi(pilih(TEMPAT))
    if R.random() < 0.25:
        t = pilih(ARAH) + " " + t
    if R.random() < 0.08:
        t += " " + pilih(ARAH[:7]) + " " + B.jadi(pilih(TEMPAT))
    return t


def rusak_lengkap():
    r = R.random()
    if r < 0.70:
        return B.rusak_banyak()
    if r < 0.80:
        return B.jadi("{asing} [{sisi}] (bocor|patah|pecah|rusak|putus|longgar|lepas|retak|macet|error|bunyi|aus|terbakar|bengkok|hilang|kendor|mati|tidak berfungsi)")
    if r < 0.83:
        # Jumlah dan rincian sesudah kerusakan tetap bagian dari problem.
        return B.rusak() + " " + B.jadi(pilih(["{satu} pcs", "{satu}pcs", "{satu} buah", "{satu} titik", "{satu} ea", "sebelah {sisi}", "bagian {sisi}", "pos {pos}", "semua", "kiri kanan", "lh rh", "terus", "sejak pagi", "saat jalan", "saat nanjak", "waktu dumping", "waktu digas",
                                                 "(RH/LH)", "(LH)", "(RH)", "(FL&RL)", "(aman)", "({satu} pcs)", "(pos {pos})", "({barang})", "({barang} low)", "(bagian {sisi})", "(temuan)"]))
    if r < 0.86:
        return B.jadi("{barang} (tidak|tdk|gak|kurang|susah|sering|suka|sudah|mulai) ") + B.kata(R.choice([1, 1, 2]))
    if r < 0.88:
        return B.jadi("[{asing}] {asing} [{barang}] pos {pos} (pecah|lepas|patah|aus|bocor|longgar|limit)")
    if r < 0.91:
        return B.jadi("{barang} [{sisi}] (bocor|patah|pecah|rusak|putus|longgar|lepas|retak|macet|error|bunyi|aus|terbakar|bengkok|hilang|kendor|mati|tidak berfungsi|low|off|abnormal|tidak menahan|problem|goyang|habis|limit|tipis)")
    if r < 0.96:
        return B.jadi("ada (rembesan|kebocoran|bunyi|asap|retakan|goresan) (di|pada|dari|bagian) {barang}")
    return B.jadi(pilih(["(kebocoran|rembesan) {barang} [{sisi}]", "{barang} dan {barang} (bocor|patah|rusak|lepas|mati)", "(alarm|indikator|warning) {barang} (menyala|aktif|error)"]))


def kerja_lengkap():
    r = R.random()
    if r < 0.12:
        # "ganti oli mesin, filter oli, filter solar": barang yang disebut berderet tetap bagian dari tindakannya.
        sambung = pilih([", ", ", ", " dan ", " & ", " + ", "/"])
        return B.jadi(pilih(["ganti ", "ganti ", "replace ", "cek ", "pasang ", "repair ", "cleaning "])) + sambung.join(B.jadi("{barang}") for _ in range(R.choice([2, 2, 3, 4])))
    if r < 0.72:
        return B.kerja_banyak()
    if r < 0.8:
        return B.kerja() + " " + B.jadi(pilih(["(RH/LH)", "(LH)", "(RH)", "RH/LH", "(FL&RL)", "({satu} pcs)", "{satu} pcs", "{satu} ea", "{satu} L", "{satu} liter", "(aman)", "aman", "(pos {pos})", "pos {pos}", "(k{satu})", "k{satu}", "all", "semua", "sebelah {sisi}", "ground test ok", ", ground test aman",
                                                 "from {unit}", "dari {unit}", "ex {unit}", "(saved {jam})", "ex pos {satu} rotasi ke pos {satu}", ", ex pos {satu} ke pos {satu}"]))
    if r < 0.9:
        return B.jadi("{verba} {partasing}")
    return B.jadi("{verba} {partasing}, {kerja}")


for nama_slot, tanda, f in [
    ("rusak", P, B.rusak), ("rusaks", P, rusak_lengkap), ("kerja", A, B.kerja), ("kerjas", A, kerja_lengkap), ("lokasi", L, tempat),
    ("kmpos", L, lambda: pilih(["km ", "Km ", "KM ", "km", "km. "]) + pilih([str(R.randint(1, 60)), str(R.randint(1, 60)), f"{R.randint(1, 40)},{R.randint(1, 9)}", f"{R.randint(1, 40)}.{R.randint(1, 9)}"])),
    ("servis", A, ASLI["servis"]), ("grease", A, ASLI["grease"]), ("part", W, barang_ditunggu), ("mpn", M, namas), ("opn", O, nama_orang), ("abaikan", X, lambda: B.kata(R.choice([1, 1, 2, 3]))),
]:
    B.SLOT[nama_slot] = beri(tanda, f)
B.SLOT["mp"] = lambda: pilih(["mp ", "MP ", "mekanik ", "mp: ", "MP : ", "oleh ", "by ", "mekanik: ", "teknisi ", "mp. ", "dikerjakan ", "man power "]) + f" {M} {namas()} {Z} "

SENDIRI = B.bongkar(r"""{unit} BD {rusaks} (jam|pukul|pkl) {jam} [di] {lokasi}|{unit} BD jam {jam} {rusaks} di {lokasi}|{unit} bd {jam} {rusaks} {lokasi}|{unit} {rusaks} posisi {lokasi}|{unit} {rusaks} pos {lokasi} operator {opn}|{unit} {rusaks} (lokasi|lok|loc) {lokasi}
{unit} hm {hm} {rusaks}|{unit} hm {hm} {rusaks} di {lokasi}|{unit} BD {rusaks} hm {hm}|{unit} BD {rusaks} hm {hm} {lokasi}|{unit} HM {hm} rfu {kerjas}|{unit} hm {hm} ready {kerjas} {mp}|{unit} {rusaks}, {kerjas}|{unit} {rusaks} sementara {kerjas}|{unit} {rusaks} sedang {kerjas}
{unit} ready jam {jam}, {kerjas}. {mp}|{unit} ready jam {jam} {kerjas} {mp}|{unit} RFU {jam} {kerjas} {mpn}|{unit} RFU {jam} {kerjas} ({mpn})|{unit} rfu {jam}, {kerjas}, {mpn}|{unit} ready {kerjas} oleh {mpn}|{unit} {kerjas} selesai {jam} {mp}|{unit} selesai {jam} {kerjas} {mp}
{unit} RFU {kerjas}\nmp {mpn}|{unit}\nProblem {rusaks}\nAction {kerjas}\nMP {mpn}|{unit}\n{rusaks}\n{kerjas}\nRFU {jam}\n{mpn}|{unit}\nBD {jam}\n{rusaks}\n{lokasi}\n{mp}|{unit}\nRFU {jam}\n{kerjas}\n{mpn}|{unit} {rusaks}\nlokasi {lokasi}\n{mp}|{unit} {rusaks}\n{lokasi}
{unit} (menunggu|tunggu|nunggu|waiting) part {part}|{unit} (menunggu|tunggu) {part}|{unit} w/p {part}|{unit} {rusaks} (menunggu|tunggu|waiting) part {part}|{unit} {rusaks} w/p {part}|{unit} continue {rusaks} menunggu {part}|{unit} pending part {part}|{unit} part {part} (belum datang|kosong|belum ada|tidak ready)
{unit} continue (menunggu|tunggu) part {part} dari (gudang|vendor|logistik)|{unit} lanjut besok {kerjas}|{unit} lanjut shift malam {kerjas}|{unit} masih {kerjas}|{unit} masih {kerjas} {mp}|{unit} masih proses {kerjas} {mp}|{unit} belum ready masih {kerjas} menunggu part {part}|{unit} {kerjas} tunggu part {part}
{unit} masih running {rusaks}|{unit} masih running, {rusaks} di {lokasi}|{unit} masih jalan {rusaks} operator {opn}|{unit} {grease} selesai {jam} {mp}|{unit} {grease} {jam} {mpn}|{unit} {grease} di {lokasi} {mp}|{unit} {servis} selesai {jam} {mp}|{unit} {servis} {jam} di {lokasi}|{unit} {servis}, {kerjas}, {mp}
{unit} {grease} temuan {rusaks}|{unit} {grease}, temuan {rusaks}|{unit} {servis} temuan {rusaks}|{unit} {grease} selesai {jam}, {kerjas} {mp}|{unit} {grease} + {kerjas}|{unit} schedule {grease}|{unit} schedule {servis} {jam}
{unit} BD di {lokasi} {rusaks}|{unit} BD di {lokasi} karena {rusaks}|{unit} BD {lokasi} {rusaks} jam {jam}|{unit} (stop|berhenti|parkir|mogok) di {lokasi} {rusaks}|{unit} (stop|berhenti|parkir) di {lokasi} karena {rusaks}|{unit} posisi {lokasi} {rusaks}|{unit} {jam} {rusaks} {lokasi}|{unit} {rusaks}, unit di {lokasi}
{unit} {rusaks} pengawas {opn}|{unit} {rusaks} operator {opn} posisi {lokasi}|operator {opn} {unit} {rusaks} di {lokasi}|{unit} operator {opn} {rusaks}|{unit} driver {opn} {rusaks} {lokasi}|{unit} BD {rusaks} mohon mekanik ke {lokasi}|{unit} {rusaks} mohon dicek|{unit} {rusaks} tolong dibantu di {lokasi}
{unit} (keluhan|kendala|problem|trouble|masalah) {rusaks} di {lokasi}|{unit} (keluhan|kendala|problem|trouble|masalah) : {rusaks}|{unit} (tindakan|action|perbaikan) : {kerjas}|{unit} (keluhan|problem) {rusaks} (tindakan|action) {kerjas}|{unit} {rusaks} sudah {kerjas}|{unit} {rusaks} -> {kerjas}
{unit} BD {jam} RFU {jam} {rusaks} {kerjas} {mp}|{unit} {jam}-{jam} {rusaks}, {kerjas}|{unit} {jam} s/d {jam} {kerjas} {mpn}|{unit} {rusaks} BD {jam} rfu {jam} {kerjas}|{unit} RFU {jam} {rusaks} {kerjas}|{unit} RFU {rusaks} {kerjas} {mp}|{unit} RFU, {kerjas}, {mp}, {lokasi}
{unit} {kerjas} di {lokasi} {mp}|{unit} {kerjas} {lokasi}|{unit} {kerjas}|{unit} {kerjas}, {kerjas}|{unit} RFU {kerjas} hm {hm}|{unit} ready kembali {kerjas} di {lokasi}|{unit} sudah {kerjas} di {lokasi} unit ready|{unit} selesai {kerjas} di {lokasi} jam {jam}|mekanik {mpn} {kerjas} {unit}|{mpn} {kerjas} {unit} di {lokasi}
{unit} {rusaks}. {mp}|{unit} {rusaks} {mp} di {lokasi}|{unit} BD {rusaks} ditangani {mpn}|{unit} BD {rusaks} mekanik {mpn} otw|{unit} BD {rusaks} mekanik otw|{unit} BD {rusaks} belum ada mekanik|{unit} {rusaks} dibawa ke {lokasi}|{unit} {rusaks} dievakuasi ke {lokasi}|{unit} {rusaks} ditarik ke {lokasi}
{unit} {rusaks} {sebut} (tolong|mohon|minta) (dicek|ditangani|dibantu|diperbaiki|dikerjakan)|{sebut} {unit} {rusaks} (tolong|mohon) (dicek|ditangani|dibantu)|{unit} BD {sebut} {rusaks}|{unit} BD {rusaks} {sebut}|{unit} {rusaks} {sebut} {sebut}|{unit} {rusaks} (tolong|mohon) (dicek|dibantu|ditangani) {sebut}
{unit} BD {rusaks} (operator|opr|driver|sopir) {opn}|{unit} (operator|opr|driver|sopir) {opn} BD {rusaks} {lokasi}|{unit} {rusaks} (pengawas|GL|foreman|spv) {opn}|{unit} {rusaks} di {lokasi} (operator|driver) {opn} (pengawas|GL) {opn}|{unit} RFU {jam} {kerjas} {mp} (operator|pengawas|GL) {opn}|{unit} {rusaks} (operator|driver) : {opn}
{unit} {rusaks} info {opn}|{unit} {rusaks} laporan dari operator {opn}|{unit} {rusaks} (mekanik|tyreman|welder|elektrik) (belum ada|otw|merapat|menuju lokasi|sudah di lokasi|sedang menangani)|{unit} {rusaks} mohon (mekanik|bantuan mekanik|tim mekanik) [merapat]|{unit} BD {rusaks} (estimasi|est) (besok|{jam}|{satu} jam)|{unit} {rusaks} menunggu part {part} (estimasi|est) besok
{unit} {rusaks} {lokasi} {jam}|{unit} {jamt} {rusaks} {lokasi} (operator|driver) {opn}|{unit} BD {jam} {lokasi} {rusaks}|{unit} BD {jam} {rusaks} {lokasi} hm {hm}|{unit} hm {hm} {kmpos} {rusaks}|{unit} BD {rusaks} {kmpos}|{unit} {rusaks} {kmpos}|{unit} {rusaks} {kmpos} {jam}|{unit} {rusaks} di {kmpos}|{unit} RFU {jam} {kerjas} {kmpos}|{unit} BD {kmpos} {rusaks}|{unit} {kerjas} (sisa|kurang) {satu} (pcs|titik|baut)
{unit} {rusaks} (W/P {part})|{unit} {rusaks} (w/p {part})|{unit} {rusaks} (menunggu part {part})|{unit} RFU {jam} {kerjas} (note w/p {part})|{unit} RFU {jam} {kerjas}, {kerjas} (temuan {rusaks})|{unit} continue waiting {part}|{unit} waiting {part}|{unit} W/P {part}|{unit} {servis}, continue waiting {part}|{unit} waiting part {part} & {part}
{unit} schedule {kerjas}|{unit} plan {kerjas}|{unit} continue {kerjas}|{unit} RFU {jam} {kerjas} hose dump|{unit} {kerjas} by {mpn}|{unit} {kerjas} (by {mpn})|{unit} continue progres {kerjas}|{unit} RFU {jam} {kerjas}, {servis}|{unit} RFU {jam} {grease}, {kerjas}, {kerjas}
{unit} BD {rusaks} {abaikan}|{unit} {abaikan} {rusaks}|{unit} RFU {kerjas} {abaikan}|{unit} {rusaks} {lokasi} {abaikan}|{unit} (aman|normal|sudah normal|bisa jalan)|{unit} BD|{unit} RFU {jam}|{unit} ready|{unit} BD {jam}|{unit} continue|{unit} BD {jam} {lokasi}|{unit} RFU {jam} {lokasi}""")

# Templat laporan lama tetap dipakai, kecuali yang memuat kata karangan di luar isian (perannya tidak bertanda).
LAMA = {k: [x for x in B.TEMPLAT[k] if "{asing}" not in x and "{barang}" not in x and "{partasing}" not in x and "{verba}" not in x] for k in B.KELAS[:6]}


def satu():
    sendiri = R.random() < 0.6
    if sendiri:
        t = B.isi(pilih(SENDIRI))
    else:
        t = B.isi(pilih(LAMA[R.choices(B.KELAS[:6], [30, 25, 18, 6, 9, 12])[0]]))
    t = B.gangguan(t, pilih([0, 0.6, 1, 1, 1.6]))
    if R.random() < 0.8:
        t = B.bungkus(t, "BD")
    # Di templat baru semua kata sudah bertanda, jadi kata di luar isian memang bukan isian.
    return ("\uE010" if sendiri else "") + t


def main():
    n, benih = int(sys.argv[1]), int(sys.argv[2])
    R.seed(benih)
    lihat, out = set(), []
    while len(out) < n:
        t = re.sub(r" {2,}", " ", satu()).strip()
        if not t or t in lihat:
            continue
        lihat.add(t)
        out.append(t.replace("\t", " ").replace("\n", "\\n"))
    sys.stdout.write("\n".join(out) + "\n")


if __name__ == "__main__":
    main()
