package io.github.scooper4711.scrollkeeper

import android.graphics.Bitmap
import io.github.scooper4711.scrollkeeper.screens.LibraryActions
import io.github.scooper4711.scrollkeeper.screens.LibraryState
import kotlinx.coroutines.flow.StateFlow

/** A library the app can show: what is in it, what can be done to it, and its covers. The store is one. */
class LibraryConnection(
    val state: StateFlow<LibraryState>,
    val actions: LibraryActions,
    val covers: CoverSource
)

/**
 * The covers on this device. It is asked each time a title comes into view, so it keeps the recent ones ready, and it
 * reads and decodes away from the main thread.
 */
fun interface CoverSource {
    /** The whole cover of the product, decoded for about this many pixels of height; null when it can't be had. */
    suspend fun cover(sku: String, height: Int): Bitmap?
}
