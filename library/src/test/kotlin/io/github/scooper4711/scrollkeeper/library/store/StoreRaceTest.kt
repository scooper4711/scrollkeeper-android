package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoPages
import java.io.File
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

/** Two things at once: what the user asks for while Paizo's answer is still on its way, and from two sides. */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreRaceTest {
    @TempDir
    lateinit var temporary: File

    private val secondPage = "https://app.paizo.com/customer-library?token=${FakePaizo.TOKEN}&page=2"

    private fun StoreHarness.isKnownToTheEnd() = stored().loadSettings().hasCompletedFullSync(LibrarySource.Paizo)

    /**
     * A first sync that has shown its first page, while the second takes ten seconds and can't be called back: its
     * answer arrives whatever the store has decided meanwhile.
     */
    private suspend fun TestScope.storeInTheMiddleOfASync(harness: StoreHarness): LibraryStore {
        harness.paizo.on(secondPage) { request ->
            withContext(NonCancellable) { delay(10.seconds) }
            FakePaizo.answer(request, PaizoPages.libraryPageHTML(StoreHarness.records.drop(2), 3))
        }
        val store = harness.makeStore()
        store.start(AskedBy.User)
        advanceTimeBy(5.seconds)
        assertTrue(store.state.value.sync.isRunning)
        assertEquals(listOf("PZO1E"), store.state.value.titles.map { it.id })
        return store
    }

    @Test
    fun `a sign-out during a sync waits for it to stop, and nothing lands afterward`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = storeInTheMiddleOfASync(harness)
        store.addTag("Mine", "PZO1E")

        assertEquals(AccountOutcome.Done, store.signOut())

        assertTrue(currentTime >= 10_000, "the page on its way has ended before the sign-out says it is done")
        val asked = harness.paizo.requests.size
        advanceUntilIdle()
        val state = store.state.value
        assertEquals(AccountState.SignedOut, state.account)
        assertEquals(listOf("PZO1E"), state.titles.map { it.id }, "what was listed until then stays")
        assertEquals(SyncProgress(), state.sync)
        assertEquals(asked, harness.paizo.requests.size)
        val stored = harness.stored().load()
        assertEquals(2, stored.entitlements.size)
        assertEquals(mapOf("PZO1E" to listOf("Mine")), stored.tags)
        assertFalse(harness.isKnownToTheEnd())
        assertEquals(listOf("PZO1E"), harness.makeSyncedStore().state.value.titles.map { it.id })
    }

    @Test
    fun `a stop during a page keeps what was shown, and the page's answer is not taken`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = storeInTheMiddleOfASync(harness)

        store.stopLoading()
        advanceUntilIdle()

        val state = store.state.value
        assertFalse(state.sync.isRunning)
        assertEquals("", state.sync.failure)
        assertEquals(listOf("PZO1E"), state.titles.map { it.id })
        assertEquals(2, harness.stored().load().entitlements.size)
        assertFalse(harness.isKnownToTheEnd(), "a list that was stopped is not known to its end")

        // The next launch lists it in full.
        harness.paizo.installLibrary(StoreHarness.records)
        assertEquals(2, harness.makeSyncedStore().state.value.titles.size)
        assertTrue(harness.isKnownToTheEnd())
    }

    @Test
    fun `a start asked for while a stopped sync still ends is left out, and the next one runs`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = storeInTheMiddleOfASync(harness)

        // As in the Apple app: one sync at a time, and one that is ending still counts.
        store.stopLoading()
        store.loadLibrary()
        store.loadLibrary()
        advanceUntilIdle()
        assertFalse(store.state.value.sync.isRunning)
        assertEquals(1, store.state.value.titles.size)

        harness.paizo.installLibrary(StoreHarness.records)
        store.loadLibrary()
        store.loadLibrary()
        advanceUntilIdle()

        assertEquals(2, store.state.value.titles.size)
        assertEquals(3, harness.stored().load().entitlements.size)
        assertTrue(harness.isKnownToTheEnd())
        assertEquals(1, harness.paizo.count("page=2") - 1, "two starts in one moment are one sync")
    }

    @Test
    fun `changes to tags from several threads at once are all kept`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()

        val threads = (1..8).map { number ->
            thread { repeat(25) { store.addTag("tag $number-$it", if (it % 2 == 0) "PZO1E" else "PZO2E") } }
        }
        threads.forEach { it.join() }
        advanceUntilIdle()

        val expected = (1..8).flatMap { number -> (0 until 25).map { "tag $number-$it" } }.toSet()
        val shown = store.state.value.titles.flatMap { it.tags }
        assertEquals(200, shown.size)
        assertEquals(expected, shown.toSet())
        assertEquals(expected, harness.stored().load().tags.values.flatten().toSet())
        assertEquals(8 * 13, harness.makeSyncedStore().state.value.title("PZO1E")?.tags?.size)
    }

    @Test
    fun `changes asked for in one moment happen in the order they were asked`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()

        store.addTag("First", "PZO1E")
        store.removeTag("First", "PZO1E")
        store.addTag("Second", "PZO1E")
        store.addTag("Other", "PZO2E")
        store.removeTag("Never there", "PZO2E")
        advanceUntilIdle()

        assertEquals(listOf("Second"), store.state.value.title("PZO1E")?.tags)
        assertEquals(mapOf("PZO1E" to listOf("Second"), "PZO2E" to listOf("Other")), harness.stored().load().tags)
    }
}
