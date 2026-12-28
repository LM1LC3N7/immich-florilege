// Two repositories, no plugin portal. What belongs to Google is never taken from Maven Central, where somebody else could
// publish a newer version under the same name.
pluginManagement {
    repositories {
        google()
        mavenCentral { content { excludeGroupByRegex("(androidx|com\\.android)(\\..*)?") } }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral { content { excludeGroupByRegex("(androidx|com\\.android)(\\..*)?") } }
    }
}

rootProject.name = "florilege"
include(":engine", ":faces", ":immich", ":app")
