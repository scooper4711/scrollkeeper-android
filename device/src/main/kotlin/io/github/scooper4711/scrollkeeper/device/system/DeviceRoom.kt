package io.github.scooper4711.scrollkeeper.device.system

import android.content.Context
import android.os.storage.StorageManager
import io.github.scooper4711.scrollkeeper.device.fetch.StorageRoom
import java.io.File
import java.io.IOException

/** The room Android can make in a folder, counting the caches it would clear for it. Not for the main thread. */
class DeviceRoom(context: Context) : StorageRoom {
    private val storage = context.getSystemService(StorageManager::class.java)

    /** Without an answer from Android there is room as far as anyone knows: writing says so when there isn't. */
    override fun bytesIn(folder: File): Long = try {
        storage.getAllocatableBytes(storage.getUuidForPath(folder))
    } catch (_: IOException) {
        Long.MAX_VALUE
    }
}
