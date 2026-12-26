package com.messagevault.app.data.sheet

import com.messagevault.app.core.bd.BdKnowledge
import com.messagevault.app.core.bd.BdStatus
import com.messagevault.app.core.sheet.SheetLogRow
import com.messagevault.app.core.sheet.SheetProof
import com.messagevault.app.data.repo.BdItem
import com.messagevault.app.data.repo.BdRepository
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Belajar menyaring dari sheet: pesan yang masih ditanyakan atau dianggap obrolan, tetapi barisnya sudah ditulis Base Control di sheet, dijadikan
 * laporan dan diingat sebagai contoh. Jawaban pengguna sendiri selalu menang dan tidak pernah diubah di sini.
 */
class SheetTeacher(private val bd: BdRepository, private val now: () -> Long = System::currentTimeMillis) {
    /** Mengembalikan jumlah pesan yang ternyata laporan. */
    suspend fun learn(rows: List<SheetLogRow>, knowledge: BdKnowledge?): Int {
        val zone = ZoneId.systemDefault()
        // Pesan yang disaring disimpan tiga hari; baris yang lebih lama tidak ada pesannya lagi.
        val days = (0L..DAYS).map { DAY.format(Instant.ofEpochMilli(now()).atZone(zone).minusHours(7).minusDays(it)) }.toSet()
        val recent = rows.filter { it.date in days }
        if (recent.isEmpty()) return 0
        val messages = (bd.loadBox(now()).filter { it.needsCheck && !it.revokedUnconfirmed } + bd.loadFiltered(now())).filter { it.userVerdict == null && !it.decryptFailed && !it.isMedia }.distinctBy { it.id }
        val found = SheetProof.find(recent, messages.map(::message), knowledge?.synonyms.orEmpty(), zone)
        var learned = 0
        for (m in found) {
            if (m.unit != null) bd.chooseUnit(m.message.id, m.unit) ?: continue
            else bd.answer(m.message.id, report = true, kind = m.kind)
            learned++
        }
        return learned
    }

    private fun message(i: BdItem) = SheetProof.Message(
        i.id, i.text, i.sentAt, i.effectiveUnits.map { it.code }, if (i.unitOpen) i.unitOptions else emptyList(), i.status.takeIf { it != BdStatus.RUNNING } ?: BdStatus.BELUM_TERTULIS, asked = i.needsCheck
    )

    private companion object {
        const val DAYS = 3L
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    }
}
