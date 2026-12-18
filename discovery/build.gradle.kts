plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.civic.discovery"
    compileSdk = 34
    sourceSets["main"].java.srcDir("../vehicle")
    sourceSets["test"].java.srcDir("../wire")
    defaultConfig {
        applicationId = "com.civic.discovery"
        minSdk = 17
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions { jvmTarget = "1.8" }
}
dependencies { testImplementation("junit:junit:4.13.2") }
