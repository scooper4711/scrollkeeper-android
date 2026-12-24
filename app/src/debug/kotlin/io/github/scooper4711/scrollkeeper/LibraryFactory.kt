package io.github.scooper4711.scrollkeeper

import android.content.Context
import io.github.scooper4711.scrollkeeper.preview.PreviewLibrary

/** What a debug build connects to until there is a store: made-up titles, so the screens can be looked at. */
internal object LibraryFactory {
    fun connect(context: Context): LibraryConnection? {
        val preview = PreviewLibrary(AppFolders(context.filesDir).books)
        return LibraryConnection(preview.state, preview) { _, _ -> null }
    }
}
