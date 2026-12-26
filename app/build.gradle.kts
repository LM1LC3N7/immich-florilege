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
}
