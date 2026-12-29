plugins {
    alias(libs.plugins.android.application) // O189: AGP 9 compiles Kotlin itself (built-in Kotlin), no kotlin-android.
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp) // O72: annotation processing by KSP, not kapt.
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.google.services) // Reads google-services.json for the alarm pushes (ISSUE-NOV10.8-O86).
}

android {
    namespace = "com.jd.app.monitor"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.jd.app.monitor"
        minSdk = 26
        // O352: Android 16's rules (predictive back, no edge-to-edge opt-out, sw600dp resizable), guarded by
        // TargetSdkRulesTest; edge-to-edge (O189) in core-ui's SystemBarsFrame.
        targetSdk = 36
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
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process) // SIMP-NOV22.8-S2: the app's foreground state
    implementation(libs.androidx.lifecycle.runtime.compose) // LocalLifecycleOwner
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core) // material3 no longer brings the icons

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Room
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.room.ktx)

    // Storage & Utilities
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.osmdroid.android)
    implementation(libs.timber)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    // Delivers the pushes before the phone's first unlock (ISSUE-DEC27.16-O354).
    implementation(libs.firebase.messaging.directboot)

    testImplementation(libs.junit)
    testImplementation(libs.mockito.core)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.work.testing)
    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Hilt Testing
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
}
