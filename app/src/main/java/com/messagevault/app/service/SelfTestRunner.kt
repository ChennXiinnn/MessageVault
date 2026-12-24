package com.messagevault.app.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.messagevault.app.R
import com.messagevault.app.core.DeletedStatus
import com.messagevault.app.core.Fingerprints
import com.messagevault.app.core.MessageType
import com.messagevault.app.core.MonitoredApps
import com.messagevault.app.core.NotificationInterpreter
import com.messagevault.app.core.bd.BdBrain
import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdVerdict
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.BdRepository
import com.messagevault.app.data.repo.MessageItem
import com.messagevault.app.data.settings.SettingsRepository
import kotlinx.coroutines.delay
import java.util.UUID

/**
 * Uji mandiri di perangkat: MessageVault mengirim notifikasi SIMULASI bergaya WhatsApp
 * (MessagingStyle) dari aplikasinya sendiri, lalu memeriksa apakah listener benar-benar
 * menangkap & menyimpannya ke database. Ini menguji jalur Android yang sesungguhnya
 * (NotificationListenerService → parser → Room) tanpa perlu orang lain mengirim pesan.
 *
 * Batasan jujur: simulasi tidak bisa meniru 100% perilaku aplikasi WhatsApp asli
 * (misalnya cara WhatsApp memperbarui notifikasi saat pesan ditarik bisa berbeda antar versi).
 */
class SelfTestRunner(
    context: Context,
    private val archive: ArchiveRepository,
    private val settings: SettingsRepository,
    private val bd: BdRepository
) {
    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)

    enum class Scenario(val title: String, val expectation: String) {
        PRIVATE_MESSAGE("Pesan pribadi", "1 pesan teks tersimpan dengan nama pengirim & waktu yang benar."),
        GROUP_MESSAGES("Grup berisi beberapa pesan", "3 pesan dari pengirim berbeda tersimpan, percakapan dikenali sebagai grup."),
        DUPLICATE("Notifikasi berulang", "Notifikasi identik dikirim 3 kali tetap tersimpan 1 kali."),
        REVOKE("Pesan ditarik pengirim", "Pesan yang sudah tersimpan berstatus \"Ditarik pengirim\" setelah notifikasi berganti tanda penghapusan."),
        HIDDEN("Notifikasi tanpa isi", "Dicatat sebagai \"isi tidak tersedia\" tanpa mengarang isi."),
        MEDIA("Pesan foto", "\"📷 Foto\" tercatat sebagai jenis Foto (file media tidak tersedia)."),
        BD_FILTER(
            "Penyaring laporan BD",
            "Di grup simulasi yang dipilih, laporan BD, RFU, dan greasing masuk ke tabnya, sedangkan info ritase dan sapaan disaring AI; grup yang tidak dipilih tidak pernah disaring."
        )
    }

    data class ScenarioResult(val scenario: Scenario, val passed: Boolean, val detail: String)

    sealed interface Readiness {
        data object Ready : Readiness
        data class NotReady(val reason: String) : Readiness
    }

    suspend fun readiness(): Readiness {
        if (!ListenerControl.isPermissionGranted(appContext)) {
            return Readiness.NotReady("Izin Notification Access belum diberikan.")
        }
        if (!settings.current().archivingEnabled) {
            return Readiness.NotReady("Pengarsipan otomatis sedang dimatikan di Pengaturan.")
        }
        if (!canPostNotifications()) {
            return Readiness.NotReady("Izinkan MessageVault menampilkan notifikasi agar notifikasi simulasi bisa dikirim.")
        }
        if (!ListenerStatus.connected.value) {
            ListenerControl.requestRebind(appContext)
            return Readiness.NotReady("Layanan pengarsipan belum tersambung. Tunggu beberapa detik lalu coba lagi.")
        }
        return Readiness.Ready
    }

    fun canPostNotifications(): Boolean {
        val permissionOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permissionOk && manager.areNotificationsEnabled()
    }

    suspend fun runAll(onScenario: (Scenario) -> Unit): List<ScenarioResult> {
        ensureChannel()
        // Huruf saja: Android 15 ke atas mengira campuran huruf dan angka sebagai kode rahasia, lalu menutupi isinya.
        val runId = UUID.randomUUID().toString().filter { it.isLetterOrDigit() }.take(5).map { 'g' + it.digitToInt(16) }.joinToString("")
        return Scenario.entries.map { scenario ->
            onScenario(scenario)
            val result = try {
                runScenario(scenario, runId)
            } catch (e: Exception) {
                ScenarioResult(scenario, false, "Error: ${e.javaClass.simpleName} ${e.message.orEmpty()}")
            }
            delay(400)
            result
        }
    }

    /** Untuk uji "layar mati": notifikasi dikirim oleh WorkManager setelah jeda. */
    suspend fun postDelayedProbe(tag: String) {
        ensureChannel()
        val title = delayedTitle(tag)
        val now = System.currentTimeMillis()
        post(tag, 9, messaging(title, null, false, listOf(Msg("Simulasi Layar Mati", "Pesan uji saat layar mati", now))))
    }

    suspend fun verifyDelayedProbe(tag: String): ScenarioResult {
        val conversationId = archive.findConversationIdByKeySource(keySource(delayedTitle(tag)))
        val messages = conversationId?.let { archive.messagesOf(it) }.orEmpty()
        val passed = messages.any { it.body == "Pesan uji saat layar mati" }
        return ScenarioResult(
            Scenario.PRIVATE_MESSAGE,
            passed,
            if (passed) "Pesan yang dikirim saat layar mati berhasil diarsipkan."
            else "Belum ditemukan. Pastikan jeda waktu sudah lewat, lalu periksa pengaturan baterai."
        )
    }

    private suspend fun runScenario(scenario: Scenario, runId: String): ScenarioResult {
        val base = System.currentTimeMillis() - 60_000L
        val tag = "$TAG_PREFIX-${scenario.name.lowercase()}-$runId"
        val id = NOTIFICATION_BASE_ID + scenario.ordinal
        try {
            return when (scenario) {
                Scenario.PRIVATE_MESSAGE -> {
                    val title = "Simulasi Budi $runId"
                    post(tag, id, messaging(title, null, false, listOf(Msg("Simulasi Budi $runId", "Halo, ini pesan uji", base))))
                    val items = awaitMessages(title, expected = 1)
                    val m = items.firstOrNull()
                    val ok = m != null && m.body == "Halo, ini pesan uji" && m.originalTimestamp == base &&
                        m.sender == "Simulasi Budi $runId" && !m.isOutgoing
                    result(scenario, ok, items, "Tersimpan: ${items.size} pesan.")
                }

                Scenario.GROUP_MESSAGES -> {
                    val title = "Simulasi Grup $runId"
                    val msgs = listOf(
                        Msg("Ani", "Selamat pagi", base),
                        Msg("Rudi", "Pagi juga", base + 1_000),
                        Msg("Sari", "Rapat jam 10", base + 2_000)
                    )
                    post(tag, id, messaging(title, title, true, msgs))
                    val items = awaitMessages(title, expected = 3)
                    val groupOk = archive.conversationIsGroup(keySource(title)) == true
                    val ok = items.size == 3 && items.map { it.sender } == listOf("Ani", "Rudi", "Sari") && groupOk
                    result(scenario, ok, items, "Tersimpan ${items.size}/3 pesan, grup: ${if (groupOk) "ya" else "tidak"}.")
                }

                Scenario.DUPLICATE -> {
                    val title = "Simulasi Dobel $runId"
                    val notification = messaging(title, null, false, listOf(Msg(title, "Pesan yang sama", base)))
                    repeat(3) {
                        post(tag, id, notification)
                        delay(500)
                    }
                    delay(1_000)
                    val items = awaitMessages(title, expected = 1)
                    result(scenario, items.size == 1, items, "Jumlah tersimpan: ${items.size} (harus 1).")
                }

                Scenario.REVOKE -> {
                    val title = "Simulasi Tarik $runId"
                    post(
                        tag, id,
                        messaging(
                            title, null, false,
                            listOf(Msg(title, "Pesan rahasia yang akan ditarik", base), Msg(title, "Pesan kedua", base + 1_000))
                        )
                    )
                    awaitMessages(title, expected = 2)
                    delay(600)
                    post(
                        tag, id,
                        messaging(
                            title, null, false,
                            listOf(Msg(title, "Pesan ini telah dihapus", base), Msg(title, "Pesan kedua", base + 1_000))
                        )
                    )
                    var items: List<MessageItem> = emptyList()
                    val ok = waitUntil {
                        items = messagesFor(title)
                        items.any { it.body == "Pesan rahasia yang akan ditarik" && it.deletedStatus == DeletedStatus.REVOKED_DETECTED }
                    }
                    result(
                        scenario, ok, items,
                        if (ok) "Isi asli tetap tersimpan dan berstatus Ditarik pengirim." else "Status penarikan belum terdeteksi."
                    )
                }

                Scenario.HIDDEN -> {
                    if (!settings.current().recordHiddenNotifications) {
                        return ScenarioResult(scenario, true, "Dilewati: pencatatan notifikasi tanpa isi dimatikan di Pengaturan.")
                    }
                    val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_stat_vault)
                        .setContentTitle("WhatsApp")
                        .setContentText("1 pesan baru")
                        .setWhen(base)
                        .setShowWhen(true)
                        .setSilent(true)
                        .build()
                    post(tag, id, notification)
                    var items: List<MessageItem> = emptyList()
                    val ok = waitUntil {
                        items = messagesFor(NotificationInterpreter.HIDDEN_CONVERSATION_TITLE)
                        items.any { it.type == MessageType.HIDDEN && it.originalTimestamp == base && !it.contentAvailable }
                    }
                    result(scenario, ok, items, if (ok) "Dicatat tanpa isi, dengan label isi tidak tersedia." else "Tidak tercatat.")
                }

                Scenario.BD_FILTER -> runBdScenario(scenario, tag, id, runId, base)

                Scenario.MEDIA -> {
                    val title = "Simulasi Foto $runId"
                    post(tag, id, messaging(title, null, false, listOf(Msg(title, "📷 Foto", base))))
                    val items = awaitMessages(title, expected = 1)
                    val ok = items.singleOrNull()?.type == MessageType.IMAGE
                    result(scenario, ok, items, "Jenis tercatat: ${items.firstOrNull()?.type?.label ?: "-"}.")
                }
            }
        } finally {
            manager.cancel(tag, id)
        }
    }

    /**
     * Grup simulasi dipilih sementara untuk Penyaring BD, lalu dilepas lagi di akhir uji sehingga laporan
     * simulasi tidak tertinggal di Kotak Laporan BD. Grup simulasi kedua tidak pernah dipilih.
     */
    private suspend fun runBdScenario(scenario: Scenario, tag: String, id: Int, runId: String, base: Long): ScenarioResult {
        val title = "Simulasi Grup BD $runId"
        val other = "Simulasi Grup Lain $runId"
        val otherTag = "$tag-lain"
        var conversationId: Long? = null
        try {
            post(tag, id, messaging(title, title, true, listOf(Msg("Tono", "Selamat pagi semua", base))))
            awaitMessages(title, expected = 1)
            conversationId = archive.findConversationIdByKeySource(keySource(title))
                ?: return ScenarioResult(scenario, false, "Grup simulasi tidak tertangkap.")
            bd.setGroupSelected(conversationId, true)
            post(
                tag, id,
                messaging(
                    title, title, true,
                    listOf(
                        Msg("Tono", "Selamat pagi semua", base),
                        Msg("Tono", "DT 901 BD rem blong jam 08.15", base + 1_000),
                        Msg("Dedi", "siap pak", base + 2_000),
                        Msg("Dedi", "DT 901 ready jam 10.40, ganti relay retarder", base + 3_000),
                        Msg("Rudi", "DT 911 perdana RNI", base + 3_200),
                        Msg("Rudi", "EX 960 greasing selesai 11.10", base + 3_400)
                    )
                )
            )
            post(otherTag, id + 50, messaging(other, other, true, listOf(Msg("Rudi", "EX 950 BD hose bocor jam 09.30", base + 4_000))))
            awaitMessages(title, expected = 6)
            awaitMessages(other, expected = 1)
            var reports = emptyList<com.messagevault.app.data.repo.BdItem>()
            val ok = waitUntil {
                reports = bd.loadBox().filter { it.conversationId == conversationId }
                reports.count { it.verdict == BdVerdict.LAPORAN } >= 3
            }
            val otherId = archive.findConversationIdByKeySource(keySource(other))
            val leaked = bd.loadBox().any { it.conversationId == otherId } || (otherId != null && bd.isGroupSelected(otherId))
            val tabs = reports.filter { it.verdict == BdVerdict.LAPORAN }.flatMap { it.categories }.toSet()
            val chat = setOf("siap pak", "Selamat pagi semua", "DT 911 perdana RNI")
            val passed = ok && !leaked && BdBrain.available && tabs == setOf(BdCategory.BD, BdCategory.RFU, BdCategory.GREASING) &&
                reports.none { it.text in chat }
            return ScenarioResult(
                scenario, passed,
                when {
                    leaked -> "GAGAL: pesan dari grup yang tidak dipilih masuk Kotak."
                    !BdBrain.available -> "GAGAL: model AI tidak terbaca di HP ini; penyaring memakai aturan saja."
                    passed -> "3 laporan masuk tab BD, RFU, dan Greasing; info ritase dan sapaan disaring; grup lain tidak disaring."
                    else -> "Laporan di Kotak: ${reports.size} (tab: ${tabs.joinToString { it.label }})."
                }
            )
        } finally {
            manager.cancel(otherTag, id + 50)
            conversationId?.let {
                try {
                    bd.setGroupSelected(it, false)
                } catch (_: Exception) {
                }
            }
        }
    }

    suspend fun clearSimulationData(): Int = archive.deleteSimulationData()

    // ------------------------------------------------------------------

    private data class Msg(val sender: String?, val text: String, val timestamp: Long)

    private fun messaging(contentTitle: String, conversationTitle: String?, isGroup: Boolean, messages: List<Msg>): Notification {
        val me = Person.Builder().setName("Anda").setKey("mv-self").build()
        val style = NotificationCompat.MessagingStyle(me)
        if (isGroup) {
            style.setConversationTitle(conversationTitle)
            style.setGroupConversation(true)
        }
        for (m in messages) {
            val person = m.sender?.let { Person.Builder().setName(it).setKey("mv-sim:$it").build() }
            style.addMessage(NotificationCompat.MessagingStyle.Message(m.text, m.timestamp, person))
        }
        return NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vault)
            .setContentTitle(contentTitle)
            .setContentText(messages.last().text)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setWhen(messages.last().timestamp)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun post(tag: String, id: Int, notification: Notification) {
        if (!canPostNotifications()) throw IllegalStateException("Izin menampilkan notifikasi belum diberikan.")
        manager.notify(tag, id, notification)
    }

    private fun ensureChannel() {
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Uji mandiri MessageVault")
                .setDescription("Notifikasi simulasi untuk menguji layanan pengarsipan")
                .build()
        )
    }

    private fun keySource(title: String) = Fingerprints.notificationConversation(MonitoredApps.SIMULATION, null, title)

    private fun delayedTitle(tag: String) = "Simulasi Layar Mati ${tag.takeLast(5)}"

    private suspend fun messagesFor(title: String): List<MessageItem> {
        val conversationId = archive.findConversationIdByKeySource(keySource(title)) ?: return emptyList()
        return archive.messagesOf(conversationId)
    }

    private suspend fun awaitMessages(title: String, expected: Int): List<MessageItem> {
        var items: List<MessageItem> = emptyList()
        waitUntil {
            items = messagesFor(title)
            items.size >= expected
        }
        return items
    }

    private suspend fun waitUntil(timeoutMs: Long = 8_000, check: suspend () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (check()) return true
            delay(250)
        }
        return check()
    }

    private fun result(scenario: Scenario, passed: Boolean, items: List<MessageItem>, detail: String) =
        ScenarioResult(
            scenario, passed,
            when {
                passed || items.isNotEmpty() -> detail
                Build.VERSION.SDK_INT >= 35 -> "Tidak ada pesan yang tertangkap. $detail Bila Tes baca di halaman Pembaca menulis isinya disembunyikan Android, buka dulu setelan itu."
                else -> "Tidak ada pesan yang tertangkap. $detail"
            }
        )

    companion object {
        const val TAG_PREFIX = "mv-selftest"
        const val CHANNEL_ID = "mv_selftest"
        private const val NOTIFICATION_BASE_ID = 7100
    }
}
