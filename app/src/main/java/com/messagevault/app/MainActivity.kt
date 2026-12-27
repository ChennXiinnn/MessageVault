package com.messagevault.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.messagevault.app.data.settings.ThemeMode
import com.messagevault.app.service.BdReminder
import com.messagevault.app.ui.AppRoot
import com.messagevault.app.ui.navigation.Routes
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.theme.MessageVaultTheme

/**
 * Satu-satunya Activity. Turunan FragmentActivity karena BiometricPrompt membutuhkannya.
 */
class MainActivity : FragmentActivity() {

    private val container: AppContainer
        get() = (application as MessageVaultApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleShareIntent(intent)
            handleRouteIntent(intent)
        }

        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val dark = when (settings?.themeMode ?: ThemeMode.DARK) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            val secure = settings?.secureScreen ?: true
            LaunchedEffect(secure) {
                if (secure) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            CompositionLocalProvider(LocalAppContainer provides container) {
                MessageVaultTheme(darkTheme = dark) {
                    AppRoot(container = container, settings = settings)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
        handleRouteIntent(intent)
    }

    /** Notifikasi pengingat Kotak Laporan BD membuka halamannya (tetap di balik kunci aplikasi). */
    private fun handleRouteIntent(intent: Intent?) {
        if (intent == null) return
        val route = intent.getStringExtra(BdReminder.EXTRA_OPEN_ROUTE) ?: return
        if (route == Routes.REPORTS || route == Routes.SEND || route == Routes.SHEET) container.pendingRoute.value = route
        intent.removeExtra(BdReminder.EXTRA_OPEN_ROUTE)
    }

    private fun sharedFiles(intent: Intent): List<Uri> = buildList {
        if (intent.action == Intent.ACTION_SEND) IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { add(it) }
        else IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { addAll(it) }
        if (isEmpty()) intent.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { add(it) } }
    }

    /** Bagian otak asisten, dari aplikasi pengelola berkas atau kiriman orang lain. */
    private fun isBrain(uri: Uri): Boolean {
        val name = try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (_: Exception) {
            null
        }
        return ".otak" in (name ?: uri.lastPathSegment.orEmpty())
    }

    /** Berkas chat di antara yang dibagikan: .txt atau .zip bila ada, selain itu berkas pertama. */
    private fun sharedChatFile(uris: List<Uri>): Uri? {
        fun isChat(uri: Uri): Boolean {
            val type = try {
                contentResolver.getType(uri)
            } catch (_: Exception) {
                null
            }.orEmpty()
            val name = uri.lastPathSegment.orEmpty().lowercase()
            return type.startsWith("text/") || type.contains("zip") || name.endsWith(".txt") || name.endsWith(".zip")
        }
        return uris.firstOrNull { isChat(it) } ?: uris.firstOrNull()
    }

    /** File "Ekspor chat" atau teks yang dibagikan dari aplikasi lain. */
    private fun handleShareIntent(intent: Intent?) {
        if (intent == null || (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE)) return
        val files = sharedFiles(intent)
        if (files.isNotEmpty() && isBrain(files.first())) {
            container.pendingBrain.value = files
            container.pendingRoute.value = Routes.OTAK
            return
        }
        val stream: Uri? = sharedChatFile(files)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        container.pendingShare.value = when {
            stream != null -> IncomingShare.ChatFile(stream)
            !text.isNullOrBlank() -> IncomingShare.Text(text)
            else -> null
        }
    }
}
