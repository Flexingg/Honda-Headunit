plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.civic.companion"
    compileSdk = 34
    sourceSets["main"].java.srcDir("../common")
    sourceSets["main"].java.srcDir("../wire")
    defaultConfig {
        applicationId = "com.civic.companion"
        minSdk = 26
        targetSdk = 34
        versionCode = System.getenv("CIVIC_BUILD_NUMBER")?.toInt() ?: 9
        versionName = "1.8"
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
}

dependencies { implementation("androidx.core:core:1.12.0") }
