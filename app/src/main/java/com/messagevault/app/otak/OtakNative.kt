package com.messagevault.app.otak

/** Pintu ke mesin model bahasa (app/src/main/cpp/otak.cpp). Hanya dipakai di dalam proses ":otak". */
internal object OtakNative {
    /** Menerima jawaban sepotong demi sepotong dalam UTF-8; false = berhenti menulis. Potongan kosong = soalnya masih dibaca. */
    interface Sink {
        fun text(piece: ByteArray): Boolean
    }

    /**
     * [offset] = letak modelnya di dalam berkas [fd]; [engines] = letak tiap versi mesin hitung, yang paling cocok dipilih sendiri; [cores] = inti prosesor
     * yang dipakai. Hasilnya 0 bila gagal.
     */
    external fun load(fd: Int, offset: Long, engines: Array<String>, context: Int, threads: Int, cores: IntArray, repack: Boolean): Long

    /** {alasan berhenti, token soal, token yang dipakai lagi, milidetik membaca, token jawaban, milidetik menulis} */
    external fun generate(handle: Long, prompt: ByteArray, limit: Int, temperature: Float, topP: Float, seed: Int, sink: Sink): IntArray
    external fun stop(handle: Long)
    external fun free(handle: Long)
    external fun describe(handle: Long): String

    const val DONE = 0
    const val FULL = 1
    const val STOPPED = 2
    const val FAILED = -1
    const val TOO_LONG = -2
}
