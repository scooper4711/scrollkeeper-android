package io.github.scooper4711.scrollkeeper

import android.app.Application
import android.util.Log
import io.github.scooper4711.scrollkeeper.screens.DayFormats
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The library that is shown, with the one browser through it for the app's whole run. */
class OpenLibrary(val browser: LibraryBrowser, val covers: CoverSource)

/**
 * Makes what lives as long as the process. Here and not in a view model, which ends with its activity: the library
 * and its files have one owner however often a window is made.
 */
class ScrollkeeperApplication : Application() {
    /** Null while there is no library to show, as in a release without the store. */
    val library: OpenLibrary? by lazy { LibraryFactory.connect(this)?.let(::open) }

    private fun open(connection: LibraryConnection): OpenLibrary {
        val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + failures)
        val work = CoroutineScope(SupervisorJob() + Dispatchers.Default + failures)
        val browser = LibraryBrowser(connection.state, connection.actions, DayFormats.standard(), work, main)
        return OpenLibrary(browser, connection.covers)
    }

    private companion object {
        /**
         * One failed action ends only itself. Only the error's class is logged, never its message, which can hold the
         * fields of what failed.
         */
        val failures = CoroutineExceptionHandler { _, error ->
            Log.e("Scrollkeeper", "An action failed: ${error.javaClass.name}")
        }
    }
}
