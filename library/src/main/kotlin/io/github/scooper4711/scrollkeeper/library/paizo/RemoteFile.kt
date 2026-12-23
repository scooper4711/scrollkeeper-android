package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource

/** A file that can be requested from its store's download API. */
data class RemoteFile(
    val displayName: String,
    val fileName: String,
    val filePath: String,
    val customerID: String,
    /** The store the file is downloaded from. */
    val source: LibrarySource = LibrarySource.Paizo,
    /** True for a free file at a public address, which the app itself adds: downloaded without a signed link. */
    val isPublic: Boolean = false
) {
    constructor(entitlement: Entitlement) : this(
        displayName = entitlement.displayName,
        fileName = entitlement.fileName,
        filePath = entitlement.filePath,
        customerID = entitlement.customerID,
        source = entitlement.source,
        isPublic = entitlement.packageID.startsWith(BUILT_IN_PREFIX)
    )

    val isAvailable: Boolean
        get() = fileName.isNotEmpty() && filePath.isNotEmpty()

    internal val isLegacyStorage: Boolean
        get() = Entitlement.LEGACY_STORAGE_MARKER in filePath

    /** The storage key the download API expects: the path inside the old bucket, or the file name. */
    internal val downloadKey: String
        get() {
            if (!isLegacyStorage) return PercentEncoding.decode(fileName)
            val path = filePath.substringAfter(Entitlement.LEGACY_STORAGE_MARKER)
            return PercentEncoding.decode(path.trimStart('?').substringBefore('?'))
        }

    /** Without the path, which can be a signed address, and the customer. */
    override fun toString(): String = "RemoteFile($displayName)"

    private companion object {
        /** The start of a built-in title's package ID, which no package from Paizo has. */
        const val BUILT_IN_PREFIX = "builtin-"
    }
}
