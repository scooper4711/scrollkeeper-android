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
include(":titles", ":library", ":device", ":screens", ":app")

// tabletop-kit-android's modules, from the `kit` submodule, built with this build's versions.
include(":kit-files", ":kit-http", ":kit-accounts", ":kit-accounts-android", ":kit-about-compose")
project(":kit-files").projectDir = file("kit/files")
project(":kit-http").projectDir = file("kit/http")
project(":kit-accounts").projectDir = file("kit/accounts")
project(":kit-accounts-android").projectDir = file("kit/accounts-android")
project(":kit-about-compose").projectDir = file("kit/about-compose")
