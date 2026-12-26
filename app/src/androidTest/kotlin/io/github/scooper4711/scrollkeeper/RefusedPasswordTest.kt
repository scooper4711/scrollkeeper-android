package io.github.scooper4711.scrollkeeper

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.scooper4711.scrollkeeper.AppLaunch.waitForText
import io.github.scooper4711.scrollkeeper.screens.EmptyAction
import io.github.scooper4711.scrollkeeper.ui.ScrollkeeperScreen
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A password that Paizo refused: the line at the bottom of the library leads to where it can be updated. */
@RunWith(AndroidJUnit4::class)
class RefusedPasswordTest {
    @get:Rule
    val compose = createComposeRule()

    private val library = MadeUpLibrary()

    @After
    fun removeTheMadeUpLibrary() = library.close()

    @Test
    fun theLineAboutARefusedPasswordLeadsToTheAccounts() {
        library.hasRefusedPassword()
        library.open()
        compose.setContent { ScrollkeeperScreen(OpenLibrary(library.browser) { _, _ -> null }) }

        compose.waitForText(EmptyAction.OpenAccounts.label)
        compose.onNodeWithText(EmptyAction.OpenAccounts.label).performClick()

        compose.waitForText(AppLaunch.text(R.string.update_password))
    }
}
