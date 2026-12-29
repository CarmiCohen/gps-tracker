plugins {
    alias(libs.plugins.android.library) // O189: AGP 9 compiles Kotlin itself (built-in Kotlin), no kotlin-android.
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.jd.core.network"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// O352 (27): socket.io brings a desktop org.json; the unit tests must use Android's (through Robolectric),
// so a test reaching org.json without Robolectric fails instead of passing on the wrong library.
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude(group = "org.json", module = "json")
}

dependencies {
    implementation(project(":core-shared"))
    
    // Core Android & Coroutines
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // Signaling & Networking
    api(libs.socket.io.client) // api: the Socket types are visible to the consumers' tests
    // socket.io's engine.io names okhttp 3; 4.x keeps its API (5.x not tried).
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Logging
    implementation(libs.timber)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // O352 (27): Robolectric runs the wire tests on Android's own org.json, not a desktop copy.
    testImplementation(libs.robolectric)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}
