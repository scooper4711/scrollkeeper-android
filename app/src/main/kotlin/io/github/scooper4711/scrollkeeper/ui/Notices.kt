package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.library.store.UndeletedNotice
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser

/** What the app has to say before the user goes on. */
@Composable
internal fun Notices(browser: LibraryBrowser) {
    val waiting by browser.awaitingNotice.collectAsStateWithLifecycle()
    val unreadable by browser.unreadable.collectAsStateWithLifecycle()
    val undeleted by browser.undeleted.collectAsStateWithLifecycle()
    when {
        unreadable.isShown -> UnreadableAlert(unreadable.text, browser)
        undeleted.isShown -> UndeletedAlert(undeleted, browser.actions::dismissUndeletedNotice)
        waiting.isNotEmpty() -> BooksNotice(browser)
    }
}

/** Before the first download: the books go when the app does. */
@Composable
private fun BooksNotice(browser: LibraryBrowser) {
    AlertDialog(
        onDismissRequest = browser::dismissNotice,
        title = { Text(stringResource(R.string.books_notice_title)) },
        text = { Text(stringResource(R.string.books_notice_text)) },
        confirmButton = {
            TextButton(browser::downloadAfterNotice) { Text(stringResource(R.string.download)) }
        },
        dismissButton = { TextButton(browser::dismissNotice) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Something the user asked to delete is still there (`UndeletedDownloadAlerts`). */
@Composable
private fun UndeletedAlert(notice: UndeletedNotice, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(notice.title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(notice.text) } },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

/** The user's tags or choices can't be read (`UnreadableFilesAlert`). */
@Composable
private fun UnreadableAlert(text: String, browser: LibraryBrowser) {
    val actions = browser.actions
    AlertDialog(
        onDismissRequest = actions::dismissUnreadableNotice,
        title = { Text(stringResource(R.string.unreadable_title)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(text) } },
        confirmButton = { TextButton(actions::dismissUnreadableNotice) { Text(stringResource(R.string.ok)) } },
        dismissButton = {
            TextButton(actions::startOver) {
                Text(stringResource(R.string.start_over), color = MaterialTheme.colorScheme.error)
            }
        },
    )
}
