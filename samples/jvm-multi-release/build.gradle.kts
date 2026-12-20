plugins {
    id("com.eignex.kmp")
}

version = "1.0-SNAPSHOT"

eignexBuild {
    usePlatformDependencies.set(false)
    jvmToolchain.set(25)
    jvmTarget.set(17)
    multiReleaseJvmVersion.set(25)
    jvmModuleDescriptor.set(layout.projectDirectory.file("src/jvmModule/module-info.java"))
    packagedTestJdks.set(listOf(17, 25))
}

eignexPublish {
    description.set("One JVM artifact with a portable baseline and a desktop FFM implementation.")
    githubRepo.set("Eignex/kbuild")
}

kotlin {
    jvm()
    sourceSets.commonTest.dependencies { implementation(kotlin("test")) }
}

// Build Tools 37's bundled D8 cannot read Kotlin 2.5 metadata. Keep the dexer
// separate from both the library's runtime classpath and its published variants.
repositories {
    google { content { includeModule("com.android.tools", "r8") } }
}
val androidCompiler = configurations.detachedConfiguration(dependencies.create("com.android.tools:r8:9.6.3"))
val runtimeClasspath = configurations.named("jvmRuntimeClasspath")
tasks.register<Sync>("copyAndroidLibraries") {
    from(runtimeClasspath)
    from(androidCompiler) { into("tools") }
    into(layout.buildDirectory.dir("android-libraries"))
}
