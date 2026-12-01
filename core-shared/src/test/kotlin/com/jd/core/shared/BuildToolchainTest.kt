package com.jd.core.shared

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * ISSUE-NOV10.4-O72: kapt (Kotlin 1.9's `Kapt3GradleSubplugin`) used a Gradle API deprecated for Gradle 9, so
 * annotation processing runs on KSP and Compose on the Kotlin 2 Compose compiler plugin. These checks keep kapt
 * and the old `composeOptions` compiler pin from coming back, and keep KSP and the Compose BOM in step.
 */
class BuildToolchainTest {

    private val modules = listOf("app-sensor", "app-monitor", "core-network", "core-ui", "core-shared")
    private val composeModules = listOf("app-sensor", "app-monitor", "core-ui")

    private fun read(path: String) = File("../$path").readText(Charsets.UTF_8)
    private fun buildScript(module: String) = read("$module/build.gradle.kts")
    private val catalog by lazy { read("gradle/libs.versions.toml") }

    private fun catalogVersion(name: String) = assertNotNull(
        Regex("""(?m)^$name\s*=\s*"([^"]+)"""").find(catalog)?.groupValues?.get(1),
        "libs.versions.toml must declare the version $name"
    )

    @Test
    fun noBuildScriptUsesKapt() {
        val scripts = modules.associateWith { buildScript(it) } + ("root" to read("build.gradle.kts")) + ("catalog" to catalog)
        for ((name, script) in scripts) {
            assertFalse(Regex("""kotlin-kapt|kotlin\.kapt|\bkapt(AndroidTest|Test)?\s*[({]""").containsMatchIn(script), "$name must not use kapt; annotation processors run on KSP (O72)")
        }
    }

    @Test
    fun annotationProcessorsRunOnKsp() {
        for (module in listOf("app-sensor", "app-monitor", "core-network")) {
            val script = buildScript(module)
            assertTrue("id(\"com.google.devtools.ksp\")" in script, "$module must apply the KSP plugin")
            assertTrue("ksp(\"com.google.dagger:hilt-compiler:" in script, "$module must run the Hilt compiler on KSP")
        }
        assertTrue("ksp(\"androidx.room:room-compiler:" in buildScript("app-monitor"), "app-monitor must run the Room compiler on KSP")
    }

    @Test
    fun composeModulesUseTheKotlinComposeCompilerPlugin() {
        for (module in composeModules) {
            val script = buildScript(module)
            assertTrue("id(\"org.jetbrains.kotlin.plugin.compose\")" in script, "$module must apply the Kotlin Compose compiler plugin")
            assertFalse("kotlinCompilerExtensionVersion" in script, "$module must not pin the old Compose compiler; Kotlin 2 brings its own")
        }
    }

    @Test
    fun kotlinIsVersion2AndKspMatchesIt() {
        val kotlin = catalogVersion("kotlin")
        assertTrue(kotlin.substringBefore('.').toInt() >= 2, "Kotlin must be 2.x (O72), found $kotlin")
        assertEquals(kotlin, catalogVersion("jetbrainsKotlinJvm"), "the JVM module must use the same Kotlin as the Android modules")
        val ksp = catalogVersion("ksp")
        assertTrue(ksp.startsWith("$kotlin-"), "KSP $ksp must be the release built for Kotlin $kotlin")
    }

    @Test
    fun everyComposeModuleUsesTheSameBom() {
        val boms = composeModules.associateWith { module ->
            assertNotNull(
                Regex("""compose-bom:([^"]+)"""").find(buildScript(module))?.groupValues?.get(1),
                "$module must take Compose from the BOM"
            )
        }
        assertEquals(1, boms.values.toSet().size, "every Compose module must use one BOM: $boms")
    }
}
