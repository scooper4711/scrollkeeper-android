package io.github.scooper4711.scrollkeeper.library.stored

import java.io.File
import java.io.IOException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One of this app's own files, which the Apple app doesn't have: a JSON object with a `version` beside its fields.
 * One that a later version wrote, or that can't be read, is set aside under another name and never written over; the
 * app goes on with `empty`. The value is kept in memory after the first reading, so there is one of these per file.
 */
internal class VersionedFile<T : Any>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val empty: T
) {
    private var held: T? = null

    /** The stored value. While a file that can't be read can't be renamed either, `empty`, and saving fails. */
    fun load(): T = try {
        loadOrSetAside()
    } catch (_: IOException) {
        empty
    }

    @Throws(IOException::class)
    fun save(value: T) {
        if (loadOrSetAside() == value) return
        val fields = StoredJson.format.encodeToJsonElement(serializer, value).jsonObject
        val versioned = JsonObject(mapOf(VERSION_FIELD to JsonPrimitive(VERSION)) + fields)
        StoredJson.write(file, JsonObject.serializer(), versioned)
        held = value
    }

    private fun loadOrSetAside(): T = held ?: run {
        val stored = StoredJson.decoding(::decode)
        if (stored == null && file.exists()) StoredJson.setAside(file)
        (stored ?: empty).also { held = it }
    }

    private fun decode(): T {
        val root = StoredJson.format.parseToJsonElement(StoredJson.text(file)).jsonObject
        val version = root[VERSION_FIELD]?.jsonPrimitive?.int
        require(version == VERSION) { "${file.name} has version $version, not $VERSION" }
        return StoredJson.format.decodeFromJsonElement(serializer, root)
    }

    private companion object {
        const val VERSION_FIELD = "version"
        const val VERSION = 1
    }
}
