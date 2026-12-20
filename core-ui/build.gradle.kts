plugins {
    id("com.android.library") // O189: AGP 9 compiles Kotlin itself (built-in Kotlin), no kotlin-android.
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.jd.core.ui"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        // ISSUE-DEC9.6-O225: the shared screens' Compose tests run in this library's own test app.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // ISSUE-NOV25.22-O152: the unit tests read the screen texts from strings.xml (StringsXmlTexts), app-monitor's too.
    sourceSets.getByName("test").kotlin.directories.add("src/testShared/kotlin")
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
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3") // The live setup status' refresh (ISSUE-DEC13.5-O237)

    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
