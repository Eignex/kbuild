@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

plugins {
    id("com.eignex.kmp")
}

eignexPublish {
    description.set("KMP positive sample exercising JVM and WASI runtimes.")
    githubRepo.set("Eignex/kbuild")
}

kotlin {
    jvm()
    wasmWasi { wasmtime() }
}
