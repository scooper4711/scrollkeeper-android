package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.text.TextPattern

/** Ordered rules that decide the product type from the title, falling back to the store category. */
internal object ProductLineRules {
    private class Rule(val line: ProductLine, pattern: String) {
        private val pattern = TextPattern(pattern)

        fun matches(text: String): Boolean = pattern.matches(text)
    }

    private const val FICTION_EBOOK_SKU_PREFIX = "PZOTEB"
    private val printables = TextPattern("""\bPrintables\b""")

    // Order matters: a numbered adventure path volume wins over words in its campaign name,
    // and accessories named after a campaign (pawns, maps) win over the campaign's line.
    private val titleRules = listOf(
        Rule(ProductLine.CommunityUse, "Community Use"),
        // DriveThruRPG files some character sheets under "Maps & Miniatures".
        Rule(ProductLine.GameAids, """\bCharacter Sheets?\b"""),
        Rule(ProductLine.AdventurePath, """Adventure Path #\d+"""),
        Rule(ProductLine.Cards, """Adventure Card|\bCards\b|\bCard Packs?\b|\bDeck\b"""),
        Rule(ProductLine.Pawns, """\bPawns?\b"""),
        Rule(ProductLine.Maps, """Flip-Mat|Flip-Tiles|Map Pack|Poster Map|Map Folio|Interactive Maps|\bMaps?\b"""),
        Rule(
            ProductLine.SocietyScenario,
            """Society.*(Scenario|Special|Intro)|\bScenario #?\d|Pathfinder Special|Playtest Scenario"""
        ),
        Rule(ProductLine.Quest, """\bQuest\b"""),
        Rule(ProductLine.Bounty, """\bBounty\b"""),
        Rule(ProductLine.OneShot, "One-Shot"),
        Rule(ProductLine.AdventurePath, "Adventure Path"),
        // HarnWorld's books are its setting; DriveThruRPG gives the Master Module no type, and its "Module" isn't an
        // adventure.
        Rule(ProductLine.Setting, """\bH[a\u00E2]rnWorld\b"""),
        // "Savage Worlds Adventure Edition" is a rulebook: the edition's name, not an adventure.
        Rule(ProductLine.Adventure, """\bModule\b|\bAdventure\b(?! Edition)|Beginner Box Bash"""),
        Rule(ProductLine.Fiction, """Pathfinder Tales|Starfinder Tales|\bePub\b"""),
        Rule(ProductLine.PlayerCompanion, "Player Companion|Pathfinder Companion"),
        Rule(ProductLine.Setting, "Campaign Setting|Chronicles|Lost Omens"),
        // A starter set or quickstart is the game's rules in brief, whatever type the store gives it.
        Rule(
            ProductLine.Rulebook,
            """Roleplaying Game|Rulebook|\bCore\b|Bestiary|Alien Archive|Playtest|\bGuide\b|Starter Set|Quickstart"""
        )
    )

    private val categoryRules = listOf(
        Rule(ProductLine.Rulebook, "Rulebooks"),
        Rule(ProductLine.Maps, "Maps"),
        Rule(ProductLine.Adventure, "Adventures"),
        // DriveThruRPG's types for player options and monsters are what Paizo sells as rulebooks; they beat a setting
        // but not maps or adventures, which a product can carry beside them.
        Rule(ProductLine.Rulebook, "Player Characters|Enemies & Monsters"),
        Rule(ProductLine.Setting, "Setting|Lost Omens"),
        Rule(ProductLine.Fiction, "Fiction|Novels"),
        Rule(ProductLine.Pawns, "Pawns"),
        Rule(ProductLine.Cards, "Cards")
    )

    fun productLine(title: String, sku: String, categoryPath: List<String>): ProductLine {
        val categories = categoryPath.joinToString(" / ")
        // Paizo Printables' adventure packs are adventures by name, but a catalog of their own.
        if (printables.matches(categories) || printables.matches(title)) return ProductLine.Printables
        // Paizo's ePub novels (PZOTEB...) are fiction whatever words their names hold: "Hell's Pawns" isn't pawns.
        if (sku.startsWith(FICTION_EBOOK_SKU_PREFIX)) return ProductLine.Fiction
        val rule = titleRules.firstOrNull { it.matches(title) } ?: categoryRules.firstOrNull { it.matches(categories) }
        return rule?.line ?: ProductLine.Other
    }
}
