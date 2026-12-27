import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// ---------------------------------------------------------------------------
// Tanda tangan APK release (opsional).
// Sumber nilai, berurutan: file keystore.properties di root proyek, lalu
// environment variable (dipakai GitHub Actions). Jika tidak ada, APK release
// tetap dibangun tetapi belum ditandatangani (tidak bisa dipasang).
// Android Studio > Build > Generate Signed App Bundle / APK tidak butuh ini.
// ---------------------------------------------------------------------------
val signingProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun signingValue(propKey: String, envKey: String): String? =
    signingProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

// Versi aplikasi. GitHub Actions mengisi MV_VERSION_CODE (nomor build, selalu naik, sehingga APK baru
// selalu bisa dipasang sebagai update) dan MV_VERSION_NAME (dari tag, mis. v1.0.1 -> 1.0.1).
val ciVersionCode: Int? = System.getenv("MV_VERSION_CODE")?.trim()?.toIntOrNull()?.takeIf { it > 0 }
val ciVersionName: String? = System.getenv("MV_VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() }
// Versi dasar ada di file VERSION (root proyek) agar Gradle dan GitHub Actions memakai angka yang sama.
val fileVersionName: String? = rootProject.file("VERSION").takeIf { it.exists() }
    ?.readText()?.trim()?.takeIf { it.isNotEmpty() }

val releaseStorePath: String? = signingValue("storeFile", "MV_KEYSTORE_PATH")
val hasReleaseSigning: Boolean =
    releaseStorePath != null && rootProject.file(releaseStorePath!!).exists()

android {
    namespace = "com.messagevault.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.messagevault.app"
        minSdk = 29          // Android 10
        targetSdk = 36       // Android 16 (lihat docs/ARSITEKTUR.md bagian "Target SDK")
        versionCode = ciVersionCode ?: 1
        versionName = ciVersionName ?: fileVersionName ?: "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStorePath!!)
                storePassword = signingValue("storePassword", "MV_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "MV_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "MV_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // Mesin model bahasa (app/src/main/jniLibs, diisi tools/otak/ambil.py) dipilih menurut prosesor HP-nya dari berkas yang sudah terpasang,
        // jadi harus ada sebagai berkas biasa. Isinya sudah dirapikan saat dibangun.
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += "**/*.so"
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    sourceSets {
        // MigrationTestHelper membaca skema Room yang diekspor (app/schemas) dari aset tes instrumentasi.
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
        // Data fiktif yang sama dengan unit test (pengetahuan-uji.json).
        getByName("androidTest").assets.srcDir("$projectDir/src/test/resources")
        // Server Base Control tiruan, dipakai unit test dan tes di emulator.
        getByName("test").java.srcDir("src/sharedTest/java")
        getByName("androidTest").java.srcDir("src/sharedTest/java")
        getByName("test").resources.srcDir("src/sharedTest/resources")
        getByName("androidTest").resources.srcDir("src/sharedTest/resources")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    // Skema Room diekspor agar setiap perubahan database bisa dibuatkan migrasi yang teruji.
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.video)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
