package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.downloads.DownloadJob
import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.rules.CatalogSnapshot
import io.github.scooper4711.scrollkeeper.library.rules.EntitlementGrouper
import io.github.scooper4711.scrollkeeper.library.store.AccountState
import io.github.scooper4711.scrollkeeper.library.store.BookOnDevice
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** A small made-up library: a rulebook in two editions, an adventure delivered as a zip, and a map of images. */
object SampleLibrary {
    const val RULEBOOK = "MADEUP-R"
    const val ADVENTURE = "MADEUP-A"
    const val MAP = "MADEUP-M"

    val account = AccountState.SignedIn("player@example.com")
    val formats = DayFormats.standard(Locale.US, ZoneId.of("America/Los_Angeles"))

    fun entitlement(id: String, name: String, sku: String, file: String = "book.pdf") = Entitlement(
        packageID = id, displayName = name, providedBySKU = sku, productName = "", fileName = file,
        filePath = if (file.isEmpty()) "" else "https://bucket.example/$file", assetCount = 1
    )

    val entitlements = listOf(
        entitlement("rules-pdf", "Pathfinder Sample Rulebook PDF", RULEBOOK)
            .copy(dateGranted = Instant.parse("2026-03-02T20:00:00Z")),
        entitlement("rules-epub", "Pathfinder Sample Rulebook ePub", RULEBOOK, "book.epub"),
        entitlement("adventure", "Pathfinder Bounty #7: Sample Errand", ADVENTURE, "errand.zip").copy(assetCount = 3),
        entitlement("map", "Starfinder Flip-Mat: Sample Harbor JPGs", MAP, "map.zip")
    )

    fun titles(
        tags: Map<String, List<String>> = emptyMap(),
        choices: Map<String, ClassificationChoice> = emptyMap(),
        metadata: Map<String, ProductMetadata> = emptyMap(),
        entitlements: List<Entitlement> = this.entitlements
    ): List<LibraryTitle> = EntitlementGrouper.makeTitles(
        CatalogSnapshot(entitlements, metadata + (ADVENTURE to errand), tags, choices)
    )

    /** The level is read from the summary. */
    private val errand = ProductMetadata(sku = ADVENTURE, summary = "An errand for 1st-level heroes.")

    fun library(titles: List<LibraryTitle> = titles(), books: Map<String, BookOnDevice> = emptyMap()) =
        LibraryState(isLoaded = true, titles = titles, books = books, account = account)

    fun book(vararg names: String, isOutdated: Boolean = false) =
        BookOnDevice(names.map { File("/books/$it") }, isOutdated)

    fun job(packageID: String, state: JobState) = DownloadJob(packageID, "title", "Name of $packageID", state)
}
