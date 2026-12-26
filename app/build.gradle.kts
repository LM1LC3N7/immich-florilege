import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}

// The reference pictures belong to the tests: recordRoborazziDebug writes them, verifyRoborazziDebug compares.
roborazzi { outputDir.set(file("src/test/screenshots")) }

val appVersionName: String =
    Properties()
        .apply { rootProject.file("version.properties").inputStream().use { load(it) } }
        .getProperty("versionName")

// Signing comes from the environment (the Release workflow), never from a file of the repository.
val signingStoreFile: String? = System.getenv("SIGNING_STORE_FILE")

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
        if (signingStoreFile != null) {
            create("release") {
                storeFile = file(signingStoreFile)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // For the emulator.
            ndk { abiFilters += "x86_64" }
            buildConfigField("String", "UPDATE_URL", "\"\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signingStoreFile != null) signingConfig = signingConfigs.getByName("release")
            buildConfigField(
                "String",
                "UPDATE_URL",
                "\"https://api.github.com/repos/LM1LC3N7/immich-tri/releases/latest\"",
            )
        }
        // For testers: built and hardened like the release, installed beside it.
        create("dev") {
            initWith(getByName("release"))
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            signingConfig = signingConfigs.getByName("dev")
            matchingFallbacks += "release"
            // Its key is public, so a matching signature would prove nothing: no update, except to test
            // the mechanism against a server of one's own with -PupdateUrl=http://...
            val testUrl = providers.gradleProperty("updateUrl").getOrElse("")
            buildConfigField("String", "UPDATE_URL", "\"$testUrl\"")
            // To run it on an emulator: -Pemulator
            if (providers.gradleProperty("emulator").isPresent) ndk { abiFilters += "x86_64" }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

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
    testImplementation(libs.mockwebserver)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.accessibility)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.junit)
}
