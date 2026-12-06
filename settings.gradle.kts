pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "JurnalCore"
include(":app")
include(":core-domain")
// include(":core-native")
include(":core-parser")
include(":core-ai")
include(":feature-slr")
include(":feature-export")
