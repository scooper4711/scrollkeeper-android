package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.models.Classification
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.scrollkeeper.library.text.TitleNormalizer
import io.github.scooper4711.scrollkeeper.library.text.trimmedSpaces
import io.github.scooper4711.scrollkeeper.library.text.wholeNumber

/** What the classifier knows about a title. */
data class ClassificationInput(
    val title: String,
    val sku: String,
    val metadata: ProductMetadata = ProductMetadata.empty,
    val formats: List<String> = emptyList()
)

/** Classifies a title by game system, product type, series and level. */
object Classifier {
    private val printablesPack = TextPattern(
        """(?:.*Printables\s+)?(.+?)\s+\(Season\s+(\d+)\)\s+(?:BONUS\s+)?Adventure Pack(?:\s+(\d+))?"""
    )
    private val adventurePathVolume = TextPattern("""Adventure Path #(\d+):.*\((.+?)\s+(\d+) of (\d+)\)""")
    private val adventurePathSeries = TextPattern("""Adventure Path:\s*(.+)$""")
    private val adventurePathExtras = TextPattern(
        """\s+(Player'?s Guide|Interactive Maps|Poster Map Folio|Pawn Collection|Hardcover|Anniversary Edition).*$"""
    )
    private val seasonAndNumber = TextPattern(
        """(?:Scenario|Special|Intro)[^#\d]*#?\s*(\d{1,2})\s*-\s*(\d{1,3})"""
    )
    private val hashNumber = TextPattern("""#\s*(\d+)""")

    fun classify(input: ClassificationInput): Classification {
        val title = TitleNormalizer.plainPunctuation(input.title)
        val metadata = input.metadata
        val classification = Classification(
            gameSystem = GameSystemRules.gameSystem(title, input.sku, metadata.brand),
            productLine = ProductLineRules.productLine(title, input.sku, metadata.categoryPath),
            formats = input.formats,
            levelRange = LevelRangeParser.parseField(metadata.startingLevel)
                ?: LevelRangeParser.parse(title)
                ?: LevelRangeParser.parse(metadata.summary)
        )
        return withSeries(classification, title, TitleNormalizer.plainPunctuation(metadata.name))
    }

    private fun withSeries(result: Classification, title: String, storeName: String): Classification =
        when (result.productLine) {
            ProductLine.AdventurePath -> withAdventurePath(result, title)
            ProductLine.SocietyScenario -> withSeason(result, title)
            ProductLine.Quest, ProductLine.Bounty, ProductLine.OneShot ->
                result.copy(number = hashNumber.captures(title).lastOrNull()?.wholeNumber())
            ProductLine.Printables -> withPrintablesPack(result, storeName.ifEmpty { title })
            else -> result
        }

    private fun withAdventurePath(result: Classification, title: String): Classification {
        val volume = adventurePathVolume.captures(title).drop(1)
        if (volume.isNotEmpty()) {
            val (number, series, part, parts) = volume
            return result.copy(
                number = number.wholeNumber(), series = series.trimmedSpaces(), part = "$part of $parts"
            )
        }
        val unnumbered = adventurePathSeries.captures(title).drop(1).firstOrNull() ?: return result
        return result.copy(series = adventurePathExtras.removingMatches(unnumbered).trimmedSpaces())
    }

    private fun withSeason(result: Classification, title: String): Classification {
        val captures = seasonAndNumber.captures(title)
        val season = captures.getOrNull(1)?.wholeNumber() ?: return result
        return result.copy(
            season = season,
            number = captures[2].wholeNumber(),
            series = (if (result.gameSystem.isSecondEdition) "Year " else "Season ") + season
        )
    }

    /**
     * A Paizo Printables pack: "Pathfinder Printables Hellfire Crisis (Season 1) Adventure Pack 3". Only the store
     * name is sure to carry the season; a bonus pack has no number.
     */
    private fun withPrintablesPack(result: Classification, name: String): Classification {
        val captures = printablesPack.captures(name).drop(1)
        if (captures.isEmpty()) return result
        val (series, season, number) = captures
        return result.copy(series = series, season = season.wholeNumber(), number = number.wholeNumber())
    }
}
