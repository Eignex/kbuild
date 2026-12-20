package com.eignex

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * TestKit harness for com.eignex.jvm. The plugin's whole job is composition: it pulls in publish
 * and lint, wires the sources/javadoc jars a Central release needs, and pins the test framework.
 * The tests here assert that each of those survived, not how the composition is written.
 */
class JvmPluginTest {

    @Test
    fun `Dokka source links use the configured ref and module directory and respect overrides`(@TempDir dir: File) {
        val probe = probe(dir, """
            plugins { id("com.eignex.jvm") }
            eignexPublish {
                publish.set(false)
                githubRepo.set("Eignex/repository")
                dokkaSourceLinkRef.set("v1.2.3")
            }
            afterEvaluate {
                val link = dokka.dokkaSourceSets.getByName("main").sourceLinks.single()
                check(link.localDirectory.get().asFile == projectDir.resolve("src"))
                check(link.remoteUrl.get().toString() == "https://github.com/Eignex/repository/blob/v1.2.3/src")
                check(link.remoteLineSuffix.get() == "#L")
            }
        """)
        probe.file("settings.gradle.kts").appendText("include(\"lib\")\n")
        probe.write("lib/build.gradle.kts", """
            plugins { id("com.eignex.kmp") }
            kotlin { jvm() }
            eignexPublish {
                publish.set(false)
                githubRepo.set("Eignex/repository")
                dokkaSourceLinkRef.set("main")
            }
            dokka.dokkaSourceSets.named("jvmMain") {
                sourceLink { remoteUrl("https://example.org/custom") }
            }
            afterEvaluate {
                val sets = dokka.dokkaSourceSets
                val link = sets.getByName("commonMain").sourceLinks.single()
                check(link.localDirectory.get().asFile == projectDir.resolve("src"))
                check(link.remoteUrl.get().toString() == "https://github.com/Eignex/repository/blob/main/lib/src")
                check(sets.getByName("jvmMain").sourceLinks.single().remoteUrl.get().toString() == "https://example.org/custom")
            }
        """.trimIndent())
        probe.build("help", "--configuration-cache")
    }

    // Central rejects a release without sources and javadoc jars, and an empty javadoc jar passes
    // that check while being useless, hence the dokka dependency.
    @Test
    fun `publishing pulls in the sources jar and a dokka-built javadoc jar`(@TempDir dir: File) {
        val output = writeProbe(dir)
            .build("publishMavenJavaPublicationToLocalStagingRepository", "--dry-run").output
        assertTrue(":sourcesJar SKIPPED" in output) { "expected a sources jar, got:\n$output" }
        assertTrue(":javadocJar SKIPPED" in output) { "expected a javadoc jar, got:\n$output" }
        assertTrue(":dokkaGenerate SKIPPED" in output) {
            "expected the javadoc jar to be built from dokka, got:\n$output"
        }
    }

    @Test
    fun `check runs detekt and the tests`(@TempDir dir: File) {
        val output = writeProbe(dir).build("check", "--dry-run").output
        // com.eignex.lint is applied by this plugin, so a jvm module gets the rules for free.
        assertTrue(":detektMain SKIPPED" in output) { "expected detekt in the check graph, got:\n$output" }
        assertTrue(":test SKIPPED" in output) { output }
    }

    @Test
    fun `the platform bom is on the compile and test classpaths`(@TempDir dir: File) {
        val probe = writeProbe(dir)
        val compile = probe.build("dependencies", "--configuration", "compileClasspath").output
        assertTrue("com.eignex:kbuild-platform" in compile) { compile }
        val test = probe.build("dependencies", "--configuration", "testCompileClasspath").output
        assertTrue("com.eignex:kbuild-platform" in test) { test }
    }

    @Test
    fun `platform dependencies can be disabled`(@TempDir dir: File) {
        val probe = writeProbe(
            dir,
            buildBlock = "eignexBuild { usePlatformDependencies.set(false) }",
        )
        val compile = probe.build("dependencies", "--configuration", "compileClasspath").output
        assertTrue("com.eignex:kbuild-platform" !in compile) { compile }
    }

    @Test
    fun `platform coordinates and kotlin test dependency are configurable`(@TempDir dir: File) {
        val probe = writeProbe(
            dir,
            buildBlock = """
                eignexBuild {
                    platformGroup.set("org.example")
                    platformArtifact.set("example-bom")
                    platformVersion.set("1.2.3")
                    useKotlinTestDependency.set(false)
                }
            """.trimIndent(),
        )
        val compile = probe.build("dependencies", "--configuration", "compileClasspath").output
        val test = probe.build("dependencies", "--configuration", "testCompileClasspath").output
        assertTrue("org.example:example-bom:1.2.3" in compile) { compile }
        assertTrue("org.example:example-bom:1.2.3" in test) { test }
        assertTrue("org.jetbrains.kotlin:kotlin-test" !in test) { test }
    }

    @Test
    fun `Maven Central can be disabled`(@TempDir dir: File) {
        val probe = writeProbe(
            dir,
            buildBlock = """
                eignexBuild { useMavenCentral.set(false) }
                tasks.register("printRepositories") {
                    doLast { println(repositories.map { it.name }) }
                }
            """.trimIndent(),
        )
        val output = probe.build("printRepositories").output
        assertTrue("MavenRepo" !in output && "MavenCentral" !in output) { output }
    }

    @Test
    fun `lint can be disabled for a JVM project`(@TempDir dir: File) {
        val result = writeProbe(
            dir,
            buildBlock = "eignexBuild { lintEnabled.set(false) }",
        ).build("detekt")
        result.assertOutcome(":detekt", TaskOutcome.SKIPPED)
    }

    @Test
    fun `Kover can be disabled for a JVM project`(@TempDir dir: File) {
        val result = writeProbe(
            dir,
            buildBlock = "eignexBuild { koverEnabled.set(false) }",
        ).build("koverVerify")
        result.assertOutcome(":koverVerify", TaskOutcome.SKIPPED)
    }

    // The only test in this class that runs a real build. Gradle's default runner is JUnit 4, so
    // without useJUnitPlatform a Jupiter test is simply never discovered, a failure mode that is
    // invisible to any configuration-time assertion.
    @Test
    fun `the test task discovers jupiter tests`(@TempDir dir: File) {
        val probe = writeProbe(
            dir,
            // Version pinned here because the probe resolves against a stub platform BOM; the real
            // com.eignex:kbuild-platform constrains junit for consumers.
            extraDependencies = """
            dependencies {
                "testImplementation"("org.junit.jupiter:junit-jupiter:6.1.3")
                "testRuntimeOnly"("org.junit.platform:junit-platform-launcher:6.1.3")
            }
            """.trimIndent(),
        )
        probe.write(
            "src/test/kotlin/com/example/SampleTest.kt",
            """
            package com.example

            import org.junit.jupiter.api.Test
            import kotlin.test.assertEquals

            internal class SampleTest {
                @Test
                fun runs() = assertEquals(2, greeting().length)
            }
            """.trimIndent() + "\n"
        )

        probe.build("test")

        // The result XML, not the log: with JUnit 4 the task still succeeds having discovered
        // nothing, and the class name shows up in compiler output either way.
        val results = probe.file("build/test-results/test/TEST-com.example.SampleTest.xml")
        assertTrue(results.isFile) {
            "expected the jupiter test to be executed, found ${probe.file("build/test-results/test").list()?.toList()}"
        }
        assertTrue("""tests="1" skipped="0" failures="0" errors="0"""" in results.readText()) {
            results.readText()
        }
    }

    private fun writeProbe(
        dir: File,
        extraDependencies: String = "",
        buildBlock: String = "",
    ): GradleProbe = probe(
        dir,
        """
        plugins {
            id("com.eignex.jvm")
        }
        ${writeFakePlatformRepo(dir)}
        $buildBlock
        eignexPublish {
            description.set("A probe module.")
            githubRepo.set("Eignex/probe")
        }
        $extraDependencies
        """
    ).apply {
        // Documented and internal: com.eignex.lint's KDoc rules apply to this source too.
        write(
            "src/main/kotlin/com/example/Sample.kt",
            "package com.example\n\n/** Returns a greeting. */\ninternal fun greeting(): String = \"hi\"\n"
        )
    }
}
