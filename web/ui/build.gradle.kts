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
        "Challenge",
        "Confetti",
        "FamilyScreen",
        "HowScreen",
        "Layouts",
        "MemoryScreens",
        "MonthScreens",
        "PermissionScreen",
        "PhotoDetail",
        "Play",
        "RewardScreen",
        "SceneScreen",
        "SearchField",
        "Season",
        "SelectionScreen",
        "SeriesScreen",
        "Shapes",
        "SortingShow",
        "VisitScreens",
        "VisitorDrawings",
        "Visits",
    )) {
        file("$app/$name.kt")
    }
    file("$app/Screens.kt") {
        // Beside Immich, the page only knows the small server in front of it.
        replace("canOpen = !state.isLocal", "canOpen = asksAddress")
        replace(
            "if (problem == ConnectionProblem.NOT_FOUND && ServerAddress.mayNeedHttp(state.address.orEmpty())) {\n" +
                "        return told(R.string.problem_not_found_home)",
            "if (problem == ConnectionProblem.NOT_FOUND && asksAddress) {\n        return notReached()",
        )
        regex("^import .*ServerAddress\n", "")
        // A page sees none of the photos of the phone.
        regex(
            "^        if \\(!state.signedIn\\) \\{\n(            TextButton\\(\\{ warn = true)",
            "        if (false) {\n$1",
        )
        regex(
            "^    if \\(state.trash && !state.isLocal\\) \\{\n        Toggle\\(R.string.options_phone[\\s\\S]*?^    }\n",
            "",
        )
        // No switch where it could not be moved: that would look like a choice.
        regex(
            "^    (Toggle\\(if \\(state.isLocal\\) R.string.options_trash_phone.*\n)",
            "    if (asksAddress) Text(noTrashHere()) else $1",
        )
        replace(
            "if (!state.asksTrash && (way != Way.PASSWORD",
            "if (!asksAddress && !state.asksTrash && (way != Way.PASSWORD",
        )
        // The phone has a safe for it, a page has none.
        replace("stringResource(way.privacy)", "if (way == Way.KEY) keyPrivacy() else stringResource(way.privacy)")
    }
    file("$app/HomeScreen.kt") {
        // The videos and the months need the cleaning, which is not here yet.
        regex(
            "^                if \\(state.hasFilms\\) \\{\n[\\s\\S]*?R.string.months_title\\).*\n",
            "",
        )
    }
    file("$app/UiState.kt") {
        replace("session, trash)", "session, hasTrash = false)")
    }
    file("$app/TrophyScreen.kt") {
        // Its key can only read: it can tell the family nothing.
        regex(
            "^        if \\(!state.isLocal\\) \\{\n(            HomeRow\\(\n.*family_title)",
            "        if (false) {\n$1",
        )
    }
    file("$app/FamilyScores.kt") {
        part("/** The scores of the family, for", "/** As long as nothing was asked")
        regex("^import (?!co.*(FamilyScore|SharedAlbum)$).*\n", "")
    }
    file("$app/Backup.kt") {
        part("/** Where the figures are kept", "/**\n * The figures")
        regex("^import .*\n", "")
    }
    file("$app/Taps.kt") {
        // Android closes a question by its back button; here it is told apart, or the screen behind would go too.
        replace(
            "    NewPlace()\n    AlertDialog(",
            "    NewPlace()\n    BackHandler(onBack = onDismiss)\n    AlertDialog(",
        )
        replace("DialogProperties(dismiss", "DialogProperties(dismissOnBackPress = false, dismiss")
        top = "import androidx.activity.compose.BackHandler\n"
    }
    file("$app/TidyScreens.kt") {
        // Not here yet.
        regex(
            "^    if \\(state.trash\\) \\{\n        Text\\(stringResource\\(R.string.tidy_text[\\s\\S]*?^    }\n(?=}\n)",
            "    Text(noTidyYet())\n",
        )
    }
    file("$app/Stored.kt") {
        regex("^.*\n.*DONE_ALBUMS.*\n", "")
    }
    for (name in listOf("HomeFacts", "Memories", "Sending")) {
        file("$app/$name.kt") { replace("Dispatchers.IO", "Dispatchers.Default") }
    }
    file("$app/PhotoViewer.kt") {
        // The clock and the battery belong to the browser.
        regex("^internal fun LightSystemIcons\\(\\) \\{[\\s\\S]*?^}$", "internal fun LightSystemIcons() = Unit")
        regex("^import androidx\\.(core|activity)\\..*(WindowCompat|LocalActivity)\n", "")
    }
    file("$app/Theme.kt") {
        // Android takes the colors from the wallpaper, a page has none to take them from.
        regex("dynamic(Dark|Light)ColorScheme\\(.*?\\)( else|,|\n)", "$1Colors$2")
        replace("    val context = LocalContext.current\n", "")
        regex("^import .*(dynamic\\w+|LocalContext)\n", "")
        replace("private val Type", "internal val Type")
    }
    file("$app/TriViewModel.kt") {
        part("        /** Enough answers to judge", "        /** Series that can be taken back")
        replace("        /** Enough answers", "object TriViewModel {\n        /** Enough answers")
        regex("\\z", "}\n")
        regex("^import .*\n", "")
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
