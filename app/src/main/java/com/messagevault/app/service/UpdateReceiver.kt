package com.messagevault.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.messagevault.app.MessageVaultApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Sesudah aplikasi diperbarui, pastikan layanan pembaca tersambung lagi tanpa menunggu aplikasinya dibuka. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val container = (context.applicationContext as MessageVaultApp).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                container.reader.refresh()
                delay(8_000)
            } finally {
                pending.finish()
            }
        }
    }
}
