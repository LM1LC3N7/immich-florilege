import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val appVersionName: String =
    Properties()
        .apply { rootProject.file("version.properties").inputStream().use { load(it) } }
        .getProperty("versionName")

android {
    namespace = "co.milcent.immichtri"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "co.milcent.immichtri"
        minSdk = 31
        targetSdk = 37
        // 1.2.3 -> 10203
        versionCode = appVersionName.split(".").fold(0) { code, part -> code * 100 + part.toInt() }
        versionName = appVersionName
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        // Public on purpose: it only lets a test version replace the previous one. Never for a release.
        create("dev") {
            storeFile = file("dev.jks")
            storePassword = "android"
            keyAlias = "dev"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            // For the emulator.
            ndk { abiFilters += "x86_64" }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // For testers: built and hardened like the release, installed beside it.
        create("dev") {
            initWith(getByName("release"))
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            signingConfig = signingConfigs.getByName("dev")
            matchingFallbacks += "release"
            // To run it on an emulator: -Pemulator
            if (providers.gradleProperty("emulator").isPresent) ndk { abiFilters += "x86_64" }
        }
    }

    buildFeatures { compose = true }

    androidResources { generateLocaleConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // The screens are tested on the JVM, drawn by the real Android code (Robolectric).
    testOptions { unitTests.isIncludeAndroidResources = true }

    lint {
        warningsAsErrors = true
        checkReleaseBuilds = true
        // Version checks need the network and say nothing about the code.
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
        // Phones only: the second native library would double the download.
        disable += "ChromeOsAbiSupport"
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":faces"))
    implementation(project(":immich"))
    implementation(libs.onnxruntime.android)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.junit)
}
