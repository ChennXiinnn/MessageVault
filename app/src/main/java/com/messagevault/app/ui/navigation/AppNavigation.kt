package com.messagevault.app.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.messagevault.app.ui.screens.activity.ActivityScreen
import com.messagevault.app.ui.screens.backup.BackupScreen
import com.messagevault.app.ui.screens.bd.BdBoxScreen
import com.messagevault.app.ui.screens.bd.BdFilteredScreen
import com.messagevault.app.ui.screens.bd.BdOpenScreen
import com.messagevault.app.ui.screens.bd.BdSettingsScreen
import com.messagevault.app.ui.screens.conversation.ConversationScreen
import com.messagevault.app.ui.screens.dashboard.DashboardScreen
import com.messagevault.app.ui.screens.diagnostics.DiagnosticsScreen
import com.messagevault.app.ui.screens.guides.GuideScreen
import com.messagevault.app.ui.screens.guides.PrivateChatAssistantScreen
import com.messagevault.app.ui.screens.importchat.ImportScreen
import com.messagevault.app.ui.screens.manual.ManualArchiveScreen
import com.messagevault.app.ui.screens.media.MediaDetailScreen
import com.messagevault.app.ui.screens.media.MediaFoldersScreen
import com.messagevault.app.ui.screens.media.MediaHomeScreen
import com.messagevault.app.ui.screens.messages.MessagesScreen
import com.messagevault.app.ui.screens.onboarding.AboutScreen
import com.messagevault.app.ui.screens.onboarding.PermissionScreen
import com.messagevault.app.ui.screens.onboarding.WelcomeScreen
import com.messagevault.app.ui.screens.permissions.PermissionsHubScreen
import com.messagevault.app.ui.screens.recovery.RecoveryScreen
import com.messagevault.app.ui.screens.settings.SettingsScreen
import com.messagevault.app.ui.screens.status.StatusDetailScreen
import com.messagevault.app.ui.screens.status.StatusHomeScreen
import com.messagevault.app.ui.screens.status.StatusSetupScreen
import com.messagevault.app.ui.screens.status.ViewerDetailScreen

object Routes {
    const val WELCOME = "welcome"
    const val DASHBOARD = "dashboard"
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
    const val BD = "bd"
    const val BD_FILTERED = "bd_filtered"
    const val BD_OPEN = "bd_open"
    const val BD_SETTINGS = "bd_settings"

    fun conversation(id: Long, highlightMessageId: Long? = null) = "conversation/$id?highlight=${highlightMessageId ?: -1L}"
    fun guide(id: String) = "guide/$id"
    fun statusDetail(id: Long) = "status/$id"
    fun viewerDetail(key: String) = "viewer/$key"
    fun mediaDetail(id: Long) = "media/$id"
}

private data class TopLevelItem(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

// 1.2.0: "Laporan BD" masuk menu bawah; Pengaturan dibuka dari ikon roda gigi di Dashboard.
private val topLevelItems = listOf(
    TopLevelItem(Routes.DASHBOARD, "Dashboard", Icons.Outlined.Dashboard, Icons.Rounded.Dashboard),
    TopLevelItem(Routes.MESSAGES, "Pesan", Icons.Outlined.Chat, Icons.Rounded.Chat),
    TopLevelItem(Routes.BD, "Laporan BD", Icons.Outlined.Build, Icons.Rounded.Build),
    TopLevelItem(Routes.STATUS, "Status", Icons.Outlined.Visibility, Icons.Rounded.Visibility),
    TopLevelItem(Routes.MEDIA, "Media", Icons.Outlined.PhotoLibrary, Icons.Rounded.PhotoLibrary)
)

private val topLevelRoutes = topLevelItems.map { it.route }.toSet()

/** Aksi navigasi yang dibagikan ke semua layar. */
class Navigator(private val nav: NavHostController) {
    fun back() {
        if (!nav.popBackStack()) nav.navigate(Routes.DASHBOARD)
    }

    fun open(route: String) = nav.navigate(route) { launchSingleTop = true }

    // Dashboard selalu menjadi dasar tumpukan setelah layar selamat datang, juga pada sesi pertama saat titik awal
    // grafiknya masih layar selamat datang (yang sudah ditutup).
    fun openTopLevel(route: String) = nav.navigate(route) {
        popUpTo(Routes.DASHBOARD) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    /**
     * Dari notifikasi: selalu ke halaman utamanya; sub-halaman yang masih tersimpan di menu itu ditutup. Tetap lewat
     * [openTopLevel], karena popUpTo tanpa saveState membuat ketukan pada Dashboard memulihkan halaman ini lagi.
     */
    fun openRoot(route: String) {
        openTopLevel(route)
        nav.popBackStack(route, inclusive = false)
    }

    fun finishWelcome() = nav.navigate(Routes.DASHBOARD) {
        popUpTo(Routes.WELCOME) { inclusive = true }
    }

    fun conversation(id: Long, highlight: Long? = null) = open(Routes.conversation(id, highlight))

    /** Membuka tujuan apa pun: menu bawah lewat [openTopLevel], halaman lain lewat [open]. */
    fun go(route: String) = if (route in topLevelRoutes) openTopLevel(route) else open(route)
}

@Composable
fun AppNavHost(container: AppContainer, startWithWelcome: Boolean) {
    val nav = rememberNavController()
    val navigator = remember(nav) { Navigator(nav) }
    val entry by nav.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route
    val showBottomBar = topLevelItems.any { it.route == currentRoute }
    val startDestination = remember { if (startWithWelcome) Routes.WELCOME else Routes.DASHBOARD }

    // File/teks yang dibagikan dari aplikasi lain → buka layar impor / arsip manual.
    val share by container.pendingShare.collectAsStateWithLifecycle()
    LaunchedEffect(share) {
        when (share) {
            is IncomingShare.ChatFile -> navigator.open(Routes.IMPORT)
            is IncomingShare.Text -> navigator.open(Routes.MANUAL)
            null -> Unit
        }
    }

    // Halaman yang diminta notifikasi (pengingat Kotak Laporan BD). Tetap berada di balik layar kunci.
    val pendingRoute by container.pendingRoute.collectAsStateWithLifecycle()
    LaunchedEffect(pendingRoute, currentRoute) {
        val route = pendingRoute ?: return@LaunchedEffect
        // Selama layar selamat datang belum dilewati, permintaannya ditahan dulu.
        if (currentRoute == null || currentRoute == Routes.WELCOME) return@LaunchedEffect
        container.pendingRoute.value = null
        if (route == Routes.BD) navigator.openRoot(Routes.BD)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    topLevelItems.forEach { item ->
                        val selected = currentRoute == item.route
                        NavigationBarItem(
                            modifier = Modifier.testTag("nav_${item.route}"),
                            selected = selected,
                            onClick = { navigator.openTopLevel(item.route) },
                            icon = { Icon(if (selected) item.selectedIcon else item.icon, contentDescription = null) },
                            label = { Text(item.label) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }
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
            composable(Routes.DASHBOARD) { DashboardScreen(navigator) }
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
            composable(Routes.BD) { BdBoxScreen(navigator) }
            composable(Routes.BD_FILTERED) { BdFilteredScreen(navigator) }
            composable(Routes.BD_OPEN) { BdOpenScreen(navigator) }
            composable(Routes.BD_SETTINGS) { BdSettingsScreen(navigator) }
        }
    }
}
