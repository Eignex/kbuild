package com.eignex.kbuild

import com.eignex.internal.JACOCO_VERSION
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.testing.jacoco.plugins.JacocoPluginExtension
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.tasks.JacocoReport
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

/** Exposes the same JVM coverage tasks on Java and multiplatform projects. */
internal fun Project.configureKbuildCoverage(build: EignexBuildExtension) {
    extensions.getByType(JacocoPluginExtension::class.java).toolVersion = JACOCO_VERSION
    val targets = extensions.findByType(KotlinMultiplatformExtension::class.java)
        ?.targets?.withType(KotlinJvmTarget::class.java)

    // Gradle supplies both tasks and their inputs only when the Java plugin is applied.
    val report = if (targets == null) tasks.named("jacocoTestReport", JacocoReport::class.java)
        else tasks.register("jacocoTestReport", JacocoReport::class.java)
    val verify = if (targets == null) tasks.named("jacocoTestCoverageVerification", JacocoCoverageVerification::class.java)
        else tasks.register("jacocoTestCoverageVerification", JacocoCoverageVerification::class.java)
    val xmlFile = layout.buildDirectory.file("reports/kover/report.xml")
    report.configure {
        reports.xml.required.set(true)
        reports.xml.outputLocation.set(xmlFile)
    }

    // Use only the production compilation. Custom test compilations must not inflate the denominator.
    val coverageTasks = listOf(
        tasks.register("koverXmlReport") to report,
        tasks.register("koverVerify") to verify,
    )
    targets?.all {
        val main = compilations.getByName("main")
        val classes = main.output.classesDirs
        for ((_, task) in coverageTasks) {
            task.configure {
                classDirectories.from(classes)
                sourceDirectories.from(main.allKotlinSourceSets.map { it.kotlin.srcDirs })
            }
        }
    }

    // Wait for the consumer's opt-out and target declarations before adding test dependencies.
    afterEvaluate {
        val active = build.coverageEnabled.get() && (targets == null || targets.isNotEmpty())
        if (!active) {
            tasks.withType(Test::class.java).configureEach {
                extensions.getByType(JacocoTaskExtension::class.java).isEnabled = false
            }
        }
        for ((alias, task) in coverageTasks) {
            alias.configure {
                group = "verification"
                description = "Compatibility alias for ${task.name}."
                enabled = active
                if (active) dependsOn(task)
            }
            task.configure {
                group = "verification"
                if (!active) {
                    enabled = false
                } else if (targets == null) {
                    dependsOn("test")
                } else {
                    for (target in targets) {
                        val test = tasks.named("${target.name}Test", Test::class.java)
                        dependsOn(test)
                        executionData(test.get())
                    }
                }
            }
        }
    }
}
