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
 * Tempat otak asisten bekerja: proses tersendiri yang terkurung (`isolatedProcess`). Ia tidak punya izin apa pun, tidak bisa membuka internet, dan tidak
 * bisa membaca arsip pesan. Yang diterimanya hanya berkas otaknya, tempat menyimpan ingatan awalnya, dan soal yang dikirim aplikasi. Bila memorinya
 * habis atau mesinnya berhenti, yang mati hanya proses ini; aplikasinya tetap berjalan.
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
                PRIME -> if (to != null) worker.execute { prime(id, data, to) }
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
            val brain = b.descriptor(BRAIN)
            try {
                System.loadLibrary("otak")
                handle = OtakNative.load(
                    checkNotNull(brain) { "berkas otaknya tidak sampai" }.fd, 0, b.getStringArray(ENGINES).orEmpty().toList().toTypedArray<String>(), b.getInt(CONTEXT), b.getIntArray(WORKERS) ?: IntArray(0),
                    b.getBoolean(REPACK)
                )
                if (handle == 0L) why = "modelnya tidak bisa dibuka"
            } catch (e: Throwable) {
                // Pustaka yang tidak cocok melempar Error, bukan Exception.
                why = e.message ?: e.javaClass.simpleName
            } finally {
                runCatching { brain?.close() }
            }
        }
        send(to, LOADED, 0) {
            putBoolean(READY, handle != 0L)
            putString(TEXT, if (handle != 0L) OtakNative.describe(handle) else why)
            putLong(MILLIS, SystemClock.elapsedRealtime() - start)
        }
    }

    private fun Bundle.descriptor(key: String): ParcelFileDescriptor? =
        if (Build.VERSION.SDK_INT >= 33) getParcelable(key, ParcelFileDescriptor::class.java) else @Suppress("DEPRECATION") getParcelable(key)

    /** Membaca petunjuk yang selalu sama, atau mengambilnya dari berkas ingatannya. */
    private fun prime(id: Int, b: Bundle, to: Messenger) {
        val prompt = b.getByteArray(PROMPT)
        val state = b.descriptor(STATE)
        val stats = try {
            if (handle == 0L || prompt == null) intArrayOf(OtakNative.FAILED, 0, 0, 0, 0, 0)
            else OtakNative.prime(handle, prompt, state?.fd ?: -1, b.getIntArray(WORKERS) ?: IntArray(0), object : OtakNative.Sink {
                override fun text(piece: ByteArray): Boolean = stopped != id && send(to, PIECE, id) { putByteArray(TEXT, piece) }
            })
        } finally {
            runCatching { state?.close() }
        }
        send(to, DONE, id) { putIntArray(STATS, stats) }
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
        const val PRIME = 4
        const val LOADED = 11
        const val PIECE = 12
        const val DONE = 13

        const val BRAIN = "otak"
        const val STATE = "awal"
        const val ENGINES = "mesin"
        const val CONTEXT = "ingatan"
        const val WORKERS = "susunan"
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
