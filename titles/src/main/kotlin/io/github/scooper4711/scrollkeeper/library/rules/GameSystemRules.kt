package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.scrollkeeper.library.text.trimmedSpaces
import io.github.scooper4711.scrollkeeper.library.text.wholeNumber

/** Rules that decide the game system from the SKU, storefront brand and title. */
internal object GameSystemRules {
    /** What the keys of titles only DriveThruRPG sells start with. */
    private const val DRIVE_THRU_KEY_PREFIX = "dtrpg-"
    private const val RULE_SYSTEM_SEPARATOR = " / "

    /** Pathfinder Adventure Path #145 (Age of Ashes) was the first volume for Second Edition. */
    private const val FIRST_SECOND_EDITION_VOLUME = 145
    private val skuPrefixes = listOf(
        "PZOPSS" to GameSystem.pathfinder1, "PZOPFS" to GameSystem.pathfinder2, "PZOSFS" to GameSystem.starfinder1
    )
    private val paizoGame = TextPattern("Pathfinder|Starfinder")
    private val pathfinderTitle = TextPattern("Pathfinder|GameMastery")
    private val adventurePathVolume = TextPattern("""Adventure Path #(\d+)""")
    private val secondEditionTitle = TextPattern(
        """Second Edition|Remaster|PF2E|\b2E\b|Lost Omens|Bounty|One-Shot|Quest \(Series 2\)"""
    )
    private val secondEditionPathfinderSKU = TextPattern("""^PZO(1\d{4,}|21\d{2})(E|-|$)""")
    private val secondEditionStarfinderTitle = TextPattern("""Second Edition|\(S2\)""")
    private val fiveDigitStarfinderSKU = TextPattern("""^PZO2\d{4,}""")

    fun gameSystem(title: String, sku: String, brand: String): GameSystem {
        if (title.contains("Adventure Card", ignoreCase = true)) return GameSystem.cardGame
        if (sku.startsWith(DRIVE_THRU_KEY_PREFIX)) return driveThruGame(title, sku, ruleSystems(brand))
        return systemFromBrand(brand) ?: systemFromSKUPrefix(sku) ?: systemFromTitle(title, sku) ?: GameSystem.other
    }

    /**
     * A DriveThruRPG title's game, whatever order DriveThruRPG lists its rule systems in: a Pathfinder or Starfinder
     * rule system with an edition, else the first rule system of another game ("Savage Worlds"), else Paizo's rules
     * for the title. A plain "Pathfinder" or "Starfinder" rule system with nothing else to go by takes its edition
     * from the title, as a title naming the game does.
     */
    private fun driveThruGame(title: String, sku: String, ruleSystems: List<String>): GameSystem {
        val (paizoSystems, others) = ruleSystems.partition(paizoGame::matches)
        return paizoSystems.firstNotNullOfOrNull(::systemFromBrand)
            ?: others.firstOrNull()?.let(GameSystem::named)
            ?: systemFromSKUPrefix(sku)
            ?: systemFromTitle(title, sku)
            ?: plainPaizoGame(title, sku, paizoSystems)
    }

    private fun plainPaizoGame(title: String, sku: String, paizoSystems: List<String>): GameSystem = when {
        paizoSystems.any { it.contains("Starfinder", ignoreCase = true) } -> starfinder(title, sku)
        paizoSystems.isEmpty() -> GameSystem.other
        else -> pathfinder(title, sku)
    }

    private fun systemFromTitle(title: String, sku: String): GameSystem? = when {
        title.contains("Starfinder", ignoreCase = true) -> starfinder(title, sku)
        pathfinderTitle.matches(title) -> pathfinder(title, sku)
        else -> null
    }

    /**
     * The rule systems DriveThruRPG names for a title, such as "Savage Worlds" or "Pathfinder 2E Core". A Paizo
     * title's brand is never a game of its own.
     */
    private fun ruleSystems(brand: String): List<String> =
        brand.split(RULE_SYSTEM_SEPARATOR).map(String::trimmedSpaces).filter(String::isNotEmpty)

    private fun systemFromSKUPrefix(sku: String): GameSystem? =
        skuPrefixes.firstOrNull { (prefix, _) -> sku.startsWith(prefix) }?.second

    /**
     * Brands such as "Pathfinder Society 2E" or "Starfinder 1E" name the edition; plain "Pathfinder" and "Starfinder"
     * do not, so those are left to the other rules.
     */
    private fun systemFromBrand(brand: String): GameSystem? {
        val isStarfinder = brand.contains("starfinder", ignoreCase = true)
        return when {
            brand.contains("2e", ignoreCase = true) ->
                if (isStarfinder) GameSystem.starfinder2 else GameSystem.pathfinder2
            brand.contains("1e", ignoreCase = true) ->
                if (isStarfinder) GameSystem.starfinder1 else GameSystem.pathfinder1
            else -> null
        }
    }

    private fun starfinder(title: String, sku: String): GameSystem {
        val isSecondEdition = secondEditionStarfinderTitle.matches(title) || fiveDigitStarfinderSKU.matches(sku)
        return if (isSecondEdition) GameSystem.starfinder2 else GameSystem.starfinder1
    }

    private fun pathfinder(title: String, sku: String): GameSystem {
        val volume = adventurePathVolume.captures(title).lastOrNull()?.wholeNumber()
        val isSecondEdition = if (volume != null) {
            volume >= FIRST_SECOND_EDITION_VOLUME
        } else {
            secondEditionTitle.matches(title) || secondEditionPathfinderSKU.matches(sku)
        }
        return if (isSecondEdition) GameSystem.pathfinder2 else GameSystem.pathfinder1
    }
}
