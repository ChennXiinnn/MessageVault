package com.messagevault.app.core.bd

import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime

/** Jadwal pengingat Kotak Laporan BD: 06.30 dan 18.30 (30 menit sebelum pergantian shift), waktu HP. */
object BdSchedule {
    val REMINDER_TIMES: List<LocalTime> = listOf(LocalTime.of(6, 30), LocalTime.of(18, 30))

    /** Waktu pengingat berikutnya yang lebih dari 1 menit setelah [now]. */
    fun nextReminder(now: ZonedDateTime): ZonedDateTime {
        val earliest = now.plusMinutes(1)
        val candidates = (0L..1L).flatMap { day ->
            REMINDER_TIMES.map { t -> now.toLocalDate().plusDays(day).atTime(t).atZone(now.zone) }
        }
        return candidates.filter { it.isAfter(earliest) }.minByOrNull { it.toInstant() } ?: candidates.last().plusDays(1)
    }

    fun delayUntilNext(now: ZonedDateTime): Duration = Duration.between(now, nextReminder(now))

    /**
     * Teks pengingat: hanya jumlah, tanpa isi pesan, nama, atau unit. Null bila tidak ada yang perlu diingatkan. [notEntered] dan [toClose] dari
     * mencocokkan dengan sheet; null = belum tersambung, jadi yang disebut unit yang belum RFU menurut laporan grup ([openUnits]).
     */
    fun message(pending: Int, check: Int, openUnits: Int, notEntered: Int? = null, toClose: Int = 0): String? {
        val parts = buildList {
            if (pending > 0) add("$pending laporan belum disalin")
            if (check > 0) add("$check perlu cek")
            if (notEntered == null) {
                if (openUnits > 0) add("$openUnits unit BD belum ada RFU")
            } else {
                if (notEntered > 0) add("$notEntered unit belum diinput")
                if (toClose > 0) add("$toClose tinggal di-RFU-kan")
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }
}
