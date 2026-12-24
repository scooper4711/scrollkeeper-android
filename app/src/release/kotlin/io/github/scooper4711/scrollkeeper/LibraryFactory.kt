package io.github.scooper4711.scrollkeeper

import android.content.Context

/** What a release connects to. */
internal object LibraryFactory {
    /** Null: this version can't read a library yet, and the app says so. */
    @Suppress("UNUSED_PARAMETER", "FunctionOnlyReturningConstant") // The debug build's twin needs it, as the store will.
    fun connect(context: Context): LibraryConnection? = null
}
