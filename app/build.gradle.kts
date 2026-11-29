import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ar.ticketocr"
    compileSdk = 34

    defaultConfig {
        applicationId = "ar.ticketocr"
        minSdk = 24
        targetSdk = 34
        versionCode = 5
        versionName = "0.5"
        // Limitar a ABIs de teléfonos reales para achicar el APK
        // Fecha y hora del build, para "Acerca de"
        val buildDate = ZonedDateTime.now(ZoneId.of("America/Argentina/Buenos_Aires"))
            .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
        buildConfigField("String", "BUILD_DATE", "\"$buildDate\"")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        // java.time en Android 7 (minSdk 24)
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { viewBinding = true; buildConfig = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.fragment:fragment-ktx:1.8.2")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Cámara dentro de la app (sin la pantalla de confirmación de la cámara del sistema)
    val camerax = "1.3.4"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    // OCR on-device con modelo latino incluido en el APK (funciona sin internet)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")
    testImplementation("junit:junit:4.13.2")
}
