package io.github.scooper4711.scrollkeeper.library.models

import io.github.scooper4711.scrollkeeper.library.text.TextOrder
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * The game a title is for: one the classifier knows, or one named by DriveThruRPG or the user. `id` is a known game's
 * fixed key ("pathfinder2"), or for another game its name folded, so names that differ only in case or spacing are
 * one game.
 */
@Serializable(with = GameSystem.Stored::class)
class GameSystem private constructor(val id: String, val label: String) {
    /** True for a game the classifier knows. */
    val isKnown: Boolean
        get() = this in known

    val isSecondEdition: Boolean
        get() = this == pathfinder2 || this == starfinder2

    override fun equals(other: Any?): Boolean = other is GameSystem && other.id == id

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = id

    /** Stored as a known game's key or another game's name, which `named` reads back. */
    internal object Stored : KSerializer<GameSystem> {
        override val descriptor = PrimitiveSerialDescriptor("GameSystem", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: GameSystem) =
            encoder.encodeString(if (value.isKnown) value.id else value.label)

        override fun deserialize(decoder: Decoder): GameSystem = named(decoder.decodeString())
    }

    companion object {
        val pathfinder1 = GameSystem("pathfinder1", "Pathfinder 1E")
        val pathfinder2 = GameSystem("pathfinder2", "Pathfinder 2E")
        val starfinder1 = GameSystem("starfinder1", "Starfinder 1E")
        val starfinder2 = GameSystem("starfinder2", "Starfinder 2E")
        val cardGame = GameSystem("cardGame", "Adventure Card Game")
        val other = GameSystem("other", "Other")

        /** The games the classifier knows, in the order they are listed. */
        val known: List<GameSystem> = listOf(pathfinder1, pathfinder2, starfinder1, starfinder2, cardGame, other)

        /**
         * The game called `name`: a known one when it is that game's key or label, in any case; otherwise a game of
         * that name, with its spaces tidied. An empty name is Other.
         */
        fun named(name: String): GameSystem {
            val folded = TextOrder.fold(name)
            if (folded.isEmpty()) return other
            return known.firstOrNull { TextOrder.fold(it.id) == folded || TextOrder.fold(it.label) == folded }
                ?: GameSystem("game:$folded", TextOrder.tidy(name))
        }

        /** Games in the order they are listed: the known ones, then the others by name, Other last. */
        fun sorted(games: Iterable<GameSystem>): List<GameSystem> {
            val unique = games.toSet()
            val named = unique.filterNot { it.isKnown }.sortedWith(compareBy(TextOrder) { it.label })
            return known.filter { it != other && it in unique } + named + listOf(other).filter { it in unique }
        }
    }
}
