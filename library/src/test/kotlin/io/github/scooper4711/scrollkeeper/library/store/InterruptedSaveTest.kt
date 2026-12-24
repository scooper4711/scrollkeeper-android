package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoPages
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/**
 * A process that ends in the middle of saving. Android ends the app without a word, so whatever the files hold at
 * any moment must be something the next launch can go on from.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InterruptedSaveTest {
    @TempDir
    lateinit var temporary: File

    /** Four new titles, in front of the three the library had. */
    private val bundle = (1..4).map { PaizoPages.record("new$it", "Pathfinder Bounty #$it PDF", "PZO1${it}E") }

    /** What a launch would find, if the process ended now. */
    private data class Found(val isKnownToTheEnd: Boolean, val entitlements: Int, val isReadable: Boolean = true)

    private fun StoreHarness.found(): Found {
        val files = stored()
        val entitlements = files.load().entitlements.size
        val isKnown = files.loadSettings().hasCompletedFullSync(LibrarySource.Paizo)
        return Found(isKnown, entitlements, files.unreadableFiles.isEmpty() && (files.hasCatalog || entitlements == 0))
    }

    /** Looks at the files before every step the store takes, on its own thread and on the disk's. */
    private class Watching(private val inner: CoroutineDispatcher, private val look: () -> Unit) :
        CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) = inner.dispatch(context) {
            look()
            block.run()
        }
    }

    @Test
    fun `whenever the process ends, the settings never say more than the stored list holds`() = runTest {
        val harness = StoreHarness(this, temporary)
        val seen = mutableListOf<Found>()
        val look = { harness.found().let { now -> if (seen.lastOrNull() != now) seen += now } }
        harness.wrapDispatcher = { Watching(it, look) }

        val store = harness.makeSyncedStore()
        harness.paizo.installLibrary(bundle + StoreHarness.records)
        store.checkForNewTitles()
        advanceUntilIdle()

        assertTrue(seen.all { it.isReadable }, "$seen")
        val expected = listOf(
            // The first sync: the list is saved before it is said to be whole.
            Found(isKnownToTheEnd = false, entitlements = 0),
            Found(isKnownToTheEnd = false, entitlements = 3),
            Found(isKnownToTheEnd = true, entitlements = 3),
            // The refresh: first the mark that the list has a gap, then its titles, then that it is whole again.
            Found(isKnownToTheEnd = false, entitlements = 3),
            Found(isKnownToTheEnd = false, entitlements = 7),
            Found(isKnownToTheEnd = true, entitlements = 7)
        )
        assertEquals(expected, seen)
    }

    @Test
    fun `a save that the process's end cut short leaves the file as it was`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        store.addTag("Kept", "PZO1E")
        advanceUntilIdle()

        // The next change is asked for, and half of it is written beside the file, when the process ends.
        store.addTag("Lost", "PZO1E")
        store.close()
        File(harness.data, ".userdata.json123.tmp").writeText("""{"PZO1E":["Kept","Lo""")
        File(harness.data, ".catalog.json456.tmp").writeText("""{"version":1,"entitl""")

        val relaunched = harness.makeSyncedStore()
        val state = relaunched.state.value
        assertEquals(listOf("Kept"), state.title("PZO1E")?.tags)
        assertEquals(emptySet(), state.unreadableFiles)
        assertEquals(2, state.titles.size)

        relaunched.addTag("Later", "PZO1E")
        advanceUntilIdle()
        assertEquals(mapOf("PZO1E" to listOf("Kept", "Later")), harness.stored().load().tags)
    }
}
