plugins {
    kotlin("jvm") version "2.5.0"
    id("com.eignex.lint")
}

repositories { mavenCentral() }

kotlin { jvmToolchain(21) }
