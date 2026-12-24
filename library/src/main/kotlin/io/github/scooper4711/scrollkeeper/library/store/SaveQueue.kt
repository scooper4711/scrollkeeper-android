package io.github.scooper4711.scrollkeeper.library.store

import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Writes the library's files one at a time, in the order they were asked for, away from the thread that changes the
 * library. Each write stores all of its file, so one that fails is made good by the next.
 *
 * Used from the store's one thread only; `disk` is where the writing happens.
 */
internal class SaveQueue(private val scope: CoroutineScope, private val disk: CoroutineDispatcher) {
    private val waiting = LinkedHashMap<Any, () -> Unit>()
    private var writer: Job? = null

    /**
     * Queues a write of all of `file`. One that still waits for the same file is dropped, and this one goes to the
     * end of the line: what was asked for before it is still written before it.
     */
    fun put(file: Any, write: () -> Unit) {
        waiting.remove(file)
        waiting[file] = write
        if (writer?.isActive != true) writer = scope.launch { writeAll() }
    }

    /** Returns once nothing waits and nothing is being written. */
    suspend fun join() {
        while (writer?.isActive == true) writer?.join()
    }

    private suspend fun writeAll() {
        while (waiting.isNotEmpty()) {
            val write = waiting.remove(waiting.keys.first()) ?: continue
            withContext(disk) { attempt(write) }
        }
    }

    private fun attempt(write: () -> Unit) {
        try {
            write()
        } catch (_: IOException) {
            // The next write of this file stores everything again.
        }
    }
}
