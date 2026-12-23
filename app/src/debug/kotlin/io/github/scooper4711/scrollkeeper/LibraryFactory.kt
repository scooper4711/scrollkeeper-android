package io.github.scooper4711.scrollkeeper

import android.content.Context

/** What a debug build connects to. */
internal object LibraryFactory {
    /** Null: this version can't read a library yet, and the app says so. */
    @Suppress("UNUSED_PARAMETER", "FunctionOnlyReturningConstant") // The store will need it.
    fun connect(context: Context): LibraryConnection? = null
}
