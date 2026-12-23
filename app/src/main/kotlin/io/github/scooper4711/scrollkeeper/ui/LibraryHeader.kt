package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import io.github.scooper4711.scrollkeeper.screens.Sheet
import kotlinx.coroutines.Dispatchers

const val SEARCH_FIELD = "search-field"
const val FILTER_BUTTON = "filter-button"
const val DOWNLOADS_BUTTON = "downloads-button"
const val SCOPE_BUTTON = "scope-button"

/**
 * Above the titles: the search, what part of the library is shown, and the filters, the downloads and the menu. The
 * search has a row to itself, since the library can be as narrow as 260 dp beside a title's details.
 */
@Composable
internal fun LibraryHeader(browser: LibraryBrowser, opensScopes: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        // Where the parts of the library don't stand beside it there is no room for all that is searched.
        val prompt = stringResource(if (opensScopes) R.string.search_prompt_short else R.string.search_prompt)
        SearchField(browser, prompt, Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { ScopeTitle(browser, opensScopes) }
            FilterButton(browser)
            DownloadsButton(browser)
            LibraryMenu(browser)
        }
    }
}

@Composable
private fun SearchField(browser: LibraryBrowser, prompt: String, modifier: Modifier) {
    // Read on the main thread at once, so a key shows in the frame it was typed in.
    val query by browser.query.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query.searchText,
        onValueChange = browser::search,
        modifier = modifier.testTag(SEARCH_FIELD),
        label = { Text(prompt) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.searchText.isNotEmpty()) {
                IconButton(onClick = { browser.search("") }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.clear_search))
                }
            }
        },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        singleLine = true,
    )
}

@Composable
private fun FilterButton(browser: LibraryBrowser) {
    val filters by browser.filters.collectAsStateWithLifecycle()
    IconButton(onClick = { browser.open(Sheet.Filters) }, Modifier.testTag(FILTER_BUTTON)) {
        BadgedBox(badge = { if (filters.isOn) Badge() }) {
            Icon(painterResource(R.drawable.ic_filter), contentDescription = filters.buttonName)
        }
    }
}

@Composable
private fun DownloadsButton(browser: LibraryBrowser) {
    val downloads by browser.downloads.collectAsStateWithLifecycle()
    IconButton(onClick = { browser.open(Sheet.Downloads) }, Modifier.testTag(DOWNLOADS_BUTTON)) {
        BadgedBox(
            badge = {
                // The number is in the button's spoken name.
                if (downloads.pendingCount > 0) {
                    Badge(Modifier.clearAndSetSemantics {}) { Text("${downloads.pendingCount}") }
                }
            },
        ) {
            Icon(painterResource(R.drawable.ic_download), contentDescription = downloads.buttonName)
        }
    }
}

/** The part of the library that is shown; where no list of the parts stands beside it, this opens it. */
@Composable
private fun ScopeTitle(browser: LibraryBrowser, opensScopes: Boolean) {
    val scopes by browser.scopes.collectAsStateWithLifecycle()
    val hint = stringResource(R.string.choose_scope)
    val opening = Modifier.clickable(onClickLabel = hint) { browser.open(Sheet.Scopes) }
    Row(
        Modifier.testTag(SCOPE_BUTTON).then(if (opensScopes) opening else Modifier)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Heading(scopes.title, Modifier.weight(1f, fill = false), MaterialTheme.typography.titleLarge)
        if (opensScopes) Icon(Icons.Default.ArrowDropDown, contentDescription = null)
    }
}
