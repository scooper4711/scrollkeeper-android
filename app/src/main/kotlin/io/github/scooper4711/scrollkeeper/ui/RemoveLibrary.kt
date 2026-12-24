package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.library.store.AlsoRemoved
import io.github.scooper4711.scrollkeeper.screens.AccountsState

/** For giving the device away: the library goes, and the tags and the files when each is chosen. */
@Composable
internal fun RemoveLibrary(account: AccountsState, onRemove: (AlsoRemoved) -> Unit) {
    var asks by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { asks = true }) {
        Text(stringResource(R.string.remove_library_item), color = MaterialTheme.colorScheme.error)
    }
    if (asks) {
        RemoveLibraryQuestion(account, onDismiss = { asks = false }) { also ->
            asks = false
            onRemove(also)
        }
    }
}

/** Neither box is ticked to begin with: what isn't chosen stays. */
@Composable
private fun RemoveLibraryQuestion(account: AccountsState, onDismiss: () -> Unit, onRemove: (AlsoRemoved) -> Unit) {
    var userData by rememberSaveable { mutableStateOf(false) }
    var books by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remove_library_question)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.remove_library_message))
                Choice(stringResource(R.string.remove_library_tags), userData) { userData = it }
                if (account.downloads.isNotEmpty()) {
                    Choice(stringResource(R.string.remove_library_books, account.downloads), books) { books = it }
                    Note(stringResource(R.string.remove_library_warning))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onRemove(AlsoRemoved(userData, books)) }) {
                val words = if (books) account.removesDownloads else stringResource(R.string.remove_library)
                Text(words, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Choice(text: String, isChosen: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(isChosen, role = Role.Checkbox, onValueChange = onChange),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Checkbox(checked = isChosen, onCheckedChange = null)
        Text(text, Modifier.weight(1f))
    }
}
