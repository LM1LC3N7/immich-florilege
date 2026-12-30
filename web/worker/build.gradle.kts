import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
}

val phone = rootDir.parentFile
val shared by tasks.registering(TakeShared::class) {
    root = phone
    into = layout.buildDirectory.dir("shared")
    file("faces/src/main/kotlin/co/milcent/florilege/faces/ModelFaceReader.kt") {
        // The networks are run by the module in Rust, already loaded: a page cannot wait for a file here.
        replace(
            "class ModelFaceReader : FaceReader {",
            "internal class ModelFaceReader(\n    private val networks: Networks,\n) : FaceReader {",
        )
        regex(
            "^        val file = checkNotNull.*\n        return Network\\(Model.parse\\(file\\), \\*inputShape\\)",
            "        return networks.load(name, *inputShape)",
        )
    }
}

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        binaries.executable()
    }
    sourceSets.wasmJsMain {
        kotlin.srcDir(shared)
        dependencies { implementation(project(":core")) }
    }
    compilerOptions { optIn.add("kotlin.js.ExperimentalWasmJsInterop") }
}
