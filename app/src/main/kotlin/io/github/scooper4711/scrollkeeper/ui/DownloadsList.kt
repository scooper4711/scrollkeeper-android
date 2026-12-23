package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.DownloadActions
import io.github.scooper4711.scrollkeeper.screens.DownloadRow
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser

const val DOWNLOADS_LIST = "downloads-list"

/** The downloads, each with its progress and buttons to cancel, retry or dismiss it (`DownloadsList`). */
@Composable
internal fun DownloadsList(browser: LibraryBrowser) {
    val downloads by browser.downloads.collectAsStateWithLifecycle()
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Heading(stringResource(R.string.downloads), Modifier.weight(1f), MaterialTheme.typography.titleLarge)
            TextButton(browser.actions::cancelAllDownloads, enabled = downloads.canCancelAll) {
                Text(stringResource(R.string.cancel_all))
            }
        }
        if (downloads.rows.isEmpty()) {
            Text(
                stringResource(R.string.nothing_downloading), Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(Modifier.weight(1f, fill = false).testTag(DOWNLOADS_LIST)) {
            items(downloads.rows, key = { it.packageID }) { row ->
                DownloadItem(row, browser.actions)
                HorizontalDivider()
            }
        }
        Note(downloads.note, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
}

@Composable
private fun DownloadItem(row: DownloadRow, actions: DownloadActions) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(row.name, style = MaterialTheme.typography.bodyMedium)
            ProgressLine(row.progress)
            if (row.isFailure) Failure(row.status) else if (row.status.isNotEmpty()) Note(row.status)
        }
        if (row.retryLabel.isNotEmpty()) {
            TextButton(onClick = { actions.retryDownload(row.packageID) }) { Text(row.retryLabel) }
        }
        IconButton(onClick = { end(row, actions) }) { Icon(Icons.Default.Close, contentDescription = row.endLabel) }
    }
}

/** Why something failed. */
@Composable
internal fun Failure(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

private fun end(row: DownloadRow, actions: DownloadActions) =
    if (row.isPending) actions.cancelDownload(row.packageID) else actions.dismissDownload(row.packageID)
