pluginManagement {
    // tabletop-kit-android's conventions (`tabletopkit.kotlin-module`), from the `kit` submodule.
    includeBuild("kit/build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "scrollkeeper-android"
include(":library", ":device")

// tabletop-kit-android's modules, from the `kit` submodule.
include(":kit-files", ":kit-http", ":kit-accounts")
project(":kit-files").projectDir = file("kit/files")
project(":kit-http").projectDir = file("kit/http")
project(":kit-accounts").projectDir = file("kit/accounts")
