plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.festmesh"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.festmesh"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    // UI (Jetpack Compose)
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Offline phone-to-phone link (Bluetooth / BLE / Wi-Fi, no internet)
    implementation("com.google.android.gms:play-services-nearby:19.3.0")

    // GPS
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // QR codes for joining a group
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    // Frosted-glass blur behind floating panels (Night Glass look). 1.1.1 is the newest release that keeps Kotlin 2.0.21 and Compose 1.7.6 (1.2+ pulls in a newer Kotlin stdlib).
    implementation("dev.chrisbanes.haze:haze:1.1.1")
}
