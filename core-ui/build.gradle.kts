plugins {
    alias(libs.plugins.android.library) // O189: AGP 9 compiles Kotlin itself (built-in Kotlin), no kotlin-android.
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.jd.core.ui"
    compileSdk = 37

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
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose) // BackHandler in OverlayHeader (SIMP-NOV10.8-S1).
    implementation(libs.androidx.lifecycle.runtime.compose) // LocalLifecycleOwner: the teach page's heartbeat only while seen (ISSUE-DEC1.6-O188).

    // Compose Dependencies
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core) // material3 no longer brings the icons
    implementation(libs.androidx.compose.animation)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test) // The live setup status' refresh (ISSUE-DEC13.5-O237)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    // Compose ui-test alone brings an older Espresso that fails on API 37 (InputManager.getInstance is gone).
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
