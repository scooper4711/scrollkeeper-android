package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/**
 * What the user entered survives a library that doesn't list its titles, and a file this version can't read, in
 * whole or in part (scrollkeeper#169). The second half is ported from the Swift's `KeptUserDataTests`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KeptUserDataStoreTest {
    @TempDir
    lateinit var temporary: File

    private val damaged = """{"PZO1E":["Played"""

    /** As a later version would store it: a type this one doesn't know on one title, a known one on another. */
    private val laterChoice = """"PZO1E":{"gameSystem":"starfinder2","productLine":"hologram"}"""
    private val laterChoices = """{$laterChoice,"PZO2E":{"productLine":"cards"}}"""

    /** As a backup gives them back: for two titles of this account, and one that isn't in it. */
    private val restoredTags = """{"PZO1E":["Played","GM"],"PZO2E":["Printed"],"PZO9E":["Wanted"]}"""
    private val restoredChoices = """{"PZO2E":{"productLine":"fiction"},"PZO9E":{"gameSystem":"starfinder1"}}"""

    private fun TestScope.harness(account: Boolean = true) =
        StoreHarness(this, temporary, FakePaizo.ACCOUNT.takeIf { account }).also { it.data.mkdirs() }

    private fun StoreHarness.write(name: String, text: String) = File(data, name).writeText(text)

    private fun StoreHarness.text(name: String): String = File(data, name).readText()

    private fun StoreHarness.restore() {
        write("userdata.json", restoredTags)
        write("choices.json", restoredChoices)
    }

    @Test
    fun `restored tags and choices are on the right titles after the first full sync`() = runTest {
        val harness = harness()
        harness.restore()

        val state = harness.makeSyncedStore().state.value

        assertEquals(listOf("Played", "GM"), state.title("PZO1E")?.tags)
        assertEquals(listOf("Printed"), state.title("PZO2E")?.tags)
        assertEquals(ProductLine.Fiction, state.title("PZO2E")?.classification?.productLine)
        assertEquals(restoredTags, harness.text("userdata.json"))
        assertEquals(restoredChoices, harness.text("choices.json"))
    }

    @Test
    fun `tags and choices of titles the library doesn't list stay through every change`() = runTest {
        val harness = harness(account = false)
        harness.restore()
        val store = harness.makeSyncedStore()
        assertEquals(emptyList(), store.state.value.titles)

        store.addTag("Lost", "PZO1E")
        store.chooseGame(GameSystem.starfinder2, "PZO9E")
        store.signIn(FakePaizo.EMAIL, FakePaizo.PASSWORD)
        store.awaitIdle()
        store.removeTag("GM", "PZO1E")
        store.chooseType(ProductLine.Cards, "PZO1E")
        store.loadLibrary()
        store.awaitIdle()

        assertEquals(listOf("Played"), store.state.value.title("PZO1E")?.tags)
        assertEquals("""{"PZO1E":["Played"],"PZO2E":["Printed"],"PZO9E":["Wanted"]}""", harness.text("userdata.json"))
        val choices = harness.stored().load().choices
        assertEquals(ClassificationChoice(GameSystem.starfinder1, null as ProductLine?), choices["PZO9E"])
        assertEquals(setOf("PZO1E", "PZO2E", "PZO9E"), choices.keys)
    }

    @Test
    fun `a type from a later version leaves the other choices readable`() = runTest {
        val harness = harness()
        harness.write("choices.json", laterChoices)

        val state = harness.makeSyncedStore().state.value

        val title = checkNotNull(state.title("PZO1E"))
        assertEquals(GameSystem.starfinder2, title.classification.gameSystem)
        assertEquals(title.automaticClassification.productLine, title.classification.productLine)
        assertEquals(ProductLine.Cards, state.title("PZO2E")?.classification?.productLine)
    }

    @Test
    fun `a type or a game from a later version is stored unchanged when another title changes`() = runTest {
        val laterGame = """"PZO1E":{"gameSystem":"starfinder3"}"""
        for (later in listOf(laterChoice, laterGame)) {
            val harness = harness()
            harness.write("choices.json", "{$later}")
            val store = harness.makeSyncedStore()

            store.chooseType(ProductLine.Fiction, "PZO2E")
            store.awaitIdle()

            assertEquals("""{$later,"PZO2E":{"productLine":"fiction"}}""", harness.text("choices.json"))
        }
    }

    @Test
    fun `a type from a later version stays when the game changes and goes when a type is chosen`() = runTest {
        val harness = harness()
        harness.write("choices.json", laterChoices)
        val store = harness.makeSyncedStore()

        store.chooseGame(GameSystem.starfinder1, "PZO1E")
        store.awaitIdle()
        assertContains(harness.text("choices.json"), """"starfinder1","productLine":"hologram"""")

        store.chooseType(ProductLine.Fiction, "PZO1E")
        store.awaitIdle()
        assertContains(harness.text("choices.json"), """"starfinder1","productLine":"fiction"""")
    }

    @Test
    fun `a changed tag leaves unreadable tags as they are`() = runTest {
        val harness = harness()
        harness.write("userdata.json", damaged)
        val store = harness.makeSyncedStore()

        store.addTag("New", "PZO1E")
        store.awaitIdle()

        assertEquals(damaged, harness.text("userdata.json"))
        assertEquals(emptyList(), store.state.value.title("PZO1E")?.tags, "a tag that isn't stored mustn't show")
    }

    @Test
    fun `a chosen type leaves unreadable choices as they are`() = runTest {
        val harness = harness()
        harness.write("choices.json", damaged)
        val store = harness.makeSyncedStore()

        store.chooseType(ProductLine.Fiction, "PZO1E")
        store.nameGame("Savage Worlds", "PZO1E")
        store.awaitIdle()

        assertEquals(damaged, harness.text("choices.json"))
        assertEquals(true, store.state.value.title("PZO1E")?.choice?.isEmpty, "a type that isn't stored mustn't show")
    }
}
