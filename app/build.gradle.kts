plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.civic.launcher"
    compileSdk = 34
    sourceSets["main"].java.srcDir("../common")
    sourceSets["main"].java.srcDir("../wire")
    sourceSets["main"].java.srcDir("../vehicle")

    defaultConfig {
        applicationId = "com.civic.launcher"
        minSdk = 17          // Honda Display Audio = Android 4.2.2
        targetSdk = 22       // install-time permissions, no runtime prompts
        versionCode = 11
        versionName = "1.10"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions { jvmTarget = "1.8" }
    // Optional persistent key for private builds. Keep signing material outside the repo.
    System.getenv("CIVIC_KEYSTORE")?.let { path ->
        val personal = signingConfigs.create("personal") {
            storeFile = file(path)
            storePassword = requireNotNull(System.getenv("CIVIC_STORE_PASSWORD"))
            keyAlias = System.getenv("CIVIC_ALIAS") ?: "civic"
            keyPassword = System.getenv("CIVIC_KEY_PASSWORD") ?: storePassword
            enableV1Signing = true
            enableV2Signing = true
        }
        buildTypes.getByName("release").signingConfig = personal
    }
    lint { abortOnError = false; disable += "ExpiredTargetSdkVersion" }
}

// Intentionally zero dependencies besides the Kotlin stdlib.
