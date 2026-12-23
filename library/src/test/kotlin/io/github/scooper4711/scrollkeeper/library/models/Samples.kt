package io.github.scooper4711.scrollkeeper.library.models

/** Titles built by hand, for tests that need one whatever the grouper would make of it. */
object Samples {
    fun title(name: String, vararg entitlements: Entitlement) = LibraryTitle(
        id = entitlements.first().providedBySKU,
        sku = entitlements.first().providedBySKU,
        title = name,
        editions = entitlements.map { Edition(it, EditionKind.Other, "") }
    )
}
