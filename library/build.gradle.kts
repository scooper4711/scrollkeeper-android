// The port of the Apple app's ScrollkeeperKit: what the account owns, how it is sorted, and how it is read from the
// store. No Android here.
plugins {
    id("tabletopkit.kotlin-module")
    id("tabletopkit.code-limits")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // api: the stored types' serializers are part of what this module shows.
    api(libs.serialization.json)
    api(libs.coroutines.core)
    testImplementation(libs.coroutines.test)
}
