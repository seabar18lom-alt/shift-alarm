plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android { namespace = "com.shiftalarm.app"; compileSdk = 35
 defaultConfig { applicationId = "com.shiftalarm.app"; minSdk = 26; targetSdk = 35; versionCode = 3; versionName = "0.3"
  // The on-device OCR native library ships per ABI; phones are arm, so skip the emulator builds.
  ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
 }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    // Offline Korean text recognition (bundled model, no API key, no per-page fee).
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    testImplementation("junit:junit:4.13.2")
}
