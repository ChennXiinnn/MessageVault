package com.messagevault.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.messagevault.app.AppContainer
import com.messagevault.app.data.settings.AppSettings
import com.messagevault.app.security.AppLockManager
import com.messagevault.app.security.CryptoManager
import com.messagevault.app.ui.navigation.AppNavHost
import com.messagevault.app.ui.screens.lock.KeyErrorScreen
import com.messagevault.app.ui.screens.lock.LockScreen

/**
 * Akar UI: menunggu pengaturan siap, menangani error kunci enkripsi, lalu menampilkan
 * navigasi utama dengan layar kunci sebagai lapisan penutup saat aplikasi terkunci.
 */
@Composable
fun AppRoot(container: AppContainer, settings: AppSettings?) {
    val lockState by container.appLock.state.collectAsStateWithLifecycle()
    val cryptoStatus by container.crypto.status.collectAsStateWithLifecycle()

    if (settings == null || lockState == AppLockManager.State.LOADING) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    val failed = cryptoStatus as? CryptoManager.Status.Failed
    if (failed != null) {
        KeyErrorScreen(message = failed.message)
        return
    }

    val locked = lockState == AppLockManager.State.LOCKED
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (locked) Modifier.clearAndSetSemantics { } else Modifier)
        ) {
            AppNavHost(container = container, startWithWelcome = !settings.onboardingDone)
        }
        AnimatedVisibility(visible = locked, enter = fadeIn(), exit = fadeOut()) {
            LockScreen(biometricEnabled = settings.biometricEnabled)
        }
    }
}
