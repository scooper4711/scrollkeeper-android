// The bottom of the library: a title, its editions and its text, and the rules that sort what the account owns. Nothing
// of this app is below it, and no Android here.
plugins {
    id("tabletopkit.kotlin-module")
    id("tabletopkit.code-limits")
    // Builders for titles, which the library's tests use too.
    `java-test-fixtures`
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // api: the serializers of a title's types are part of what this module shows.
    api(libs.serialization.json)
}
