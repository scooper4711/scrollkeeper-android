package io.github.scooper4711.scrollkeeper

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.scooper4711.scrollkeeper.AppLaunch.waitForNoText
import io.github.scooper4711.scrollkeeper.AppLaunch.waitForText
import io.github.scooper4711.scrollkeeper.ui.AccountsPage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Remove Library from This Device on the Accounts page, with real files behind it. */
@RunWith(AndroidJUnit4::class)
class RemoveLibraryTest {
    @get:Rule
    val compose = createComposeRule()

    private val library = MadeUpLibrary()
    private val own = setOf("Title/Mine.txt", "Mine.pdf")
    private val downloads = setOf("Title/One.pdf", "Two.pdf")

    @Before
    fun openTheAccountsPage() {
        library.hasDownload("one", "Title/One.pdf", "12345")
        library.hasDownload("two", "Two.pdf", "1234567")
        own.forEach { library.hasFile(it, "not downloaded by the app") }
        library.open()
        library.hasFile(PARTIAL, "the beginning of a book")
        compose.setContent { AccountsPage(library.browser) }
        compose.waitForText(AppLaunch.text(R.string.sign_out_item))
    }

    @After
    fun removeTheMadeUpLibrary() = library.close()

    @Test
    fun cancelingRemovesNothingAndForgetsTheChoice() {
        ask()
        tap(books)
        choice(books).assertIsOn()
        tap(AppLaunch.text(R.string.cancel))
        assertNothingIsRemoved()

        ask()
        choice(books).assertIsOff()
    }

    @Test
    fun goingBackRemovesNothing() {
        ask()
        tap(books)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        assertNothingIsRemoved()
    }

    @Test
    fun withoutAChoiceTheDownloadsStay() {
        ask()
        choice(AppLaunch.text(R.string.remove_library_tags)).assertIsOff()
        choice(books).assertIsOff()
        remove(AppLaunch.text(R.string.remove_library))
        assertEquals(own + downloads, library.files())
    }

    @Test
    fun withTheChoiceOnlyTheDownloadsGo() {
        ask()
        tap(books)
        remove("Remove Library and 2 Downloads")
        assertEquals(own, library.files())
    }

    private fun ask() {
        compose.onNodeWithText(AppLaunch.text(R.string.remove_library_item)).performScrollTo().performClick()
        compose.waitForText(question)
    }

    /** The page offers to sign in once the account is gone; the files go after that. */
    private fun remove(button: String) {
        tap(button)
        compose.waitForText(AppLaunch.text(R.string.sign_in_item))
        Thread.sleep(SETTLING_MILLIS)
    }

    private fun assertNothingIsRemoved() {
        compose.waitForNoText(question)
        Thread.sleep(SETTLING_MILLIS)
        compose.onNodeWithText(AppLaunch.text(R.string.sign_out_item)).assertExists()
        assertEquals(own + downloads + PARTIAL, library.files())
    }

    private fun choice(text: String) = compose.onNodeWithText(text)

    private fun tap(text: String) {
        choice(text).performClick()
    }

    private companion object {
        const val SETTLING_MILLIS = 1_000L
        const val PARTIAL = "Title/Three.pdf.download"
        val books: String get() = AppLaunch.text(R.string.remove_library_books).format("2 downloads (1 KB)")
        val question: String get() = AppLaunch.text(R.string.remove_library_question)
    }
}
