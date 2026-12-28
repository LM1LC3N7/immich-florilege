plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.roborazzi) apply false
    alias(libs.plugins.kover)
    alias(libs.plugins.spotless)
}

// Coverage of all the modules together: ./gradlew koverHtmlReport
subprojects { apply(plugin = "org.jetbrains.kotlinx.kover") }

dependencies {
    subprojects.forEach { kover(it) }
}

// The tests of a module are apart from each other: several at a time, and a core left for the rest of the build.
subprojects {
    tasks.withType<Test>().configureEach {
        maxParallelForks = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 3)
    }
}

spotless {
    kotlin {
        target("*/src/**/*.kt")
        ktlint(libs.versions.ktlint.get())
    }
    kotlinGradle {
        target("*.gradle.kts", "*/*.gradle.kts")
        ktlint(libs.versions.ktlint.get())
    }
}
