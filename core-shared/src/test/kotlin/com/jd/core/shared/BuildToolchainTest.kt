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
 * ISSUE-DEC2.0-O189: AGP 9 on Gradle 9 compiles Kotlin itself (built-in Kotlin), so `kotlin-android` must stay
 * out, and it needs KSP 2.3.6+ and Hilt 2.59.2+; it fails on a keep file that does not exist.
 * ISSUE-DEC27.16-O352 (26): every plugin and library version comes from `gradle/libs.versions.toml`, and every
 * catalog entry is used, so the catalog and the build files cannot disagree.
 */
class BuildToolchainTest {

    private val modules = listOf("app-sensor", "app-monitor", "core-network", "core-ui", "core-shared")
    private val composeModules = listOf("app-sensor", "app-monitor", "core-ui")

    private fun read(path: String) = File("../$path").readText(Charsets.UTF_8).removePrefix("﻿").replace("\r\n", "\n")
    private fun buildScript(module: String) = read("$module/build.gradle.kts")
    private val catalog by lazy { read("gradle/libs.versions.toml") }

    private fun version(text: String) = text.substringBefore('-').split('.').map { it.toInt() }

    private fun atLeast(actual: String, minimum: String): Boolean {
        val a = version(actual)
        val m = version(minimum)
        for (i in 0 until maxOf(a.size, m.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = m.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return true
    }

    private fun catalogVersion(name: String) = assertNotNull(
        Regex("""(?m)^$name\s*=\s*"([^"]+)"""").find(catalog)?.groupValues?.get(1),
        "libs.versions.toml must declare the version $name"
    )

    @Test
    fun noBuildScriptUsesKapt() {
        val scripts = modules.associateWith { buildScript(it) } + ("root" to read("build.gradle.kts")) + ("catalog" to catalog)
        for ((name, script) in scripts) {
            assertFalse(Regex("""kotlin-kapt|kotlin\.kapt|legacy-kapt|\bkapt(AndroidTest|Test)?\s*[({]""").containsMatchIn(script), "$name must not use kapt; annotation processors run on KSP (O72)")
        }
    }

    @Test
    fun annotationProcessorsRunOnKsp() {
        for (module in listOf("app-sensor", "app-monitor", "core-network")) {
            val script = buildScript(module)
            assertTrue("alias(libs.plugins.ksp)" in script, "$module must apply the KSP plugin")
            assertTrue("ksp(libs.hilt.compiler)" in script, "$module must run the Hilt compiler on KSP")
        }
        assertTrue("ksp(libs.androidx.room.compiler)" in buildScript("app-monitor"), "app-monitor must run the Room compiler on KSP")
    }

    @Test
    fun composeModulesUseTheKotlinComposeCompilerPlugin() {
        for (module in composeModules) {
            val script = buildScript(module)
            assertTrue("alias(libs.plugins.kotlin.compose)" in script, "$module must apply the Kotlin Compose compiler plugin")
            assertFalse("kotlinCompilerExtensionVersion" in script, "$module must not pin the old Compose compiler; Kotlin 2 brings its own")
        }
    }

    @Test
    fun kotlinIsVersion2AndKspFitsBuiltInKotlin() {
        val kotlin = catalogVersion("kotlin")
        assertTrue(atLeast(kotlin, "2.2.10"), "AGP 9's built-in Kotlin needs KGP 2.2.10 or later, found $kotlin")
        assertEquals(kotlin, catalogVersion("jetbrainsKotlinJvm"), "the JVM module must use the same Kotlin as the Android modules")
        val ksp = catalogVersion("ksp")
        assertFalse('-' in ksp, "KSP $ksp must be a 2.3+ release, no longer tied to one Kotlin version")
        assertTrue(atLeast(ksp, "2.3.6"), "AGP 9's built-in Kotlin needs KSP 2.3.6 or later, found $ksp")
    }

    @Test
    fun agpAndGradleAreVersion9() {
        val agp = catalogVersion("agp")
        assertTrue(atLeast(agp, "9.0.0"), "AGP must be 9.x (O189), found $agp")
        val wrapper = read("gradle/wrapper/gradle-wrapper.properties")
        val gradle = assertNotNull(Regex("""gradle-([\d.]+)-bin\.zip""").find(wrapper)?.groupValues?.get(1), "the wrapper must name a gradle-<version>-bin.zip")
        assertTrue(atLeast(gradle, "9.1.0"), "AGP 9 needs Gradle 9.1 or later, found $gradle")
    }

    @Test
    fun noBuildScriptAppliesKotlinAndroid() {
        val scripts = modules.associateWith { buildScript(it) } + ("root" to read("build.gradle.kts")) + ("catalog" to catalog)
        for ((name, script) in scripts) {
            assertFalse(Regex(""""kotlin-android"|org\.jetbrains\.kotlin\.android|kotlin\.android\)""").containsMatchIn(script), "$name must not apply kotlin-android; AGP 9 compiles Kotlin itself (O189)")
        }
    }

    @Test
    fun hiltIsOneVersionFitForAgp9() {
        val hilt = catalogVersion("hilt")
        assertTrue(atLeast(hilt, "2.59.2"), "AGP 9 needs Hilt 2.59.2 or later, found $hilt")
        for (module in listOf("app-sensor", "app-monitor", "core-network")) {
            val script = buildScript(module)
            assertTrue("implementation(libs.hilt.android)" in script && "alias(libs.plugins.hilt)" in script, "$module must take Hilt $hilt from the catalog")
        }
        assertTrue(Regex("""(?m)^hilt-(android|compiler|android-testing) = \{[^}]*version\.ref = "hilt" }""").findAll(catalog).count() == 3, "every Hilt library must use the catalog's one Hilt version")
    }

    /** ISSUE-DEC27.16-O352 (26): no module names a plugin id or a versioned library; the catalog holds them all. */
    @Test
    fun everyPluginAndLibraryComesFromTheCatalog() {
        // The two exceptions the catalog cannot express: the buildscript's checker and the `@signature` artifact.
        val allowed = setOf("org.codehaus.mojo:animal-sniffer:", "net.sf.androidscents.signature:android-api-level-")
        val scripts = modules.associateWith { buildScript(it) } + ("root" to read("build.gradle.kts"))
        for ((name, script) in scripts) {
            val plugins = assertNotNull(Regex("""(?s)\nplugins \{(.*?)\n}""").find("\n" + script)?.groupValues?.get(1), "$name has no plugins block")
            assertFalse(Regex("""\bid\(""").containsMatchIn(plugins), "$name must apply its plugins by catalog alias")
            val coordinates = Regex(""""([\w.-]+:[\w.-]+:[^"]*)"""").findAll(script).map { it.groupValues[1] }
                .filter { c -> allowed.none { c.startsWith(it) } }.toList()
            assertEquals(emptyList(), coordinates, "$name must take these from the catalog")
        }
    }

    /** ISSUE-DEC27.16-O352 (26): a catalog entry no build file uses is the drift that let it disagree with the builds. */
    @Test
    fun everyCatalogEntryIsUsed() {
        val scripts = (modules.map { buildScript(it) } + read("build.gradle.kts")).joinToString("\n")
        fun section(name: String) = assertNotNull(Regex("""(?s)\[$name]\n(.*?)(\n\[|$)""").find(catalog)?.groupValues?.get(1), "the catalog has no [$name]")
        fun aliases(name: String) = Regex("""(?m)^([\w-]+)\s*=""").findAll(section(name)).map { it.groupValues[1] }.toList()
        for (alias in aliases("libraries")) {
            val accessor = "libs." + alias.replace('-', '.')
            assertTrue(Regex(Regex.escape(accessor) + """\)""").containsMatchIn(scripts), "the library $alias ($accessor) is used by no build file")
        }
        for (alias in aliases("plugins")) {
            assertTrue("alias(libs.plugins.${alias.replace('-', '.')})" in scripts, "the plugin $alias is applied by no build file")
        }
        for (version in aliases("versions")) {
            assertTrue(Regex("""version\.ref = "$version"""").containsMatchIn(catalog), "the version $version is used by no catalog entry")
        }
    }

    @Test
    fun everyNamedKeepFileExists() {
        for (module in modules) {
            for (name in Regex(""""([^"/]+\.pro)"""").findAll(buildScript(module)).map { it.groupValues[1] }) {
                if (name.startsWith("proguard-android")) continue // AGP's own default file
                assertTrue(File("../$module/$name").isFile, "$module names the keep file $name, which does not exist; AGP 9 fails the build")
            }
        }
    }

    /** SIMP-NOV9.3-S1: both release builds run R8 with their own keep file, which keeps readable stack traces. */
    @Test
    fun bothReleaseBuildsRunR8WithTheirKeepFile() {
        for (module in listOf("app-sensor", "app-monitor")) {
            val release = assertNotNull(
                Regex("""(?s)release\s*\{(.*?)\n {8}}""").find(buildScript(module))?.groupValues?.get(1),
                "$module has no release build type"
            )
            assertTrue(Regex("""optimization\s*\{\s*enable\s*=\s*true""").containsMatchIn(release), "$module's release must enable R8")
            assertFalse("isMinifyEnabled = false" in release, "$module's release must not turn R8 off")
            assertTrue("""proguardFiles("proguard-rules.pro")""" in release, "$module's release must use its keep file")
            val rules = read("$module/proguard-rules.pro")
            assertTrue("-keepattributes SourceFile,LineNumberTable" in rules, "$module must keep line numbers for stack traces")
            assertFalse("-dontoptimize" in rules || "-dontshrink" in rules, "$module must not turn R8's work off in its keep file")
        }
        // Firebase builds its registrars by reflection; R8 full mode drops their constructors unless kept.
        assertTrue(
            "-keep class * implements com.google.firebase.components.ComponentRegistrar { public <init>(); }" in read("app-monitor/proguard-rules.pro"),
            "app-monitor must keep the Firebase registrars' constructors"
        )
    }

    @Test
    fun everyComposeModuleUsesTheSameBom() {
        val boms = composeModules.associateWith { module ->
            "platform(libs.androidx.compose.bom)" in buildScript(module)
        }
        assertEquals(composeModules.associateWith { true }, boms, "every Compose module must take Compose from the catalog's one BOM")
    }
}
