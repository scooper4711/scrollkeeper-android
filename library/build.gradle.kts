// The port of the Apple app's ScrollkeeperKit: what the account owns, how it is kept, and how it is read from the
// store. The titles and the rules that sort them are in `titles`. No Android here.
plugins {
    id("tabletopkit.kotlin-module")
    id("tabletopkit.code-limits")
    // The runner of the Apple app's rule cases, which a test on a device uses too.
    `java-test-fixtures`
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // api: the stored types' serializers are part of what this module shows.
    api(libs.serialization.json)
    api(libs.coroutines.core)
    // api: the library is made of titles.
    api(project(":titles"))
    // api: the store's session is made with a client and an account from the kit.
    api(project(":kit-http"))
    api(project(":kit-accounts"))
    implementation(project(":kit-files"))
    testImplementation(libs.coroutines.test)
    testImplementation(testFixtures(project(":titles")))
    testImplementation(testFixtures(project(":kit-accounts")))
}
