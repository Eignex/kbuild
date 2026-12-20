import com.eignex.kbuild.getOrCreateEignexBuildExtension
import com.eignex.kbuild.configureKbuildCoverage
import com.eignex.kbuild.configureKbuildJvm
import com.eignex.kbuild.createKbuildPlatformConfiguration

plugins {
    kotlin("jvm")
    id("org.jetbrains.dokka")
    jacoco
}

val eignexBuild = project.getOrCreateEignexBuildExtension()
configureKbuildCoverage(eignexBuild)

apply(plugin = "com.eignex.publish")
apply(plugin = "com.eignex.lint")

kotlin {
}

// Register first so withJavadocJar exposes this Dokka artifact without adding Java Javadoc.
tasks.register<Jar>("javadocJar") {
    archiveClassifier.set("javadoc")
    dependsOn(tasks.named("dokkaGenerate"))
    from(layout.buildDirectory.dir("dokka/html"))
}

java {
    withSourcesJar()
    withJavadocJar()
}

dependencies { }

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

afterEvaluate {
    configureKbuildJvm(eignexBuild)
    if (eignexBuild.useMavenCentral.get()) repositories.mavenCentral()
    kotlin {
        jvmToolchain(eignexBuild.jvmToolchain.get())
    }
    if (eignexBuild.usePlatformDependencies.get()) {
        project.createKbuildPlatformConfiguration(eignexBuild)
    }
    if (eignexBuild.useKotlinTestDependency.get()) {
        dependencies { "testImplementation"(kotlin("test")) }
    }
}
