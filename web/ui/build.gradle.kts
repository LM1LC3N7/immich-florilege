import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

val phone = rootDir.parentFile
val app = "app/src/main/kotlin/co/milcent/florilege"
val shared by tasks.registering(TakeShared::class) {
    root = phone
    into = layout.buildDirectory.dir("shared")
    // The screens, as they are on the phone.
    for (name in listOf(
        "HomeScreen",
        "HowScreen",
        "Layouts",
        "PermissionScreen",
        "PhotoDetail",
        "Play",
        "RewardScreen",
        "SceneScreen",
        "Screens",
        "SelectionScreen",
        "SeriesScreen",
        "Shapes",
        "SortingShow",
        "Taps",
        "TidyScreens",
        "TrophyScreen",
        "VisitScreens",
        "VisitorDrawings",
        "Visits",
    )) {
        file("$app/$name.kt")
    }
    file("$app/PhotoViewer.kt") {
        // The clock and the battery belong to the browser.
        regex("^private fun LightSystemIcons\\(\\) \\{[\\s\\S]*?^}$", "private fun LightSystemIcons() = Unit")
        regex("^import androidx\\.(core|activity)\\..*(WindowCompat|LocalActivity)\n", "")
    }
    file("$app/Theme.kt") {
        // Android takes the colors from the wallpaper, a page has none to take them from.
        regex("dynamic(Dark|Light)ColorScheme\\(.*?\\)( else|,|\n)", "$1Colors$2")
        replace("    val context = LocalContext.current\n", "")
        regex("^import .*(dynamic\\w+|LocalContext)\n", "")
        replace("private val Type", "internal val Type")
    }
    // What the screens show, without what finds it.
    file("$app/TriViewModel.kt") {
        part("/** How a person signs in. */", "class TriViewModel(")
        part("        /** Enough answers to judge", "        /** Series that can be taken back")
        replace("        /** Enough answers", "object TriViewModel {\n        /** Enough answers")
        regex("\\z", "}\n")
        regex("^import (android|androidx|java\\.io|java\\.util|kotlinx|co\\.milcent\\.florilege\\.faces)\\..*\n", "")
        regex(
            "^import co\\.milcent\\.florilege\\.immich\\.(Asset|Bin|Compared|Sso|Trash|TrashOffException|Simulation|Pace|Cleaning|Connect\\w+Failure|Connector|Immich\\w+|PhotoSource)\n",
            "",
        )
    }
    file("$app/AnswerStore.kt") {
        part("@Serializable\ndata class SavedDetail", "class AnswerStore(")
        regex("^import (android|java\\.io)\\..*\n", "")
    }
    file("$app/Tidying.kt") {
        part("/** The cleaning on screen", "/** Looks for one kind")
        regex("^import (java\\.io|kotlinx)\\..*\n", "")
    }
    file("$app/PhoneCopies.kt") {
        part("/** Where the removal on the phone stands. */")
        regex("^import (android|java)\\..*\n", "")
        replace("IntentSender?", "Nothing?")
    }
    file("$app/Access.kt") {
        part("/** What Android asks the person.", "\n}\n")
        regex("^import .*\n", "")
        regex("\\z", "\n}\n")
    }
    file("$app/Releases.kt") {
        part("/** A published version of the app. */", "/**\n * The releases of the app")
        regex("^import .*\n", "")
    }
    file("$app/PhoneAccess.kt") {
        part("/** One thing at a time, and nothing once")
        regex("^import (android|androidx\\.activity)\\..*(?<!Build)\n", "")
    }
}
val words by tasks.registering(TakeResources::class) {
    resources = phone.resolve("app/src/main/res")
    into = layout.buildDirectory.dir("words")
    version =
        providers.fileContents(rootProject.layout.projectDirectory.file("../version.properties")).asText.map {
            Regex("versionName=(.*)").find(it)!!.groupValues[1].trim() + "-web"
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
        kotlin.srcDir(words)
        dependencies {
            implementation(project(":core"))
            implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
            implementation("org.jetbrains.compose.material3:material3:1.13.0")
            implementation("org.jetbrains.compose.ui:ui:1.13.0")
        }
    }
    compilerOptions { optIn.add("kotlin.js.ExperimentalWasmJsInterop") }
}
