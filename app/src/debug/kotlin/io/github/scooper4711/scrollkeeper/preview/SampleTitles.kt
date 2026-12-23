package io.github.scooper4711.scrollkeeper.preview

import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.rules.CatalogSnapshot
import io.github.scooper4711.scrollkeeper.library.rules.EntitlementGrouper
import java.time.Duration
import java.time.Instant

/** About ten made-up titles: one in several editions, archives, a long name, and one without a type. */
internal object SampleTitles {
    const val TAGGED = "SAMPLE-RULES"
    const val ERRAND_ZIP = "errand-zip"
    const val RULES_PDF = "rules-pdf"
    const val RULES_CHAPTERS = "rules-chapters"
    const val MAP_PDF = "map-pdf"
    const val WINTER_PDF = "winter-pdf"
    const val DECK_PDF = "deck-pdf"

    private val firstAdded = Instant.parse("2026-03-02T20:00:00Z")

    private val products = listOf(
        Product(
            TAGGED, "Pathfinder Sample Rulebook",
            listOf(
                File(RULES_PDF, "PDF", "rules.pdf"), File(RULES_CHAPTERS, "PDF - File Per Chapter", "chapters.zip"),
                File("rules-epub", "ePub", "rules.epub")
            ),
            "Every rule for a game nobody has played, with 1st-level heroes and what becomes of them.", pages = 320,
            author = "A. Writer"
        ),
        Product(
            "SAMPLE-ERRAND", "Pathfinder Bounty #7: The Sample Errand", listOf(File(ERRAND_ZIP, "", "errand.zip")),
            "A short errand for 1st-level heroes, there and back before supper.", pages = 24, author = "A. Player"
        ),
        Product(
            "SAMPLE-HARBOR", "Pathfinder Flip-Mat: Sample Harbor", listOf(File(MAP_PDF, "PDF", "harbor.pdf")),
            "A harbor with more crates than ships.", pages = 4
        ),
        Product(
            "SAMPLE-WINTER", "Pathfinder Society Scenario #3-12: A Winter of Made-Up Weather and Other Long Titles",
            listOf(File(WINTER_PDF, "PDF", "winter.pdf")), "A scenario for levels 3-6.", pages = 40
        ),
        Product(
            "SAMPLE-DECK", "Starfinder Sample Condition Cards", listOf(File(DECK_PDF, "PDF", "deck.pdf")),
            "Everything that can go wrong, one card each.", pages = 12
        ),
        Product("SAMPLE-STATION", "Starfinder Adventure: The Quiet Station", listOf(File("station", "PDF", "s.pdf"))),
        Product("SAMPLE-CREW", "Starfinder Pawns: Sample Crew", listOf(File("crew", "PDF", "crew.pdf"))),
        Product("SAMPLE-TALES", "Pathfinder Tales: The Sample Knight", listOf(File("tales", "ePub", "tales.epub"))),
        Product("SAMPLE-SHEETS", "Sample Character Sheets", listOf(File("sheets", "PDF", "sheets.pdf"))),
        Product("SAMPLE-ART", "Sample Harbor JPGs", listOf(File("art", "", "art.zip"))),
    )

    fun titles(): List<LibraryTitle> = EntitlementGrouper.makeTitles(
        CatalogSnapshot(
            products.flatMapIndexed { index, product ->
                product.entitlements(firstAdded.plus(Duration.ofDays(index * 9L)))
            },
            products.associate { it.sku to it.metadata() },
            tags = mapOf(TAGGED to listOf("At the table", "Favorites"))
        )
    )

    private class File(val packageID: String, val edition: String, val name: String)

    private class Product(
        val sku: String,
        val name: String,
        val files: List<File>,
        val summary: String = "",
        val pages: Int = 0,
        val author: String = ""
    ) {
        fun entitlements(added: Instant) = files.map { file ->
            Entitlement(
                packageID = file.packageID, displayName = "$name ${file.edition}".trim(), providedBySKU = sku,
                productName = "", fileName = file.name, filePath = "https://files.example/${file.name}",
                assetCount = 1, dateGranted = added
            )
        }

        fun metadata() = ProductMetadata(
            sku = sku, name = name, summary = summary, pageCount = pages, author = author
        )
    }
}
