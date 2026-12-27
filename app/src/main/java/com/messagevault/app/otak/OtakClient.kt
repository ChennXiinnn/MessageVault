package com.messagevault.app.otak

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import com.messagevault.app.core.otak.OtakCrew
import com.messagevault.app.core.otak.OtakModel
import com.messagevault.app.core.otak.OtakPrompt
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pintu aplikasi ke otak asisten ([OtakService]), model bahasa yang dipasang terpisah ([OtakShelf]). Modelnya dimuat begitu halaman Asisten dibuka dan
 * dilepas lagi bila tidak dipakai, jadi selama mengobrol saja memorinya terpakai. Bila belum dipasang, tidak kuat, atau berhenti sendiri, asisten menjawab
 * tanpa otak.
 */
class OtakClient(private val context: Context, private val scope: CoroutineScope, private val shelf: OtakShelf) {
    sealed interface State {
        /** Belum ada otak yang terpasang lengkap. */
        data object Absent : State

        /** HP-nya tidak kuat menjalankannya. */
        data class Unfit(val why: String) : State

        /** HP-nya kuat, tetapi memorinya sedang dipakai aplikasi lain. Dicoba lagi saat halaman Asisten dibuka berikutnya. */
        data class Crowded(val why: String) : State

        /** Ada, sedang tidak dimuat. */
        data object Resting : State
        data object Waking : State

        /** Pertama kali di HP ini: petunjuknya dibaca dan kecepatannya disetel, lalu disimpan. Sesudah itu tidak perlu lagi. */
        data class Preparing(val part: Float) : State
        data class Ready(val engine: String, val millis: Long) : State
        data class Broken(val why: String) : State
    }

    /** Hasil satu tulisan. [cut] = berhenti karena batas panjang. */
    class Written(val done: Boolean, val cut: Boolean, val promptTokens: Int, val reused: Int, val readMillis: Int, val tokens: Int, val writeMillis: Int)

    private sealed interface Event {
        class Piece(val text: String) : Event
        class Done(val stats: IntArray) : Event
        data object Dead : Event
    }

    private inner class Link : ServiceConnection {
        val service = CompletableDeferred<Messenger?>()
        val loaded = CompletableDeferred<Bundle?>()

        @Volatile
        var events: Pair<Int, Channel<Event>>? = null
        val inbox = Messenger(object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: Message) {
                val listener = events?.takeIf { it.first == msg.arg1 }?.second
                when (msg.what) {
                    OtakService.LOADED -> loaded.complete(msg.data)
                    OtakService.PIECE -> msg.data.getByteArray(OtakService.TEXT)?.let { listener?.trySend(Event.Piece(it.toString(Charsets.UTF_8))) }
                    OtakService.DONE -> listener?.trySend(Event.Done(msg.data.getIntArray(OtakService.STATS) ?: IntArray(6)))
                }
            }
        })

        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service.complete(binder?.let(::Messenger))
        }

        override fun onServiceDisconnected(name: ComponentName?) = lost()
        override fun onBindingDied(name: ComponentName?) = lost()
        override fun onNullBinding(name: ComponentName?) = lost()

        /** Prosesnya mati. Selagi bekerja berarti ada yang salah; selagi menganggur biasanya HP-nya butuh memori. */
        private fun lost() {
            val working = !loaded.isCompleted || events != null
            release()
            drop(this, working && visible)
        }

        /** Yang masih menunggu jawabannya tidak dibiarkan menggantung. */
        fun release() {
            service.complete(null)
            loaded.complete(null)
            events?.second?.trySend(Event.Dead)
        }
    }

    private val turn = Mutex()
    private val waking = Mutex()
    private val serial = AtomicInteger(1)
    private val memory = context.getSharedPreferences("otak", Context.MODE_PRIVATE)
    private val version: Long by lazy { context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode }

    @Volatile
    private var link: Link? = null
    private var idle: Job? = null

    /** Otak yang sedang atau terakhir dipakai. */
    @Volatile
    private var model: OtakModel? = null

    /** Aplikasinya sedang terlihat. Yang dihentikan Android selagi ditinggalkan bukan tanda HP-nya tidak kuat. */
    @Volatile
    private var visible = true
    private val _state = MutableStateFlow<State?>(null)

    /** Null selama belum diperiksa. */
    val state: StateFlow<State?> = _state.asStateFlow()

    /** Kecepatan terakhir [m] di HP ini: token per detik saat membaca dan saat menulis. Null bila belum pernah dipakai. */
    fun pace(m: OtakModel): Pair<Int, Int>? = memory.getInt("$WRITE.${m.id}", 0).takeIf { it > 0 }?.let { memory.getInt("$READ.${m.id}", 0) to it }

    /** Versi mesin hitung yang ikut dipasang, satu per generasi prosesor. */
    private val engines: Array<String> by lazy {
        File(context.applicationInfo.nativeLibraryDir).listFiles().orEmpty().filter { it.name.startsWith("libggml-cpu-") && it.name.endsWith(".so") }.map { it.path }.sorted().toTypedArray()
    }

    /** Memeriksa apakah otaknya ada dan HP-nya kuat. Tidak memuat apa pun. */
    suspend fun check(): State = withContext(Dispatchers.IO) {
        _state.value?.takeIf { it is State.Waking || it is State.Preparing || it is State.Ready }?.let { return@withContext it }
        val before = _state.value
        val m = shelf.current()?.first
        model = m
        val s = when {
            m == null -> State.Absent
            engines.isEmpty() -> State.Unfit("Prosesor HP ini belum didukung.")
            crashes(m) >= MAX_CRASHES -> State.Broken(OFTEN)
            else -> memoryProblem(m)?.let(State::Unfit) ?: State.Resting
        }
        _state.compareAndSet(before, s)
        s
    }

    /** Otak yang dipakai berganti, bertambah, atau dihapus: yang lama dilepas, lalu diperiksa dari awal. */
    suspend fun changed(): State {
        rest()
        _state.value = null
        return check()
    }

    private fun memoryInfo() = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }

    private fun memoryProblem(m: OtakModel): String? =
        if (shelf.fits(m)) null else "Memori HP ini ${"%.0f".format(shelf.totalMemory / 1e9)} GB, tidak cukup untuk ${m.title}."

    private fun crashes(m: OtakModel): Int = if (memory.getLong("$VERSION.${m.id}", 0) == version) memory.getInt("$CRASHES.${m.id}", 0) else 0
    private fun setCrashes(m: OtakModel, n: Int) = memory.edit().putLong("$VERSION.${m.id}", version).putInt("$CRASHES.${m.id}", n).apply()

    /** Pengguna ingin mencobanya lagi sesudah [State.Broken]. */
    suspend fun retry(): Boolean {
        model?.let { setCrashes(it, 0) }
        _state.value = null
        return wake()
    }

    /**
     * Memuat modelnya bila belum, sampai siap menjawab. False bila tidak bisa dipakai. Pertama kali di HP yang lambat makan waktu beberapa menit, jadi
     * pekerjaannya tidak ikut batal bila halamannya ditutup.
     */
    suspend fun wake(): Boolean = scope.async { load() }.await()

    private suspend fun load(): Boolean = waking.withLock {
        if (link != null && _state.value is State.Ready) return@withLock true
        if (_state.value.let { it is State.Waking || it is State.Preparing }) _state.value = null // sisa pemuatan yang dibatalkan
        if (check() != State.Resting) return@withLock false
        val (m, file) = shelf.current() ?: return@withLock false
        val free = withContext(Dispatchers.IO) { memoryInfo().availMem }
        if (free < m.work) {
            // Dipaksakan pun modelnya terus dibaca ulang dari penyimpanan, dan HP-nya ikut tersendat.
            _state.value = State.Crowded("Memori HP sedang penuh: tersisa ${OtakShelf.size(free)}, perlu ${OtakShelf.size(m.work)}. Tutup aplikasi lain, lalu coba lagi.")
            return@withLock false
        }
        _state.value = State.Waking
        val l = Link()
        link = l
        var ready = false
        try {
            start(l, m, file).also { ready = it }
        } finally {
            // Gagal di tengah jalan: prosesnya tidak dibiarkan menggantung.
            if (!ready && link === l) rest()
        }
    }

    private suspend fun start(l: Link, m: OtakModel, file: File): Boolean {
        val bound = withContext(Dispatchers.Main) { runCatching { context.bindService(Intent(context, OtakService::class.java), l, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT) }.getOrDefault(false) }
        val service = if (bound) withTimeoutOrNull(BIND_MS) { l.service.await() } else null
        if (service == null) {
            fail(l, "Prosesnya tidak bisa dijalankan.")
            return false
        }
        val brain = withContext(Dispatchers.IO) { runCatching { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull() }
        val choices = withContext(Dispatchers.IO) { OtakCrew.choices(strengths()) }
        val known = crew(m).takeIf { it.isNotEmpty() } ?: choices.takeIf { it.size == 1 }
        val sent = brain != null && l.send(service, OtakService.LOAD, 0) {
            putParcelable(OtakService.BRAIN, brain)
            putStringArray(OtakService.ENGINES, engines)
            putInt(OtakService.CONTEXT, CONTEXT)
            putIntArray(OtakService.WORKERS, OtakCrew.encode(known ?: choices.take(1)))
            // Ditata ulang untuk prosesornya: jauh lebih cepat, tetapi memorinya bertambah sebesar isi modelnya yang selalu dipakai.
            putBoolean(OtakService.REPACK, memoryInfo().let { it.availMem > m.comfort && !it.lowMemory })
        }
        val answer = if (sent) withTimeoutOrNull(LOAD_MS) { l.loaded.await() } else null
        runCatching { brain?.close() }
        if (link !== l) return false // mati selagi dimuat; sudah dicatat
        if (answer?.getBoolean(OtakService.READY) != true) {
            fail(l, "Modelnya tidak bisa dimuat" + (answer?.getString(OtakService.TEXT)?.takeIf { it.isNotBlank() }?.let { ": $it." } ?: "."))
            return false
        }
        if (!prime(l, service, m, known, choices)) return false
        _state.value = State.Ready(answer.getString(OtakService.TEXT).orEmpty(), answer.getLong(OtakService.MILLIS))
        restLater()
        return true
    }

    /**
     * Petunjuk yang selalu sama dibaca sekali lalu disimpan; pemuatan berikutnya tinggal mengambilnya. Sekalian dicoba susunan inti prosesor mana yang paling
     * kencang di HP ini.
     */
    private suspend fun prime(l: Link, service: Messenger, m: OtakModel, known: List<OtakCrew>?, choices: List<OtakCrew>): Boolean {
        val file = shelf.state(m)
        val key = "${OtakPrompt.prefix.hashCode()}.$ENGINE"
        val state = withContext(Dispatchers.IO) {
            if (memory.getString("$STATE_KEY.${m.id}", null) != key) file.delete()
            runCatching { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE) }.getOrNull()
        }
        val fresh = known == null || file.length() == 0L
        val prefix = OtakPrompt.prefix.toByteArray()
        // Kira-kira banyaknya kabar yang akan datang, untuk menunjukkan kemajuannya.
        val beats = prefix.size / 4 / PART + (if (known == null) choices.size else 0) + 1
        val id = serial.getAndIncrement()
        val events = Channel<Event>(Channel.UNLIMITED)
        l.events = id to events
        if (fresh) _state.value = State.Preparing(0f)
        try {
            val sent = l.send(service, OtakService.PRIME, id) {
                putByteArray(OtakService.PROMPT, prefix)
                putParcelable(OtakService.STATE, state)
                putIntArray(OtakService.WORKERS, OtakCrew.encode(known?.take(1) ?: choices))
            }
            if (!sent) return false
            var seen = 0
            while (true) when (val e = withTimeoutOrNull(SILENCE_MS) { events.receive() }) {
                is Event.Piece -> if (fresh) _state.value = State.Preparing((++seen).toFloat().div(beats).coerceAtMost(0.98f))
                is Event.Done -> {
                    if (e.stats[0] != OtakNative.DONE) {
                        fail(l, "Petunjuknya tidak bisa dibaca.")
                        return false
                    }
                    if (e.stats[2] == 0) memory.edit().putString("$STATE_KEY.${m.id}", key).apply()
                    if (known == null) setCrew(m, listOf(choices[e.stats[4]], choices[e.stats[5]]))
                    return true
                }
                Event.Dead -> return false
                null -> {
                    fail(l, "Terlalu lama tidak menjawab.")
                    return false
                }
            }
        } finally {
            l.events = null
            runCatching { state?.close() }
        }
    }

    /** Susunan inti yang terbukti paling kencang di HP ini: untuk menulis dan untuk membaca. Kosong bila belum pernah dicoba. */
    private fun crew(m: OtakModel): List<OtakCrew> = memory.getString("$CREW.${m.id}", null)?.split('|')?.mapNotNull { s ->
        s.substringBefore(':').toIntOrNull()?.let { n -> OtakCrew(n, s.substringAfter(':', "").split(',').mapNotNull(String::toIntOrNull)) }
    }.orEmpty()

    private fun setCrew(m: OtakModel, crew: List<OtakCrew>) = memory.edit().putString("$CREW.${m.id}", crew.joinToString("|") { "${it.threads}:${it.cores.joinToString(",")}" }).apply()

    /** Memuat modelnya sampai siap, supaya jawaban pertamanya tidak menunggu lama. */
    fun warm() {
        scope.launch { if (_state.value !is State.Ready) runCatching { turn.withLock { wake() } } }
    }

    /** Menulis lanjutan [prompt]; tiap potongannya diberikan ke [onText], false = cukup. Null bila otaknya tidak bisa dipakai. */
    suspend fun write(prompt: String, limit: Int, heat: Float = HEAT, onText: suspend (String) -> Boolean): Written? = turn.withLock {
        if (!wake()) return@withLock null
        val l = link ?: return@withLock null
        val service = l.service.await() ?: return@withLock null
        idle?.cancel()
        val id = serial.getAndIncrement()
        val events = Channel<Event>(Channel.UNLIMITED)
        l.events = id to events
        var finished = false
        try {
            val sent = l.send(service, OtakService.ASK, id) {
                putByteArray(OtakService.PROMPT, prompt.toByteArray())
                putInt(OtakService.LIMIT, limit)
                putFloat(OtakService.HEAT, heat)
                putFloat(OtakService.TOP, TOP)
                putInt(OtakService.SEED, id * 7919 + (System.currentTimeMillis() % 100_000).toInt())
            }
            if (!sent) return@withLock null
            while (true) {
                when (val e = withTimeoutOrNull(SILENCE_MS) { events.receive() }) {
                    is Event.Piece -> if (!onText(e.text)) return@withLock Written(done = false, cut = false, 0, 0, 0, 0, 0)
                    is Event.Done -> {
                        finished = true
                        return@withLock result(e.stats)
                    }
                    Event.Dead -> {
                        finished = true
                        return@withLock null
                    }
                    null -> { // terlalu lama diam
                        finished = true
                        fail(l, "Terlalu lama tidak menjawab.")
                        return@withLock null
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE") null
        } finally {
            // Dibatalkan pengguna, atau kalimatnya tidak layak: yang sedang ditulis dihentikan.
            if (!finished) l.send(service, OtakService.STOP, id) {}
            l.events = null
            restLater()
        }
    }

    private fun result(s: IntArray): Written? {
        if (s[0] == OtakNative.FAILED || s[0] == OtakNative.TOO_LONG) return null
        val read = s[1] - s[2]
        model?.let { m ->
            if (read >= 40 && s[3] > 0) memory.edit().putInt("$READ.${m.id}", (read * 1000 / s[3]).coerceAtLeast(1)).apply()
            if (s[4] >= 12 && s[5] > 0) memory.edit().putInt("$WRITE.${m.id}", (s[4] * 1000 / s[5]).coerceAtLeast(1)).apply()
        }
        return Written(s[0] == OtakNative.DONE, s[0] == OtakNative.FULL, s[1], s[2], s[3], s[4], s[5])
    }

    /** Dilepas sesudah beberapa menit tidak dipakai, atau sebentar sesudah aplikasinya ditinggalkan. */
    private fun restLater(ms: Long = IDLE_MS) {
        idle?.cancel()
        idle = scope.launch {
            delay(ms)
            if (turn.tryLock()) try {
                rest()
            } finally {
                turn.unlock()
            }
        }
    }

    fun onBackground() {
        visible = false
        if (link != null) restLater(BACKGROUND_MS)
    }

    fun onForeground() {
        visible = true
        if (link != null) restLater()
    }

    /** Melepas modelnya sekarang juga; memorinya langsung kembali. */
    fun rest() {
        val l = link ?: return
        link = null
        runCatching { context.unbindService(l) }
        l.release()
        if (_state.value !is State.Broken) _state.value = State.Resting
    }

    private fun drop(l: Link, working: Boolean) {
        if (link !== l) return
        link = null
        runCatching { context.unbindService(l) }
        val m = model
        if (working && m != null) setCrashes(m, crashes(m) + 1)
        _state.value = if (working && m != null && crashes(m) >= MAX_CRASHES) State.Broken(OFTEN) else State.Resting
    }

    private fun fail(l: Link, why: String) {
        if (link === l) link = null
        runCatching { context.unbindService(l) }
        model?.let { setCrashes(it, crashes(it) + 1) }
        _state.value = State.Broken(why)
    }

    private fun Link.send(to: Messenger, what: Int, id: Int, fill: Bundle.() -> Unit): Boolean = try {
        to.send(Message.obtain(null, what, id, 0).apply {
            data = Bundle().apply(fill)
            replyTo = inbox
        })
        true
    } catch (_: RemoteException) {
        false
    }

    /** Kekuatan tiap inti prosesor menurut Android; null = tidak terbaca. */
    private fun strengths(): List<Int?> {
        fun read(name: String) = (0 until Runtime.getRuntime().availableProcessors()).map { i -> runCatching { File("/sys/devices/system/cpu/cpu$i/$name").readText().trim().toInt() }.getOrNull() }
        return read("cpu_capacity").takeIf { l -> l.none { it == null } } ?: read("cpufreq/cpuinfo_max_freq")
    }

    companion object {
        /** Panjang ingatan satu percakapan, dalam token. */
        const val CONTEXT = 4096
        private const val HEAT = 0.55f
        private const val TOP = 0.92f

        /** Versi mesinnya; ingatan awal buatan versi lain dibuat ulang. */
        private const val ENGINE = "b13710"

        /** Token yang dibaca sekali jalan, sama dengan BAGIAN di otak.cpp. */
        private const val PART = 128
        private const val OFTEN = "Dua kali berhenti sendiri di HP ini, kemungkinan memorinya tidak cukup."
        private const val MAX_CRASHES = 2
        private const val BIND_MS = 15_000L
        private const val LOAD_MS = 180_000L

        /** Di HP yang lambat satu bagian bisa makan waktu lebih dari satu menit. */
        private const val SILENCE_MS = 240_000L
        private const val IDLE_MS = 4 * 60_000L
        private const val BACKGROUND_MS = 90_000L
        private const val VERSION = "versi"
        private const val CRASHES = "berhenti"
        private const val READ = "baca"
        private const val WRITE = "tulis"
        private const val CREW = "susunan"
        private const val STATE_KEY = "awal"

        /** Proses [OtakService] memuat kelas aplikasinya juga, tetapi tidak boleh menyiapkan apa pun: ia terkurung dan tidak bisa membaca berkasnya. */
        fun isHere(): Boolean = android.app.Application.getProcessName().contains(":otak")
    }
}
