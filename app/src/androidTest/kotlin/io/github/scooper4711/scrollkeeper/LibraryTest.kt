package io.github.scooper4711.scrollkeeper

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.scooper4711.scrollkeeper.AppLaunch.waitForNoTag
import io.github.scooper4711.scrollkeeper.AppLaunch.waitForNoText
import io.github.scooper4711.scrollkeeper.AppLaunch.waitForTag
import io.github.scooper4711.scrollkeeper.AppLaunch.waitForText
import io.github.scooper4711.scrollkeeper.ui.CATALOG
import io.github.scooper4711.scrollkeeper.ui.CLEAR_FILTERS
import io.github.scooper4711.scrollkeeper.ui.DETAILS
import io.github.scooper4711.scrollkeeper.ui.FILTER_BUTTON
import io.github.scooper4711.scrollkeeper.ui.FILTER_PANEL
import io.github.scooper4711.scrollkeeper.ui.SEARCH_FIELD
import io.github.scooper4711.scrollkeeper.ui.TAG_FIELD
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The ways through the library, on the demo's made-up titles. Nothing here signs in, and the demo's downloads
 * never use the network. For a phone: a wide window keeps the details open, and Back leaves the app there.
 */
@RunWith(AndroidJUnit4::class)
class LibraryTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun startAtTheDemo() = AppLaunch.startDemo()

    @After
    fun leaveTheDemo() = AppLaunch.leaveDemo()

    @Test
    fun aTitleOpensAndBackReturnsToTheLibrary() {
        AppLaunch.launch().use { window ->
            openTitle(FIRST)
            window.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForNoTag(DETAILS)
            compose.onNodeWithTag(CATALOG).assertIsDisplayed()
        }
    }

    @Test
    fun aFilterLeavesTitlesOutUntilItIsCleared() {
        AppLaunch.launch().use { window ->
            compose.waitForText(FIRST)
            compose.onNodeWithTag(FILTER_BUTTON).performClick()
            compose.waitForTag(FILTER_PANEL)
            chooseInPanel("Type")
            chooseInPanel("Bounties")
            compose.waitForNoText(FIRST)
            compose.onNodeWithTag(CLEAR_FILTERS).performClick()
            window.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForNoTag(FILTER_PANEL)
            compose.waitForText(FIRST)
        }
    }

    @Test
    fun aTagIsAddedToATitle() {
        AppLaunch.launch().use {
            openTitle(FIRST)
            compose.onNodeWithTag(TAG_FIELD).performScrollTo().performTextInput("For Friday")
            compose.onNodeWithTag(TAG_FIELD).performImeAction()
            compose.waitForText("For Friday")
        }
    }

    @Test
    fun aSearchFindsTheTitlesWithItsWords() {
        AppLaunch.launch().use {
            compose.waitForText(FIRST)
            compose.onNodeWithTag(SEARCH_FIELD).performTextInput("missing")
            compose.waitForNoText(FIRST)
            compose.waitForText(BOUNTY)
        }
    }

    @Test
    fun aDownloadFinishesAndTheBookCanBeOpened() {
        AppLaunch.launch().use {
            openTitle(FIRST)
            press(R.string.download)
            compose.waitForText(AppLaunch.text(R.string.books_notice_title))
            compose.onNode(hasText(AppLaunch.text(R.string.download)) and hasAnyAncestor(isDialog())).performClick()
            compose.waitUntil(DOWNLOAD_MILLIS) { named(R.string.open).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    /** The button of the title's one edition: it is spoken with the edition's name behind its word. */
    private fun press(word: Int) = named(word).onFirst().performScrollTo().performClick()

    private fun named(word: Int) =
        compose.onAllNodesWithContentDescription("${AppLaunch.text(word)}, ", substring = true)

    private fun openTitle(title: String) {
        compose.waitForTag(CATALOG)
        compose.onNodeWithTag(CATALOG).performScrollToNode(hasText(title))
        compose.onNodeWithText(title).performClick()
        compose.waitForTag(DETAILS)
    }

    private fun chooseInPanel(label: String) {
        compose.waitForTag(FILTER_PANEL)
        compose.onNodeWithTag(FILTER_PANEL).performScrollToNode(hasText(label))
        compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag(FILTER_PANEL)))
            .performClick()
    }

    private companion object {
        /** A demo download takes eight seconds. */
        const val DOWNLOAD_MILLIS = 30_000L
        const val FIRST = "Field Guide Sample Alien Core"
        const val BOUNTY = "Sample Bounty #1: The Missing Cat"
    }
}
