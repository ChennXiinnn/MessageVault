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
import com.messagevault.app.core.otak.OtakFile
import com.messagevault.app.core.otak.OtakPrompt
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
 * Pintu aplikasi ke model bahasa bawaan ([OtakService]). Modelnya dimuat begitu halaman Asisten dibuka dan dilepas lagi bila tidak dipakai, jadi selama
 * mengobrol saja memorinya terpakai. Bila tidak ada, tidak kuat, atau berhenti sendiri, asisten menjawab seperti sebelumnya.
 */
class OtakClient(private val context: Context, private val scope: CoroutineScope) {
    sealed interface State {
        /** Versi aplikasi ini tidak membawa model bahasa. */
        data object Absent : State

        /** HP-nya tidak kuat menjalankannya. */
        data class Unfit(val why: String) : State

        /** Ada, sedang tidak dimuat. */
        data object Resting : State
        data object Waking : State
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
            service.complete(null)
            loaded.complete(null)
            events?.second?.trySend(Event.Dead)
            drop(this, working)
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
    private val _state = MutableStateFlow<State?>(null)

    /** Null selama belum diperiksa. */
    val state: StateFlow<State?> = _state.asStateFlow()

    /** Kecepatan terakhir di HP ini: token per detik saat membaca dan saat menulis. Null bila belum pernah dipakai. */
    val pace: Pair<Int, Int>? get() = memory.getInt(WRITE, 0).takeIf { it > 0 }?.let { memory.getInt(READ, 0) to it }

    private val apk = File(context.applicationInfo.sourceDir)
    private val place: OtakFile.Place? by lazy { OtakFile.find(apk) }

    /** Versi mesin hitung yang ikut dipasang, satu per generasi prosesor. */
    private val engines: Array<String> by lazy {
        File(context.applicationInfo.nativeLibraryDir).listFiles().orEmpty().filter { it.name.startsWith("libggml-cpu-") && it.name.endsWith(".so") }.map { it.path }.sorted().toTypedArray()
    }

    /** Memeriksa apakah modelnya ada dan HP-nya kuat. Tidak memuat apa pun. */
    suspend fun check(): State = withContext(Dispatchers.IO) {
        _state.value?.takeIf { it !is State.Broken || crashes() >= MAX_CRASHES }?.let { return@withContext it }
        val s = when {
            place == null -> State.Absent
            engines.isEmpty() -> State.Unfit("Prosesor HP ini belum didukung.")
            crashes() >= MAX_CRASHES -> State.Broken("Dua kali berhenti sendiri di HP ini, kemungkinan memorinya tidak cukup.")
            else -> memoryProblem()?.let(State::Unfit) ?: State.Resting
        }
        _state.compareAndSet(_state.value, s)
        s
    }

    private fun memoryInfo() = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }

    private fun memoryProblem(): String? {
        val total = memoryInfo().totalMem
        if (context.getSystemService(ActivityManager::class.java).isLowRamDevice || total < MIN_MEMORY) return "Memori HP ini ${"%.0f".format(total / 1e9)} GB; perlu sedikitnya 6 GB."
        return null
    }

    private fun crashes(): Int = if (memory.getLong(VERSION, 0) == version) memory.getInt(CRASHES, 0) else 0
    private fun setCrashes(n: Int) = memory.edit().putLong(VERSION, version).putInt(CRASHES, n).apply()

    /** Pengguna ingin mencobanya lagi sesudah [State.Broken]. */
    suspend fun retry(): Boolean {
        setCrashes(0)
        _state.value = null
        return wake()
    }

    /** Memuat modelnya bila belum. False bila tidak bisa dipakai. */
    suspend fun wake(): Boolean = waking.withLock {
        if (link != null && _state.value is State.Ready) return@withLock true
        if (check() != State.Resting) return@withLock false
        val at = place ?: return@withLock false
        _state.value = State.Waking
        val l = Link()
        link = l
        val bound = withContext(Dispatchers.Main) { runCatching { context.bindService(Intent(context, OtakService::class.java), l, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT) }.getOrDefault(false) }
        val service = if (bound) withTimeoutOrNull(BIND_MS) { l.service.await() } else null
        if (service == null) {
            fail(l, "Prosesnya tidak bisa dijalankan.")
            return@withLock false
        }
        val file = withContext(Dispatchers.IO) { runCatching { ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull() }
        val cores = withContext(Dispatchers.IO) { fastCores() }
        val sent = file != null && l.send(service, OtakService.LOAD, 0) {
            putParcelable(OtakService.APK, file)
            putLong(OtakService.OFFSET, at.offset)
            putStringArray(OtakService.ENGINES, engines)
            putInt(OtakService.CONTEXT, CONTEXT)
            putInt(OtakService.THREADS, threads(cores))
            putIntArray(OtakService.CORES, cores)
            // Ditata ulang untuk prosesornya: membaca soal beberapa kali lebih cepat, tetapi memorinya bertambah sekitar 1 GB.
            putBoolean(OtakService.REPACK, memoryInfo().let { it.availMem > SPARE_MEMORY && !it.lowMemory })
        }
        val answer = if (sent) withTimeoutOrNull(LOAD_MS) { l.loaded.await() } else null
        runCatching { file?.close() }
        if (link !== l) return@withLock false // mati selagi dimuat; sudah dicatat
        if (answer?.getBoolean(OtakService.READY) != true) {
            fail(l, "Modelnya tidak bisa dimuat" + (answer?.getString(OtakService.TEXT)?.takeIf { it.isNotBlank() }?.let { ": $it." } ?: "."))
            return@withLock false
        }
        _state.value = State.Ready(answer.getString(OtakService.TEXT).orEmpty(), answer.getLong(OtakService.MILLIS))
        restLater()
        true
    }

    /** Memuat modelnya dan membaca bagian soal yang selalu sama, supaya jawaban pertamanya tidak menunggu lama. */
    fun warm() {
        scope.launch { if (_state.value !is State.Ready && wake()) runCatching { write(OtakPrompt.prefix, 0) { true } } }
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
        if (read >= 60 && s[3] > 0) memory.edit().putInt(READ, read * 1000 / s[3]).apply()
        if (s[4] >= 12 && s[5] > 0) memory.edit().putInt(WRITE, s[4] * 1000 / s[5]).apply()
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
        if (link != null) restLater(BACKGROUND_MS)
    }

    fun onForeground() {
        if (link != null) restLater()
    }

    /** Melepas modelnya sekarang juga; memorinya langsung kembali. */
    fun rest() {
        val l = link ?: return
        link = null
        runCatching { context.unbindService(l) }
        if (_state.value !is State.Broken) _state.value = State.Resting
    }

    private fun drop(l: Link, working: Boolean) {
        if (link !== l) return
        link = null
        runCatching { context.unbindService(l) }
        if (working) setCrashes(crashes() + 1)
        _state.value = if (working && crashes() >= MAX_CRASHES) State.Broken("Dua kali berhenti sendiri di HP ini, kemungkinan memorinya tidak cukup.") else State.Resting
    }

    private fun fail(l: Link, why: String) {
        if (link === l) link = null
        runCatching { context.unbindService(l) }
        setCrashes(crashes() + 1)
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

    /** Inti prosesor yang kencang. Inti yang hemat daya membuat yang lain menunggu, jadi tidak dipakai. Kosong = biarkan Android memilih. */
    private fun fastCores(): IntArray {
        val speeds = (0 until Runtime.getRuntime().availableProcessors()).associateWith { i ->
            runCatching { File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull() ?: 0L
        }
        val top = speeds.values.maxOrNull() ?: 0L
        if (top == 0L || speeds.values.any { it == 0L }) return IntArray(0)
        return speeds.filter { it.value >= top * 0.7 }.keys.sorted().toIntArray().takeIf { it.size >= 2 } ?: IntArray(0)
    }

    private fun threads(cores: IntArray): Int = (if (cores.isNotEmpty()) cores.size else Runtime.getRuntime().availableProcessors() - 1).coerceIn(2, 5)

    companion object {
        /** Panjang ingatan satu percakapan, dalam token. */
        const val CONTEXT = 3072
        private const val HEAT = 0.55f
        private const val TOP = 0.92f
        private const val MIN_MEMORY = 5_200_000_000L
        private const val SPARE_MEMORY = 2_200_000_000L
        private const val MAX_CRASHES = 2
        private const val BIND_MS = 15_000L
        private const val LOAD_MS = 90_000L
        private const val SILENCE_MS = 90_000L
        private const val IDLE_MS = 4 * 60_000L
        private const val BACKGROUND_MS = 45_000L
        private const val VERSION = "versi"
        private const val CRASHES = "berhenti"
        private const val READ = "baca"
        private const val WRITE = "tulis"

        /** Proses [OtakService] memuat kelas aplikasinya juga, tetapi tidak boleh menyiapkan apa pun: ia terkurung dan tidak bisa membaca berkasnya. */
        fun isHere(): Boolean = android.app.Application.getProcessName().contains(":otak")
    }
}
