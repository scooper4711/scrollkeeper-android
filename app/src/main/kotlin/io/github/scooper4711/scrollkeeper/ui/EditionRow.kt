package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.BookFile
import io.github.scooper4711.scrollkeeper.screens.EditionControls
import io.github.scooper4711.scrollkeeper.screens.EditionNote
import io.github.scooper4711.scrollkeeper.screens.EditionState
import io.github.scooper4711.scrollkeeper.screens.LibraryActions
import io.github.scooper4711.scrollkeeper.screens.Progress

/** What the details can set off. */
class DetailsHandlers(
    val actions: LibraryActions,
    /** Downloads an edition, by its package ID; the first time, after a notice. */
    val onDownload: (String) -> Unit,
    val onOpen: (BookFile) -> Unit,
    val onShare: (BookFile) -> Unit
)

/** One edition of a title with its download state and buttons (`EditionRow`). */
@Composable
internal fun EditionRow(edition: EditionState, handlers: DetailsHandlers) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(edition.label, fontWeight = FontWeight.Medium)
            Note(edition.caption)
        }
        edition.notes.forEach { NoteLine(it) }
        Controls(edition, handlers)
        if (edition.files.isNotEmpty()) ArchiveFiles(edition, handlers)
    }
}

@Composable
private fun NoteLine(note: EditionNote) {
    if (note.isFailure) {
        Failure(note.text)
    } else {
        Text(note.text, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Controls(edition: EditionState, handlers: DetailsHandlers) {
    val onDownload = { handlers.onDownload(edition.packageID) }
    val onCancel = { handlers.actions.cancelDownload(edition.packageID) }
    when (val controls = edition.controls) {
        EditionControls.NotAvailable -> Note(stringResource(R.string.not_available))
        EditionControls.NotDownloaded -> NamedButton(R.string.download, edition.label, onDownload)
        EditionControls.NeedsAccount -> Note(stringResource(R.string.needs_account))
        EditionControls.Waiting -> Pending(onCancel) { Note(stringResource(R.string.waiting)) }
        is EditionControls.Running -> Pending(onCancel) {
            val name = stringResource(R.string.downloading)
            ProgressLine(Progress.Known(controls.fraction), Modifier.semantics { contentDescription = name })
        }
        is EditionControls.Downloaded -> DownloadedControls(edition, controls, handlers)
    }
}

/** A button named by its word and spoken with the edition it is for: a title can have several. */
@Composable
private fun NamedButton(word: Int, edition: String, onClick: () -> Unit) {
    val text = stringResource(word)
    FilledTonalButton(onClick, Modifier.semantics { contentDescription = "$text, $edition" }) { Text(text) }
}

@Composable
private fun Pending(onCancel: () -> Unit, status: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) { status() }
        TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
    }
}

@Composable
private fun DownloadedControls(
    edition: EditionState, controls: EditionControls.Downloaded, handlers: DetailsHandlers
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (controls.canUpdate) {
            NamedButton(R.string.update, edition.label) { handlers.onDownload(edition.packageID) }
        }
        controls.file?.let { file ->
            if (controls.canOpen) NamedButton(R.string.open, edition.label) { handlers.onOpen(file) }
            ShareButton(file, handlers)
        }
        MoreForDownload(edition, controls.canDownloadAgain, handlers)
    }
}

@Composable
private fun ShareButton(file: BookFile, handlers: DetailsHandlers) {
    val name = stringResource(R.string.share)
    IconButton(onClick = { handlers.onShare(file) }) {
        Icon(Icons.Default.Share, contentDescription = "$name, ${file.name}")
    }
}

@Composable
private fun MoreForDownload(edition: EditionState, canDownloadAgain: Boolean, handlers: DetailsHandlers) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_for_download))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (canDownloadAgain) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.download_again)) },
                    onClick = {
                        isOpen = false
                        handlers.onDownload(edition.packageID)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete_download), color = MaterialTheme.colorScheme.error) },
                onClick = {
                    isOpen = false
                    handlers.actions.deleteDownload(edition.packageID)
                },
            )
        }
    }
}

/** The unpacked files of an archive, each with its own buttons (`ArchiveFileList`). */
@Composable
private fun ArchiveFiles(edition: EditionState, handlers: DetailsHandlers) {
    var isOpen by rememberSaveable(edition.packageID) { mutableStateOf(true) }
    val hint = stringResource(if (isOpen) R.string.hides_files else R.string.shows_files)
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = hint) { isOpen = !isOpen }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(edition.filesLabel, Modifier.weight(1f))
        Icon(
            if (isOpen) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
        )
    }
    if (isOpen) edition.files.forEach { ArchiveFile(it, handlers) }
}

@Composable
private fun ArchiveFile(file: BookFile, handlers: DetailsHandlers) {
    val open = stringResource(R.string.open)
    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(file.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton({ handlers.onOpen(file) }, Modifier.semantics { contentDescription = "$open, ${file.name}" }) {
            Text(open)
        }
        ShareButton(file, handlers)
    }
}
