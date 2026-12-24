package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.AccountActions
import io.github.scooper4711.scrollkeeper.screens.AccountsState
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import io.github.scooper4711.scrollkeeper.screens.Page

/** The Paizo account: who is signed in, and signing in and out (`AccountSection`). */
@Composable
internal fun AccountsPage(browser: LibraryBrowser) {
    val account by browser.accounts.collectAsStateWithLifecycle()
    CoveringPage(stringResource(R.string.accounts), browser::back) {
        Heading(stringResource(R.string.paizo_library_account))
        if (account.isDemo) DemoAccount(browser::leaveDemo) else PaizoAccount(account, browser)
    }
}

/** The demo has no account to sign in to or out of: the way to one's own is out of the demo. */
@Composable
private fun DemoAccount(onLeave: () -> Unit) {
    Text(stringResource(R.string.demo_account))
    Button(onClick = onLeave) { Text(stringResource(R.string.leave_demo)) }
}

@Composable
private fun PaizoAccount(account: AccountsState, browser: LibraryBrowser) {
    val problem by browser.signOutProblem.collectAsStateWithLifecycle()
    var asksSignOut by rememberSaveable { mutableStateOf(false) }
    val signIn = { browser.open(Page.SignIn) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(account.status)
            if (account.email.isNotEmpty()) Text(account.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (problem.isNotEmpty()) Failure(problem)
        if (account.isSignedIn) {
            OutlinedButton(onClick = signIn) { Text(stringResource(R.string.update_password)) }
            OutlinedButton(onClick = { asksSignOut = true }) {
                Text(stringResource(R.string.sign_out_item), color = MaterialTheme.colorScheme.error)
            }
        } else {
            Button(onClick = signIn) { Text(stringResource(R.string.sign_in_item)) }
        }
        Note(stringResource(R.string.account_footnote))
        if (account.formerFiles.isNotEmpty()) FormerFilesOffer(account, browser.actions)
        RemoveLibrary(account, browser::removeLibrary)
    }
    if (asksSignOut) SignOutQuestion(onDismiss = { asksSignOut = false }, onSignOut = browser::signOut)
}

/** What the account before this one left on the device. It goes only when the user says so, twice. */
@Composable
private fun FormerFilesOffer(account: AccountsState, actions: AccountActions) {
    val files = account.formerFiles
    var asks by rememberSaveable { mutableStateOf(false) }
    Heading(stringResource(R.string.former_heading))
    Text(stringResource(R.string.former_text, files))
    OutlinedButton(
        onClick = {
            asks = true
            actions.recountFormerFiles()
        },
        enabled = account.canRemoveFormerFiles,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Text(stringResource(R.string.former_remove_item)) }
    if (!asks) return
    AlertDialog(
        onDismissRequest = { asks = false },
        title = { Text(stringResource(R.string.former_question, files)) },
        text = { Text(stringResource(R.string.former_warning)) },
        confirmButton = {
            TextButton(
                onClick = {
                    asks = false
                    actions.removeFormerFiles()
                },
                enabled = account.canRemoveFormerFiles,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.former_remove)) }
        },
        dismissButton = { TextButton(onClick = { asks = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SignOutQuestion(onDismiss: () -> Unit, onSignOut: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sign_out_question)) },
        text = { Text(stringResource(R.string.sign_out_message)) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onSignOut()
                },
            ) { Text(stringResource(R.string.sign_out), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
