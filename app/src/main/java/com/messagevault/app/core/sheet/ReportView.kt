package com.messagevault.app.core.sheet

import java.time.LocalDate

/**
 * Bagian Cek laporan bila HP-nya tersambung ke Pantauan. Laporan yang barisnya sudah benar di sheet pindah sendiri ke [DONE], jadi yang tampil lebih dulu
 * hanya yang memang masih harus dikerjakan.
 */
enum class ReportView(val label: String) {
    OPEN("Belum beres"),

    /** Temuan awal, menuju workshop, atau masih running: tidak ada yang bisa diinput sampai ada kabar lagi. */
    WAITING("Menunggu"),
    DONE("Sudah beres"),
    ALL("Semua");

    companion object {
        /** [closed] = sudah disalin, dari HP atau dari alat Base Control. Dipakai hanya bila website belum tahu keadaannya. */
        fun of(standing: Standing?, closed: Boolean): ReportView = when (standing) {
            Standing.TO_DO -> OPEN
            Standing.WAITING -> WAITING
            Standing.DONE -> DONE
            null -> if (closed) DONE else OPEN
        }

        /** Tanggal terbaru di sheet, kemarinnya, atau yang lebih baru: yang lebih lama tidak ditagih, tetapi tetap bisa dibuka. */
        fun recent(date: LocalDate, newest: LocalDate?): Boolean = newest == null || !date.isBefore(newest.minusDays(1))
    }
}
