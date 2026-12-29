import org.codehaus.mojo.animal_sniffer.ClassListBuilder
import org.codehaus.mojo.animal_sniffer.SignatureChecker
import org.codehaus.mojo.animal_sniffer.logging.Logger as SnifferLogger

buildscript {
    repositories { mavenCentral() }
    // ISSUE-DEC2.0-O189: the animal-sniffer checker itself; its Gradle plugin uses an API Gradle 11 removes.
    dependencies { classpath("org.codehaus.mojo:animal-sniffer:1.29.2") }
}

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

val androidApiSignature = configurations.dependencyScope("androidApiSignature")
val androidApiSignatureFile = configurations.resolvable("androidApiSignatureFile") { extendsFrom(androidApiSignature.get()) }

dependencies {
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)

    // SIMP-NOV6.0-S1: the Android API of the apps' minSdk (26), see androidApiCheck below. Not in the catalog:
    // a `@signature` artifact (as the buildscript's checker, which the catalog's accessors cannot reach).
    add(androidApiSignature.name, "net.sf.androidscents.signature:android-api-level-26:8.0.0_r2@signature")

    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
}

/**
 * SIMP-NOV6.0-S1 (ISSUE-NOV6.0-O25): this module compiles against the JDK, and lint runs no API check on a JVM
 * module, so a JDK call that Android 26 lacks (O25: MappedByteBuffer.force(int, int), position(int)) built cleanly.
 * This checks the compiled main classes against the API 26 signature and fails on any such call. References to
 * the module's own classes and its libraries are not checked (the same rule as animal-sniffer's Ant task).
 */
abstract class AndroidApiCheck : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val classes: ConfigurableFileCollection
    @get:Classpath abstract val libraries: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val signature: ConfigurableFileCollection
    @get:OutputFile abstract val result: RegularFileProperty

    @TaskAction
    fun check() {
        val log = object : SnifferLogger {
            override fun info(message: String) = logger.info(message)
            override fun info(message: String, t: Throwable) = logger.info(message, t)
            override fun debug(message: String) = logger.debug(message)
            override fun debug(message: String, t: Throwable) = logger.debug(message, t)
            override fun warn(message: String) = logger.warn(message)
            override fun warn(message: String, t: Throwable) = logger.warn(message, t)
            override fun error(message: String) = logger.error(message)
            override fun error(message: String, t: Throwable) = logger.error(message, t)
        }
        val classDirs = classes.files.filter { it.exists() }
        val notChecked = ClassListBuilder(log).apply { (classDirs + libraries.files.filter { it.exists() }).forEach { process(it) } }.packages
        val checker = signature.singleFile.inputStream().use { SignatureChecker(it, notChecked, log) }
        checker.setSourcePath(sources.files.filter { it.isDirectory }) // for the file and line of each error
        classDirs.forEach { checker.process(it) }
        if (checker.isSignatureBroken) throw GradleException("core-shared calls an API missing from Android API level 26 (see the errors above)")
        result.get().asFile.writeText("no call outside Android API level 26\n")
    }
}

// The jar (used by every app build) and the unit tests depend on it. AndroidMinSdkSignatureTest keeps the
// signature's level equal to the minSdk of every module using this one.
val apiCheck = tasks.register<AndroidApiCheck>("androidApiCheck") {
    classes.from(sourceSets.main.map { it.output.classesDirs })
    libraries.from(sourceSets.main.map { it.compileClasspath })
    sources.from(sourceSets.main.map { it.allSource.sourceDirectories })
    signature.from(androidApiSignatureFile)
    result.set(layout.buildDirectory.file("androidApiCheck/result.txt"))
}
tasks.jar { dependsOn(apiCheck) }

// TrackingDocumentIntegrityTest (ISSUE-NOV8.2-O46), VersionSourceTest (SIMP-NOV7.0-S1), BaselineIndexTest
// (ISSUE-NOV8.5-O47), AndroidMinSdkSignatureTest (SIMP-NOV6.0-S1) and BuildToolchainTest (ISSUE-NOV10.4-O72) read these
// files and the git tags, so a change
// to one, or a moved tag, must re-run the tests.
tasks.test {
    dependsOn(apiCheck)
    inputs.files(
        rootProject.file("DOCS/issues.md"),
        rootProject.file("STATUS/RESOLUTION_ARCHIVE.md"),
        rootProject.file("STATUS/SOT_MASTER_REQUIREMENTS.md"),
        rootProject.file("STATUS/BASELINE/INDEX.md"),
        rootProject.file("DOCS/issue_details.md"),
        rootProject.file("DOCS/operational_notes.md"),
        rootProject.file(".git/packed-refs"),
        rootProject.fileTree(".git/refs/tags"),
        rootProject.file("gradle.properties"),
        rootProject.file("gradle/libs.versions.toml"),
        rootProject.file("gradle/wrapper/gradle-wrapper.properties"),
        rootProject.file("build.gradle.kts"),
        rootProject.file("app-monitor/build.gradle.kts"),
        rootProject.file("app-sensor/build.gradle.kts"),
        rootProject.file("core-network/build.gradle.kts"),
        rootProject.file("core-ui/build.gradle.kts"),
        rootProject.file("core-shared/build.gradle.kts"),
        rootProject.file("TESTS/record_demo.ps1"),
        rootProject.file("TESTS/push_seat_model.ps1"),
        rootProject.file("TESTS/pull_background.ps1")
    ).withPropertyName("trackingDocuments").withPathSensitivity(PathSensitivity.RELATIVE)
}

// ISSUE-DEC1.6-O188: the offline evaluation of RECORDINGS/, run by TESTS/evaluate_recordings.ps1.
tasks.register<JavaExec>("evaluateRecordings") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.jd.core.shared.RecordingEvaluationKt")
    args(rootProject.file("RECORDINGS").absolutePath)
}

// ISSUE-DEC1.6-O188: a still sitter against an empty seat by tiny movements, an offline probe of RECORDINGS/.
tasks.register<JavaExec>("probeStillSitter") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.jd.core.shared.StillSitterProbeKt")
    args(rootProject.file("RECORDINGS").absolutePath)
}

// ISSUE-DEC1.6-O188: a sit against a stand-up by the movement's most significant part, an offline probe of RECORDINGS/.
tasks.register<JavaExec>("probeMovementDirection") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.jd.core.shared.MovementDirectionProbeKt")
    args(rootProject.file("RECORDINGS").absolutePath)
}

// ISSUE-DEC1.6-O188: which measures of a movement's own shape tell the still confused labels apart, an offline probe of RECORDINGS/.
tasks.register<JavaExec>("probeMovementShape") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.jd.core.shared.MovementShapeProbeKt")
    args(rootProject.file("RECORDINGS").absolutePath)
}

// ISSUE-DEC9.7-O227: the per-hour summary of the Sensor's background log, run by TESTS/pull_background.ps1.
tasks.register<JavaExec>("summarizeBackground") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.jd.core.shared.BackgroundSummary")
    args(rootProject.file("RECORDINGS").absolutePath)
}
