# KBuild

Gradle conventions for testing, linting, documenting and publishing Kotlin libraries
and CLI applications. KBuild bundles Kotlin 2.5.0 and requires JDK 21+ to run
Gradle. JVM compilation and tests default to JDK 17.

## Setup

Use the [plugin repository setup](samples/release-resolution/settings.gradle.kts)
and [platform repository setup](samples/release-resolution/build.gradle.kts), with
these properties in `gradle.properties`:

```properties
kbuildVersion=<release version>
releaseRepository=https://github.com/Eignex/kbuild/releases/download
```

Choose a version from [Releases](https://github.com/Eignex/kbuild/releases).

## Usage

- `com.eignex.jvm`: [JVM library example](samples/jvm-positive/build.gradle.kts).
- `com.eignex.kmp`: [multiplatform library example](samples/kmp-positive/build.gradle.kts).
- `com.eignex.cli`: [CLI example](samples/cli-positive/build.gradle.kts); `releaseAssets` stages distributions.

Apply `kotlin("plugin.serialization")` without a version to use the bundled plugin.
`check` runs tests and lint. `lintDocs` validates documentation. Lint is read-only
by default and `formatKotlin` applies corrections. Override rules in a root `detekt.yml`.
Setting either `eignexBuild { lintEnabled.set(false) }` or
`eignexLint { enabled.set(false) }` disables checks, formatting and documentation
validation for that module. Publishing can still generate documentation.

Configure [build](src/main/kotlin/com/eignex/kbuild/EignexBuildExtension.kt),
[lint](src/main/kotlin/com/eignex/kbuild/EignexLintExtension.kt),
[CLI](src/main/kotlin/com/eignex/kbuild/EignexCliExtension.kt) and
[publishing](src/main/kotlin/com/eignex/kbuild/EignexPublishExtension.kt) through their extensions.
Use `eignexPublish { publish.set(false) }` for internal modules.

## Dokka source links

Set a branch, tag or commit to link generated documentation to GitHub.

```kotlin
eignexPublish {
    githubRepo.set("Eignex/example")
    dokkaSourceLinkRef.set("main")
}
```

KBuild maps each module's `src` directory relative to the build root and adds
GitHub line numbers. Source sets with explicit Dokka links keep their own mappings.
Omit `dokkaSourceLinkRef` to leave source links entirely to the build script.

## Kotlin 2.5 migration

Use `kotlin { wasmWasi { wasmtime() } }` and run `wasmWasiWasmtimeTest` for WASI.
Remove the deprecated WASI `nodejs()` call and any `wasmWasiNodeTest` configuration.
JavaScript and WasmJS targets can continue using Node.js.

## JVM coverage

Run `./gradlew jacocoTestReport` to run JVM tests and generate JaCoCo XML.
For multiplatform and CLI projects the report covers the JVM target's main
compilation, including shared code exercised by JVM tests. Projects without
a JVM target skip coverage. Set `eignexBuild { coverageEnabled.set(false) }`
to disable the agent and coverage tasks.

Existing CI can keep calling `koverXmlReport` and reading
`build/reports/kover/report.xml` in each module. `koverVerify` delegates to
`jacocoTestCoverageVerification`, and `koverEnabled` aliases `coverageEnabled`.
Migrate custom `kover {}` blocks before upgrading. Configure instrumentation
on the test task's `JacocoTaskExtension`, report inputs on `JacocoReport`,
and coverage rules on `JacocoCoverageVerification`. For example, to instrument
only application classes, use the following in the module build script.

```kotlin
tasks.withType<Test>().configureEach {
    extensions.configure<org.gradle.testing.jacoco.plugins.JacocoTaskExtension> {
        includes = listOf("com.example.*")
    }
}
```

Instrumentation filters control what runs under the agent. To omit classes from
both the report and verification totals, filter `classDirectories` on
`JacocoReportBase` as well. Check any existing thresholds against the new reports.
