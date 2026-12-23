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
include(":library", ":screens", ":app")

// What the Tableside Toolkit's Android apps share, built as part of this build with this build's versions.
include(":kit-about-compose")
project(":kit-about-compose").projectDir = file("kit/about-compose")
