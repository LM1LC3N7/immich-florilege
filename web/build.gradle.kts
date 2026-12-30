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
val madeFaces = providers.gradleProperty("faces").orNull

/** All that the small server gives: build/site. */
val site by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("site"))
    from("site")
    from("$phone/docs/logo/florilege.svg") { rename { "icon.svg" } }
    from("$phone/faces/src/main/resources/co/milcent/florilege/faces") { include("*.onnx") }
    from("$phone/LICENSE")
    from(madeFaces?.let(::file) ?: faces) { rename { "faces.wasm" } }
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
        // Found by the page only once it is open: better here.
        for (name in listOf("faces.wasm", "skiko.mjs", "skiko.wasm")) {
            check(destinationDir.resolve(name).exists()) { "$name is missing" }
        }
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

/**
 * The same, for a site that only gives files, such as GitHub Pages: build/pages. The person tells where Immich is, and the page
 * holds the rules that no server gives for it.
 */
val pages by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("pages"))
    // Compressed by whoever gives them.
    from(site) { exclude("*.gz") }
    val rules =
        "default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; worker-src 'self'; connect-src 'self' https:; " +
            "style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; manifest-src 'self'; base-uri 'none'; form-action 'none'"
    val changes =
        mapOf(
            "<meta name=\"immich\" content=\"beside\">" to "<meta name=\"immich\" content=\"asked\">",
            "<meta charset=\"utf-8\">" to
                "<meta charset=\"utf-8\">\n<meta http-equiv=\"Content-Security-Policy\" content=\"$rules\">\n" +
                "<meta name=\"referrer\" content=\"no-referrer\">",
        )
    inputs.property("changes", changes)
    doLast {
        val page = destinationDir.resolve("index.html")
        var text = page.readText()
        for ((from, to) in changes) {
            check(from in text) { "index.html has changed: nothing there is like $from" }
            text = text.replace(from, to)
        }
        page.writeText(text)
    }
}
