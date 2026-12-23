package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/**
 * The settings say whether the library is known to its end, and the list itself is in another file. When that file
 * is gone or can't be read, the settings are wrong: only a full sync finds the titles again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UnreadableCatalogTest {
    @TempDir
    lateinit var temporary: File

    private fun StoreHarness.isKnownToTheEnd() = stored().loadSettings().hasCompletedFullSync(LibrarySource.Paizo)

    @Test
    fun `a list that can't be read, or is gone, is fetched in full when the user opens the app`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.makeSyncedStore()
        val catalog = File(harness.data, "catalog.json")
        val damages = listOf<(File) -> Unit>({ it.writeText("[{\"packageID\":") }, { it.delete() })

        for (damage in damages) {
            damage(catalog)
            assertTrue(harness.isKnownToTheEnd())
            val asked = harness.paizo.count("customer-library")

            val relaunched = harness.makeSyncedStore()

            assertEquals(2, relaunched.state.value.titles.size)
            assertEquals(asked + 2, harness.paizo.count("customer-library"))
            assertEquals(3, harness.stored().load().entitlements.size)
            assertTrue(harness.isKnownToTheEnd())
        }
    }

    @Test
    fun `a refresh of a list that can't be read lists everything too`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.makeSyncedStore()
        File(harness.data, "catalog.json").writeText("not JSON")

        val store = harness.makeStore()
        store.start(AskedBy.Background)
        advanceUntilIdle()
        assertEquals(0, store.state.value.titles.size)
        store.checkForNewTitles()
        store.awaitIdle()

        assertEquals(2, store.state.value.titles.size)
        assertEquals(false, store.state.value.sync.isRefresh)
    }

    @Test
    fun `an account with nothing in it is known to its end`() = runTest {
        val harness = StoreHarness(this, temporary, records = emptyList())
        harness.makeSyncedStore()
        val asked = harness.paizo.count("customer-library")

        val relaunched = harness.makeSyncedStore()

        assertEquals(0, relaunched.state.value.titles.size)
        assertEquals(asked, harness.paizo.count("customer-library"))
    }
}
