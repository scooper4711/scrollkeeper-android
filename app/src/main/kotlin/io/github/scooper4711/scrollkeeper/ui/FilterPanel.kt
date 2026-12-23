package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.FilterKind
import io.github.scooper4711.scrollkeeper.screens.FilterRow
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser

const val FILTER_PANEL = "filter-panel"
const val CLEAR_FILTERS = "filter-panel-clear"

/** A row for each filter, which opens to its values. One is open at a time, so the panel stays short. */
@Composable
internal fun FilterPanel(browser: LibraryBrowser) {
    val filters by browser.filters.collectAsStateWithLifecycle()
    var openFilter by rememberSaveable { mutableStateOf<FilterKind?>(null) }
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Heading(stringResource(R.string.filters), Modifier.weight(1f), MaterialTheme.typography.titleLarge)
            TextButton(browser::clearFilters, Modifier.testTag(CLEAR_FILTERS), enabled = filters.isOn) {
                Text(stringResource(R.string.clear_filters))
            }
        }
        LazyColumn(Modifier.testTag(FILTER_PANEL)) {
            for (row in filters.rows) {
                val isOpen = row.kind == openFilter
                item(key = row.kind) { FilterName(row, isOpen) { openFilter = if (isOpen) null else row.kind } }
                if (isOpen) {
                    item(key = "any") {
                        Choice(stringResource(R.string.any), isChosen = !row.isOn) { browser.clear(row.kind) }
                    }
                    items(row.values, key = { "${row.kind}/${it.label}" }) { value ->
                        Choice(value.label, value.isChosen) { browser.toggle(value.choice) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterName(row: FilterRow, isOpen: Boolean, onToggle: () -> Unit) {
    val hint = stringResource(if (isOpen) R.string.hides_choices else R.string.shows_choices)
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = hint, onClick = onToggle).heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(row.kind.label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
        Text(row.chosen, color = if (row.isOn) colors.primary else colors.onSurfaceVariant)
        Icon(
            if (isOpen) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null, tint = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun Choice(label: String, isChosen: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(isChosen) { onToggle() }.heightIn(min = 48.dp)
            .padding(start = 32.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        if (isChosen) {
            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}
