package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import io.github.scooper4711.scrollkeeper.screens.LibraryFrame
import io.github.scooper4711.scrollkeeper.screens.Page
import io.github.scooper4711.scrollkeeper.screens.Sheet

const val MORE_BUTTON = "more-button"

/** The rest of the library's buttons: the view, the order, the sync, the accounts, the settings and About. */
@Composable
internal fun LibraryMenu(browser: LibraryBrowser) {
    val frame by browser.frame.collectAsStateWithLifecycle()
    var isOpen by remember { mutableStateOf(false) }
    fun closing(action: () -> Unit): () -> Unit = {
        isOpen = false
        action()
    }
    Box {
        IconButton(onClick = { isOpen = true }, Modifier.testTag(MORE_BUTTON)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            ViewItems(frame) { view -> closing { browser.actions.show(view) }() }
            MenuItem(R.string.sort_by_item, onClick = closing { browser.open(Sheet.Sorting) })
            HorizontalDivider()
            MenuItem(
                R.string.check_for_new_titles, frame.canCheckForNewTitles, closing(browser.actions::checkForNewTitles)
            )
            HorizontalDivider()
            MenuItem(R.string.accounts_item, onClick = closing { browser.open(Page.Accounts) })
            MenuItem(R.string.settings_item, onClick = closing { browser.open(Page.Settings) })
            MenuItem(R.string.about_app, onClick = closing { browser.open(Sheet.About) })
        }
    }
}

@Composable
private fun ViewItems(frame: LibraryFrame, onChoose: (LibraryView) -> Unit) {
    for (view in LibraryView.entries) {
        val isChosen = view == frame.view
        DropdownMenuItem(
            text = { Text(stringResource(nameOf(view))) },
            onClick = { onChoose(view) },
            modifier = Modifier.semantics { selected = isChosen },
            trailingIcon = { if (isChosen) Icon(Icons.Default.Check, contentDescription = null) },
        )
    }
}

@Composable
private fun MenuItem(label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = onClick, enabled = enabled)
}

private fun nameOf(view: LibraryView): Int = when (view) {
    LibraryView.Covers -> R.string.covers
    LibraryView.List -> R.string.list
}
