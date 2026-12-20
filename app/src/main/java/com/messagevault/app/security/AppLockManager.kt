package com.messagevault.app.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.messagevault.app.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Kunci aplikasi (PIN + opsi sidik jari).
 * - Terkunci saat aplikasi dibuka, dan saat kembali dari latar belakang melewati batas waktu.
 * - 5x PIN salah → jeda 30 detik, berlipat ganda hingga ±16 menit (tersimpan walau aplikasi ditutup).
 * Kunci aplikasi melindungi TAMPILAN; isi arsip tetap terenkripsi di penyimpanan.
 */
class AppLockManager(
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val onLocked: suspend () -> Unit
) {
    enum class State { LOADING, LOCKED, UNLOCKED }

    sealed interface PinCheck {
        data object Success : PinCheck
        data class Wrong(val attemptsLeft: Int) : PinCheck
        data class LockedOut(val untilMillis: Long) : PinCheck
    }

    private val _state = MutableStateFlow(State.LOADING)
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var backgroundedAt = 0L
    @Volatile private var externalTripUntil = 0L

    init {
        scope.launch {
            val s = settings.current()
            _state.value = if (s.appLockEnabled && s.pinConfigured) State.LOCKED else State.UNLOCKED
        }
    }

    /** Dipanggil sekali dari Application.onCreate (thread utama). */
    fun attachToProcessLifecycle() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                backgroundedAt = System.currentTimeMillis()
            }

            override fun onStart(owner: LifecycleOwner) {
                onForeground()
            }
        })
    }

    private fun onForeground() {
        scope.launch {
            val s = settings.current()
            if (!s.appLockEnabled || !s.pinConfigured) {
                _state.value = State.UNLOCKED
                return@launch
            }
            if (_state.value != State.UNLOCKED) return@launch
            val now = System.currentTimeMillis()
            if (now < externalTripUntil) {
                externalTripUntil = 0L
                return@launch
            }
            if (backgroundedAt > 0 && now - backgroundedAt >= s.autoLockSeconds * 1000L) lock()
        }
    }

    /**
     * Membuka pemilih file / pengaturan sistem membuat aplikasi "ke latar belakang" sebentar.
     * Panggil ini sebelumnya agar pengguna tidak diminta PIN lagi sekembalinya.
     */
    fun allowExternalTrip(durationMs: Long = 3 * 60_000L) {
        externalTripUntil = System.currentTimeMillis() + durationMs
    }

    fun lockNow() {
        scope.launch {
            val s = settings.current()
            if (s.appLockEnabled && s.pinConfigured) lock()
        }
    }

    private suspend fun lock() {
        _state.value = State.LOCKED
        try {
            onLocked()
        } catch (_: Exception) {
        }
    }

    fun unlockedByBiometric() {
        _state.value = State.UNLOCKED
        scope.launch { settings.recordPinAttempt(0, 0L) }
    }

    suspend fun verifyPin(pin: String): PinCheck = withContext(Dispatchers.Default) {
        val s = settings.current()
        val now = System.currentTimeMillis()
        if (s.pinLockoutUntil > now) return@withContext PinCheck.LockedOut(s.pinLockoutUntil)
        val hash = s.pinHash
        val salt = s.pinSalt
        val ok = hash != null && salt != null && PinHasher.verify(pin, hash, salt, s.pinIterations)
        if (ok) {
            settings.recordPinAttempt(0, 0L)
            _state.value = State.UNLOCKED
            PinCheck.Success
        } else {
            val failed = s.pinFailedAttempts + 1
            if (failed >= MAX_ATTEMPTS) {
                val exponent = (failed - MAX_ATTEMPTS).coerceIn(0, 5)
                val until = now + 30_000L * (1L shl exponent)
                settings.recordPinAttempt(failed, until)
                PinCheck.LockedOut(until)
            } else {
                settings.recordPinAttempt(failed, 0L)
                PinCheck.Wrong(MAX_ATTEMPTS - failed)
            }
        }
    }

    /** Memeriksa PIN saat ini tanpa mengubah status kunci (untuk ganti/hapus PIN). */
    suspend fun checkPinOnly(pin: String): Boolean = withContext(Dispatchers.Default) {
        val s = settings.current()
        val hash = s.pinHash
        val salt = s.pinSalt
        hash != null && salt != null && PinHasher.verify(pin, hash, salt, s.pinIterations)
    }

    suspend fun enableLock(pin: String) {
        val hashed = withContext(Dispatchers.Default) { PinHasher.hash(pin) }
        settings.savePin(hashed.hashBase64, hashed.saltBase64, hashed.iterations)
        settings.setAppLockEnabled(true)
        _state.value = State.UNLOCKED
    }

    suspend fun disableLock() {
        settings.clearPin()
        _state.value = State.UNLOCKED
    }

    companion object {
        const val MAX_ATTEMPTS = 5
    }
}

/** Pembungkus BiometricPrompt (sidik jari / biometrik perangkat). */
object BiometricHelper {
    private const val AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_WEAK

    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onFailedOrCancelled: (String?) -> Unit
    ) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val userCancelled = errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    onFailedOrCancelled(if (userCancelled) null else errString.toString())
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText("Gunakan PIN")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }
}
