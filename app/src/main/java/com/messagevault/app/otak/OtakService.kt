package com.messagevault.app.otak

import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.RemoteException
import android.os.SystemClock
import java.util.concurrent.Executors

/**
 * Tempat model bahasa bawaan bekerja: proses tersendiri yang terkurung (`isolatedProcess`). Ia tidak punya izin apa pun, tidak bisa membuka internet,
 * dan tidak bisa membaca arsip pesan. Yang diterimanya hanya berkas APK ini, untuk membaca modelnya, dan soal yang dikirim aplikasi. Bila memorinya habis
 * atau mesinnya berhenti, yang mati hanya proses ini; aplikasinya tetap berjalan.
 */
class OtakService : Service() {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "otak") }

    @Volatile
    private var handle = 0L

    /** Soal yang diminta berhenti. */
    @Volatile
    private var stopped = 0
    private val receiver = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            val to = msg.replyTo
            val data = msg.data
            val id = msg.arg1
            when (msg.what) {
                LOAD -> if (to != null) worker.execute { load(data, to) }
                ASK -> if (to != null) worker.execute { ask(id, data, to) }
                STOP -> {
                    stopped = id
                    handle.let { if (it != 0L) OtakNative.stop(it) }
                }
            }
        }
    })

    override fun onBind(intent: Intent?): IBinder = receiver.binder

    /** Tidak dipakai lagi: prosesnya diakhiri supaya memorinya langsung kembali ke HP. */
    override fun onUnbind(intent: Intent?): Boolean {
        Process.killProcess(Process.myPid())
        return false
    }

    private fun load(b: Bundle, to: Messenger) {
        val start = SystemClock.elapsedRealtime()
        var why = ""
        if (handle == 0L) {
            val apk = if (Build.VERSION.SDK_INT >= 33) b.getParcelable(APK, ParcelFileDescriptor::class.java) else @Suppress("DEPRECATION") b.getParcelable(APK)
            try {
                System.loadLibrary("otak")
                handle = OtakNative.load(checkNotNull(apk) { "berkas aplikasinya tidak sampai" }.fd, b.getLong(OFFSET), b.getStringArray(ENGINES).orEmpty().toList().toTypedArray<String>(), b.getInt(CONTEXT), b.getInt(THREADS), b.getIntArray(CORES) ?: IntArray(0), b.getBoolean(REPACK))
                if (handle == 0L) why = "modelnya tidak bisa dibuka"
            } catch (e: Throwable) {
                // Pustaka yang tidak cocok melempar Error, bukan Exception.
                why = e.message ?: e.javaClass.simpleName
            } finally {
                runCatching { apk?.close() }
            }
        }
        send(to, LOADED, 0) {
            putBoolean(READY, handle != 0L)
            putString(TEXT, if (handle != 0L) OtakNative.describe(handle) else why)
            putLong(MILLIS, SystemClock.elapsedRealtime() - start)
        }
    }

    private fun ask(id: Int, b: Bundle, to: Messenger) {
        val prompt = b.getByteArray(PROMPT)
        val stats = when {
            handle == 0L || prompt == null -> intArrayOf(OtakNative.FAILED, 0, 0, 0, 0, 0)
            stopped == id -> intArrayOf(OtakNative.STOPPED, 0, 0, 0, 0, 0)
            else -> OtakNative.generate(handle, prompt, b.getInt(LIMIT), b.getFloat(HEAT), b.getFloat(TOP), b.getInt(SEED), object : OtakNative.Sink {
                override fun text(piece: ByteArray): Boolean = stopped != id && send(to, PIECE, id) { putByteArray(TEXT, piece) }
            })
        }
        send(to, DONE, id) { putIntArray(STATS, stats) }
    }

    /** False bila aplikasinya sudah tidak mendengarkan. */
    private fun send(to: Messenger, what: Int, id: Int, fill: Bundle.() -> Unit): Boolean = try {
        to.send(Message.obtain(null, what, id, 0).apply { data = Bundle().apply(fill) })
        true
    } catch (_: RemoteException) {
        false
    }

    companion object {
        const val LOAD = 1
        const val ASK = 2
        const val STOP = 3
        const val LOADED = 11
        const val PIECE = 12
        const val DONE = 13

        const val APK = "apk"
        const val OFFSET = "letak"
        const val ENGINES = "mesin"
        const val CONTEXT = "ingatan"
        const val THREADS = "utas"
        const val CORES = "inti"
        const val REPACK = "ditata"
        const val READY = "siap"
        const val MILLIS = "milidetik"
        const val TEXT = "tulisan"
        const val PROMPT = "soal"
        const val LIMIT = "batas"
        const val HEAT = "suhu"
        const val TOP = "teratas"
        const val SEED = "benih"
        const val STATS = "hitungan"
    }
}
