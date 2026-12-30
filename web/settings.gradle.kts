// The trial of a web version. A build of its own: the Android one knows nothing of it, nor do its checks.
pluginManagement {
    repositories {
        google()
        mavenCentral { content { excludeGroupByRegex("(androidx|com\\.android)(\\..*)?") } }
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral { content { excludeGroupByRegex("(androidx|com\\.android)(\\..*)?") } }
        // Kotlin takes what makes the WebAssembly smaller from there, with no other way to get it.
        ivy("https://github.com/WebAssembly/binaryen/releases/download") {
            patternLayout { artifact("version_[revision]/[module]-version_[revision]-[classifier].[ext]") }
            metadataSources { artifact() }
            content { includeModule("com.github.webassembly", "binaryen") }
        }
    }
}

rootProject.name = "florilege-web"
include(":core", ":worker", ":ui")
