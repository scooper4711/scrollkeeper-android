package io.github.scooper4711.scrollkeeper.library.store

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SaveQueueTest {
    private val written = mutableListOf<String>()

    private fun TestScope.queue(): SaveQueue {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return SaveQueue(CoroutineScope(dispatcher), dispatcher)
    }

    private fun SaveQueue.put(file: String, value: String) = put(file) { written += "$file=$value" }

    @Test
    fun `writes happen in the order they were asked for`() = runTest {
        val queue = queue()
        queue.put("catalog", "1")
        queue.put("settings", "1")
        queue.put(Any()) { written += "removal" }
        advanceUntilIdle()
        assertEquals(listOf("catalog=1", "settings=1", "removal"), written)
    }

    @Test
    fun `a newer write of a file takes the place of one that waits, at the end of the line`() = runTest {
        val queue = queue()
        queue.put("catalog", "1")
        queue.put("settings", "1")
        queue.put("catalog", "2")
        queue.join()
        assertEquals(listOf("settings=1", "catalog=2"), written)
    }

    @Test
    fun `a write that fails is left behind, and the next ones go on`() = runTest {
        val queue = queue()
        queue.put("tags") { throw IOException("the stored file can't be read") }
        queue.put("catalog", "1")
        queue.join()
        queue.put("catalog", "2")
        queue.join()
        assertEquals(listOf("catalog=1", "catalog=2"), written)
    }

    @Test
    fun `one write at a time, and a file asked for meanwhile waits its turn`() = runTest {
        val queue = queue()
        queue.put("catalog", "1")
        runCurrent()
        queue.put("catalog", "2")
        queue.put("catalog", "3")
        queue.join()
        assertEquals(listOf("catalog=1", "catalog=3"), written)
    }
}
