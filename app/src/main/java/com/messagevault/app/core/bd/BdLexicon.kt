package com.messagevault.app.core.bd

/**
 * Kosakata umum lapangan untuk AI Penyaring BD: singkatan, salah ketik yang lazim, dan kelompok makna.
 * Hanya istilah umum (komponen, gejala, pekerjaan, angkutan, keselamatan). Tidak memuat nama orang,
 * nomor unit, atau data internal apa pun.
 */
object BdLexicon {

    /** Kelompok makna satu kata. Satu kata boleh punya beberapa kelompok (mis. "ganti", "lanjut"). */
    enum class Group {
        /** Gejala/kerusakan: bocor, patah, mati. */
        RUSAK,
        /** Komponen unit: rem, hose, transmisi. */
        KOMPONEN,
        /** Pekerjaan mekanik: ganti, stel, las. */
        KERJA,
        /** Selesai/siap: rfu, ready, beres. */
        SELESAI,
        /** Pekerjaan berlanjut: continue, pending, menunggu. */
        LANJUT,
        /** Kata BD/breakdown. */
        BD,
        /** Pekerjaan terjadwal: service, greasing, inspeksi. */
        JADWAL,
        /** Angkutan & produksi: muat, rit, timbangan, antri. */
        ANGKUT,
        /** Tujuan/lokasi: RNI, ONI, chute, quarry. */
        TUJUAN,
        /** Material: ore, sapro, limonit. */
        MATERIAL,
        /** Cuaca & kondisi jalan. */
        JALAN,
        /** Keselamatan & disiplin: overspeed, coaching. */
        K3,
        /** Bahan bakar & pengisian. */
        BBM,
        /** Orang & jabatan. */
        ORANG,
        /** Sapaan & basa-basi. */
        SAPA,
        /** Permintaan/instruksi. */
        MINTA,
        /** Kata tanya. */
        TANYA,
        /** Rencana/jadwal ke depan. */
        RENCANA,
        /** Rekap/daftar/laporan. */
        REKAP,
        /** Tidak/belum. */
        BUKAN,
        /** Kantor, mess, dan barang di luar unit: printer, sinyal, HP. */
        KANTOR
    }

    /** Singkatan & ejaan lapangan → kata baku yang dipakai AI. */
    val SLANG: Map<String, String> = buildMap {
        fun m(to: String, vararg from: String) = from.forEach { put(it, to) }
        m("sudah", "sdh", "sudh", "udah", "udh", "suda", "dah", "uda", "sdah", "telah", "sdhh")
        m("tidak", "tdk", "gak", "ga", "gk", "nggak", "ngga", "enggak", "engga", "tak", "ndak", "tida", "tdak", "kagak", "nda", "ngak", "tidk", "gag")
        m("belum", "blm", "blum", "belom", "blom")
        m("yang", "yg", "yng"); m("dengan", "dgn", "dg", "dngn"); m("untuk", "utk", "untk", "buat", "u/")
        m("sekarang", "skrg", "skrng", "skr", "skarang", "sekrang", "skg"); m("masih", "msih", "msh", "masi", "msi")
        m("dari", "dr", "dri"); m("karena", "krn", "karna", "krna", "karen", "gara"); m("bisa", "bs", "bsa", "bias")
        m("sama", "sm", "sma"); m("jam", "jm", "pukul", "pkl", "pkul"); m("kalau", "klo", "kalo", "klau", "kl", "klw")
        m("dan", "dn", "n"); m("ada", "ad", "adaa"); m("lagi", "lg", "lgi"); m("tolong", "tlg", "tlong", "tolng", "tlng", "tolonng")
        m("mohon", "mhn", "mohn", "moho"); m("bantu", "bantuan", "bantuannya", "bantunya", "bntu"); m("segera", "sgera", "sgra")
        m("posisi", "pss", "posis", "poss", "posisinya"); m("mekanik", "mknk", "mekanis", "mekanix", "mechanic", "mekanic", "montir")
        m("operator", "opr", "oprator", "oprtr", "optr"); m("driver", "dvr", "sopir", "supir", "driper", "drever")
        m("pengawas", "pngwas", "pengwas", "pgws"); m("pak", "pk", "bpk", "bapak", "paak", "pakk", "pa")
        m("bang", "bg", "bng", "abang"); m("bos", "boss", "bosku", "boskuh"); m("om", "omm"); m("komandan", "ndan", "komndan", "kmndn")
        m("terima", "trima", "trims", "trimakasih", "trmksh", "terimakasih", "makasih", "mksh", "makasi", "tks", "thx", "thanks", "tq", "tengkyu")
        m("selamat", "slmt", "slamat", "met"); m("malam", "mlm", "mlam", "malem"); m("pagi", "pgi"); m("siang", "sng"); m("besok", "bsk", "besoknya", "bsok")
        m("nanti", "nnti", "ntar", "nti"); m("oke", "ok", "okey", "okay", "okee", "okeh", "okelah", "ookee"); m("siap", "syiap", "siyap", "siaap", "syap", "siapp")
        m("sip", "siip", "siiip", "sipp", "siipp"); m("ijin", "izin", "izn", "ijinn"); m("info", "infonya", "infokan", "inpo", "informasi", "infoo")
        m("mana", "mna"); m("dimana", "dmn", "dmana", "dimna", "dmna"); m("kenapa", "knp", "knapa", "mengapa", "napa"); m("bagaimana", "gmn", "gimana", "gmana", "bgmn", "gmna")
        m("berapa", "brp", "brapa", "brpa"); m("ganti", "gnti", "diganti", "gantikan", "digantikan", "penggantian", "menggantikan", "gantinya")
        m("replace", "riplace", "repalce", "replacement", "replase", "repleace", "repl", "riplece", "replce")
        m("repair", "ripair", "rapair", "reapir", "repaire", "repiar", "exrepair", "repairing", "repear")
        m("perbaiki", "perbaikan", "diperbaiki", "perbaiakan", "prbaikan", "memperbaiki", "perbaikannya")
        m("stel", "stell", "setel", "distel", "disetel", "stelan", "setelan", "nyetel", "penyetelan", "stil")
        m("adjust", "adj", "ajust", "adjus", "adjusment", "adjustment", "ajas", "adjuster", "adjusting")
        m("pasang", "dipasang", "terpasang", "pasangkan", "pemasangan", "psang", "psg", "memasang")
        m("instal", "install", "installing", "instalasi", "installed", "reinstall")
        m("bongkar", "dibongkar", "bongkaran", "membongkar", "pembongkaran"); m("las", "dilas", "pengelasan", "welding", "weld", "ngelas", "wellding")
        m("cek", "check", "chek", "ck", "dicek", "pengecekan", "checking", "ngecek", "cekk", "periksa", "diperiksa", "pemeriksaan", "mengecek", "dichek")
        m("tambah", "add", "tambahan", "ditambah", "nambah", "tambahkan", "penambahan", "topup", "tmbh"); m("isi", "diisi", "pengisian", "ngisi", "isikan", "mengisi")
        m("kencang", "kencangkan", "dikencangkan", "tighten", "tightening", "retorque", "retoque", "kencangi", "kencengin", "kencangin")
        m("bersih", "bersihkan", "dibersihkan", "cleaning", "clean", "cleanup", "pembersihan", "cleaningup")
        m("bleeding", "bleding", "bleedding", "biding"); m("lumasi", "dilumasi", "pelumasan"); m("reset", "direset", "riset")
        m("modif", "modifikasi", "modify", "dimodif"); m("kerja", "dikerja", "dikerjakan", "pengerjaan", "kerjakan", "mengerjakan", "dikerjakn", "krja")
        m("tangani", "ditangani", "penanganan", "menangani"); m("proses", "progres", "progress", "prosess", "diproses", "onprogress", "prgres")
        m("selesai", "slesai", "slsai", "slse", "selesei", "seles", "slsi", "rampung", "tuntas"); m("beres", "berees", "kelar", "klar", "clear")
        m("finish", "finis", "finished", "finihs"); m("ready", "redy", "rady", "redi", "readi", "raedy", "readdy", "rdy"); m("rfu", "r.f.u", "rpu", "rfuu")
        m("normal", "nrmal", "normalnya"); m("aman", "amann", "amaan"); m("continue", "countinue", "contiue", "contineu", "cont", "continu", "kontinu", "continyu", "conti")
        m("lanjut", "lanjutkan", "dilanjut", "dilanjutkan", "lnjut", "lnjt", "lanjutan", "lanjt", "melanjutkan"); m("menunggu", "tunggu", "nunggu", "tggu", "waiting", "tunggui", "mnunggu", "wait", "nungu", "tungu", "ditunggu")
        m("pending", "tertunda", "ditunda", "dipending"); m("part", "sparepart", "spare", "parts", "suku", "prt"); m("bd", "breakdown", "brekdown", "brakdown", "breakdwon", "b/d", "bdown", "breakdon")
        m("bocor", "kebocoran", "bocoran", "bcor", "bocr", "leak", "leaking", "leakage", "bocorr", "mbocor", "bocorny")
        m("rembes", "rembesan", "merembes", "ngerembes", "rembas"); m("netes", "menetes", "tetesan", "netess", "tetes")
        m("patah", "ptah", "patahh", "broken", "brokn"); m("putus", "ptus", "terputus", "putuss"); m("pecah", "pcah", "pecahh"); m("retak", "retakan", "crack", "rtak", "krek", "cracked")
        m("lepas", "terlepas", "lpas", "copot", "nyopot", "kecopot"); m("hilang", "ilang", "missing", "mising", "hlang"); m("kendor", "kendur", "longgar", "loose", "loosen", "kndor", "longar", "oblak", "goyang")
        m("bengkok", "bend", "penyok", "penyot", "bengkk"); m("robek", "sobek", "robekan"); m("kempes", "kempis", "gembos", "kmpes", "kempess"); m("meletus", "jebol", "bolong", "bolongan")
        m("mati", "mti", "padam", "off", "matii"); m("rusak", "rsak", "kerusakan", "rusakk", "damage", "rusaknya"); m("aus", "worn", "tipis", "keausan"); m("macet", "seret", "mcet", "jammed", "jamed", "lengket", "melengket", "nyangkut", "tersangkut", "stuck")
        m("bunyi", "berbunyi", "noise", "berisik", "suara", "bnyi", "kebisingan", "brisik"); m("telat", "terlambat", "telad", "terlmbat"); m("truck", "truk", "trak"); m("getar", "bergetar", "getaran", "vibrasi"); m("asap", "berasap", "ngebul", "kebul", "mengasap")
        m("overheat", "overheating", "heat", "didih", "mendidih", "kepanasan"); m("error", "eror", "erorr", "errorr", "fault", "gangguan"); m("problem", "problm", "masalah", "bermasalah", "kendala", "trouble", "trobel", "trabel", "troble", "prolem", "problrm", "kendalanya")
        m("lemah", "lemas", "loyo", "ngempos", "ngos", "lemes", "ngeden", "kedodoran"); m("mogok", "ngadat", "mogokk", "ngambek"); m("tekor", "soak", "drop", "ngedrop"); m("terbakar", "kebakar", "gosong", "kebakaran", "hangus"); m("konslet", "korslet", "korsleting", "konsleting", "short")
        m("tabrak", "nabrak", "menabrak", "ketabrak", "ditabrak", "tertabrak", "bertabrakan", "senggol", "nyenggol", "tersenggol", "accident", "insiden", "insident", "incident", "kecelakaan", "laka"); m("terguling", "terbalik", "kebalik", "guling", "tumbang"); m("amblas", "ambles", "tertanam", "terperosok", "keperosok", "kandas", "kejeblos")
        m("rem", "brake", "break", "brek", "breaking", "pengereman"); m("kampas", "lining", "kanvas", "kampasnya"); m("oli", "oil", "minyak", "pelumas"); m("ban", "tyre", "tire", "tyres", "tayer", "bannya"); m("lampu", "lamp", "lamps", "lamu", "lampunya", "headlamp", "worklamp", "bohlam", "bohlamp", "bolam")
        m("baut", "bolt", "bolts", "mur", "nut", "bautnya"); m("selang", "hose", "slang", "hoses"); m("mesin", "engine", "engin", "enggine", "mesinnya"); m("transmisi", "transmission", "transmisinya", "t/m", "trans"); m("persneling", "perseneling", "presneling", "prosneling", "versneling", "porseneling")
        m("kopling", "clutch", "coupling", "kompling", "kupling", "disclutch", "discluth"); m("gardan", "differential", "diff", "diferensial", "gerdan"); m("propeller", "propeler", "propelar", "profeller", "kopel"); m("setir", "stir", "steering", "stering", "kemudi", "stang"); m("per", "spring", "springs"); m("roda", "wheel", "velg", "veleg", "rim"); m("aki", "accu", "battery", "batery", "baterai", "batre", "batrai", "batterai", "batere", "akinya")
        m("hidrolik", "hydraulic", "hyd", "hidraulik", "hidrolis", "hydraulik", "hidrolic", "hydrolic"); m("silinder", "cylinder", "cyl", "slinder", "cilinder", "selinder"); m("sensor", "sensornya", "sensr"); m("kabel", "wiring", "wairing", "wering", "wirring", "wring", "harness", "harnes", "kable"); m("indikator", "indicator", "indikatornya", "indkator"); m("speedometer", "spidometer", "spedometer", "speedo", "spido"); m("knalpot", "exhaust", "muffler", "exhoust", "exhost", "exaust", "mufler")
        m("kaca", "glass"); m("spion", "mirror", "sepion"); m("pintu", "door"); m("kabin", "cabin", "cabinnya"); m("klakson", "horn", "clakson", "klason", "telolet"); m("tangki", "tank", "tanki"); m("radiator", "radiatr"); m("pompa", "pump", "pumpa"); m("sein", "sen", "sign", "seinn"); m("tailgate", "tailgates", "gate"); m("kuku", "tooth", "thoot", "teeth", "tooht"); m("retarder", "reatder", "ratarder", "ritarder"); m("bearing", "laher", "klaher", "bering"); m("seal", "sil", "sheal"); m("oring", "o-ring", "orings"); m("braket", "bracket", "breket", "dudukan"); m("rante", "track", "trek", "tracknya", "rantai")
        m("greasing", "gresing", "greesing", "grising", "gressing", "greasng", "grasing", "grease", "digreasing", "gemuk", "digrease", "greasingnya", "gris"); m("inspeksi", "inspection", "inspek", "inspeksinya", "inpeksi", "insfeksi", "inspect"); m("service", "servis", "serpis", "sevice", "servise", "diservice", "diservis", "serviced", "servicenya"); m("midlife", "mid-life"); m("jadwal", "schedule", "sch", "sechedule", "terjadwal", "scheduled", "jdwl", "jadwalnya"); m("periodic", "periodical", "periodik", "berkala")
        m("muat", "loading", "lodingan", "loding", "memuat", "dimuat", "load", "lding", "muatnya"); m("muatan", "muatannya", "mutan", "bermuatan"); m("dumping", "damping", "dump", "dumpingan", "numpahin", "damp"); m("ritase", "rit", "ret", "trip", "rate", "ritasi", "rits"); m("antri", "antrian", "antre", "ngantri", "antrean", "ngantre", "antriannya", "antriann"); m("timbangan", "timbang", "ditimbang", "nimbang", "weighbridge", "wb", "timbngan"); m("tonase", "tonage", "netto", "neto", "bruto", "tonnase"); m("kosongan", "kosong", "kosongn"); m("perdana", "pertama", "prdana"); m("hauling", "houling", "holing", "haulling"); m("merapat", "rapat", "mrapat", "merapatt"); m("geser", "bergeser", "gser", "digeser"); m("pindah", "pindahkan", "dipindah", "berpindah", "dialihkan", "alihkan", "pndah"); m("standby", "stanby", "stand-by", "stenbai", "standbye", "stnby"); m("parkir", "parkiran", "parkirkan", "diparkir", "prkir"); m("otw", "menuju", "meluncur", "on-the-way", "arah")
        m("overspeed", "overspid", "oversped", "kecepatan", "speeding"); m("coaching", "coching", "cocing", "couching", "dicoaching", "coacing"); m("tegur", "ditegur", "teguran", "tegurkan", "negur"); m("bina", "dibina", "pembinaan", "membina"); m("langgar", "melanggar", "pelanggaran", "dilanggar", "pelanggarannya"); m("ngebut", "ugal", "ugalan", "ngebutt"); m("salip", "nyalip", "menyalip", "mendahului", "overtake", "menyelip"); m("ngantuk", "mengantuk", "microsleep", "fatigue", "kelelahan", "fatique"); m("sabuk", "seatbelt", "seltbelt", "safetybelt", "sitbelt")
        m("licin", "slippery", "slipery", "licinn"); m("debu", "berdebu", "dust", "debunya"); m("hujan", "ujan", "gerimis", "hujn", "rain"); m("kabut", "berkabut", "foggy"); m("siram", "disiram", "penyiraman", "siramkan", "nyiram"); m("becek", "berlumpur", "lumpur", "lumpurr")
        m("solar", "fuel", "bbm", "dexlite", "biosolar", "solarr"); m("refueling", "refuel", "refuelling", "refill", "refil"); m("quarry", "quary", "kuari", "quari", "kuary"); m("chute", "cute", "shute"); m("crusher", "krusher", "cruser", "crushr"); m("kawasan", "kawasn", "imip"); m("sapro", "saprolit", "saprolite", "saprolith"); m("limonit", "limonite", "limo", "limonet"); m("sampel", "sample", "sampling")
        m("workshop", "ws", "worshop", "workshp", "wokshop", "bengkel"); m("update", "updte", "apdet", "updt", "updatean", "upd"); m("laporan", "lapor", "report", "laporn", "melaporkan", "dilaporkan", "laporkan", "lpran", "laporannya"); m("perjam", "per-jam", "perjm")
        m("hati", "hatihati"); m("jalan", "jln", "jlan", "jaln", "jalannya"); m("running", "runing", "beroperasi", "operasi", "beroprasi", "operasional", "oprasi"); m("nyala", "menyala", "hidup", "nyalah", "menyalah", "hdup", "idup", "dinyalakan", "nyalakan")
        m("dingin", "dinginn"); m("panas", "pnas", "hot"); m("kurang", "krg", "kurng", "krang", "low", "minim"); m("tenaga", "power", "tnaga"); m("angin", "pressure", "presure", "presur", "tekanan", "pessure"); m("air", "aer", "water"); m("sementara", "smntra", "sedang", "sdg", "smntara", "sdang", "sementra")
        m("grup", "group", "grub"); m("foto", "photo", "gambar", "poto"); m("kirim", "dikirim", "kirimkan", "krim", "ngirim", "kirimin"); m("data", "datanya"); m("hp", "handphone", "ponsel", "hape"); m("internet", "wifi", "jaringan", "sinyal", "signal", "sinyl"); m("listrik", "lstrik", "pln"); m("aplikasi", "aplikasinya", "aplikasih", "sistem")
        m("buat", "bikin", "dibikin", "dibuatkan", "buatkan", "bikinkan"); m("greasing", "gemuk", "digemuk", "gemukan", "pelumasan"); m("workshop", "bengkel"); m("lepas", "copot", "nyopot")
        m("schedule", "sch", "shedule", "scedule", "schedulle", "sched", "skedul")
        m("kursi", "seat", "jok", "sandaran"); m("soket", "shocket", "socket", "connector", "conector", "konektor"); m("torque", "torqrod", "toqrud", "torqrud", "ritok"); m("shaft", "shaf", "saft", "saft"); m("tutup", "penutup", "cap"); m("suhu", "temperatur", "temperature", "temp")
        m("vessel", "vesel", "vessell", "fessel"); m("spakbor", "spakboard", "sparkboard", "spakbord", "sepakbor"); m("slip", "slipping", "sliping"); m("drag", "drak", "drek"); m("cat", "painting", "pengecatan", "dicat")
        m("accumulator", "acumulator", "akumulator"); m("booster", "boster", "buster"); m("devider", "divider", "deviders"); m("pulley", "pully", "puli"); m("gearbox", "girboks"); m("klem", "clamp", "clam"); m("abnormal", "ubnormal", "malfungsi", "malfunction", "malfungtion")
        m("kompresor", "compressor", "compresor"); m("evaporator", "evap", "evapurator"); m("kondensor", "condensor", "condenser"); m("selenoid", "solenoid", "selonoid", "selenoit"); m("tierod", "tie-rod"); m("switch", "swicth", "saklar"); m("elektrik", "electric", "electrical", "electrician", "kelistrikan")
        m("cuci", "washing", "whasing", "dicuci", "pencucian", "nyuci"); m("cant", "can't", "cannot", "cnt"); m("start", "star", "starting"); m("kiri", "lh", "kri"); m("kanan", "rh", "knan"); m("depan", "dpan"); m("belakang", "blkg", "blakang", "rear", "blkang", "blkng", "belakng")
        m("saya", "sy", "sya", "aku", "saia"); m("mau", "mw", "maw"); m("semua", "smua", "smw", "all", "semuanya"); m("orang", "org", "orng"); m("banyak", "bnyak", "byk", "bnyk"); m("bagian", "bgian"); m("bawah", "bwah", "dibawah"); m("atas", "diatas", "ats"); m("tapi", "tpi", "tp", "tetapi", "tapii"); m("juga", "jg", "jga"); m("atau", "atw", "ato"); m("lampiran", "terlampir"); m("silakan", "silahkan", "silhkan", "monggo")
    }

    private val WORDS: Map<Group, String> = mapOf(
        Group.RUSAK to "muncrat siul kedip jatuh tabrakan nabrak menabrak menyenggol blank oleng pincang loyo ngadat ngempos ngos ngebul berasap hangus gosong penyok decit ngorok gesekan bocor rembes netes patah putus pecah retak lepas hilang kendor bengkok robek kempes meletus mati rusak aus macet bunyi getar asap overheat error alarm problem lemah mogok " +
            "tekor terbakar konslet tabrak terguling amblas terbuka panas susah keras kasar berat buntu tersumbat mampet kotor karat miring anjlok slip selip abnormal limit habis tidak_bisa tidak_mau tidak_fungsi " +
            "tidak_nyala tidak_jalan tidak_kuat tidak_naik tidak_turun tidak_dingin tidak_nahan tidak_pakem tidak_masuk tidak_bunyi tidak_menahan tidak_tenaga kurang_pakem kurang_dingin kurang_tenaga kurang_angin " +
            "kurang_nahan netral_sendiri cant_start keluhan drop goresan lambat rontok meledak ngelos blong los dol selek nyendat tersendat brebet batuk ngobos kocak cacat ",
        Group.KOMPONEN to "emergency_stop akselerator bantalan master component attachment rem kampas tromol chamber retarder knalpot kopling transmisi persneling gigi gear gardan propeller drive hub seal oring bearing shaft baut selang pipa piping oli filter racor separator " +
            "injector injektor nozzle nozel pompa turbo radiator coolant kipas fan belt vbelt tensioner alternator dinamo starter aki sekring fuse relay kabel soket konektor sensor monitor indikator panel speedometer gps radio klakson " +
            "lampu rotary sein wiper kaca spion pintu jok kursi kabin ac freon blower kondensor condensor evaporator kompresor compressor ban roda per suspensi shock torque tie rod draglink setir rante shoe roller idler " +
            "sprocket undercarriage bucket kuku adaptor adapter boom arm stick swing travel silinder hidrolik valve blade ripper breaker vessel bak tailgate hoist pto tangki braket spakbor bumper fender cover guard mesin piston gasket packing " +
            "autolube nipple nipel genset generator rpm pedal gas tuas handle klem clamp pin bushing busing stabilizer ujoint joint center stopper karter carter manifold selenoid solenoid ecu modul controller tutup engsel tangga pijakan apar " +
            "lengan kepala terminal motor cleaner lock disc final line switch voltage refrigerant rubber karet devider led tilt lift box gearbox ring tabung suhu mounting tierod dryer stay shim damper king kingpin flywheel accumulator layar elektrik drain plug booster cooler intercooler cooling pulley hazard sprayer tombol reservoir crankshaft joystick blok linkage strainer axle kancingan pengait knuckle bypass intake festo flange katup dongkrak bearing2  labrang actuator aktuator evaporator thermostat dipstick chasis chassis rangka bodi body mundur stop_lamp alarm ",
        Group.KERJA to "cat ganti replace repair perbaiki stel adjust pasang instal bongkar las cek tambah kencang bersih bleeding lumasi reset modif kerja tangani tambal kanibal swap tukar remove overhaul rewiring reseal sambung " +
            "flushing crimping grinding scanning charging tuning cabut rakit troubleshooting groundtest test tes jumper jumping potong poles bubut press angkat turunkan ukur analisa reposisi pengujian tindakan ",
        Group.SELESAI to "rfu ready done selesai beres finish normal aman siap_operasi siap_pakai siap_kerja siap_jalan bisa_jalan bisa_operasi kembali_normal sudah_normal sembuh pulih ",
        Group.LANJUT to "continue lanjut pending proses menunggu masih sementara w/p wp belum_selesai belum_ready belum_rfu belum_beres belum_bisa belum_datang tunggu_part ",
        Group.BD to "bd ",
        Group.JADWAL to "schedule service greasing inspeksi midlife periodic ps pm rolling p2h pps ",
        Group.ANGKUT to "mobilisasi lowbed istirahat slippery delay idle fleet terpal nota tiket surat_jalan general muat muatan dumping ritase antri timbangan tonase ton overload kosongan perdana hauling merapat geser pindah standby parkir otw jalur front konvoi iring barging tongkang naik_timbangan keluar masuk lewat putar balik angkut angkutan bawa terakhir giliran unloading bongkar_muatan service_truck air_truck target produksi produktivitas checker sisa stok stock geseran populasi armada titip ",
        Group.TUJUAN to "rni oni hni ani hnc qmb enc kawasan eto efo chute quarry crusher pit disposal jetty stockpile stokpile rom pelabuhan smelter pabrik cw ce cp bb office kantor gudang pos portal simpang jembatan ",
        Group.MATERIAL to "ore sapro limonit ob overburden batu tanah material boulder slag tailing pasir sampel kadar moisture basah nikel ",
        Group.JALAN to "licin debu hujan kabut siram becek jalan_licin tanjakan turunan tikungan visibility pandang cuaca jalan_rusak tanggul rambu berlubang lubang banjir longsor ",
        Group.K3 to "patuhi kimper sim kpj fatigue mabuk tilang housekeeping pengaman sembarangan talk near miss overspeed ngebut coaching tegur bina langgar salip ngantuk sabuk apd helm rompi jarak_aman lawan_arah bahaya hati safety keselamatan sanksi peringatan sp disiplin #laju speed melawan rambu penumpang waspada kamera dms patroli induksi simper ",
        Group.BBM to "solar refueling isi_solar solar_truck liter ",
        Group.ORANG to "operator driver mekanik pengawas gl foreman supervisor spv helper checker dispatcher dispatch tyreman tyremen welder elektrik electrician tim team crew admin safetyman pic koordinator kru ",
        Group.SAPA to "siap oke noted sip mantap terima kasih selamat pagi siang sore malam assalamualaikum assalamu waalaikumsalam alaikum salam tabe iye iya hehe wkwk haha wkwkwk hahaha copy roger monitor termonitor semangat maaf amin aamiin alhamdulillah syukur kopi makan rokok santai gas gaskeun lanjutkan sabar gajian libur cuti absen rekan kawan teman bro sis bu ibu mas kak om bang bos komandan pak sehat telat ijin ",
        Group.MINTA to "perlu butuh tolong mohon minta bantu harap arahkan suruh kirim hubungi telpon telepon panggil ajak ingatkan pastikan usahakan jangan segera diarahkan ",
        Group.TANYA to "mana dimana kapan siapa berapa apa apakah kenapa bagaimana gimana kok kah tanya ",
        Group.RENCANA to "estimasi est besok lusa rencana plan jadwal nanti minggu target next akan ",
        Group.REKAP to "timesheet checklist setingan formasi pencapaian update total rekap populasi laporan perjam daftar list jumlah data resume summary harian mingguan bulanan ",
        Group.BUKAN to "tidak belum bukan tanpa jangan ",
        Group.KANTOR to "air_minum wa hp internet listrik aplikasi printer laptop komputer mess kamar kantin kantor email excel sheet file link password login grup foto video ht charger motor toilet wc gaji absensi "
    )

    private val GROUPS: Map<String, Set<Group>> = buildMap<String, MutableSet<Group>> {
        for ((g, words) in WORDS) for (w in words.split(' ')) if (w.isNotBlank()) getOrPut(w) { linkedSetOf() }.add(g)
    }

    /** Dua kata yang maknanya baru jelas bila digabung ("tidak bisa", "low power", "siap operasi"). */
    private val PAIRS: Map<Pair<String, String>, String> = buildMap {
        fun p(a: String, b: String, to: String) = put(a to b, to)
        p("air", "minum", "air_minum"); p("air", "galon", "air_minum"); p("surat", "jalan", "surat_jalan")
        for (w in listOf("bisa", "mau", "nyala", "jalan", "kuat", "naik", "turun", "dingin", "nahan", "menahan", "pakem", "masuk", "bunyi", "tenaga")) p("tidak", w, "tidak_$w")
        for (w in listOf("berfungsi", "fungsi", "berfungi")) p("tidak", w, "tidak_fungsi")
        for (w in listOf("pakem", "dingin", "tenaga", "angin", "nahan")) p("kurang", w, "kurang_$w")
        p("kurang", "menahan", "kurang_nahan"); p("tidak", "running", "tidak_jalan"); p("tidak", "start", "cant_start"); p("cant", "start", "cant_start"); p("cant", "running", "cant_start"); p("tidak_bisa", "start", "cant_start"); p("tidak_mau", "start", "cant_start"); p("susah", "nyala", "cant_start"); p("susah", "start", "cant_start")
        for (w in listOf("running", "pakai", "kerja", "jalan")) p("siap", w, if (w == "running") "siap_operasi" else "siap_$w")
        p("bisa", "jalan", "bisa_jalan"); p("bisa", "running", "bisa_operasi"); p("sudah", "normal", "sudah_normal"); p("normal", "kembali", "kembali_normal"); p("kembali", "normal", "kembali_normal")
        for (w in listOf("selesai", "ready", "rfu", "beres", "bisa", "datang")) p("belum", w, "belum_$w")
        p("belum", "finish", "belum_selesai"); p("belum", "normal", "belum_beres"); p("menunggu", "part", "tunggu_part"); p("w", "p", "w/p")
        p("isi", "solar", "isi_solar"); p("jalan", "licin", "jalan_licin"); p("jalan", "rusak", "jalan_rusak"); p("jarak", "aman", "jarak_aman"); p("lawan", "arah", "lawan_arah"); p("lawan", "otw", "lawan_arah"); p("melawan", "otw", "lawan_arah"); p("naik", "timbangan", "naik_timbangan"); p("bongkar", "muatan", "bongkar_muatan")
        p("drag", "link", "draglink"); p("emergency", "stop", "emergency_stop"); p("netral", "sendiri", "netral_sendiri")
        p("stop", "lampu", "stop_lamp"); p("over", "overheat", "overheat"); p("over", "speed", "overspeed"); p("over", "load", "overload"); p("over", "muat", "overload"); p("v", "belt", "vbelt"); p("ground", "test", "groundtest"); p("ground", "tes", "groundtest"); p("tail", "tailgate", "tailgate"); p("top", "up", "tambah"); p("terima", "kasih", "terima"); p("mid", "life", "midlife"); p("per", "jam", "perjam"); p("stand", "by", "standby"); p("on", "proses", "proses"); p("break", "down", "bd"); p("brek", "down", "bd"); p("rem", "down", "bd"); p("air", "separator", "separator"); p("safety", "belt", "sabuk"); p("service", "truck", "service_truck"); p("solar", "truck", "solar_truck"); p("air", "truck", "air_truck"); p("jalan", "kembali", "bisa_jalan")
    }

    /** Kata umum yang dibiarkan apa adanya (tidak "dibetulkan" ke istilah bengkel yang ejaannya mirip). */
    private val COMMON: Set<String> = (
        "shift panjang tanggal setelah tetap subuh temuan temuannya sebelah sebelum sesudah selama selalu sering kadang hampir hanya masing setiap semakin sampai sejak saat ketika waktu tadi barusan baru lama cepat pelan " +
            "besar kecil tinggi rendah pendek jauh dekat dalam luar tengah samping utara selatan timur barat lokasi tempat area daerah posisi sekitar arahan ujung sini sana situ sebentar langsung dulu duluan tersebut terkait " +
            "keadaan kondisi hasil jumlah total nomor angka nama unit kode code problem action status location note start stop shift day night finding analisa keluhan bagian macam jenis tipe model warna " +
            "makanan minum makan tidur bangun datang pulang pergi kembali mulai awal akhir habis cukup sisa penuh kosong lebih paling sangat sekali banget cuma saja aja doang lagi juga pula pun bahkan malah justru " +
            "karyawan manajemen perusahaan kontraktor pekerja kampung rumah keluarga anak istri suami orang manusia teman saudara dokter klinik obat sakit demam pusing covid vaksin " +
            "bulan tahun minggu senin selasa rabu kamis jumat jum'at sabtu ahad januari februari maret april juni juli agustus september oktober november desember lebaran puasa sahur buka tarawih natal upacara " +
            "rapat meeting briefing training pelatihan sosialisasi pengumuman peraturan aturan kebijakan prosedur dokumen formulir form tanda tangan stempel surat kontrak perpanjang kontraknya " +
            "uang harga bayar potong lembur gaji transfer rekening bank pinjam hutang belanja pasar toko warung jualan beli jual pesan pesanan " +
            "benar salah betul tepat pasti mungkin sepertinya kayaknya semoga harap berharap percaya coba dicoba ikut ikuti tunggal masukkan keluarkan simpan disimpan catat dicatat tulis ditulis baca dibaca lihat dilihat dengar didengar " +
            "punya pakai dipakai gunakan digunakan bikin buat dibuat jadi menjadi terjadi kejadian kasih dikasih beri diberikan terima diterima ambil diambil taruh ditaruh letakkan dibawa bawa membawa antar diantar jemput dijemput " +
            "berangkat berhenti berjalan berputar belok lurus maju mundur turun naik lewat lewati singgah mampir masuk keluar buka dibuka tutup ditutup kunci portal gerbang " +
            "kerjasama kerja sama tugas ditugaskan perintah laksanakan dilaksanakan siapkan disiapkan persiapan bersama sendiri masingmasing seluruh sebagian separuh " +
            "di ke ini itu ya yah nya kena terus hari batas baik bagus sedikit sedang satu dua tiga empat lima enam tujuh delapan sembilan sepuluh hitam putih merah kuning hijau biru tinggal nanjak stabil lancar aneh muncul respon parit tebing tiang tower pond settling station man hour date number master perlu butuh tools tamu lari kaki api jaga daily rutin visual persen meter tebal lapangan hadir tarik ditarik menarik kumpul ulang wita wib tgl jm no per tiap yg "
            + "berkali cekharian terpantau termonitor terdeteksi terlihat kelihatan ketahuan kedapatan tertangkap terlaporkan tercatat " +
            "komunikasi channel frekuensi radio panggilan nomor kontak whatsapp grup chat pesan status story " +
            "lampiran berikut sebagai seperti contoh misalnya yaitu adalah ialah oleh maka supaya agar biar kalau jika bila apabila meski walau walaupun padahal namun tetapi sedangkan sambil sembari " +
            "alasan sebab akibat tujuan maksud masalahnya intinya pokoknya pokok penting urgent darurat emergency " +
            "bendera cone pondok tenda payung jas sepatu baju celana kaos topi masker sarung kacamata " +
            "ember sapu galon dispenser genting atap dinding lantai meja lemari kasur bantal selimut " +
            "tangkap ikan ayam sapi kambing nasi mie telur sayur kopinya gula garam es " +
            "main bola futsal voli lomba juara menang kalah nonton film musik lagu game " +
            "dibantu terbantu saling peduli hormat sopan jujur sabar ikhlas rejeki rezeki berkah doa sholat shalat masjid gereja " +
            "terpal terpalnya tumpah tumpahan rapikan dirapikan ratakan dorong mendorong gali galian timbun timbunan urug kupas stripping blasting ledakan peledakan bor pengeboran survey patok elevasi kontur " +
            "ringan gelap terang jelas aktif nonaktif otomatis manual lengkap kurang2 komplit cadangan utama kedua ketiga keempat pertama terakhir berikutnya selanjutnya sebelumnya"
        ).split(' ').filter { it.isNotBlank() && it.none(Char::isDigit) }.toSet()

    /** Awalan/akhiran ringan: "diganti", "bannya", "sudahmi", "readymi". */
    private val SUFFIXES = listOf("nya", "mi", "ji", "ki", "pi", "ka", "ta", "kan", "lah", "ku")
    private val PREFIXES = listOf("di", "ter", "ke", "ber", "pe", "ng", "me")

    private val KNOWN: Set<String> = buildSet {
        addAll(GROUPS.keys.filter { '_' !in it })
        addAll(SLANG.keys)
        addAll(SLANG.values)
        addAll(PAIRS.keys.flatMap { listOf(it.first, it.second) })
    }

    /** Kata kosakata per panjang, untuk mencari salah ketik satu huruf dengan cepat. */
    private val BY_LENGTH: Map<Int, List<String>> = KNOWN.filter { it.length >= 5 && it.all { c -> c in 'a'..'z' } }.sorted().groupBy { it.length }

    private val cache = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>): Boolean = size > 4_000
    }

    /** Kata baku untuk satu kata huruf kecil: singkatan, imbuhan ringan, lalu salah ketik satu huruf. */
    fun canonical(word: String): String {
        synchronized(cache) { cache[word]?.let { return it } }
        val out = compute(word)
        synchronized(cache) { cache[word] = out }
        return out
    }

    private fun compute(raw: String): String {
        val word = squeeze(raw)
        lookup(word)?.let { return it }
        if (word in COMMON) return word
        if (word != raw) lookup(raw)?.let { return it }
        for (s in SUFFIXES) if (word.length > s.length + 2 && word.endsWith(s)) lookup(word.dropLast(s.length))?.let { return it }
        for (p in PREFIXES) if (word.length > p.length + 3 && word.startsWith(p)) lookup(word.drop(p.length))?.let { return it }
        if (word.length >= 5) nearest(word)?.let { return SLANG[it] ?: it }
        return word
    }

    private fun lookup(w: String): String? = SLANG[w] ?: w.takeIf { it in GROUPS || it in KNOWN }

    /** "siiiap" → "siap", "okeeee" → "oke": huruf yang diulang tiga kali atau lebih. */
    private fun squeeze(w: String): String {
        if (w.length < 3) return w
        val sb = StringBuilder(w.length)
        var i = 0
        while (i < w.length) {
            var j = i
            while (j < w.length && w[j] == w[i]) j++
            sb.append(w[i])
            if (j - i == 2) sb.append(w[i])
            i = j
        }
        return sb.toString()
    }

    private fun nearest(w: String): String? {
        for (len in listOf(w.length, w.length + 1, w.length - 1)) {
            for (cand in BY_LENGTH[len].orEmpty()) if (cand[0] == w[0] && withinOneEdit(w, cand)) return cand
        }
        return null
    }

    /** Beda satu huruf: salah, kurang, lebih, atau tertukar. */
    internal fun withinOneEdit(a: String, b: String): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > 1) return false
        var i = 0
        while (i < la && i < lb && a[i] == b[i]) i++
        return when {
            la == lb -> a.regionMatches(i + 1, b, i + 1, la - i - 1) ||
                (i + 1 < la && a[i] == b[i + 1] && a[i + 1] == b[i] && a.regionMatches(i + 2, b, i + 2, la - i - 2))
            la > lb -> a.regionMatches(i + 1, b, i, lb - i)
            else -> a.regionMatches(i, b, i + 1, la - i)
        }
    }

    fun pair(a: String, b: String): String? = PAIRS[a to b]

    fun groupsOf(token: String): Set<Group> = GROUPS[token] ?: emptySet()

    fun isKnown(token: String): Boolean = token in GROUPS || token in KNOWN || token in COMMON
}
