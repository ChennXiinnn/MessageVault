package com.messagevault.app.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.messagevault.app.AppContainer
import com.messagevault.app.IncomingShare
import com.messagevault.app.core.sheet.UnitFilter
import com.messagevault.app.ui.common.Dock
import com.messagevault.app.ui.common.DockItem
import com.messagevault.app.ui.screens.activity.ActivityScreen
import com.messagevault.app.ui.screens.assistant.AssistantScreen
import com.messagevault.app.ui.screens.assistant.KnowledgeScreen
import com.messagevault.app.ui.screens.assistant.LearnedScreen
import com.messagevault.app.ui.screens.assistant.OtakLicenseScreen
import com.messagevault.app.ui.screens.assistant.OtakScreen
import com.messagevault.app.ui.screens.assistant.ProgressScreen
import com.messagevault.app.ui.screens.assistant.TryReadScreen
import com.messagevault.app.ui.screens.backup.BackupScreen
import com.messagevault.app.ui.screens.bd.BdFilteredScreen
import com.messagevault.app.ui.screens.bd.BdOpenScreen
import com.messagevault.app.ui.screens.bd.BdSettingsScreen
import com.messagevault.app.ui.screens.bd.ReportSheetScreen
import com.messagevault.app.ui.screens.bd.ReportsScreen
import com.messagevault.app.ui.screens.bd.UnitBookScreen
import com.messagevault.app.ui.screens.conversation.ConversationScreen
import com.messagevault.app.ui.screens.diagnostics.DiagnosticsScreen
import com.messagevault.app.ui.screens.guides.GuideScreen
import com.messagevault.app.ui.screens.guides.PrivateChatAssistantScreen
import com.messagevault.app.ui.screens.home.HomeScreen
import com.messagevault.app.ui.screens.importchat.ImportScreen
import com.messagevault.app.ui.screens.intake.IntakeScreen
import com.messagevault.app.ui.screens.manual.ManualArchiveScreen
import com.messagevault.app.ui.screens.media.MediaDetailScreen
import com.messagevault.app.ui.screens.media.MediaFoldersScreen
import com.messagevault.app.ui.screens.media.MediaHomeScreen
import com.messagevault.app.ui.screens.messages.MessagesScreen
import com.messagevault.app.ui.screens.more.ArchiveSummaryScreen
import com.messagevault.app.ui.screens.more.MoreScreen
import com.messagevault.app.ui.screens.onboarding.AboutScreen
import com.messagevault.app.ui.screens.onboarding.PermissionScreen
import com.messagevault.app.ui.screens.onboarding.WelcomeScreen
import com.messagevault.app.ui.screens.permissions.PermissionsHubScreen
import com.messagevault.app.ui.screens.reader.HiddenContentScreen
import com.messagevault.app.ui.screens.reader.NotifyAllScreen
import com.messagevault.app.ui.screens.reader.ReaderScreen
import com.messagevault.app.ui.screens.reader.SetupScreen
import com.messagevault.app.ui.screens.recovery.RecoveryScreen
import com.messagevault.app.ui.screens.send.SendScreen
import com.messagevault.app.ui.screens.settings.SettingsScreen
import com.messagevault.app.ui.screens.share.ShareAppScreen
import com.messagevault.app.ui.screens.sheet.SheetBookScreen
import com.messagevault.app.ui.screens.sheet.SheetScreen
import com.messagevault.app.ui.screens.sheet.SheetSetupScreen
import com.messagevault.app.ui.screens.status.StatusDetailScreen
import com.messagevault.app.ui.screens.status.StatusHomeScreen
import com.messagevault.app.ui.screens.status.StatusSetupScreen
import com.messagevault.app.ui.screens.status.ViewerDetailScreen

object Routes {
    const val WELCOME = "welcome"
    const val HOME = "beranda"
    const val MESSAGES = "messages"
    const val RECOVERY = "recovery"
    const val SETTINGS = "settings"
    const val CONVERSATION = "conversation/{id}?highlight={highlight}"
    const val IMPORT = "import"
    const val MANUAL = "manual"
    const val BACKUP = "backup"
    const val DIAGNOSTICS = "diagnostics"
    const val PERMISSION = "permission"
    const val PRIVATE_ASSISTANT = "private_assistant"
    const val GUIDE = "guide/{guideId}"
    const val ABOUT = "about"
    const val STATUS = "status"
    const val STATUS_DETAIL = "status/{id}"
    const val VIEWER_DETAIL = "viewer/{key}"
    const val STATUS_SETUP = "status_setup"
    const val MEDIA = "media"
    const val MEDIA_DETAIL = "media/{id}"
    const val MEDIA_FOLDERS = "media_folders"
    const val ACTIVITY = "activity"
    const val PERMISSIONS = "permissions"
    /** Menu Laporan: isi Google Sheet untuk tanggal terbaru. */
    const val SHEET_BOOK = "laporan_sheet"
    /** Menu Cek laporan: keadaan semua unit dengan patokan sheet, dan pesan laporan dari grup WhatsApp. "bd" juga dipakai notifikasi pengingat. */
    const val REPORTS = "bd"
    const val REPORT = "laporan/{id}"
    const val ASSISTANT = "asisten"
    const val LEARNED = "asisten_pelajaran"
    const val TRY_READ = "asisten_coba"
    const val KNOWLEDGE = "asisten_pengetahuan"
    const val PROGRESS = "asisten_perkembangan"
    /** Otak asisten: memasang, mengganti, dan membagikannya. */
    const val OTAK = "asisten_otak"
    const val OTAK_LICENSE = "asisten_otak_lisensi"
    const val SHARE_APP = "bagikan"
    /** Kirim ke Base Control; juga dibuka dari pemberitahuan "perlu masuk lagi". */
    const val SEND = "kirim"
    /** Halaman yang sama dengan menu Cek laporan, dibuka dari halaman lain: untuk satu unit, atau bila websitenya belum menghitung keadaan unit. */
    const val SHEET = "cek_sheet"
    const val SHEET_OF = "cek_sheet?unit={unit}"
    const val SHEET_SETUP = "cek_sheet_atur"
    /** Posisi dan HM terakhir tiap unit. */
    const val UNITS = "unit"
    const val MORE = "lainnya"
    const val READER = "pembaca"
    const val READER_HIDDEN = "pembaca_tersembunyi"
    const val READER_ALL = "pembaca_semua"
    const val SETUP = "siapkan"
    const val INTAKE = "ambil"
    const val ARCHIVE_SUMMARY = "ringkasan_arsip"
    const val BD_FILTERED = "bd_filtered"
    const val BD_OPEN = "bd_open"
    const val BD_SETTINGS = "bd_settings"

    fun conversation(id: Long, highlightMessageId: Long? = null) = "conversation/$id?highlight=${highlightMessageId ?: -1L}"
    fun report(id: Long) = "laporan/$id"

    /** Cek laporan, hanya [unit]. */
    fun sheet(unit: String) = "cek_sheet?unit=$unit"
    fun guide(id: String) = "guide/$id"
    fun statusDetail(id: Long) = "status/$id"
    fun viewerDetail(key: String) = "viewer/$key"
    fun mediaDetail(id: Long) = "media/$id"
}

private val dockItems = listOf(
    DockItem(Routes.HOME, "Beranda", Icons.Outlined.Home),
    DockItem(Routes.SHEET_BOOK, "Laporan", Icons.Outlined.TableChart),
    DockItem(Routes.ASSISTANT, "Asisten", Icons.Outlined.SmartToy),
    DockItem(Routes.REPORTS, "Cek laporan", Icons.AutoMirrored.Outlined.FactCheck),
    DockItem(Routes.MORE, "Lainnya", Icons.Outlined.GridView)
)

private val topLevelRoutes = dockItems.map { it.route }.toSet()

/** Aksi navigasi yang dibagikan ke semua layar. */
class Navigator(private val nav: NavHostController, private val container: AppContainer) {
    fun back() {
        if (!nav.popBackStack()) nav.navigate(Routes.HOME)
    }

    fun open(route: String) = nav.navigate(route) { launchSingleTop = true }

    /**
     * Membuka satu menu bawah, selalu di halaman utamanya. Saringan dan posisi gulirnya tetap seperti terakhir ditinggalkan, tetapi
     * sub-halaman yang tertinggal di sana (mis. karena mengetuk notifikasi) ditutup.
     */
    fun openTopLevel(route: String) {
        nav.navigate(route) {
            // Beranda selalu menjadi dasar tumpukan setelah layar selamat datang, juga pada sesi pertama saat titik awal
            // grafiknya masih layar selamat datang (yang sudah ditutup).
            popUpTo(Routes.HOME) { saveState = true }
            launchSingleTop = true
            // Yang tersimpan atas nama Beranda adalah halaman menu lain, jadi untuk Beranda tidak dipulihkan.
            restoreState = route != Routes.HOME
        }
        nav.popBackStack(route, inclusive = false)
    }

    fun finishWelcome() = nav.navigate(Routes.HOME) {
        popUpTo(Routes.WELCOME) { inclusive = true }
    }

    fun conversation(id: Long, highlight: Long? = null) = open(Routes.conversation(id, highlight))

    /** Lembar satu laporan. Lembar lain (dari cerita unit) dibuka di atasnya, jadi Kembali tetap ke yang sebelumnya. */
    fun report(id: Long) = nav.navigate(Routes.report(id))

    /** Halaman yang sedang tampil, tanpa keterangan tambahannya (unit atau pesan yang disorot). */
    val current: String? get() = nav.currentDestination?.route?.substringBefore('?')

    /** Halaman yang tampil lagi begitu yang sekarang ditutup. */
    val previous: String? get() = nav.previousBackStackEntry?.destination?.route?.substringBefore('?')

    /** Menu Cek laporan, daftar semua unit dengan [filter]. */
    fun units(filter: UnitFilter? = null) {
        container.pendingUnits.value = filter?.name.orEmpty()
        container.showGroupMessages.value = false
        openTopLevel(Routes.REPORTS)
    }

    /** Hasil mencocokkan chat grup dengan sheet: menu Cek laporan, atau halamannya sendiri bila websitenya versi sebelumnya. */
    fun watch() = if (container.sheet.hasUnits) units() else open(Routes.SHEET)

    /** Unit yang belum RFU: dengan patokan sheet bila sudah tersambung, selain itu menurut laporan grup di HP ini saja. */
    fun down() = if (container.sheet.hasUnits) units(UnitFilter.DOWN) else open(Routes.BD_OPEN)

    /** Daftar pesan grup di menu Cek laporan, dengan saringan tertentu (nama BdTab). [leave]: halaman yang sekarang sudah selesai, jadi ditutup dulu. */
    fun reports(tab: String, leave: Boolean = false) {
        container.pendingReportTab.value = tab
        container.showGroupMessages.value = true
        if (leave) nav.popBackStack()
        openTopLevel(Routes.REPORTS)
    }

    /** Membuka tujuan apa pun: menu bawah lewat [openTopLevel], halaman lain lewat [open]. */
    fun go(route: String) = when (route) {
        in topLevelRoutes -> openTopLevel(route)
        Routes.SHEET -> watch()
        else -> open(route)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNavHost(container: AppContainer, startWithWelcome: Boolean) {
    val nav = rememberNavController()
    val navigator = remember(nav) { Navigator(nav, container) }
    val entry by nav.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route
    // Saat mengetik, menu bawah disembunyikan supaya kolomnya menempel di atas papan ketik.
    val showDock = currentRoute in topLevelRoutes && !WindowInsets.isImeVisible
    val checks by remember { container.database.bdDao().observeCheckCount() }.collectAsStateWithLifecycle(0)
    val startDestination = remember { if (startWithWelcome) Routes.WELCOME else Routes.HOME }

    // File/teks yang dibagikan dari aplikasi lain → buka layar impor / arsip manual.
    val share by container.pendingShare.collectAsStateWithLifecycle()
    LaunchedEffect(share) {
        when (val s = share) {
            is IncomingShare.ChatFile -> navigator.open(if (s.fullHistory) Routes.IMPORT else Routes.INTAKE)
            is IncomingShare.Text -> navigator.open(if (s.manual) Routes.MANUAL else Routes.INTAKE)
            null -> Unit
        }
    }

    // Halaman yang diminta notifikasi (pengingat Kotak Laporan BD). Tetap berada di balik layar kunci.
    val pendingRoute by container.pendingRoute.collectAsStateWithLifecycle()
    LaunchedEffect(pendingRoute, currentRoute) {
        val route = pendingRoute ?: return@LaunchedEffect
        // Selama layar selamat datang belum dilewati, permintaannya ditahan dulu.
        if (currentRoute == null || currentRoute == Routes.WELCOME) return@LaunchedEffect
        // Aplikasinya mungkin baru saja hidup: hasil terakhir dari website dibuka dulu, supaya terbuka di menunya. Sesudah permintaannya
        // dikosongkan, blok ini dimulai ulang, jadi tidak boleh ada yang ditunggu lagi.
        if (route == Routes.SHEET) container.sheet.latest(fresh = false)
        container.pendingRoute.value = null
        navigator.go(route)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showDock) Dock(dockItems.map { if (it.route == Routes.ASSISTANT) it.copy(badge = checks) else it }, currentRoute) { route -> navigator.openTopLevel(route) }
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = startDestination,
            modifier = Modifier.padding(padding),
            enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 10 } },
            exitTransition = { fadeOut(tween(150)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(150)) + slideOutHorizontally(tween(220)) { it / 10 } }
        ) {
            composable(Routes.WELCOME) { WelcomeScreen(navigator) }
            composable(Routes.HOME) { HomeScreen(navigator) }
            composable(Routes.MESSAGES) { MessagesScreen(navigator) }
            composable(Routes.RECOVERY) { RecoveryScreen(navigator) }
            composable(Routes.SETTINGS) { SettingsScreen(navigator) }
            composable(
                Routes.CONVERSATION,
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("highlight") {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) { backStack ->
                val id = backStack.arguments?.getLong("id") ?: 0L
                val highlight = backStack.arguments?.getLong("highlight")?.takeIf { it > 0 }
                ConversationScreen(conversationId = id, highlightMessageId = highlight, navigator = navigator)
            }
            composable(Routes.IMPORT) { ImportScreen(navigator) }
            composable(Routes.MANUAL) { ManualArchiveScreen(navigator) }
            composable(Routes.BACKUP) { BackupScreen(navigator) }
            composable(Routes.DIAGNOSTICS) { DiagnosticsScreen(navigator) }
            composable(Routes.PERMISSION) { PermissionScreen(navigator) }
            composable(Routes.PRIVATE_ASSISTANT) { PrivateChatAssistantScreen(navigator) }
            composable(Routes.GUIDE, arguments = listOf(navArgument("guideId") { type = NavType.StringType })) { backStack ->
                GuideScreen(guideId = backStack.arguments?.getString("guideId").orEmpty(), navigator = navigator)
            }
            composable(Routes.ABOUT) { AboutScreen(navigator) }
            composable(Routes.STATUS) { StatusHomeScreen(navigator) }
            composable(Routes.STATUS_DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) { backStack ->
                StatusDetailScreen(statusId = backStack.arguments?.getLong("id") ?: 0L, navigator = navigator)
            }
            composable(Routes.VIEWER_DETAIL, arguments = listOf(navArgument("key") { type = NavType.StringType })) { backStack ->
                ViewerDetailScreen(viewerKey = backStack.arguments?.getString("key").orEmpty(), navigator = navigator)
            }
            composable(Routes.STATUS_SETUP) { StatusSetupScreen(navigator) }
            composable(Routes.MEDIA) { MediaHomeScreen(navigator) }
            composable(Routes.MEDIA_DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) { backStack ->
                MediaDetailScreen(fileId = backStack.arguments?.getLong("id") ?: 0L, navigator = navigator)
            }
            composable(Routes.MEDIA_FOLDERS) { MediaFoldersScreen(navigator) }
            composable(Routes.ACTIVITY) { ActivityScreen(navigator) }
            composable(Routes.PERMISSIONS) { PermissionsHubScreen(navigator) }
            composable(Routes.SHEET_BOOK) { SheetBookScreen(navigator) }
            composable(Routes.REPORTS) { ReportsScreen(navigator) }
            composable(Routes.REPORT, arguments = listOf(navArgument("id") { type = NavType.LongType })) { backStack ->
                ReportSheetScreen(itemId = backStack.arguments?.getLong("id") ?: 0L, navigator = navigator)
            }
            composable(Routes.ASSISTANT) { AssistantScreen(navigator) }
            composable(Routes.LEARNED) { LearnedScreen(navigator) }
            composable(Routes.TRY_READ) { TryReadScreen(navigator) }
            composable(Routes.KNOWLEDGE) { KnowledgeScreen(navigator) }
            composable(Routes.PROGRESS) { ProgressScreen(navigator) }
            composable(Routes.OTAK) { OtakScreen(navigator) }
            composable(Routes.OTAK_LICENSE) { OtakLicenseScreen(navigator) }
            composable(Routes.SHARE_APP) { ShareAppScreen(navigator) }
            composable(Routes.SEND) { SendScreen(navigator) }
            composable(Routes.SHEET_OF, arguments = listOf(navArgument("unit") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            })) { backStack -> SheetScreen(navigator, backStack.arguments?.getString("unit")) }
            composable(Routes.SHEET_SETUP) { SheetSetupScreen(navigator) }
            composable(Routes.UNITS) { UnitBookScreen(navigator) }
            composable(Routes.MORE) { MoreScreen(navigator) }
            composable(Routes.READER) { ReaderScreen(navigator) }
            composable(Routes.READER_HIDDEN) { HiddenContentScreen(navigator) }
            composable(Routes.READER_ALL) { NotifyAllScreen(navigator) }
            composable(Routes.SETUP) { SetupScreen(navigator) }
            composable(Routes.INTAKE) { IntakeScreen(navigator) }
            composable(Routes.ARCHIVE_SUMMARY) { ArchiveSummaryScreen(navigator) }
            composable(Routes.BD_FILTERED) { BdFilteredScreen(navigator) }
            composable(Routes.BD_OPEN) { BdOpenScreen(navigator) }
            composable(Routes.BD_SETTINGS) { BdSettingsScreen(navigator) }
        }
    }
}
