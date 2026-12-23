package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import java.time.Instant
import kotlinx.serialization.builtins.ListSerializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EntitlementRecordTest {
    private fun decode(record: Map<String, Any?>): Entitlement? =
        WireJson.decode(EntitlementRecord.serializer(), "${json(record)}")?.toEntitlement()

    @Test
    fun `decodes numeric identifiers`() {
        val entitlement = decode(
            mapOf(
                "DigitalPackageID" to 123_456,
                "CustomerID" to 1001,
                "Product" to mapOf(
                    "name" to "Dark Archive PDF", "sku" to "PZO2111E", "images" to listOf("https://cdn.example/a.jpg")
                ),
                "DigitalPackage" to mapOf(
                    "DisplayName" to "Dark Archive",
                    "DateLastUpdated" to "8/25/2022 15:22",
                    "DigitalAssets" to listOf(7, "x")
                )
            )
        )!!

        assertEquals("123456", entitlement.packageID)
        assertEquals("1001", entitlement.customerID)
        assertEquals("Dark Archive", entitlement.displayName)
        assertEquals("Dark Archive PDF", entitlement.productName)
        assertEquals("PZO2111E", entitlement.resolvedSKU)
        assertEquals(listOf("https://cdn.example/a.jpg"), entitlement.productImageURLs)
        assertEquals(Instant.parse("2022-08-25T15:22:00Z"), entitlement.dateUpdated)
        assertFalse(entitlement.hasFile)
        assertEquals(2, entitlement.assetCount)
        assertFalse(entitlement.isArchive)
    }

    @Test
    fun `the entry's own name and date go before the package's`() {
        val entitlement = decode(
            PaizoPages.record("p", "Entry") + mapOf(
                "PackageDateLastUpdated" to "2024-01-02 03:04:05",
                "CategoryPath" to listOf("Adventures"),
                "Product" to mapOf("sku" to "PZO1E"),
                "DigitalPackage" to mapOf(
                    "DisplayName" to "Package", "DateLastUpdated" to "8/25/2022 15:22",
                    "Products" to listOf(mapOf("sku" to "PZO2E"), mapOf("sku" to null))
                )
            )
        )!!
        assertEquals("Entry", entitlement.displayName)
        assertEquals(Instant.parse("2024-01-02T03:04:05Z"), entitlement.dateUpdated)
        assertEquals(listOf("PZO1E", "PZO2E"), entitlement.productSKUs)
        assertEquals(listOf("Adventures"), entitlement.categoryPath)
    }

    @Test
    fun `an entry with nothing but its identifier is an entitlement without a file`() {
        assertEquals(Entitlement(packageID = "p", displayName = ""), decode(mapOf("DigitalPackageID" to "p")))
        assertEquals(
            Entitlement(packageID = "p", displayName = ""),
            decode(mapOf("DigitalPackageID" to "p", "DigitalPackage" to emptyMap<String, String>()))
        )
    }

    @Test
    fun `an entry without an identifier is none`() {
        assertNull(decode(mapOf("PackageDisplayName" to "No identifier")))
    }

    @Test
    fun `text or a whole number is a flexible string and other types are empty`() {
        val decoded = WireJson.decode(
            ListSerializer(FlexibleString.serializer()), """["a", 7, 12.0, 1.5, true, null, {}, [1]]"""
        )
        assertEquals(listOf("a", "7", "12", "", "", "", "", ""), decoded?.map { it.value })
    }
}
