plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// La version vient de CHANGELOG.md, comme les notes de publication.
val appVersion: String = rootProject.file("CHANGELOG.md").readLines()
    .firstNotNullOf { Regex("""^## \[([0-9.]+)]""").find(it)?.groupValues?.get(1) }

android {
    namespace = "fr.gplroute"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.gplroute"
        minSdk = 26
        targetSdk = 35
        // 0.1 -> 100, 0.1.2 -> 102, 1.4 -> 10400
        versionCode = (appVersion.split(".").map { it.toInt() } + listOf(0, 0)).let { (a, b, c) -> a * 10000 + b * 100 + c }
        versionName = appVersion
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Bêta distribuée hors Play Store : clé de débogage de la machine qui compile.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Carte OpenStreetMap
    implementation("org.osmdroid:osmdroid-android:6.1.20")
}
