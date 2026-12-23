package io.github.scooper4711.scrollkeeper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import io.github.scooper4711.scrollkeeper.screens.SavedPlace
import io.github.scooper4711.scrollkeeper.ui.ScrollkeeperScreen
import io.github.scooper4711.scrollkeeper.ui.ScrollkeeperTheme

/** The app's one window. */
class MainActivity : ComponentActivity() {
    private val library: OpenLibrary?
        get() = (application as ScrollkeeperApplication).library

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        savedInstanceState?.let { saved -> library?.browser?.restore(placeIn(saved)) }
        setContent {
            ScrollkeeperTheme { ScrollkeeperScreen(library) }
        }
    }

    /** For when Android ends the process: a rotation keeps the browser as it is. */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        library?.browser?.let { keep(it, outState) }
    }

    private fun keep(browser: LibraryBrowser, state: Bundle) {
        val place = browser.saved()
        state.putString(PAGE, place.page)
        state.putString(TITLE, place.titleID)
        state.putString(SEARCH, place.searchText)
    }

    private fun placeIn(state: Bundle) = SavedPlace(
        state.getString(PAGE).orEmpty(), state.getString(TITLE).orEmpty(), state.getString(SEARCH).orEmpty()
    )

    private companion object {
        const val PAGE = "page"
        const val TITLE = "title"
        const val SEARCH = "search"
    }
}
