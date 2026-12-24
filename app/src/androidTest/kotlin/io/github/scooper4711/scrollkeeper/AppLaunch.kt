package io.github.scooper4711.scrollkeeper

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import io.github.scooper4711.scrollkeeper.screens.EmptyAction
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser

/** What the app's instrumented tests share: the window, on the demo library as it is when it starts, and waiting. */
object AppLaunch {
    /** The screens are worked out off the main thread, so a change can take this long to show. */
    private const val TIMEOUT_MILLIS = 10_000L

    private val app: ScrollkeeperApplication
        get() = ApplicationProvider.getApplicationContext()

    private val browser: LibraryBrowser
        get() = app.library.browser

    fun launch(): ActivityScenario<MainActivity> = ActivityScenario.launch(Intent(app, MainActivity::class.java))

    /** The library lives as long as the process, which the tests share: each gets a demo of its own. */
    fun startDemo() {
        leaveDemo()
        browser.act(EmptyAction.TryDemo)
    }

    /** Goes back to the library of a device without an account, and deletes what the demo kept. */
    fun leaveDemo() = browser.leaveDemo()

    fun text(@StringRes id: Int): String = app.getString(id)

    fun ComposeTestRule.waitForText(text: String) =
        waitUntil(TIMEOUT_MILLIS) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    fun ComposeTestRule.waitForNoText(text: String) =
        waitUntil(TIMEOUT_MILLIS) { onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }

    fun ComposeTestRule.waitForTag(tag: String) =
        waitUntil(TIMEOUT_MILLIS) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    fun ComposeTestRule.waitForNoTag(tag: String) =
        waitUntil(TIMEOUT_MILLIS) { onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }
}
