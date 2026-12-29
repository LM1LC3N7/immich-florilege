import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
}

val phone = rootDir.parentFile
val shared by tasks.registering(TakeShared::class) {
    root = phone
    into = layout.buildDirectory.dir("shared")
    val immich = "immich/src/main/kotlin/co/milcent/florilege/immich"
    file("$immich/Dtos.kt")
    file("$immich/Selection.kt")
    file("$immich/ServerAddress.kt")
    file("$immich/ImmichApi.kt") {
        suspending()
        replace("                Thread.sleep(", "                delay(")
        regex(
            "^    private suspend fun once\\([\\s\\S]*?^    }$",
            "    private suspend fun once(\n        method: String,\n        path: String,\n        body: ByteArray?,\n    ) = fetch(origin, credential, method, path, body)",
        )
        regex("^        init \\{[\\s\\S]*?^        }$", "")
        replace("import java.net.HttpURLConnection\nimport java.net.URI\n", "import kotlinx.coroutines.delay\n")
    }
    file("$immich/Reminders.kt") {
        suspending()
        replace("        fun beyond(", "        suspend fun beyond(")
    }
    file("$immich/PhotoSource.kt") {
        suspending()
        // Called without waiting: these only look at what is there already.
        regex("suspend fun (promising|isOurs|own)\\(", "fun $1(")
        replace("Sequence<Run> = emptySequence()", "Flow<Run> = emptyFlow()")
        replace("Sequence<Run> =\n        sequence {", "Flow<Run> =\n        flow {")
        replace("yield(run)", "emit(run)")
        replace(".sumOf(api::count)", ".sumOf { api.count(it) }")
        replace("fun <T> orNothing(call: () ->", "suspend fun <T> orNothing(call: suspend () ->")
        top = "import kotlinx.coroutines.flow.Flow\nimport kotlinx.coroutines.flow.emptyFlow\n" +
            "import kotlinx.coroutines.flow.flow\nimport kotlinx.coroutines.flow.take\n"
    }
    file("$immich/Simulation.kt") {
        regex("^    fun (read|glance|prepare)\\(", "    suspend fun $1(")
        regex("^    private fun (<T> optional|<T> known|known|isRare)\\(", "    private suspend fun $1(")
        replace("call: () ->", "call: suspend () ->")
        replace(".map(::known)", ".map { known(it) }")
        replace(
            "for (place in source.promising(random.takeIf { order == Order.SURPRISE }, isKnown)) {",
            "source.promising(random.takeIf { order == Order.SURPRISE }, isKnown).takeWhile { !library.value.complete }.collect { place ->",
        )
        replace("            if (library.value.complete) break\n", "")
        replace("?.let(work)", "?.let { pictures.timed { work(it) } }")
        replace(
            "    suspend fun prepare(photoId: String) = Unit\n",
            "    suspend fun prepare(photoId: String) = Unit\n\n    fun <T> timed(work: () -> T): T = work()\n",
        )
        top = "import kotlinx.coroutines.flow.takeWhile\n"
    }
    file("$immich/Cleaning.kt") {
        regex("^    ((?:private )?)fun (count|<T> read)\\(", "    $1suspend fun $2(")
        replace("call: () ->", "call: suspend () ->")
    }
    file("$immich/Connector.kt") {
        suspending()
        regex("^    /\\*\\*\n     \\* First half of a sign in[\\s\\S]*?(?=^    /\\*\\* Leaves the session)", "")
        regex("suspend fun isCertificate", "fun isCertificate")
        // The key of this trial can only read.
        replace("FigureNotes.RIGHTS + Family.RIGHTS", "emptyList<String>()")
    }
    file("$immich/Family.kt") {
        // Only what the screens name: nothing is told to the others from here.
        part("/** What one person sorted", "/**\n * The scores of a family")
        regex("^import .*\n", "")
    }
    file("$immich/Trash.kt") {
        // Only its words: what changes something in Immich is left out, so that this trial cannot.
        part("/** What the person decided", "/** The server would delete")
        part("        /** Seen in Immich among the tags.", "        /** What Immich answers")
        part("        /** With the name that", "    }")
        replace("        /** Seen in", "object Trash {\n    /** Seen in")
        regex("\\z", "}\n")
    }
    file("app/src/main/kotlin/co/milcent/florilege/WaitingStore.kt") {
        part("/** Only what the screens show", "@Serializable\nprivate data class Waiting(")
        replace("private data class", "data class")
        regex("^import (android|java)\\..*\n", "")
    }
}

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs { browser() }
    sourceSets.wasmJsMain {
        // The engine is taken as it is.
        kotlin.srcDir("$phone/engine/src/main/kotlin")
        kotlin.srcDir(shared)
        dependencies {
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
        }
    }
    compilerOptions { optIn.add("kotlin.js.ExperimentalWasmJsInterop") }
}
