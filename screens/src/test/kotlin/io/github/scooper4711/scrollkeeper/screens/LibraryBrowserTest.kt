package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.query.LibraryQuery
import io.github.scooper4711.scrollkeeper.library.query.LibraryScope
import io.github.scooper4711.scrollkeeper.library.store.AccountOutcome
import io.github.scooper4711.scrollkeeper.library.store.AlsoRemoved
import io.github.scooper4711.scrollkeeper.library.store.FormerFiles
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
import io.github.scooper4711.scrollkeeper.library.store.SyncProgress
import io.github.scooper4711.scrollkeeper.library.store.UndeletedNotice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryBrowserTest {
    private val library = MutableStateFlow(SampleLibrary.library())
    private val actions = RecordingActions()

    private fun browsing(test: suspend TestScope.(LibraryBrowser) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        test(LibraryBrowser(library, actions, SampleLibrary.formats, backgroundScope, backgroundScope))
    }

    private fun LibraryBrowser.shownTitles() = assertIs<CatalogState.Titles>(catalog.value).cells.map { it.id }

    @Test
    fun theTitlesFollowTheSearchTheScopeAndTheFilters() = browsing { browser ->
        assertEquals(3, browser.shownTitles().size)
        browser.search("errand")
        assertEquals(listOf(SampleLibrary.ADVENTURE), browser.shownTitles())
        browser.search("")
        browser.open(Sheet.Scopes)
        browser.show(LibraryScope.OfProductLine(ProductLine.Maps))
        assertEquals(listOf(SampleLibrary.MAP), browser.shownTitles())
        assertEquals("Maps", browser.scopes.value.title)
        assertEquals(Sheet.None, browser.place.value.sheet)
        browser.show(LibraryScope.All)
        browser.toggle(FilterChoice.OfType(ProductLine.Rulebook))
        assertEquals(listOf(SampleLibrary.RULEBOOK), browser.shownTitles())
        assertTrue(browser.filters.value.isOn)
        browser.clear(FilterKind.Type)
        assertFalse(browser.filters.value.isOn)
        browser.toggle(FilterChoice.OfLevel(20))
        browser.act(EmptyAction.ClearFilters)
        assertEquals(3, browser.shownTitles().size)
    }

    @Test
    fun aStepOfADownloadLeavesTheListAlone() = browsing { browser ->
        val before = browser.catalog.value
        library.value = library.value.copy(jobs = listOf(SampleLibrary.job("rules-pdf", JobState.InProgress(0.0))))
        assertSame(before, browser.catalog.value)
        assertEquals(1, browser.downloads.value.pendingCount)
    }

    @Test
    fun aTitleOpensAndBackClosesIt() = browsing { browser ->
        browser.openTitle(SampleLibrary.MAP)
        assertEquals(SampleLibrary.MAP, assertIs<DetailsState.Shown>(browser.details.value).id)
        assertEquals(listOf("checkForUpdates ${SampleLibrary.MAP}"), actions.calls)
        browser.open(Sheet.Downloads)
        browser.back()
        assertIs<DetailsState.Shown>(browser.details.value)
        browser.back()
        assertEquals(DetailsState.NoTitle, browser.details.value)
        assertEquals(Place(), browser.place.value)
        browser.openTitle(SampleLibrary.MAP)
        browser.closeTitle()
        assertEquals(Place(), browser.place.value)
    }

    @Test
    fun theFirstDownloadWaitsUntilTheNoticeIsRead() = browsing { browser ->
        browser.download("map")
        assertEquals("map", browser.awaitingNotice.value)
        browser.dismissNotice()
        browser.downloadAfterNotice()
        assertTrue(actions.calls.isEmpty())
        browser.download("map")
        browser.downloadAfterNotice()
        assertEquals(listOf("acknowledge", "download map"), actions.calls)
        assertEquals("", browser.awaitingNotice.value)
        library.value = library.value.copy(knowsBooksGoWithApp = true)
        browser.download("rules-pdf")
        assertEquals("download rules-pdf", actions.calls.last())
    }

    @Test
    fun signingInGoesBackToTheAccounts() = browsing { browser ->
        browser.open(Page.Accounts)
        browser.open(Page.SignIn)
        val form = browser.signIn
        assertEquals("player@example.com", form.state.value.email)
        form.submit()
        assertTrue(actions.calls.isEmpty())
        form.typeEmail(" player@example.com ")
        form.typePassword("sample-password")
        assertTrue(form.state.value.canSubmit)
        assertFalse("sample-password" in form.state.value.toString())
        form.submit()
        assertEquals(listOf("signIn player@example.com"), actions.calls)
        assertEquals(SignInState(), form.state.value)
        assertEquals(Page.Accounts, browser.place.value.page)
    }

    @Test
    fun aRefusedSignInStaysOpenWithTheReason() = browsing { browser ->
        actions.outcome = AccountOutcome.Refused("Paizo said no.")
        browser.open(Page.SignIn)
        browser.signIn.typePassword("sample-password")
        browser.signIn.submit()
        assertEquals("Paizo said no.", browser.signIn.state.value.problem)
        assertFalse(browser.signIn.state.value.isWorking)
        assertEquals(Page.SignIn, browser.place.value.page)
    }

    @Test
    fun leavingTheFormEndsTheTryAndForgetsThePassword() = browsing { browser ->
        actions.beforeAnswer = { awaitCancellation() }
        browser.open(Page.SignIn)
        browser.signIn.typePassword("sample-password")
        browser.signIn.submit()
        assertTrue(browser.signIn.state.value.isWorking)
        browser.back()
        assertEquals(SignInState(), browser.signIn.state.value)
        assertEquals(Page.Accounts, browser.place.value.page)
    }

    @Test
    fun aSignOutThatFailsSaysWhy() = browsing { browser ->
        actions.outcome = AccountOutcome.Refused("The disk is full.")
        browser.signOut()
        assertEquals("The disk is full.", browser.signOutProblem.value)
        browser.open(Page.Accounts)
        assertEquals("", browser.signOutProblem.value)
        actions.outcome = AccountOutcome.Done
        browser.signOut()
        assertEquals("", browser.signOutProblem.value)
    }

    @Test
    fun theEmptyPagesActionsDoWhatTheySay() = browsing { browser ->
        browser.act(EmptyAction.OpenAccounts)
        assertEquals(Page.Accounts, browser.place.value.page)
        browser.act(EmptyAction.LoadLibrary)
        browser.search("errand")
        browser.act(EmptyAction.TryDemo)
        assertEquals(LibraryQuery(), browser.query.value)
        assertEquals(Place(), browser.place.value)
        browser.search("errand")
        browser.leaveDemo()
        assertEquals("", browser.query.value.searchText)
        assertEquals(listOf("loadLibrary", "startDemo", "leaveDemo"), actions.calls)
    }

    @Test
    fun aNewBrowserShowsWhatWasKeptAndAnOldOneStaysAsItIs() = browsing { browser ->
        browser.openTitle(SampleLibrary.MAP)
        browser.search("harbor")
        val saved = browser.saved()
        browser.restore(SavedPlace(Page.Settings.name, "", ""))
        assertEquals(saved, browser.saved())
        val next = LibraryBrowser(library, actions, SampleLibrary.formats, backgroundScope, backgroundScope)
        next.restore(saved.copy(page = Page.SignIn.name))
        assertEquals(Place(titleID = SampleLibrary.MAP), next.place.value)
        assertEquals("harbor", next.query.value.searchText)
        next.restore(SavedPlace(Page.Settings.name, "", ""))
        assertEquals(Page.Library, next.place.value.page)
    }

    @Test
    fun theFrameKnowsWhenItCanCheckForNewTitles() = browsing { browser ->
        assertTrue(browser.frame.value.canCheckForNewTitles)
        library.value = library.value.copy(sync = SyncProgress(isRunning = true))
        assertFalse(browser.frame.value.canCheckForNewTitles)
        library.value = LibraryState(isLoaded = true)
        assertFalse(browser.frame.value.canCheckForNewTitles)
    }

    @Test
    fun theLayoutFollowsTheWidthAndTheTextsSize() {
        assertEquals(WindowLayout.OneColumn, WindowLayout.of(411, 1f))
        assertEquals(WindowLayout.TwoColumns, WindowLayout.of(800, 0.85f))
        assertEquals(WindowLayout.ThreeColumns, WindowLayout.of(1280, 1f))
        assertEquals(WindowLayout.TwoColumns, WindowLayout.of(1280, 2f))
    }

    @Test
    fun backGoesOneStepAtATime() {
        val place = Place(Page.SignIn, "title", Sheet.About)
        assertEquals(Place(Page.SignIn, "title"), place.back())
        assertEquals(Place(Page.Accounts, "title"), place.back().back())
        assertEquals(Place(titleID = "title"), place.back().back().back())
        assertTrue(Place(titleID = "title").canGoBack(WindowLayout.OneColumn))
        assertTrue(Place(titleID = "title").canGoBack(WindowLayout.TwoColumns))
        assertFalse(Place(titleID = "title").canGoBack(WindowLayout.ThreeColumns))
        assertTrue(Place(Page.Settings).canGoBack(WindowLayout.ThreeColumns))
        assertTrue(Place(sheet = Sheet.Filters).canGoBack(WindowLayout.ThreeColumns))
        assertFalse(Place().canGoBack(WindowLayout.OneColumn))
    }

    @Test
    fun `what an earlier account left is said above the titles until the accounts are opened`() = browsing { browser ->
        library.value = library.value.copy(former = FormerFiles(2, 12, isNew = true))
        assertEquals("2 downloads (1 KB)", browser.frame.value.formerFiles)
        browser.open(Page.Settings)
        assertEquals(emptyList(), actions.calls)

        browser.open(Page.Accounts)
        assertEquals(listOf("dismissFormerNotice"), actions.calls)

        library.value = library.value.copy(former = FormerFiles(2, 12, isNew = false))
        assertEquals("", browser.frame.value.formerFiles)
        assertEquals("2 downloads (1 KB)", browser.accounts.value.formerFiles)
        browser.open(Page.Accounts)
        assertEquals(1, actions.calls.size)
    }

    @Test
    fun `what couldn't be deleted is said, over whatever is open`() = browsing { browser ->
        assertFalse(browser.undeleted.value.isShown)
        browser.openTitle(SampleLibrary.MAP)
        library.value = library.value.copy(undeleted = UndeletedNotice("The Download Wasn't Deleted", "Why."))
        assertEquals("Why.", browser.undeleted.value.text)
        assertIs<DetailsState.Shown>(browser.details.value)
    }

    @Test
    fun `removing the library passes on what was chosen, and says why when it fails`() = browsing { browser ->
        browser.search("map")
        browser.removeLibrary(AlsoRemoved(books = true))
        assertEquals(listOf("removeLibrary tags=false books=true"), actions.calls)
        assertEquals("", browser.query.value.searchText)
        assertEquals("", browser.signOutProblem.value)

        actions.outcome = AccountOutcome.Refused("Not all of it.")
        browser.removeLibrary(AlsoRemoved())
        assertEquals("Not all of it.", browser.signOutProblem.value)
    }
}
