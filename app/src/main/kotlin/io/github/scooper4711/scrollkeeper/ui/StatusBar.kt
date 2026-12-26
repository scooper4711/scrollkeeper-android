package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.EmptyAction
import io.github.scooper4711.scrollkeeper.screens.Progress
import io.github.scooper4711.scrollkeeper.screens.StatusLine

/** The sync and the artwork while they run, or why the sync failed (`SyncStatusBar`). Nothing otherwise. */
@Composable
internal fun StatusBar(lines: List<StatusLine>, onStop: () -> Unit, onOpenAccounts: () -> Unit) {
    if (lines.isEmpty()) return
    Surface(tonalElevation = 3.dp) {
        Column(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            lines.forEach { StatusRow(it, onStop, onOpenAccounts) }
        }
    }
}

@Composable
private fun StatusRow(line: StatusLine, onStop: () -> Unit, onOpenAccounts: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (line.isFailure) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                line.text, style = MaterialTheme.typography.bodyMedium,
                color = if (line.isFailure) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            ProgressLine(line.progress)
            // Below the text: beside it, large text would have no room left on a phone.
            if (line.leadsToAccounts) {
                TextButton(onOpenAccounts, Modifier.align(Alignment.End)) { Text(EmptyAction.OpenAccounts.label) }
            }
        }
        if (line.canStop) TextButton(onClick = onStop) { Text(stringResource(R.string.stop)) }
    }
}

/** A bar for what runs, moving to and fro while nobody knows how long it takes. */
@Composable
internal fun ProgressLine(progress: Progress, modifier: Modifier = Modifier) {
    when (progress) {
        Progress.None -> Unit
        Progress.Unknown -> LinearProgressIndicator(modifier.fillMaxWidth())
        is Progress.Known -> LinearProgressIndicator(progress = { progress.fraction }, modifier.fillMaxWidth())
    }
}

/** A line above the titles about all of them, with its button (`DemoBanner`, `ActiveFiltersBar`). */
@Composable
internal fun Banner(text: String, button: String, isWarm: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = if (isWarm) colors.tertiaryContainer else colors.surfaceVariant) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onClick) {
                Text(button, color = if (isWarm) colors.onTertiaryContainer else colors.primary)
            }
        }
    }
}
