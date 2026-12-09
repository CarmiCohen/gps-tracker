plugins {
    id("com.android.library") // O189: AGP 9 compiles Kotlin itself (built-in Kotlin), no kotlin-android.
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.jd.core.ui"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core-shared"))
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-compose:1.8.2") // BackHandler in OverlayHeader (SIMP-NOV10.8-S1).
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7") // LocalLifecycleOwner: the teach page's heartbeat only while seen (ISSUE-DEC1.6-O188).
    
    // Compose Dependencies
    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")

    testImplementation("junit:junit:4.13.2")
}
