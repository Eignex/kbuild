package com.eignex

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

/** Exercises the coverage entry points used by downstream CI with real JVM tests. */
class CoverageTest {
    @ParameterizedTest
    @ValueSource(strings = ["jvm", "kmp", "cli"])
    fun `legacy report runs JVM tests and covers production sources`(plugin: String, @TempDir dir: File) {
        val multiplatform = plugin != "jvm"
        val test = if (multiplatform) "jvmTest" else "test"
        val probe = probe(dir, """
            plugins { id("com.eignex.$plugin") }
            eignexBuild { usePlatformDependencies.set(false) }
            ${if (plugin != "cli") "eignexPublish { publish.set(false) }" else "eignexCli { mainClass = \"example.MainKt\" }"}
            ${if (multiplatform) "kotlin { jvm() }" else ""}
            tasks.named<Test>("$test") { useJUnitPlatform() }
            dependencies {
                "${test}Implementation"("org.junit.jupiter:junit-jupiter:6.1.3")
                "${test}RuntimeOnly"("org.junit.platform:junit-platform-launcher:6.1.3")
            }
        """)
        val main = if (multiplatform) "jvmMain" else "main"
        val shared = if (multiplatform) "commonMain" else "main"
        probe.write("src/$shared/kotlin/example/Common.kt", "package example\nfun sum(a: Int, b: Int) = a + b\n")
        probe.write("src/$main/kotlin/example/Api.kt", "package example\nfun answer() = sum(40, 2)\n")
        probe.write("src/$test/kotlin/example/ApiTest.kt", """
            package example
            class ApiTest {
                @org.junit.jupiter.api.Test
                fun computes() { check(answer() == 42) }
            }
        """)
        val args = arrayOf("koverXmlReport", "koverVerify", "--configuration-cache")
        val result = probe.build(*args)
        result.assertOutcome(":$test", TaskOutcome.SUCCESS)
        result.assertOutcome(":jacocoTestReport", TaskOutcome.SUCCESS)
        result.assertOutcome(":jacocoTestCoverageVerification", TaskOutcome.SUCCESS)
        val xml = probe.file("build/reports/kover/report.xml").readText()
        for (file in listOf("Common.kt", "Api.kt")) {
            val source = xml.substringAfter("<sourcefile name=\"$file\">", "").substringBefore("</sourcefile>")
            assertTrue("""type="LINE" missed="0" covered="1"""" in source) { xml }
        }
        assertFalse("ApiTest.kt" in xml)
        assertTrue("Reusing configuration cache" in probe.build(*args).output)
    }

    @Test
    fun `projects without a JVM target skip coverage`(@TempDir dir: File) {
        val probe = probe(dir, """
            plugins { id("com.eignex.kmp") }
            eignexPublish { publish.set(false) }
            kotlin { js { nodejs() } }
        """)
        val result = probe.build("koverXmlReport", "jacocoTestReport")
        result.assertOutcome(":koverXmlReport", TaskOutcome.SKIPPED)
        result.assertOutcome(":jacocoTestReport", TaskOutcome.SKIPPED)
        assertNull(result.task(":jsNodeTest"))
    }

    @Test
    fun `coverage opt out disables instrumentation and skips legacy reports`(@TempDir dir: File) {
        val probe = kmpProbe(dir, """
            eignexBuild { coverageEnabled.set(false) }
            afterEvaluate {
                val test = tasks.named<Test>("jvmTest").get()
                check(!test.extensions.getByType<org.gradle.testing.jacoco.plugins.JacocoTaskExtension>().isEnabled)
            }
        """)
        val result = probe.build("koverXmlReport")
        result.assertOutcome(":koverXmlReport", TaskOutcome.SKIPPED)
        assertNull(result.task(":jvmTest"))
        assertNull(result.task(":jacocoTestReport"))
    }
}
