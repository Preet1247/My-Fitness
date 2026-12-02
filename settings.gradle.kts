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

rootProject.name = "OpenBand"

include(
    ":app",
    ":core:protocol",
    ":core:security",
    ":core:bluetooth",
    ":core:database",
    ":core:network",
    ":core:privacy",
    ":core:backup",
    ":feature:dashboard",
    ":feature:devices",
    ":feature:settings",
    ":feature:backup",
)
