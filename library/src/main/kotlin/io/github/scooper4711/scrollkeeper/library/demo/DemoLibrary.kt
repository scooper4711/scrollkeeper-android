package io.github.scooper4711.scrollkeeper.library.demo

import io.github.scooper4711.tabletopkit.accounts.Credentials
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The demo's library: sample titles that are made up, as the Apple app's demo has them, with no real product and no
 * real account. Read from a file that ships inside the app.
 */
object DemoLibrary {
    /** The demo's account. Neither it nor its password is anyone's: nothing is ever asked of Paizo with them. */
    val account = Credentials("demo@example.com", "demo")

    /** The password the demo refuses, so that a refused sign-in can be shown and tested; it accepts any other. */
    const val REFUSED_PASSWORD = "wrong"

    /** Where the demo's files are said to come from. No such host exists. */
    const val FILES_HOST = "files.demo.invalid"

    private const val RESOURCE = "/demo/demo-library.json"

    private val stored: JsonObject by lazy {
        val file = checkNotNull(DemoLibrary::class.java.getResourceAsStream(RESOURCE)) { "The demo has no titles." }
        Json.parseToJsonElement(file.use { it.readBytes().decodeToString() }).jsonObject
    }

    /** The entitlements, in the form of Paizo's library page. */
    internal val records: JsonArray
        get() = stored.getValue("records").jsonArray

    /** What the storefront says of a product; null for one the demo doesn't have. */
    internal fun product(sku: String): JsonObject? = stored.getValue("products").jsonObject[sku]?.jsonObject

    internal fun record(packageID: String): JsonObject? = records.map { it.jsonObject }
        .firstOrNull { it["DigitalPackageID"]?.jsonPrimitive?.content == packageID }
}
