plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.dropbridge.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.dropbridge.app"
        minSdk = 21
        targetSdk = 34
        versionCode = 40213
        versionName = "4.2.13"
    }

    // Kunci tanda tangan tetap (4.1.1): kunci/dropbridge.keystore, TIDAK ikut Git, simpan cadangannya.
    // Isinya salinan kunci debug laptop Windows yang dipakai sejak awal, supaya aplikasi yang sudah terpasang
    // tetap bisa ditimpa (diperbarui). Tanpa berkas itu (mis. di GitHub) jatuh ke kunci debug biasa.
    val fixedKey = rootProject.file("kunci/dropbridge.keystore")
    signingConfigs {
        if (fixedKey.exists()) create("tetap") {
            storeFile = fixedKey
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("tetap") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

// Sengaja tanpa dependensi (tanpa AndroidX) agar kecil dan mudah dibangun.
dependencies {
}
