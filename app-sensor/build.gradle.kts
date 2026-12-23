plugins {
    id("com.android.application") // O189: AGP 9 compiles Kotlin itself (built-in Kotlin), no kotlin-android.
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp") // O72: annotation processing by KSP, not kapt.
    id("kotlinx-serialization")
    id("dagger.hilt.android.plugin")
}

android {
    namespace = "com.jd.app.sensor"
    compileSdk = 35
    // ISSUE-NOV25.22-O152: the unit tests read core-ui's step texts from strings.xml (StringsXmlTexts).
    sourceSets.getByName("test").kotlin.directories.add("../core-ui/src/testShared/kotlin")

    defaultConfig {
        applicationId = "com.jd.app.sensor"
        minSdk = 26
        targetSdk = 35 // O189: edge-to-edge enforced, see core-ui's SystemBarsFrame.
        versionCode = providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()

        testInstrumentationRunner = "com.jd.app.sensor.HiltTestRunner"
    }

    buildTypes {
        release {
            // SIMP-NOV9.3-S1: R8 shrinks, optimises and obfuscates code and resources (AGP 9.3 DSL).
            optimization {
                enable = true
            }
            proguardFiles("proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    // ISSUE-DEC23.2-O272: English and Hebrew, as the Monitor, offered in Android's per-app language settings.
    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "iw")
    }
}

dependencies {
    implementation(project(":core-network"))
    implementation(project(":core-ui"))
    implementation(project(":core-shared"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.10.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7") // LocalLifecycleOwner
    implementation("androidx.activity:activity-compose:1.8.2")

    implementation("androidx.datastore:datastore-preferences:1.0.0")
    implementation("com.google.android.gms:play-services-location:21.0.1")

    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    
    implementation("com.google.dagger:hilt-android:2.60.1")
    ksp("com.google.dagger:hilt-compiler:2.60.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")

    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:rules:1.5.0")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation("com.google.dagger:hilt-android-testing:2.60.1")
    kspAndroidTest("com.google.dagger:hilt-compiler:2.60.1")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
