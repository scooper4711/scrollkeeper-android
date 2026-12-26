package io.github.scooper4711.scrollkeeper.library.models

/** What kind of product a title is. `key` is how it is stored, as in the Apple app. */
enum class ProductLine(val key: String, val label: String) {
    AdventurePath("adventurePath", "Adventure Paths"),
    Adventure("adventure", "Adventures"),
    SocietyScenario("societyScenario", "Society Scenarios"),
    Quest("quest", "Quests"),
    Bounty("bounty", "Bounties"),
    OneShot("oneShot", "One-Shots"),
    Printables("printables", "Paizo Printables"),
    Rulebook("rulebook", "Rulebooks"),
    Setting("setting", "Setting"),
    PlayerCompanion("playerCompanion", "Player Companions"),
    Maps("maps", "Maps"),
    Pawns("pawns", "Pawns"),
    Cards("cards", "Cards"),

    /**
     * Character sheets, GM screens, trackers and the like. The classifier gives it only to character sheets, by name:
     * stores have no type for the rest that it could go by.
     */
    GameAids("gameAids", "Game Aids"),
    Fiction("fiction", "Fiction"),
    CommunityUse("communityUse", "Community Use"),
    Other("other", "Other");

    companion object {
        /** The type stored as `key`, or null for one this version doesn't know. */
        fun withKey(key: String): ProductLine? = entries.firstOrNull { it.key == key }
    }
}
