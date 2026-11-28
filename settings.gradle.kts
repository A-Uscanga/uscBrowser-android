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

rootProject.name = "UscBrowser"

include(":app")
include(":core:common")
include(":core:ui")
include(":core:database")
include(":feature:adblock")
include(":feature:browser")
include(":feature:settings")
include(":feature:visualizer")
