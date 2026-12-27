package com.messagevault.app.data.repo

import com.messagevault.app.core.otak.OtakAsk
import com.messagevault.app.core.otak.OtakChoice
import com.messagevault.app.core.otak.OtakGuard
import com.messagevault.app.core.otak.OtakPrompt
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.otak.OtakClient
import kotlinx.coroutines.flow.first

/** Menulis jawaban dengan otak asisten. Tiap kalimat diperiksa [OtakGuard] sebelum terlihat; yang tidak layak tidak pernah ditampilkan. */
class OtakWriter(val client: OtakClient, private val settings: SettingsRepository) {
    /** Ada, kuat, dan tidak dimatikan pengguna. Tidak memuat apa pun. */
    suspend fun available(): Boolean = settings.settings.first().otakEnabled && when (client.check()) {
        is OtakClient.State.Resting, is OtakClient.State.Waking, is OtakClient.State.Preparing, is OtakClient.State.Ready -> true
        else -> false
    }

    /** Dipanggil begitu halaman Asisten dibuka, supaya jawaban pertamanya tidak menunggu modelnya dimuat. */
    suspend fun prepare() {
        if (available()) client.warm()
    }

    /**
     * Null bila tidak ada tulisan yang layak; jawaban yang lama yang dipakai. [onText] menerima tulisan yang sudah diperiksa setiap kali bertambah satu
     * kalimat, [stop] ditanyakan di antara potongannya.
     */
    suspend fun write(ask: OtakAsk, stop: () -> Boolean, onText: (String) -> Unit): String? {
        // Percobaan kedua lebih berhati-hati; kalimat pertama yang meleset biasanya kebetulan saja.
        for (heat in listOf(OtakChoice.heat(ask), 0.15f)) {
            val guard = OtakGuard(ask)
            var stopped = false
            val written = client.write(OtakPrompt.build(ask), OtakChoice.limit(ask), heat) { piece ->
                val before = guard.shown.length
                val fine = guard.add(piece)
                guard.shown.let { if (it.length != before) onText(it) }
                stopped = stop()
                fine && !stopped
            } ?: return null
            // Dihentikan pengguna: kalimat yang sudah utuh tetap dipakai.
            val text = if (stopped) guard.shown.takeIf { it.isNotBlank() } else guard.finish(written.cut)
            if (text != null || stopped) return text
            onText("")
        }
        return null
    }
}
