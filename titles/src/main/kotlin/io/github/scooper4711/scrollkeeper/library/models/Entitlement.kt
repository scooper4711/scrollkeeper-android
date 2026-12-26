package io.github.scooper4711.scrollkeeper.library.models

import java.time.Instant
import java.util.Locale
import kotlinx.serialization.Serializable

/** One downloadable package the account owns, as listed by its store's library. Stored as the Apple app stores it. */
@Serializable
data class Entitlement(
    val packageID: String,
    val displayName: String,
    val customerID: String = "",
    val providedBySKU: String = "",
    val productSKUs: List<String> = emptyList(),
    val productName: String = "",
    val productImageURLs: List<String> = emptyList(),
    val fileName: String = "",
    val filePath: String = "",
    val assetCount: Int = 0,
    val categoryPath: List<String> = emptyList(),
    @Serializable(with = StoredDate::class) val dateGranted: Instant? = null,
    @Serializable(with = StoredDate::class) val dateUpdated: Instant? = null,
    val source: LibrarySource = LibrarySource.Paizo,
    /** The file's checksum where the store gives one; empty for Paizo, which doesn't. */
    val checksum: String = ""
) {
    /** The product SKU this entitlement belongs to, or an empty string when Paizo gives none. */
    val resolvedSKU: String
        get() = (listOf(providedBySKU) + productSKUs).firstOrNull(::isUsableSKU).orEmpty()

    val hasFile: Boolean
        get() = filePath.isNotEmpty() && fileName.isNotEmpty()

    val isLegacyStorage: Boolean
        get() = LEGACY_STORAGE_MARKER in filePath

    /** True when the file is a zip archive holding the files the user actually wants. */
    val isArchive: Boolean
        get() = fileExtension == "zip"

    /**
     * Lowercased file extension without the dot, or an empty string. As in Foundation, a name that is only an
     * extension (".pdf") has none, and neither has one with a space after its last dot ("Vol. 2 maps").
     */
    val fileExtension: String
        get() {
            val name = fileName.trimEnd('/').substringAfterLast('/')
            val extension = name.substringAfterLast('.', "")
            val hasName = name.substringBeforeLast('.').any { it != '.' }
            return if (hasName && ' ' !in extension) extension.lowercase(Locale.ROOT) else ""
        }

    /** Without the customer, and without the path, which can be a signed address: a list of these may be printed. */
    override fun toString(): String = "Entitlement($packageID, $displayName)"

    /** What a check found, taken over. What Paizo leaves out keeps its known value. */
    fun updated(status: FileStatus): Entitlement {
        val dated = copy(dateUpdated = status.dateUpdated ?: dateUpdated)
        if (status.fileName.isEmpty() || status.filePath.isEmpty()) return dated
        return dated.copy(fileName = status.fileName, filePath = status.filePath)
    }

    private fun isUsableSKU(sku: String): Boolean = sku.isNotEmpty() && sku.lowercase(Locale.ROOT) != "undefined"

    companion object {
        /** Marker in the file path of packages kept in Paizo's older storage bucket. */
        const val LEGACY_STORAGE_MARKER = "com.paizo.downloads.raw/"
    }
}

/** One page of the library listing. */
data class LibraryPage(val entitlements: List<Entitlement>, val totalCount: Int, val tokenExpired: Boolean = false)

/** What Paizo currently holds for one edition: when its file last changed and where it is. */
data class FileStatus(val packageID: String, val dateUpdated: Instant?, val fileName: String, val filePath: String) {
    /** Without the path, which can be a signed address. */
    override fun toString(): String = "FileStatus($packageID)"
}
