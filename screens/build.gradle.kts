// What each screen shows and what the user does to it, as plain Kotlin: no Android here.
plugins {
    id("tabletopkit.kotlin-module")
    id("tabletopkit.code-limits")
}

dependencies {
    api(project(":library"))
    testImplementation(libs.coroutines.test)
}
