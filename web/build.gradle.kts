import java.util.zip.GZIPOutputStream

plugins {
    kotlin("multiplatform") version "2.5.0" apply false
    kotlin("plugin.serialization") version "2.5.0" apply false
    kotlin("plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.compose") version "1.13.0" apply false
}

val phone = rootDir.parentFile

/** The face module, by the Rust tools of this computer: see faces/. */
val faces by tasks.registering(Exec::class) {
    workingDir = file("faces")
    commandLine("cargo", "build", "--release", "--locked", "--target", "wasm32-unknown-unknown")
    inputs
        .files(
            "faces/Cargo.toml",
            "faces/Cargo.lock",
            "faces/.cargo/config.toml",
        ).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("faces/src").withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file("faces/target/wasm32-unknown-unknown/release/florilege_faces.wasm")
}

/** Made elsewhere when the image is built: that machine has Java, and not Rust. */
val madeFaces = providers.gradleProperty("faces").map<Any> { file(it) }.orElse(faces)

/** All that the small server gives: build/site. */
val site by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("site"))
    from("site")
    from("$phone/docs/logo/florilege.svg") { rename { "icon.svg" } }
    from("$phone/faces/src/main/resources/co/milcent/florilege/faces") { include("*.onnx") }
    from("$phone/LICENSE")
    from(madeFaces) { rename { "faces.wasm" } }
    for (part in listOf("ui", "worker")) {
        val made = "$part/build/compileSync/wasmJs/main/productionExecutable"
        dependsOn(":$part:compileProductionExecutableKotlinWasmJsOptimize")
        from("$made/optimized") { include("*.wasm") }
        // Not those beside the smaller module: Kotlin forgets to renew them when they change alone.
        from("$made/kotlin") {
            include("*.mjs")
            // The calendar of Compose wants a whole library to know the time zone.
            filesMatching("*.import-object.mjs") { filter { it.replace("'@js-joda/core'", "'./joda.mjs'") } }
        }
    }
    dependsOn(":ui:unpackSkikoRuntimeForWasmJs")
    from("ui/build/compose/skiko-wasmJs-runtime") { include("skiko.mjs", "skiko.wasm") }
    doLast {
        // Two builds at once can leave one of these out, and the page would not open.
        for (part in listOf("ui", "worker")) {
            for (kind in listOf("mjs", "import-object.mjs", "js-builtins.mjs", "wasm")) {
                val file = destinationDir.resolve("florilege-web-$part.$kind")
                if (!file.exists()) throw GradleException("${file.name} is missing: build again, alone")
            }
        }
        // Once here rather than at each visit.
        destinationDir
            .listFiles()
            .orEmpty()
            .filter {
                it.length() > 1_000 && it.extension !in
                    setOf(
                        "png",
                        "gz",
                    )
            }.forEach { file ->
                GZIPOutputStream(file.resolveSibling("${file.name}.gz").outputStream()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                }
            }
    }
}
