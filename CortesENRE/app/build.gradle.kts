import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ar.cortesenre"
    compileSdk = 34

    defaultConfig {
        applicationId = "ar.cortesenre"
        minSdk = 24
        targetSdk = 34
        versionCode = 13
        versionName = "2.4"
        val buildDate = ZonedDateTime.now(ZoneId.of("America/Argentina/Buenos_Aires"))
            .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
        buildConfigField("String", "BUILD_DATE", "\"$buildDate\"")
        // Solo textos en español: quita del APK las traducciones de las bibliotecas (cientos de KB)
        resourceConfigurations += listOf("es")
    }

    buildTypes {
        release {
            // R8: quita el código y los recursos que no se usan y optimiza el resto (APK mucho más chico)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Versión optimizada (no depurable): Android la compila y ejecuta con menos CPU que la de depuración.
            // Se firma con la misma clave que las versiones anteriores para que se instale encima sin perder datos.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { viewBinding = true; buildConfig = true }
    packaging {
        resources {
            // Metadatos que solo usan herramientas de desarrollo
            excludes += listOf(
                "META-INF/*.version", "META-INF/*.kotlin_module", "META-INF/**/LICENSE*",
                "kotlin/**", "DebugProbesKt.bin", "**/*.properties"
            )
        }
    }
    // No incluir en el APK el bloque de metadatos de dependencias
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
