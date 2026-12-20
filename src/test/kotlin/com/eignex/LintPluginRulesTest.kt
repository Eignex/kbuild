package com.eignex

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

/**
 * TestKit harness that materializes a Gradle project applying com.eignex.lint and asserts detekt
 * reports the expected finding. One test per rule we want to lock in, each asserting the whole
 * finding (position and rule), so a rule that fires for the wrong reason still fails.
 */
class LintPluginRulesTest {

    @ParameterizedTest
    @ValueSource(strings = ["check", "lintDocs", "detektMain"])
    fun `verification reports formatting violations without editing sources`(task: String, @TempDir dir: File) {
        val probe = lintProbe(dir)
        val original = "internal class Unformatted  \n"
        val source = probe.write("src/main/kotlin/Unformatted.kt", original)

        val result = probe.buildAndFail(task)

        assertTrue("[NoTrailingSpaces]" in result.output) { result.output }
        assertEquals(original, source.readText())
        assertNull(result.task(":formatKotlin"))
    }

    @Test
    fun `formatting corrects whitespace without running semantic rules or reusing cached edits`(@TempDir dir: File) {
        val probe = lintProbe(dir)
        val original = "public class Unformatted  \n"
        val source = probe.write("src/main/kotlin/Unformatted.kt", original)

        probe.build("formatKotlin", "--build-cache", "--configuration-cache")
        assertEquals("public class Unformatted\n", source.readText())
        source.writeText(original)

        val result = probe.build("formatKotlin", "--build-cache", "--configuration-cache")

        assertTrue("Reusing configuration cache" in result.output) { result.output }
        result.assertOutcome(":formatKotlin", TaskOutcome.SUCCESS)
        assertEquals("public class Unformatted\n", source.readText())
    }

    @Test
    fun `formatting preserves compact argument lists parameters and when branches`(@TempDir dir: File) {
        val probe = lintProbe(dir)
        val original = """
            internal class Coordinates(val x: Int,
                val y: Int)

            internal fun values(flag: Boolean,
                alternate: Boolean): List<Int> {
                val values = listOf(1, 2,
                    3, 4)
                val fallback = if (flag) listOf(5, 6)
                else listOf(7, 8)
                return when (flag || alternate) {
                    true -> {
                        values
                    }
                    false -> fallback
                }
            }
        """.trimIndent() + "\n"
        val source = probe.write("src/main/kotlin/Coordinates.kt", original)

        probe.build("formatKotlin")
        probe.build("check", "lintDocs")

        assertEquals(original, source.readText())
    }

    @Test
    fun `a root detekt config can override the shared formatting rules`(@TempDir dir: File) {
        val probe = lintProbe(dir)
        probe.write("detekt.yml", """
            ktlint:
              TrailingCommaOnCallSite:
                active: true
        """.trimIndent() + "\n")
        val source = probe.write("src/main/kotlin/Values.kt", """
            internal val values = listOf(
                1,
                2
            )
        """.trimIndent() + "\n")

        probe.build("formatKotlin")

        assertTrue("    2,\n" in source.readText()) { source.readText() }
        probe.build("check")
    }

    @Test
    fun `a fully qualified call is reported by detektMain`(@TempDir dir: File) {
        val probe = lintProbe(dir)
        probe.write(
            "src/main/kotlin/HasFqn.kt",
            """
            /** Builds a list. */
            public fun build(): List<String> = kotlin.collections.listOf("x")
            """.trimIndent() + "\n"
        )

        // UnnecessaryFullyQualifiedName needs type resolution, which only detektMain has.
        probe.assertDetektReports(
            task = "detektMain",
            at = "HasFqn.kt:2:36",
            rule = "UnnecessaryFullyQualifiedName"
        )
    }

    @Test
    fun `an undocumented public class is reported by detektMain`(@TempDir dir: File) {
        val probe = lintProbe(dir)
        probe.write("src/main/kotlin/Undocumented.kt", "public class Undocumented\n")

        probe.assertDetektReports(
            task = "detektMain",
            at = "Undocumented.kt:1:14",
            rule = "UndocumentedPublicClass"
        )
    }

    @Test
    fun `a KDoc sentence without terminating punctuation is reported by detektMain`(@TempDir dir: File) {
        val probe = lintProbe(dir)
        probe.write(
            "src/main/kotlin/BadSentence.kt",
            """
            /** A KDoc without a terminating period */
            public class BadSentence
            """.trimIndent() + "\n"
        )

        probe.assertDetektReports(
            task = "detektMain",
            at = "BadSentence.kt:1:4",
            rule = "EndOfSentenceFormat"
        )
    }

    @Test
    fun `a deprecated KDoc block tag is reported by detektMain`(@TempDir dir: File) {
        val probe = lintProbe(dir)
        probe.write(
            "src/main/kotlin/UsesDeprecatedTag.kt",
            """
            /**
             * Uses the deprecated KDoc tag.
             *
             * @deprecated use something else.
             */
            public class UsesDeprecatedTag
            """.trimIndent() + "\n"
        )

        probe.assertDetektReports(
            task = "detektMain",
            at = "UsesDeprecatedTag.kt:1:1",
            rule = "DeprecatedBlockTag"
        )
    }

    @Test
    fun `detekt regenerates its config when the configuration cache is reused after build is cleared`(
        @TempDir dir: File,
    ) {
        val probe = lintProbe(dir)
        // A clean source file: internal (no undocumented-public rules) and nothing for the
        // style/comment rules to fire on.
        probe.write("src/main/kotlin/Clean.kt", "internal class Clean\n")

        // First run stores the configuration cache and writes the generated detekt config.
        probe.build("detektMain", "--configuration-cache")

        // Simulate a fresh CI runner that restored only the Gradle home: the project-local
        // configuration cache (.gradle/) survives, but build/ does not, and neither does the
        // generated config inside it.
        probe.file("build").deleteRecursively()

        // The reuse run skips configuration, so the config must be regenerated by a task.
        val result = probe.build("detektMain", "--configuration-cache")

        assertTrue("Reusing configuration cache" in result.output) {
            "expected the second run to reuse the configuration cache, got:\n${result.output}"
        }
        result.assertOutcome(":writeEignexDetektConfig", TaskOutcome.SUCCESS)
        result.assertOutcome(":detektMain", TaskOutcome.SUCCESS)
        assertTrue(probe.file("build/tmp/eignex-detekt.yml").isFile) {
            "expected the detekt config to be regenerated, got:\n${result.output}"
        }
    }

    @Test
    fun `the built-in Eignex config can be disabled`(@TempDir dir: File) {
        val probe = lintProbe(dir, "eignexLint { useEignexConfig.set(false) }")

        probe.build("writeEignexDetektConfig")

        assertTrue(probe.file("build/tmp/eignex-detekt.yml").readText().isEmpty())
    }

    @Test
    fun `lint tasks can be disabled`(@TempDir dir: File) {
        val result = lintProbe(dir, "eignexLint { enabled.set(false) }").build("detektMain")

        result.assertOutcome(":detektMain", TaskOutcome.SKIPPED)
    }

    @ParameterizedTest
    @ValueSource(strings = ["eignexBuild { lintEnabled.set(false) }", "eignexLint { enabled.set(false) }"])
    fun `both lint switches disable formatting and documentation checks without disabling publication`(
        optOut: String, @TempDir dir: File,
    ) {
        val probe = kmpProbe(dir, optOut)
        val original = "internal class Unformatted  \n"
        val source = probe.write("src/commonMain/kotlin/Unformatted.kt", original)
        val result = probe.build("formatKotlin", "lintDocs", "checkKdoc", "checkNativeSafeTestNames", "--configuration-cache")
        for (task in listOf("formatKotlin", "lintDocs", "checkKdoc", "checkNativeSafeTestNames")) {
            result.assertOutcome(":$task", TaskOutcome.SKIPPED)
        }
        assertEquals(original, source.readText())
        assertNull(result.task(":dokkaGenerate"))
        assertNull(result.task(":detektCommonMainSourceSet"))
        assertTrue(":dokkaGeneratePublicationHtml" in probe.build("dokkaGenerate", "--dry-run").output)
    }

    @Test
    fun `every source file is analysed by exactly one detekt task`(@TempDir dir: File) {
        val probe = lintProbe(dir)
        probe.write("src/main/kotlin/Clean.kt", "internal class Clean\n")

        val result = probe.build("check")

        result.assertOutcome(":detekt", TaskOutcome.SKIPPED)
        assertNull(result.task(":detektMainSourceSet")) { result.output }
        result.assertOutcome(":detektMain", TaskOutcome.SUCCESS)
    }

    @Test
    fun `every source file is analysed by exactly one detekt task on multiplatform`(@TempDir dir: File) {
        val result = kmpProbe(dir).build("detekt", "detektCommonMainSourceSet")

        result.assertOutcome(":detekt", TaskOutcome.SKIPPED)
        result.assertOutcome(":detektCommonMainSourceSet", TaskOutcome.SUCCESS)
    }

    /**
     * Fails [task] and asserts detekt reported [rule] at [at] (a `file:line:col` position).
     *
     * The finding's prose is deliberately not asserted: it is the detekt engine's wording and
     * changes on upgrades, whereas the position and rule id are what these tests lock in.
     */
    private fun GradleProbe.assertDetektReports(task: String, at: String, rule: String) {
        val result = buildAndFail(task)

        result.assertOutcome(":$task", TaskOutcome.FAILED)
        val reported = result.output.lineSequence().any { line ->
            val finding = line.trimEnd()
            "$at " in finding && finding.endsWith("[$rule]")
        }
        assertTrue(reported) { "expected detekt to report [$rule] at $at, got:\n${result.output}" }
    }
}
