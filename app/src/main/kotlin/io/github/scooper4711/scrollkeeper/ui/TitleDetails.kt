package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.DetailsState

const val DETAILS = "details"

/** Everything about one title: cover, facts, editions, tags and summary (`TitleDetailView`). */
@Composable
internal fun TitleDetails(title: DetailsState.Shown, handlers: DetailsHandlers, modifier: Modifier = Modifier) {
    // Another title starts at its top.
    key(title.id) {
        Column(
            modifier.testTag(DETAILS).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Header(title)
            FactsGrid(title, handlers.actions)
            Section(stringResource(R.string.downloads)) {
                title.editions.forEachIndexed { index, edition ->
                    if (index > 0) HorizontalDivider()
                    EditionRow(edition, handlers)
                }
            }
            Section(stringResource(R.string.tags)) { TagEditor(title, handlers.actions) }
            if (title.summary.isNotEmpty()) Summary(title.summary)
        }
    }
}

@Composable
private fun Header(title: DetailsState.Shown) {
    val browser = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CoverImage(title.cover, height = 300.dp, Modifier.fillMaxWidth())
        SelectionContainer { Heading(title.title, style = MaterialTheme.typography.headlineSmall) }
        if (title.storeURL.isNotEmpty()) {
            TextButton(onClick = { open(browser, title.storeURL) }) { Text(stringResource(R.string.view_on_paizo)) }
        }
    }
}

@Composable
private fun Summary(summary: String) {
    Section(stringResource(R.string.summary)) {
        SelectionContainer { Text(summary) }
        Note(stringResource(R.string.content_credit))
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(title)
        content()
    }
}

/** Opens a page in the device's browser; without one, nothing happens. */
private fun open(browser: UriHandler, url: String) {
    try {
        browser.openUri(url)
    } catch (_: IllegalArgumentException) {
        // What Compose throws when no app opens it.
    }
}
