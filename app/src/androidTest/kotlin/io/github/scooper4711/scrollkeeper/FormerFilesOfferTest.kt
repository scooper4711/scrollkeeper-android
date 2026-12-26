package io.github.scooper4711.scrollkeeper

import android.view.KeyEvent
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.scooper4711.scrollkeeper.AppLaunch.waitForNoText
import io.github.scooper4711.scrollkeeper.AppLaunch.waitForText
import io.github.scooper4711.scrollkeeper.library.stored.FormerFile
import io.github.scooper4711.scrollkeeper.ui.AccountsPage
import io.github.scooper4711.scrollkeeper.ui.Notices
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The offer on the Accounts page to remove an earlier account's files, with real files behind it. */
@RunWith(AndroidJUnit4::class)
class FormerFilesOfferTest {
    @get:Rule
    val compose = createComposeRule()

    private val library = MadeUpLibrary()
    private val everything = setOf("First/One.pdf", "First/Two.pdf", "First/Changed.pdf", "Mine.pdf")

    @Before
    fun openTheAccountsPage() {
        library.hasDownload("one", "First/One.pdf", "12345")
        library.hasDownload("two", "First/Two.pdf", "1234567")
        library.hasDownload("changed", "First/Changed.pdf", "longer than it was")
        library.hasFile("Mine.pdf", "not downloaded by the app")
        library.hasFormer(
            FormerFile("First/One.pdf", 5), FormerFile("First/Two.pdf", 7), FormerFile("First/Changed.pdf", 3)
        )
        library.open()
        compose.setContent {
            AccountsPage(library.browser)
            Notices(library.browser)
        }
        compose.waitForText(offer)
    }

    @After
    fun removeTheMadeUpLibrary() = library.close()

    @Test
    fun cancelingTheQuestionRemovesNothing() {
        ask()
        compose.onNodeWithText(AppLaunch.text(R.string.cancel)).performClick()
        compose.waitForNoText(question)
        assertNothingIsRemoved()
    }

    @Test
    fun goingBackFromTheQuestionRemovesNothing() {
        ask()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForNoText(question)
        assertNothingIsRemoved()
    }

    @Test
    fun sayingYesRemovesTheFilesItNamedAndNoOthers() {
        ask()
        assertEquals("asking alone removes nothing", everything, library.files())

        compose.onNodeWithText(AppLaunch.text(R.string.former_remove)).performClick()

        compose.waitForNoText(offer)
        assertEquals(setOf("First/Changed.pdf", "Mine.pdf"), library.files())
    }

    @Test
    fun aFileThatCannotBeDeletedStaysAndTheReasonIsSaid() {
        library.setLocked("First", isLocked = true)
        try {
            ask()
            compose.onNodeWithText(AppLaunch.text(R.string.former_remove)).performClick()
            compose.waitForText("Not Everything Was Removed")
        } finally {
            library.setLocked("First", isLocked = false)
        }
        compose.onNodeWithText("2 downloads are still on this device. Android didn't allow it.")
            .assertExists()
        assertEquals(everything, library.files())

        compose.onNodeWithText(AppLaunch.text(R.string.ok)).performClick()
        compose.waitForNoText("Not Everything Was Removed")
        compose.waitForText(offer)
    }

    private fun ask() {
        compose.onNodeWithText(offer).performScrollTo().performClick()
        compose.waitForText(question)
    }

    /** Time enough for a removal that shouldn't happen: the store works off the main thread. */
    private fun assertNothingIsRemoved() {
        Thread.sleep(SETTLING_MILLIS)
        compose.onNodeWithText(offer).assertExists()
        assertEquals(everything, library.files())
    }

    private companion object {
        const val SETTLING_MILLIS = 1_000L
        val offer: String get() = AppLaunch.text(R.string.former_remove_item)
        val question: String get() = AppLaunch.text(R.string.former_question).format("2 downloads (1 KB)")
    }
}
