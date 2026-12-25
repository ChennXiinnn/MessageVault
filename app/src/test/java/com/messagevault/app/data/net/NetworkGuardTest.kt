package com.messagevault.app.data.net

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Janji aplikasi ini: internet hanya untuk satu tujuan, lewat satu berkas. Berkas lain yang membuka sambungan menggagalkan build. */
class NetworkGuardTest {
    private val app = listOf(File("src/main"), File("app/src/main")).first { it.exists() }

    /** Kelas jaringan Java dan Android, pustaka HTTP yang umum, dan penampil web. */
    private val network = Regex(
        "\\bjava\\.net\\.(?!URI\\b|URLEncoder\\b|URLDecoder\\b)|\\bjavax\\.net\\b|\\bjava\\.nio\\.channels\\.\\w*(?:Socket|Datagram)|\\bandroid\\.net\\.(?:http|ConnectivityManager|Network|wifi|VpnService)|" +
            "\\bandroid\\.webkit\\b|\\bandroid\\.app\\.DownloadManager\\b|\\bokhttp3?\\b|\\bretrofit\\b|\\bio\\.ktor\\b|\\bcoil3\\.network\\b|\\bfirebase\\b|HttpURLConnection|openConnection|openStream\\("
    )

    @Test
    fun hanyaSatuBerkasYangMembukaSambungan() {
        val found = File(app, "java").walk().filter { it.extension == "kt" && network.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(listOf("BaseControlClient.kt"), found)
    }

    @Test
    fun isiKirimanTidakPernahDitulisKeLog() {
        for (name in listOf("java/com/messagevault/app/data/net", "java/com/messagevault/app/core/send")) for (f in File(app, name).walk().filter { it.extension == "kt" }) {
            assertTrue(f.name, listOf("Log.", "println", "printStackTrace").none { it in f.readText() })
        }
    }

    @Test
    fun izinnyaPersisSepertiYangDijanjikan() {
        val declared = Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"[^>]*>").findAll(File(app, "AndroidManifest.xml").readText())
            .filterNot { "tools:node=\"remove\"" in it.value }.map { it.groupValues[1].substringAfterLast('.') }.toSet()
        assertEquals(setOf("USE_BIOMETRIC", "POST_NOTIFICATIONS", "INTERNET"), declared)
    }
}
