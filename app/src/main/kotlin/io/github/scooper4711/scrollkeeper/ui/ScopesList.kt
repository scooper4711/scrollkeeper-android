package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import io.github.scooper4711.scrollkeeper.screens.ScopeRow

const val SCOPES = "scopes"

/** The parts of the library with their numbers of titles (`SidebarView`): beside the library, or in a sheet. */
@Composable
internal fun ScopesList(
    browser: LibraryBrowser, modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues()
) {
    val scopes by browser.scopes.collectAsStateWithLifecycle()
    LazyColumn(modifier.testTag(SCOPES), contentPadding = padding) {
        for (section in scopes.sections) {
            item(key = section.title) {
                Heading(
                    section.title, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                    MaterialTheme.typography.titleSmall,
                )
            }
            items(section.rows, key = { "${section.title}/${it.label}" }) { row ->
                ScopeItem(row) { browser.show(row.scope) }
            }
        }
    }
}

@Composable
private fun ScopeItem(row: ScopeRow, onChoose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(if (row.isSelected) colors.secondaryContainer else Color.Transparent)
            .selectable(row.isSelected, onClick = onChoose).heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(row.label, Modifier.weight(1f).clearAndSetSemantics { contentDescription = row.spoken })
        Text(
            "${row.count}", Modifier.padding(start = 8.dp).clearAndSetSemantics {},
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
    }
}
