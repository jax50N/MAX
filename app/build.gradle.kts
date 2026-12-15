plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
  namespace = "app.max"; compileSdk = 36
  defaultConfig { applicationId = "app.max"; minSdk = 26; targetSdk = 36; versionCode = 1; versionName = "0.1" }
  // Test signing only. Use a controlled release key before publishing.
  buildTypes { release { signingConfig = signingConfigs.getByName("debug") } }
  buildFeatures { compose = true }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }
dependencies {
  implementation("com.alphacephei:vosk-android:0.3.47")
  implementation("net.java.dev.jna:jna:5.13.0@aar")
  testImplementation("junit:junit:4.13.2")
  implementation(platform("androidx.compose:compose-bom:2025.09.00"))
  implementation("androidx.compose.material3:material3")
  implementation("androidx.activity:activity-compose:1.11.0")
}
