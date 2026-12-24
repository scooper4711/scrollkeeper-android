package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.demo.DemoFileFetcher
import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/**
 * The demo library, which anyone can try without an account and leave again. Partly ported from the Swift's
 * `DemoModeTests`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibrarySessionTest {
    @TempDir
    lateinit var temporary: File

    private val rulebook = "demo-DEMO1003E-0"

    private val demoFolder by lazy { File(temporary, "Demo") }

    /** A session of somebody without an account, and the made-up Paizo that must never hear of the demo. */
    private suspend fun TestScope.session(account: Boolean = false): Pair<LibrarySession, StoreHarness> {
        val harness = StoreHarness(this, temporary, FakePaizo.ACCOUNT.takeIf { account })
        harness.makeStore()
        val session = LibrarySession(harness.environment, DemoSetup(demoFolder, 8.seconds))
        session.start(AskedBy.User)
        advanceUntilIdle()
        return session to harness
    }

    private suspend fun TestScope.demo(): Pair<LibrarySession, StoreHarness> = session().also {
        it.first.startDemo()
        advanceUntilIdle()
    }

    @Test
    fun `the demo library loads signed in, with varied titles, and asks Paizo nothing`() = runTest {
        val (session, harness) = demo()

        val state = session.state.value
        assertTrue(state.isDemo && state.isLoaded)
        assertEquals(AccountState.SignedIn("demo@example.com"), state.account)
        assertEquals(22, state.titles.size)
        assertEquals("", state.sync.failure)
        val lines = state.titles.map { it.classification.productLine }.toSet()
        val expected = setOf(
            ProductLine.Rulebook, ProductLine.AdventurePath, ProductLine.Adventure, ProductLine.SocietyScenario,
            ProductLine.Bounty, ProductLine.Maps, ProductLine.Fiction
        )
        assertTrue(lines.containsAll(expected), "$lines")
        val games = state.titles.map { it.classification.gameSystem }.toSet()
        assertTrue(games.containsAll(setOf(GameSystem.pathfinder2, GameSystem.starfinder2)))

        val volume = checkNotNull(state.title("DEMO3002E"))
        assertEquals("Demo Road", volume.classification.series)
        assertEquals(5..7, volume.classification.levelRange)
        assertEquals("Blake Example", volume.metadata.author)
        assertEquals(96, volume.metadata.pageCount)
        assertEquals(emptyList(), harness.paizo.requests)
        assertSame(session.store.value.state.value, state)
    }

    @Test
    fun `a demo download takes its time and gives a sample file`() = runTest {
        val (session, harness) = demo()
        val store = session.store.value

        store.download(rulebook)
        advanceTimeBy(4.seconds)
        assertTrue(session.state.value.jobs.single().state is JobState.InProgress)
        advanceUntilIdle()

        val book = session.state.value.books.getValue(rulebook).files.single()
        assertContentEquals(DemoFileFetcher.samplePdf, book.readBytes())
        assertTrue(book.path.startsWith(File(demoFolder, "Books").path))
        assertEquals(emptyList(), session.state.value.jobs)
        assertEquals(emptyList(), harness.paizo.requests)
        assertEquals(0, harness.runStarts, "the demo needs no job of Android's")
    }

    @Test
    fun `a demo download can be canceled`() = runTest {
        val (session, _) = demo()

        session.store.value.download(rulebook)
        advanceTimeBy(2.seconds)
        session.store.value.cancelDownload(rulebook)
        advanceUntilIdle()

        assertTrue(session.state.value.books.isEmpty())
        assertEquals(emptyList(), session.state.value.jobs)
    }

    @Test
    fun `the demo refuses one password, so that a refusal can be shown`() = runTest {
        val (session, _) = demo()
        val store = session.store.value
        val rejected = AccountOutcome.Refused("Signing in failed: Paizo did not accept the email and password.")

        assertEquals(rejected, store.signIn("demo@example.com", "wrong"))
        assertEquals(AccountOutcome.Done, store.signIn("demo@example.com", "demo"))

        assertEquals(AccountState.SignedIn("demo@example.com"), session.state.value.account)
    }

    @Test
    fun `a demo started while the one before is still leaving keeps its files`() = runTest {
        val (session, _) = demo()
        session.store.value.addTag("Tried", "DEMO1003E")
        advanceUntilIdle()
        session.store.value.download(rulebook)
        advanceTimeBy(2.seconds)

        session.leaveDemo()
        session.startDemo()
        advanceUntilIdle()

        assertTrue(session.state.value.isDemo)
        assertEquals(22, session.state.value.titles.size)
        assertEquals(emptyList(), checkNotNull(session.state.value.title("DEMO1003E")).tags)
        assertTrue(File(demoFolder, "Library/catalog.json").exists())
    }

    @Test
    fun `leaving the demo deletes its folder and nothing else, even in the middle of a download`() = runTest {
        val (session, harness) = demo()
        val mine = File(harness.data, "userdata.json").apply { parentFile.mkdirs() }
        mine.writeText("""{"PZO1E":["Mine"]}""")
        val beside = File(temporary, "Demo beside").apply { mkdirs() }
        session.store.value.addTag("Tried", "DEMO1003E")
        session.store.value.download(rulebook)
        advanceTimeBy(2.seconds)
        assertTrue(File(demoFolder, "Library/userdata.json").exists())

        session.leaveDemo()
        session.leaveDemo()
        advanceUntilIdle()

        assertFalse(demoFolder.exists())
        assertTrue(mine.exists() && beside.exists() && harness.data.exists())
        assertSame(session.own, session.store.value)
        assertFalse(session.state.value.isDemo)
        assertEquals(AccountState.SignedOut, session.state.value.account)
        assertEquals(emptyList(), harness.paizo.requests)
    }

    @Test
    fun `a demo starts empty each time, and one that the app's end cut short is removed at the next start`() = runTest {
        val (session, harness) = demo()
        session.store.value.addTag("Tried", "DEMO1003E")
        session.store.value.awaitIdle()
        session.startDemo()
        advanceUntilIdle()
        assertEquals(listOf("Tried"), session.state.value.title("DEMO1003E")?.tags, "a second start changes nothing")

        // The app ends here, and is opened again.
        val reopened = LibrarySession(harness.environment, DemoSetup(demoFolder))
        reopened.start(AskedBy.User)
        advanceUntilIdle()
        assertFalse(demoFolder.exists())
        assertFalse(reopened.state.value.isDemo)

        reopened.startDemo()
        advanceUntilIdle()
        assertEquals(emptyList(), reopened.state.value.title("DEMO1003E")?.tags)
    }

    @Test
    fun `the demo isn't shown in place of a library with an account`() = runTest {
        val (session, _) = session(account = true)

        session.startDemo()
        advanceUntilIdle()

        assertFalse(session.state.value.isDemo)
        assertEquals(2, session.state.value.titles.size)
    }

    @Test
    fun `the demo's folder must be its own`() = runTest {
        val harness = StoreHarness(this, temporary, account = null)
        harness.makeStore()
        val inside = listOf(File(harness.data, "Demo"), File(harness.books, "Samples/Demo"))
        for (folder in listOf(temporary, harness.data, harness.books) + inside) {
            assertFailsWith<IllegalArgumentException> { LibrarySession(harness.environment, DemoSetup(folder)) }
        }
    }
}
