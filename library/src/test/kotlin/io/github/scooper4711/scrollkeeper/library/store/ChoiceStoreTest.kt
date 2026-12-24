package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** Ported from the Swift's `ClassificationChoiceStoreTests` and `TypedGameStoreTests`. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChoiceStoreTest {
    @TempDir
    lateinit var temporary: File

    @Test
    fun `a chosen type and game are stored and survive a relaunch`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()

        store.chooseType(ProductLine.GameAids, "PZO1E")
        store.chooseGame(GameSystem.starfinder2, "PZO1E")
        store.chooseGame(GameSystem.other, "unknown")
        store.chooseType(ProductLine.GameAids, "unknown")
        store.nameGame("Starfinder 2E", "unknown")
        store.awaitIdle()

        val title = checkNotNull(store.state.value.title("PZO1E"))
        assertEquals(ProductLine.GameAids, title.classification.productLine)
        assertEquals(GameSystem.starfinder2, title.classification.gameSystem)
        val chosen = ClassificationChoice(GameSystem.starfinder2, ProductLine.GameAids)
        assertEquals(chosen, harness.makeSyncedStore().state.value.title("PZO1E")?.choice)
    }

    @Test
    fun `choosing the automatic value again forgets the choice`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        val automatic = checkNotNull(store.state.value.title("PZO1E")).automaticClassification

        store.chooseGame(GameSystem.starfinder2, "PZO1E")
        store.chooseType(ProductLine.Fiction, "PZO1E")
        store.chooseGame(automatic.gameSystem, "PZO1E")
        store.chooseType(automatic.productLine, "PZO1E")
        store.awaitIdle()

        assertEquals(true, store.state.value.title("PZO1E")?.choice?.isEmpty)
        assertTrue(harness.stored().load().choices.isEmpty())
        assertEquals(true, harness.makeSyncedStore().state.value.title("PZO1E")?.choice?.isEmpty)
    }

    @Test
    fun `choices stay when the account is removed`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        store.chooseGame(GameSystem.starfinder2, "PZO1E")

        store.signOut()
        store.awaitIdle()

        assertEquals(GameSystem.starfinder2, harness.stored().load().choices["PZO1E"]?.gameSystem)
    }

    @Test
    fun `a typed game is stored`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()

        store.nameGame("Savage Worlds", "PZO1E")
        store.nameGame("   ", "PZO1E")
        store.awaitIdle()

        assertEquals("Savage Worlds", store.state.value.title("PZO1E")?.classification?.gameSystem?.label)
        val relaunched = harness.makeSyncedStore().state.value
        assertEquals("Savage Worlds", relaunched.title("PZO1E")?.classification?.gameSystem?.label)
    }

    @Test
    fun `a typed name takes the spelling of the game in the library`() = runTest {
        val store = StoreHarness(this, temporary).makeSyncedStore()

        store.nameGame("Savage Worlds", "PZO1E")
        store.nameGame("savage  WORLDS", "PZO2E")
        store.awaitIdle()

        assertEquals("Savage Worlds", store.state.value.title("PZO2E")?.classification?.gameSystem?.label)
    }
}
