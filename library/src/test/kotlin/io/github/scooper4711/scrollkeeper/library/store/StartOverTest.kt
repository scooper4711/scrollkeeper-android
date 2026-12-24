package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.stored.UserDataFile
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/**
 * The notice about files that can't be read, and starting over, which sets them aside (scrollkeeper#169). Ported
 * from the Swift's `StartOverTests`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StartOverTest {
    @TempDir
    lateinit var temporary: File

    private val damaged = "not JSON"

    private fun TestScope.harness() = StoreHarness(this, temporary).also { it.data.mkdirs() }

    private fun StoreHarness.damage(vararg files: UserDataFile) =
        files.forEach { File(data, it.fileName).writeText(damaged) }

    @Test
    fun `missing files are an empty library that saves`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        assertTrue(store.state.value.unreadableFiles.isEmpty())
        assertFalse(store.state.value.showsUnreadableNotice)

        store.addTag(" Played\n", "PZO1E")
        store.addTag("Played", "PZO1E")
        store.addTag("  ", "PZO1E")
        store.addTag("Played", "unknown")
        store.removeTag("Never", "PZO1E")
        store.awaitIdle()

        assertEquals(listOf("Played"), harness.makeSyncedStore().state.value.title("PZO1E")?.tags)
    }

    @Test
    fun `the user hears of an unreadable file at launch and when a change is refused`() = runTest {
        val harness = harness()
        harness.damage(UserDataFile.Tags)
        val store = harness.makeSyncedStore()
        assertEquals(setOf(UserDataFile.Tags), store.state.value.unreadableFiles)
        assertTrue(store.state.value.showsUnreadableNotice)

        store.dismissUnreadableNotice()
        store.chooseType(ProductLine.Fiction, "PZO1E")
        store.awaitIdle()
        assertFalse(store.state.value.showsUnreadableNotice, "types can still be chosen")
        store.addTag("New", "PZO1E")
        store.awaitIdle()

        assertTrue(store.state.value.showsUnreadableNotice)
    }

    @Test
    fun `starting over renames the files and saves again`() = runTest {
        val harness = harness()
        harness.damage(UserDataFile.Tags, UserDataFile.Choices)
        val taken = File(harness.data, "userdata-unreadable-1.json").apply { writeText("earlier") }
        val store = harness.makeSyncedStore()

        store.startOver()
        store.addTag("New", "PZO1E")
        store.chooseType(ProductLine.Fiction, "PZO1E")
        store.awaitIdle()

        assertTrue(store.state.value.unreadableFiles.isEmpty())
        assertFalse(store.state.value.showsUnreadableNotice)
        assertEquals("earlier", taken.readText())
        assertEquals(damaged, File(harness.data, "userdata-unreadable-2.json").readText())
        assertEquals(damaged, File(harness.data, "choices-unreadable-1.json").readText())
        val relaunched = harness.makeSyncedStore().state.value
        assertEquals(listOf("New"), relaunched.title("PZO1E")?.tags)
        assertEquals(ProductLine.Fiction, relaunched.title("PZO1E")?.classification?.productLine)
    }

    @Test
    fun `a file that can't be renamed keeps the notice`() = runTest {
        val harness = harness()
        harness.damage(UserDataFile.Tags)
        val store = harness.makeSyncedStore()
        File(harness.data, UserDataFile.Tags.fileName).delete()

        store.startOver()
        store.awaitIdle()

        assertEquals(setOf(UserDataFile.Tags), store.state.value.unreadableFiles)
        assertTrue(store.state.value.showsUnreadableNotice)
    }
}
