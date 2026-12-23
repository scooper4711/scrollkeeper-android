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
include(":library", ":screens")
