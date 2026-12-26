package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.store.AccountState
import io.github.scooper4711.scrollkeeper.library.store.ArtworkProgress
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
import io.github.scooper4711.scrollkeeper.library.store.SyncProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The words are those of the Swift's `SyncProgress` and `SyncStatusBar`. */
class LibraryStateTest {
    @Test
    fun aTitleIsDownloadedWithOneOfItsEditions() {
        val books = mapOf(
            "rules-epub" to SampleLibrary.book("rules.epub", isOutdated = true), "map" to SampleLibrary.book("map.zip")
        )
        val downloads = SampleLibrary.library(books = books).downloads()
        assertEquals(setOf(SampleLibrary.RULEBOOK, SampleLibrary.MAP), downloads.downloaded)
        assertEquals(setOf(SampleLibrary.RULEBOOK), downloads.outdated)
    }

    @Test
    fun aRefreshSaysWhatItFound() {
        val refresh = SyncProgress(isRunning = true, isRefresh = true)
        assertEquals("Checking Paizo for new titles\u2026", refresh.status)
        assertEquals(
            "Checking Paizo for new titles: 1 page checked, 1 new download so far\u2026",
            refresh.copy(pagesChecked = 1, newDownloads = 1).status
        )
        assertEquals(
            "Checking Paizo for new titles: 2 pages checked, 0 new downloads so far\u2026",
            refresh.copy(pagesChecked = 2).status
        )
        assertEquals(Progress.Unknown, refresh.copy(total = 5).progress)
    }

    @Test
    fun aFullSyncShowsHowFarItIsWhenItCanTell() {
        val sync = SyncProgress(isRunning = true)
        assertEquals("Signing in and asking Paizo for your library\u2026", sync.status)
        assertEquals(Progress.Unknown, sync.progress)
        assertEquals(
            "Loading your Paizo library: 1 download listed, 1 page read\u2026",
            sync.copy(fetched = 1, pagesChecked = 1).status
        )
        assertEquals(
            "Loading your Paizo library: 40 downloads listed, 2 pages read\u2026",
            sync.copy(fetched = 40, pagesChecked = 2).status
        )
        val counted = sync.copy(fetched = 50, total = 200)
        assertEquals("Loading your Paizo library: 50 of 200 downloads listed", counted.status)
        assertEquals(Progress.Known(0.25f), counted.progress)
        assertEquals(Progress.Known(1f), counted.copy(fetched = 300).progress)
    }

    @Test
    fun theBarShowsTheSyncAndTheArtwork() {
        assertTrue(StatusLine.of(LibraryState()).isEmpty())
        val busy = LibraryState(sync = SyncProgress(isRunning = true), artwork = ArtworkProgress(1, 4))
        val lines = StatusLine.of(busy)
        assertEquals(listOf(true, false), lines.map { it.canStop })
        assertEquals("Artwork and summaries: 1 of 4 titles", lines.last().text)
        assertEquals(Progress.Known(0.25f), lines.last().progress)
        assertEquals(Progress.Known(0f), ArtworkProgress().progress)
        val failed = StatusLine.of(LibraryState(sync = SyncProgress(failure = "No connection.")))
        assertEquals(listOf(StatusLine("No connection.", isFailure = true)), failed)
    }

    @Test
    fun `only a failure that is mended under Accounts leads there`() {
        val refused = SyncProgress(failure = "Update your password.", leadsToAccounts = true)
        assertEquals(listOf(true), StatusLine.of(LibraryState(sync = refused)).map { it.leadsToAccounts })
        val again = refused.copy(isRunning = true)
        assertEquals(listOf(false), StatusLine.of(LibraryState(sync = again)).map { it.leadsToAccounts })
    }

    @Test
    fun `nothing prints the account's address`() {
        val state = LibraryState(account = AccountState.SignedIn("player@example.com"))
        assertFalse("player" in state.toString())
    }
}
