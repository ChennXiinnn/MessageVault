package com.messagevault.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.ExistingWorkPolicy
import coil3.ImageLoader
import coil3.video.VideoFrameDecoder
import com.messagevault.app.data.db.AppDatabase
import com.messagevault.app.data.net.BaseControlClient
import com.messagevault.app.data.repo.ActivityRepository
import com.messagevault.app.data.repo.ArchiveRepository
import com.messagevault.app.data.repo.AssistantChat
import com.messagevault.app.data.repo.AssistantRepository
import com.messagevault.app.data.repo.AvatarStore
import com.messagevault.app.data.repo.BdRepository
import com.messagevault.app.data.repo.BackupRepository
import com.messagevault.app.data.repo.ChatImportManager
import com.messagevault.app.data.repo.KnowledgeStore
import com.messagevault.app.data.repo.MediaRepository
import com.messagevault.app.data.repo.OtakWriter
import com.messagevault.app.data.repo.ReportIntake
import com.messagevault.app.data.repo.SettingsTableMirror
import com.messagevault.app.data.repo.SkillSharing
import com.messagevault.app.data.repo.SkillStore
import com.messagevault.app.data.repo.StatusRepository
import com.messagevault.app.data.repo.UnitBookStore
import com.messagevault.app.data.send.ReportSender
import com.messagevault.app.data.send.SendStore
import com.messagevault.app.data.settings.DiagnosticsRepository
import com.messagevault.app.data.settings.PortableSettings
import com.messagevault.app.data.settings.SettingsRepository
import com.messagevault.app.data.sheet.ChatFinder
import com.messagevault.app.data.sheet.SheetBook
import com.messagevault.app.data.sheet.SheetChecker
import com.messagevault.app.data.sheet.SheetTeacher
import com.messagevault.app.otak.OtakClient
import com.messagevault.app.otak.OtakJobs
import com.messagevault.app.otak.OtakShelf
import com.messagevault.app.security.AppLockManager
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.service.CaptureProcessor
import com.messagevault.app.service.ChatOpener
import com.messagevault.app.service.NotificationSnapshotFactory
import com.messagevault.app.service.ReaderMonitor
import com.messagevault.app.service.ReadingProbe
import com.messagevault.app.service.ReplyRegistry
import com.messagevault.app.service.ReportAlerts
import com.messagevault.app.service.SelfTestRunner
import com.messagevault.app.service.SendNotice
import com.messagevault.app.service.SheetNotice
import com.messagevault.app.service.StatusReaderState
import com.messagevault.app.service.WorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MessageVaultApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Proses model bahasa terkurung dan hanya menjalankan OtakService: tidak ada yang perlu disiapkan di sana.
        if (OtakClient.isHere()) return
        container = AppContainer(this)
        container.appLock.attachToProcessLifecycle()
        ReportAlerts.clearWhenOpened(this)
        // Laporan yang belum sampai di alat Base Control dikirim lagi; tidak berbuat apa-apa selama belum disambungkan pengguna.
        container.sender.start()
        ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                container.sender.onOpened()
                container.sheet.onOpened()
                container.otak.onForeground()
            } else if (event == Lifecycle.Event.ON_STOP) container.otak.onBackground()
        })
        WorkScheduler.schedulePeriodic(this)
        WorkScheduler.scheduleLearning(this)
        // Ringkasan menjelang ganti shift; tidak berbuat apa-apa selama belum tersambung ke website.
        WorkScheduler.scheduleShiftCheck(this, ExistingWorkPolicy.KEEP)
        // Yang baru dibetulkan pengguna dipelajari saat itu juga, tidak menunggu malam.
        container.appScope.launch { container.assistant.learnFromCorrections() }
        // Layanan pembaca kadang tidak diikat ulang sesudah pembaruan atau penghematan baterai; diperiksa tiap proses dimulai.
        container.appScope.launch { container.reader.refresh() }
        // Pengingat Kotak Laporan BD (hanya bila diaktifkan pengguna); dijadwalkan ulang setelah pembaruan aplikasi.
        container.appScope.launch {
            try {
                if (container.settings.current().bdRemindersEnabled) WorkScheduler.scheduleBdReminder(this@MessageVaultApp, ExistingWorkPolicy.KEEP)
            } catch (_: Exception) {
            }
        }
        // Siapkan kunci enkripsi lebih awal (di latar belakang) agar status kunci cepat diketahui.
        container.appScope.launch {
            try {
                container.crypto.ensureReady()
                container.knowledge.prepare(advice = false)
                // Aplikasi yang dibagikan orang lain membawa yang sudah diajarkan di sana: dipakai sekali, digabung dengan milik HP ini.
                runCatching { container.sharing.receive() }
                container.sharing.clean()
                // AI Penyaring BD yang baru menilai ulang laporan terakhir yang belum diputuskan (sekali per pembaruan).
                container.bd.upgradeEngine()
                // Grup yang dipilih lewat nama atau Ekspor chat disambungkan dengan notifikasinya, bila sudah pernah masuk.
                container.bd.linkChosenGroups()
                // Posisi dan HM unit dari arsip pesan: 30 hari terakhir saat pertama kali, lalu yang belum sempat tercatat saja.
                container.bd.fillUnitBook()
                // Sekali sesudah pembaruan ke 2.0: pesan lama yang ternyata disembunyikan Android ditandai ulang.
                if (!container.settings.current().hiddenRepairDone) {
                    container.assistant.markOldHidden(NotificationSnapshotFactory.systemHiddenText, System.currentTimeMillis() - 14 * 24 * 3_600_000L)
                    container.settings.setHiddenRepairDone()
                }
            } catch (_: Exception) {
                // Status kegagalan ditampilkan oleh UI lewat CryptoManager.status.
            }
        }
        // Cerminkan pengaturan portabel ke tabel database app_settings (ikut diekspor ke backup).
        container.appScope.launch {
            container.settings.settings
                .map { PortableSettings.encode(it) }
                .distinctUntilChanged()
                .collect { values ->
                    try {
                        withContext(Dispatchers.IO) { container.settingsMirror.sync(values) }
                    } catch (_: Exception) {
                        // Gagal sementara (mis. penyimpanan penuh): dicoba lagi pada perubahan berikutnya
                        // dan selalu disinkronkan ulang tepat sebelum ekspor backup.
                    }
                }
        }
    }
}

/** Berbagi file/teks dari aplikasi lain ke MessageVault (menu "Bagikan"). */
sealed interface IncomingShare {
    /** Hasil "Ekspor chat": diambil laporannya, atau ([fullHistory]) seluruh riwayatnya diarsipkan. */
    data class ChatFile(val uri: Uri, val fullHistory: Boolean = false) : IncomingShare

    /** Teks pesan: diambil laporannya, atau ([manual]) disimpan sebagai arsip manual. */
    data class Text(val text: String, val manual: Boolean = false) : IncomingShare
}

/** Dependency container sederhana (tanpa framework DI) untuk seluruh aplikasi. */
class AppContainer(val app: MessageVaultApp) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Untuk menyimpan sesuatu dari sebuah halaman: tetap selesai walaupun halamannya langsung ditutup. Dengan `viewModelScope`, jawaban yang diketuk
     * sesaat sebelum tombol Kembali bisa batal tersimpan.
     */
    val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val crypto = CryptoManager(app)
    val settings = SettingsRepository(app)
    val diagnostics = DiagnosticsRepository(app)

    val database: AppDatabase by lazy { AppDatabase.build(app) }
    val archive: ArchiveRepository by lazy { ArchiveRepository(database, crypto) }
    val avatars: AvatarStore by lazy { AvatarStore(app, crypto) }
    val activityLog: ActivityRepository by lazy { ActivityRepository(database, crypto) }
    val status: StatusRepository by lazy { StatusRepository(database, crypto, avatars, activityLog) }
    val media: MediaRepository by lazy { MediaRepository(app, database, crypto, settings, activityLog) }
    val skills: SkillStore by lazy { SkillStore(database, crypto) }
    val bd: BdRepository by lazy {
        BdRepository(database, crypto, settings, skills).apply {
            knowledge = { this@AppContainer.knowledge.current() }
            unitBook = this@AppContainer.unitBook
            deliveries = this@AppContainer.send.marks
            onNewReports = { ids -> alerts.onNewReports(ids) }
            onCorrected = { assistant.learnSoon() }
        }
    }

    /** Posisi dan HM terakhir tiap unit menurut pesan grup, laporan atau bukan. */
    val unitBook: UnitBookStore by lazy { UnitBookStore(app, crypto, appScope) }

    /** Sambungan ke server Base Control yang disetujui pengguna, dan catatan laporan yang sudah sampai di sana. */
    val send = SendStore(app, crypto)
    private val server = BaseControlClient("MessageVault ${BuildConfig.VERSION_NAME}")
    val sender: ReportSender by lazy {
        ReportSender(app, bd, send, server, diagnostics, appScope).apply {
            onDelivered = { alerts.onDelivered() }
            onStopped = { trouble -> SendNotice.show(app, trouble) }
            retryLater = { WorkScheduler.sendWhenOnline(app) }
            onSheet = { pulse -> sheet.onPulse(pulse) }
        }
    }

    /** Keadaan semua unit: chat grup, laporan, dan Google Sheet Base Control yang saling dicocokkan di server; asisten belajar dari baris-baris sheetnya. */
    val sheet: SheetChecker by lazy {
        SheetChecker(app, send, server, knowledge, crypto, appScope).apply {
            onWrongReady = { found -> SheetNotice.show(app, found) }
            onEarly = { list -> WorkScheduler.remindEarly(app, list) }
            onNewRows = { rows -> runCatching { SheetTeacher(bd).learn(rows, knowledge.current()) } }
            onExpired = { runCatching { sender.send(check = true) } }
        }
    }

    /** Dari pesan yang dikutip di Cek laporan ke chat aslinya: di arsip HP ini, atau langsung ke grupnya di WhatsApp. */
    val chats: ChatFinder by lazy { ChatFinder(app, archive, database.bdDao(), send) { appLock.allowExternalTrip() } }

    /** Menu Laporan: isi Google Sheet untuk tanggal terbaru, hanya dilihat. */
    val book: SheetBook by lazy { SheetBook(app, send, server, crypto).apply { onExpired = { runCatching { sender.send(check = true) } } } }

    /** Membagikan aplikasi beserta yang sudah diajarkan, dan menerima bekal dari HP lain. */
    val sharing: SkillSharing by lazy {
        SkillSharing(app, database, crypto, settings, bd, assistant, knowledge) {
            bd.reloadLessons()
            assistant.reloadPhrases()
            appScope.launch {
                runCatching { assistant.learn(force = true) }
                runCatching { bd.reclassifyRecent() }
                knowledge.retrain()
            }
        }
    }

    /** Kabar "laporan baru" beserta tombol Salin-nya. */
    val alerts: ReportAlerts by lazy { ReportAlerts(app, settings, bd, diagnostics) }
    val knowledge: KnowledgeStore by lazy { KnowledgeStore(app, database, crypto, appScope).apply { onImported = { bd.reclassifyRecent() } } }
    val assistant: AssistantRepository by lazy { AssistantRepository(database, crypto, settings, bd, skills) }
    val reader: ReaderMonitor by lazy { ReaderMonitor(app, database, crypto, settings, diagnostics, appScope) }
    val chat: AssistantChat by lazy { AssistantChat(app, database, crypto, settings, bd, assistant, knowledge, unitBook, intake, reader, appScope, onCopied = { alerts.cancel() }, otak = writer, sheet = { fresh -> sheet.latest(fresh) }) }

    /** Otak asisten yang terpasang: berkasnya terpisah dari aplikasi, dan berjalan di proses terkurung tanpa internet. */
    val shelf: OtakShelf by lazy { OtakShelf(app) }
    val otak: OtakClient by lazy { OtakClient(app, appScope, shelf) }
    val otakJobs: OtakJobs by lazy { OtakJobs(appScope, shelf, otak) }
    private val writer: OtakWriter by lazy { OtakWriter(otak, settings) }
    val readingProbe: ReadingProbe by lazy { ReadingProbe(app) }
    val intake: ReportIntake by lazy { ReportIntake(database, archive, importer, bd, crypto) }
    val capture: CaptureProcessor by lazy { CaptureProcessor(settings, archive, diagnostics, avatars, activityLog, bd) }

    /** Pemuat gambar galeri media: hanya cache memori (tidak ada salinan gambar di disk), plus bingkai video. */
    val imageLoader: ImageLoader by lazy {
        ImageLoader.Builder(app)
            .components { add(VideoFrameDecoder.Factory()) }
            .diskCache { null }
            .build()
    }
    val importer: ChatImportManager by lazy { ChatImportManager(app, archive, crypto) }
    val settingsMirror: SettingsTableMirror by lazy { SettingsTableMirror(database) }
    val backup: BackupRepository by lazy {
        BackupRepository(app, database, crypto, archive, settings, settingsMirror) {
            appScope.launch {
                bd.reloadLessons()
                assistant.reloadPhrases()
                runCatching { assistant.learn(force = true) }
                knowledge.retrain()
            }
        }
    }
    val selfTest: SelfTestRunner by lazy { SelfTestRunner(app, archive, settings, bd) }

    val appLock = AppLockManager(settings, appScope) { archive.clearSearchCache() }

    val pendingShare = MutableStateFlow<IncomingShare?>(null)

    /** Berkas otak yang dibagikan ke aplikasi ini dari aplikasi lain; dipasang di halaman Otak asisten. */
    val pendingBrain = MutableStateFlow<List<Uri>?>(null)

    /** Halaman yang diminta dibuka dari notifikasi (mis. pengingat Kotak Laporan BD). */
    val pendingRoute = MutableStateFlow<String?>(null)

    /** Saringan daftar pesan grup yang dipilih dari Beranda (nama BdTab). */
    val pendingReportTab = MutableStateFlow<String?>(null)

    /** Saringan daftar semua unit di Cek laporan yang dipilih dari halaman lain (nama UnitFilter; kosong = semuanya). */
    val pendingUnits = MutableStateFlow<String?>(null)

    /** Menu Cek laporan sedang menampilkan daftar pesan grupnya, bukan daftar semua unit. */
    val showGroupMessages = MutableStateFlow(false)

    /** Hapus seluruh arsip secara permanen + ganti kunci enkripsi. */
    suspend fun wipeEverything() = withContext(Dispatchers.IO) {
        // Lebih dulu, selagi kunci lamanya masih ada: tokennya juga dihapus di server Base Control.
        sender.clear()
        sheet.clear()
        book.clear()
        archive.wipeDatabase()
        avatars.deleteAll()
        media.releaseAllPermissions()
        ReplyRegistry.clear()
        ChatOpener.clear()
        StatusReaderState.clearCalibration()
        crypto.destroyKeys()
        crypto.ensureReady()
        diagnostics.resetCounters()
        skills.invalidate()
        assistant.reloadPhrases()
        knowledge.remove()
        chat.clear()
        unitBook.clear()
        sharing.forget()
        // clearAllTables() ikut mengosongkan app_settings; isi ulang dari pengaturan yang masih berlaku.
        settingsMirror.sync(PortableSettings.encode(settings.current()))
    }
}
