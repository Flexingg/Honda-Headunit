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
        versionCode = 3
        versionName = "1.2"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions { jvmTarget = "1.8" }
}
