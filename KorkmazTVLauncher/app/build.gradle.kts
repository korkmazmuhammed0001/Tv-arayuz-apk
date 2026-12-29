plugins {
    id("com.android.application")
}

// Yayin imzasi ortam degiskenlerinden gelir; anahtar repoya konmaz (bkz. README, "Yayin").
val anahtarDosyasi: String? = System.getenv("KORKMAZ_KEYSTORE")

android {
    namespace = "com.korkmaz.tvlauncher"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        // 1.x ile ayni ad degil: eskisi silinmeden yanina kurulabilsin, TV ana ekransiz kalmasin.
        applicationId = "com.korkmaz.tv"
        minSdk = 26
        targetSdk = 33
        versionCode = 11
        versionName = "2.8"
        buildConfigField("String", "GUNCELLEME_ADRESI", "\"" + (findProperty("guncellemeAdresi")
            ?: "https://github.com/korkmazmuhammed0001/Tv-arayuz-apk/releases/latest/download/surum.json") + "\"")
        buildConfigField("String", "FIKSTUR_ADRESI", "\"" + (findProperty("fiksturAdresi")
            ?: "https://raw.githubusercontent.com/korkmazmuhammed0001/Tv-arayuz-apk/main/KorkmazTVLauncher/app/src/main/assets/maclar.json") + "\"")
    }

    buildFeatures { buildConfig = true }

    signingConfigs {
        if (anahtarDosyasi != null) create("yayin") {
            storeFile = file(anahtarDosyasi)
            storePassword = System.getenv("KORKMAZ_KEYSTORE_PASS")
            keyAlias = "korkmaz"
            keyPassword = System.getenv("KORKMAZ_KEYSTORE_PASS")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("yayin")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Ana ekran tum uygulamalari listeler; bu iki kural yalnizca Play Store icindir.
    lint { disable += setOf("ExpiredTargetSdkVersion", "QueryAllPackagesPermission") }
}
