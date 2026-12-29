plugins {
    alias(libs.plugins.android.application) // O189: AGP 9 compiles Kotlin itself (built-in Kotlin), no kotlin-android.
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp) // O72: annotation processing by KSP, not kapt.
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.jd.app.sensor"
    compileSdk = 37
    // ISSUE-NOV25.22-O152: the unit tests read core-ui's step texts from strings.xml (StringsXmlTexts).
    sourceSets.getByName("test").kotlin.directories.add("../core-ui/src/testShared/kotlin")

    defaultConfig {
        applicationId = "com.jd.app.sensor"
        minSdk = 26
        // O352: Android 16's rules (predictive back, no edge-to-edge opt-out, sw600dp resizable), guarded by
        // TargetSdkRulesTest; edge-to-edge (O189) in core-ui's SystemBarsFrame.
        targetSdk = 36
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
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)

    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose) // LocalLifecycleOwner
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.play.services.location)

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core) // material3 no longer brings the icons
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
