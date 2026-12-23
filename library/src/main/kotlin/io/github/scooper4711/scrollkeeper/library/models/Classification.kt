package io.github.scooper4711.scrollkeeper.library.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The automatic classification of a title. */
data class Classification(
    val gameSystem: GameSystem = GameSystem.other,
    val productLine: ProductLine = ProductLine.Other,
    /** Adventure path campaign, or "Season 3" / "Year 3" for society play. */
    val series: String = "",
    /** Adventure path volume, or scenario, quest or bounty number. */
    val number: Int? = null,
    /** Position within an adventure path campaign, such as "2 of 6". */
    val part: String = "",
    val season: Int? = null,
    val levelRange: IntRange? = null,
    /** Uppercased file formats of the title's editions, such as `["PDF", "ZIP"]`. */
    val formats: List<String> = emptyList()
) {
    val levelLabel: String
        get() = when {
            levelRange == null -> ""
            levelRange.first == levelRange.last -> "${levelRange.first}"
            else -> "${levelRange.first}\u2013${levelRange.last}"
        }
}

/**
 * The type and game system the user chose for a title, each null while the automatic one stands. `storedLine` is the
 * type's key as it is stored: a type chosen in a later version, which this one doesn't know, leaves the title its
 * automatic type here, and is stored again as it was (scrollkeeper#169).
 */
@Serializable
data class ClassificationChoice(
    val gameSystem: GameSystem? = null,
    @SerialName("productLine") private val storedLine: String? = null
) {
    constructor(gameSystem: GameSystem?, productLine: ProductLine?) : this(gameSystem, productLine?.key)

    val productLine: ProductLine?
        get() = storedLine?.let(ProductLine::withKey)

    val isEmpty: Boolean
        get() = gameSystem == null && storedLine == null

    /** This choice with another game; the type stays, a later version's too. */
    fun choosing(gameSystem: GameSystem?): ClassificationChoice = copy(gameSystem = gameSystem)

    fun choosing(productLine: ProductLine?): ClassificationChoice = copy(storedLine = productLine?.key)

    /** The automatic classification with the chosen values in its place. */
    fun appliedTo(automatic: Classification): Classification = automatic.copy(
        gameSystem = gameSystem ?: automatic.gameSystem,
        productLine = productLine ?: automatic.productLine
    )
}
