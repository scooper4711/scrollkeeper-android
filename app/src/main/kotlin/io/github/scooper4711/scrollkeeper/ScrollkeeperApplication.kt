package io.github.scooper4711.scrollkeeper

import android.app.Application
import android.util.Log
import io.github.scooper4711.scrollkeeper.device.job.DownloadHost
import io.github.scooper4711.scrollkeeper.files.CoverSource
import io.github.scooper4711.scrollkeeper.files.LibraryCovers
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadRunner
import io.github.scooper4711.scrollkeeper.library.store.AskedBy
import io.github.scooper4711.scrollkeeper.library.store.LibrarySession
import io.github.scooper4711.scrollkeeper.screens.DayFormats
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** The library that is shown, with the one browser through it for the app's whole run. */
class OpenLibrary(val browser: LibraryBrowser, val covers: CoverSource)

/**
 * Makes what lives as long as the process. Here and not in a view model, which ends with its activity: the library
 * and its files have one owner however often a window is made.
 */
class ScrollkeeperApplication : Application(), DownloadHost {
    private val session: LibrarySession by lazy { DeviceLibrary(this).session() }

    /**
     * For the window alone: asking for it the first time is the user opening the app, which brings the library up to
     * date. The download job asks for `downloadRunner` only, so that a process Android starts for it asks nothing
     * more of Paizo than the job needs.
     */
    val library: OpenLibrary by lazy(::open)

    /** Of the user's own library: the demo's downloads need no job. */
    override val downloadRunner: DownloadRunner
        get() = session.own.downloads

    private fun open(): OpenLibrary {
        val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + failures)
        val work = CoroutineScope(SupervisorJob() + Dispatchers.Default + failures)
        work.launch { session.start(AskedBy.User) }
        val browser = LibraryBrowser(session.state, SessionActions(session), DayFormats.standard(), work, main)
        return OpenLibrary(browser, LibraryCovers { session.store.value.coverFile(it) })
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
