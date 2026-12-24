package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.library.query.SortDirection
import io.github.scooper4711.scrollkeeper.library.query.SortKey
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser

/** What the titles are sorted by, and which way: what the headings of the Apple app's columns do. */
@Composable
internal fun SortPanel(browser: LibraryBrowser) {
    val frame by browser.frame.collectAsStateWithLifecycle()
    val sort = frame.sort
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Heading(
            stringResource(R.string.sort_by), Modifier.padding(horizontal = 16.dp), MaterialTheme.typography.titleLarge
        )
        Column(Modifier.selectableGroup()) {
            for (direction in SortDirection.entries) {
                Option(stringResource(nameOf(direction)), direction == sort.direction) {
                    browser.actions.sortBy(sort.copy(direction = direction))
                }
            }
        }
        HorizontalDivider()
        Column(Modifier.selectableGroup()) {
            for (key in SortKey.entries) {
                Option(key.label, key == sort.key) { browser.actions.sortBy(sort.copy(key = key)) }
            }
        }
    }
}

@Composable
private fun Option(label: String, isChosen: Boolean, onChoose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(isChosen, role = Role.RadioButton, onClick = onChoose)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(isChosen, onClick = null)
        Text(label, Modifier.padding(start = 12.dp))
    }
}

private fun nameOf(direction: SortDirection): Int = when (direction) {
    SortDirection.Ascending -> R.string.ascending
    SortDirection.Descending -> R.string.descending
}
