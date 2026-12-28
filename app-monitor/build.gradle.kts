plugins {
    id("com.android.application") // O189: AGP 9 compiles Kotlin itself (built-in Kotlin), no kotlin-android.
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp") // O72: annotation processing by KSP, not kapt.
    id("kotlinx-serialization")
    id("dagger.hilt.android.plugin")
    id("com.google.gms.google-services") // Reads google-services.json for the alarm pushes (ISSUE-NOV10.8-O86).
}

android {
    namespace = "com.jd.app.monitor"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jd.app.monitor"
        minSdk = 26
        targetSdk = 35 // O189: edge-to-edge enforced, see core-ui's SystemBarsFrame.
        versionCode = providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()

        manifestPlaceholders["appLabel"] = "GPS Monitor"
        testInstrumentationRunner = "com.jd.app.monitor.HiltTestRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            // SIMP-NOV9.3-S1: R8 shrinks, optimises and obfuscates code and resources (AGP 9.3 DSL).
            optimization {
                enable = true
            }
            proguardFiles("proguard-rules.pro")
        }
        // ISSUE-DEC17.8-O253: a second Monitor beside the first on one phone, following another Sensor, with its own
        // settings, pairing, data and notifications; its files carry the letter B (monitorCopyLetter).
        create("releaseB") {
            initWith(getByName("release"))
            applicationIdSuffix = ".b"
            manifestPlaceholders["appLabel"] = "GPS Monitor B"
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    // ISSUE-NOV25.22-O152: English and Hebrew only, offered in Android's per-app language settings.
    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "iw")
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    // ISSUE-NOV25.22-O152: the unit tests read the screen texts from strings.xml (StringsXmlTexts).
    sourceSets.getByName("test").kotlin.directories.add("../core-ui/src/testShared/kotlin")
}

dependencies {
    implementation(project(":core-ui"))
    implementation(project(":core-shared"))
    implementation(project(":core-network"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7") // SIMP-NOV22.8-S2: the app's foreground state
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7") // LocalLifecycleOwner
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.8.2")
    
    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    
    // Hilt
    implementation("com.google.dagger:hilt-android:2.60.1")
    ksp("com.google.dagger:hilt-compiler:2.60.1")
    implementation("androidx.hilt:hilt-work:1.2.0")
    ksp("androidx.hilt:hilt-compiler:1.2.0")

    // Room
    implementation("androidx.room:room-runtime:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")

    // Storage & Utilities
    implementation("androidx.datastore:datastore-preferences:1.0.0")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("org.osmdroid:osmdroid-android:6.1.18")
    implementation("com.jakewharton.timber:timber:5.0.1")

    // Firebase
    implementation(platform("com.google.firebase:firebase-bom:32.7.2"))
    implementation("com.google.firebase:firebase-messaging-ktx")
    // Delivers the pushes before the phone's first unlock (ISSUE-DEC27.16-O354).
    implementation("com.google.firebase:firebase-messaging-directboot")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.11.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation("androidx.work:work-testing:2.9.0")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Hilt Testing
    androidTestImplementation("com.google.dagger:hilt-android-testing:2.60.1")
    kspAndroidTest("com.google.dagger:hilt-compiler:2.60.1")
}
