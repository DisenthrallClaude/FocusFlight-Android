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
rootProject.name = "FocusFlight"
include(":app")
include(":core:designsystem")
include(":core:data")
include(":core:location")
include(":core:network")
include(":feature:focus")
include(":feature:stats")
include(":feature:archive")
include(":feature:flight")
