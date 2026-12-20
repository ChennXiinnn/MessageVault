package com.messagevault.app.ui.screens.lock

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.messagevault.app.security.AppLockManager
import com.messagevault.app.security.BiometricHelper
import com.messagevault.app.ui.common.IconBadge
import com.messagevault.app.ui.common.LocalAppContainer
import com.messagevault.app.ui.common.TypedConfirmDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current != null) {
        if (current is FragmentActivity) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}

/** Layar kunci aplikasi: keypad PIN + sidik jari (bila diaktifkan). */
@Composable
fun LockScreen(biometricEnabled: Boolean) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var lockoutUntil by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var checking by remember { mutableStateOf(false) }
    var showForgot by remember { mutableStateOf(false) }
    val biometricUsable = biometricEnabled && BiometricHelper.isAvailable(context)

    fun promptBiometric() {
        val activity = context.findFragmentActivity() ?: return
        BiometricHelper.authenticate(
            activity,
            title = "Buka MessageVault",
            subtitle = "Verifikasi untuk membuka arsip",
            onSuccess = { container.appLock.unlockedByBiometric() },
            onFailedOrCancelled = { error -> if (error != null) message = error }
        )
    }

    fun submit() {
        if (pin.length < 4 || checking) return
        checking = true
        scope.launch {
            when (val result = container.appLock.verifyPin(pin)) {
                AppLockManager.PinCheck.Success -> {
                    message = null
                }
                is AppLockManager.PinCheck.Wrong -> {
                    message = "PIN salah. Sisa percobaan sebelum jeda: ${result.attemptsLeft}"
                }
                is AppLockManager.PinCheck.LockedOut -> {
                    lockoutUntil = result.untilMillis
                    message = null
                }
            }
            pin = ""
            checking = false
        }
    }

    LaunchedEffect(Unit) {
        val s = container.settings.current()
        if (s.pinLockoutUntil > System.currentTimeMillis()) lockoutUntil = s.pinLockoutUntil
        if (biometricUsable) {
            delay(350)
            promptBiometric()
        }
    }
    LaunchedEffect(lockoutUntil) {
        while (lockoutUntil > System.currentTimeMillis()) {
            now = System.currentTimeMillis()
            delay(500)
        }
        now = System.currentTimeMillis()
    }
    val lockedOut = lockoutUntil > now
    val remaining = ((lockoutUntil - now).coerceAtLeast(0) / 1000).toInt()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            IconBadge(Icons.Rounded.Lock, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), 72.dp)
            Spacer(Modifier.height(16.dp))
            Text("MessageVault terkunci", style = MaterialTheme.typography.headlineSmall)
            Text("Masukkan PIN aplikasi", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(maxOf(4, pin.length)) { i ->
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (i < pin.length) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            val info = when {
                lockedOut -> "Terlalu banyak percobaan. Coba lagi dalam ${remaining / 60}:${(remaining % 60).toString().padStart(2, '0')}"
                else -> message
            }
            Text(
                info ?: " ",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.height(36.dp)
            )
            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("bio", "0", "del"))
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    row.forEach { key ->
                        KeyButton(
                            key = key,
                            enabled = !lockedOut && !checking,
                            biometricAvailable = biometricUsable,
                            onPress = {
                                when (key) {
                                    "del" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                    "bio" -> promptBiometric()
                                    else -> if (pin.length < 12) {
                                        pin += key
                                        message = null
                                    }
                                }
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = { submit() }, enabled = pin.length >= 4 && !lockedOut && !checking, modifier = Modifier.fillMaxWidth()) {
                Text(if (checking) "Memeriksa…" else "Buka")
            }
            TextButton(onClick = { showForgot = true }) { Text("Lupa PIN?") }
        }
    }

    if (showForgot) {
        TypedConfirmDialog(
            title = "Lupa PIN",
            message = "Demi keamanan, PIN tidak bisa dipulihkan. Satu-satunya cara membuka aplikasi adalah MENGHAPUS seluruh arsip " +
                "MessageVault di HP ini (lalu memulihkannya dari file backup .mvbak jika Anda punya).",
            keyword = "RESET",
            confirmLabel = "Hapus arsip & reset",
            onConfirm = {
                showForgot = false
                scope.launch {
                    container.wipeEverything()
                    container.appLock.disableLock()
                }
            },
            onDismiss = { showForgot = false }
        )
    }
}

@Composable
private fun KeyButton(key: String, enabled: Boolean, biometricAvailable: Boolean, onPress: () -> Unit) {
    val isBio = key == "bio"
    val visible = !isBio || biometricAvailable
    Box(
        Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(if (visible && !isBio && key != "del") MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background)
            .clickable(enabled = enabled && visible, onClick = onPress),
        contentAlignment = Alignment.Center
    ) {
        when {
            !visible -> Unit
            isBio -> Icon(Icons.Rounded.Fingerprint, contentDescription = "Sidik jari", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            key == "del" -> Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> Text(key, fontSize = 26.sp, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Ditampilkan jika kunci enkripsi Keystore tidak bisa dibuka (mis. data keamanan HP direset). */
@Composable
fun KeyErrorScreen(message: String) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var confirmReset by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            IconBadge(Icons.Rounded.Warning, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.error.copy(alpha = 0.15f), 72.dp)
            Spacer(Modifier.height(16.dp))
            Text("Kunci enkripsi tidak dapat dibuka", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Text(
                "Ini bisa terjadi jika data keamanan HP direset atau penyimpanan kunci rusak. Arsip lama tidak bisa dibaca tanpa " +
                    "kunci aslinya. Anda dapat mereset arsip lalu memulihkan dari file backup .mvbak.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = {
                scope.launch(Dispatchers.IO) {
                    try {
                        container.crypto.ensureReady()
                    } catch (_: Exception) {
                    }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Coba lagi") }
            OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Reset arsip & buat kunci baru", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirmReset) {
        TypedConfirmDialog(
            title = "Reset arsip?",
            message = "Semua data arsip di HP ini dihapus dan kunci enkripsi baru dibuat. Setelah itu Anda bisa memulihkan " +
                "dari file backup .mvbak lewat Backup & Restore.",
            keyword = "RESET",
            confirmLabel = "Reset",
            onConfirm = {
                confirmReset = false
                scope.launch { container.wipeEverything() }
            },
            onDismiss = { confirmReset = false }
        )
    }
}
