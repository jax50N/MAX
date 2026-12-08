plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.jaxson.max"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.jaxson.max"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.1"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    val ks = System.getenv("KEYSTORE_PATH")
    if (!ks.isNullOrEmpty()) {
        signingConfigs {
            create("max") {
                storeFile = file(ks)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("debug") { if (!ks.isNullOrEmpty()) signingConfig = signingConfigs.getByName("max") }
        getByName("release") { isMinifyEnabled = false; if (!ks.isNullOrEmpty()) signingConfig = signingConfigs.getByName("max") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47")
}
