package com.messagevault.app.otak

/** Pintu ke mesin model bahasa (app/src/main/cpp/otak.cpp). Hanya dipakai di dalam proses ":otak". */
internal object OtakNative {
    /** Menerima jawaban sepotong demi sepotong dalam UTF-8; false = berhenti menulis. Potongan kosong = soalnya masih dibaca. */
    interface Sink {
        fun text(piece: ByteArray): Boolean
    }

    /**
     * [offset] = letak modelnya di dalam berkas [fd]; [engines] = letak tiap versi mesin hitung, yang paling cocok dipilih sendiri; [workers] = susunan utas
     * untuk menulis lalu untuk membaca ([OtakCrew.encode]). Hasilnya 0 bila gagal.
     */
    external fun load(fd: Int, offset: Long, engines: Array<String>, context: Int, workers: IntArray, repack: Boolean): Long

    /**
     * Membaca bagian soal yang selalu sama, atau mengambilnya dari berkas [state] bila sudah pernah dibaca (-1 = tidak disimpan). Bila [workers] berisi lebih
     * dari satu susunan, semuanya dicoba dan yang paling kencang dipakai.
     *
     * {alasan berhenti, token, 1 bila dari berkas, milidetik, susunan untuk menulis, susunan untuk membaca}
     */
    external fun prime(handle: Long, prefix: ByteArray, state: Int, workers: IntArray, sink: Sink): IntArray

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
