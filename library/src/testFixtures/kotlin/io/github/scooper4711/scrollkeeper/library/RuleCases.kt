package io.github.scooper4711.scrollkeeper.library

import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoDateParser
import io.github.scooper4711.scrollkeeper.library.query.LibraryDownloads
import io.github.scooper4711.scrollkeeper.library.query.LibraryQuery
import io.github.scooper4711.scrollkeeper.library.rules.CatalogSnapshot
import io.github.scooper4711.scrollkeeper.library.rules.ClassificationInput
import io.github.scooper4711.scrollkeeper.library.rules.Classifier
import io.github.scooper4711.scrollkeeper.library.rules.EntitlementGrouper
import io.github.scooper4711.scrollkeeper.library.rules.LevelRangeParser
import io.github.scooper4711.scrollkeeper.library.rules.SharedBeginnings
import io.github.scooper4711.scrollkeeper.library.text.TitleNormalizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One case of the table the Apple app writes from its own rules: what goes in, and what it answers. */
class RuleCase(val name: String, val expected: JsonElement, private val answer: () -> JsonElement) {
    /** Why the case can't be run here; empty for one that can. */
    var skipReason: String = ""
        internal set

    /** What this app answers, in the table's form. */
    fun actual(): JsonElement = answer()
}

/** The cases in `json`, the Apple app's `rules.json`. No test library here, so a test on a device can run them too. */
fun ruleCases(json: String): List<RuleCase> = Json.parseToJsonElement(json).jsonObject.flatMap { (rule, cases) ->
    val answer = RuleAnswers.byRule.getValue(rule)
    cases.jsonArray.map { it.jsonObject }.map { case ->
        val name = case.getValue("name").jsonPrimitive.content
        RuleCase("$rule: $name", case.getValue("expected")) { answer(case.getValue("input").jsonObject) }
            .also { it.skipReason = RuleAnswers.skipped[name].orEmpty() }
    }
}

private object RuleAnswers {
    val byRule: Map<String, (JsonObject) -> JsonElement> = mapOf(
        "classify" to ::classify, "levelRange" to ::levelRange, "normalizeTitle" to ::normalizeTitle,
        "group" to ::group, "dates" to ::date, "sortKey" to ::sortKey, "search" to ::search,
        "sharedBeginnings" to ::sharedBeginnings
    )
    val skipped = mapOf(
        "two stores: Paizo\u2019s names win (DriveThruRPG comes later on Android)" to
            "The app has only Paizo for now, and takes another store's entitlement as Paizo's."
    )

    private fun classify(input: JsonObject): JsonElement {
        val metadata = ProductMetadata(
            sku = input.text("sku"), name = input.text("name"), summary = input.text("summary"),
            brand = input.text("brand"), categoryPath = input.texts("categoryPath"),
            startingLevel = input.text("startingLevel")
        )
        val result = Classifier.classify(
            ClassificationInput(input.text("title"), input.text("sku"), metadata, input.texts("formats"))
        )
        return buildJsonObject {
            put("formats", array(result.formats))
            put("gameSystem", JsonPrimitive(result.gameSystem.id))
            put("gameSystemLabel", JsonPrimitive(result.gameSystem.label))
            put("levelLabel", JsonPrimitive(result.levelLabel))
            put("levelRange", range(result.levelRange))
            put("number", JsonPrimitive(result.number))
            put("part", JsonPrimitive(result.part))
            put("productLine", JsonPrimitive(result.productLine.key))
            put("season", JsonPrimitive(result.season))
            put("series", JsonPrimitive(result.series))
        }
    }

    private fun levelRange(input: JsonObject): JsonElement = range(
        if ("field" in input) LevelRangeParser.parseField(input.text("field"))
        else LevelRangeParser.parse(input.text("text"))
    )

    private fun normalizeTitle(input: JsonObject): JsonElement = buildJsonObject {
        put("baseTitle", JsonPrimitive(TitleNormalizer.baseTitle(input.text("title"))))
        put("comparisonKey", JsonPrimitive(TitleNormalizer.comparisonKey(input.text("title"))))
    }

    private fun group(input: JsonObject): JsonElement {
        val entitlements = Json.decodeFromJsonElement<List<Entitlement>>(input.getValue("entitlements"))
        return JsonArray(EntitlementGrouper.makeTitles(CatalogSnapshot(entitlements)).map(::title))
    }

    private fun title(title: LibraryTitle): JsonElement = buildJsonObject {
        put("editions", JsonArray(title.editions.map(::edition)))
        put("formats", array(title.classification.formats))
        put("id", JsonPrimitive(title.id))
        put("sku", JsonPrimitive(title.sku))
        put("title", JsonPrimitive(title.title))
    }

    private fun edition(edition: Edition): JsonElement = buildJsonObject {
        put("displayName", JsonPrimitive(edition.entitlement.displayName))
        put("id", JsonPrimitive(edition.id))
        put("isSavedElsewhere", JsonPrimitive(edition.isSavedElsewhere))
        put("isUnpackedArchive", JsonPrimitive(edition.isUnpackedArchive))
        put("kind", JsonPrimitive(edition.kind.name.replaceFirstChar(Char::lowercaseChar)))
        put("label", JsonPrimitive(edition.label))
    }

    private fun date(input: JsonObject): JsonElement = JsonPrimitive(
        if ("library" in input) PaizoDateParser.parse(input.text("library"))?.toString()
        else PaizoDateParser.parseReleaseDay(input.text("releaseDay"))?.toString()
    )

    private fun sortKey(input: JsonObject): JsonElement =
        JsonPrimitive(LibraryTitle.naturalSortKey(input.text("title")))

    /** Whether the search finds the one title made of the case's entitlement and what is known of it. */
    private fun search(input: JsonObject): JsonElement {
        val entitlement = Json.decodeFromJsonElement<Entitlement>(input.getValue("entitlement"))
        val sku = entitlement.resolvedSKU
        val metadata = ProductMetadata(sku, summary = input.text("summary"), author = input.text("author"))
        val titles = EntitlementGrouper.makeTitles(
            CatalogSnapshot(listOf(entitlement), mapOf(sku to metadata), mapOf(sku to input.texts("tags")))
        )
        return JsonPrimitive(LibraryQuery(searchText = input.text("search")).filter(titles, LibraryDownloads()).any())
    }

    /** Each title's two parts, in the order of the titles; null for one that stays whole. */
    private fun sharedBeginnings(input: JsonObject): JsonElement {
        val titles = input.texts("titles")
        val beginnings = SharedBeginnings(titles)
        return JsonArray(titles.map(beginnings::parts).map { parts ->
            if (parts.beginning.isEmpty()) JsonNull else buildJsonObject {
                put("beginning", JsonPrimitive(parts.beginning))
                put("rest", JsonPrimitive(parts.rest))
            }
        })
    }

    private fun JsonObject.text(key: String): String = this[key]?.jsonPrimitive?.content.orEmpty()

    private fun JsonObject.texts(key: String): List<String> =
        this[key]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }

    private fun array(texts: List<String>): JsonElement = JsonArray(texts.map(::JsonPrimitive))

    private fun range(range: IntRange?): JsonElement =
        if (range == null) JsonNull else JsonArray(listOf(range.first, range.last).map(::JsonPrimitive))
}
