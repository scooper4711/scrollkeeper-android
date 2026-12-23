package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser

/** Where the books are, and when Paizo was last asked about newer ones (`SettingsView`). */
@Composable
internal fun SettingsPage(browser: LibraryBrowser) {
    val settings by browser.settings.collectAsStateWithLifecycle()
    CoveringPage(stringResource(R.string.settings), browser::back) {
        Heading(stringResource(R.string.downloaded_files))
        Text(stringResource(R.string.downloaded_files_note))
        HorizontalDivider()
        Heading(stringResource(R.string.updated_files))
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(stringResource(R.string.last_checked))
            Text(settings.lastUpdateCheck, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Note(stringResource(R.string.updated_files_note))
    }
}
