package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import io.github.scooper4711.scrollkeeper.screens.SignInForm
import io.github.scooper4711.scrollkeeper.screens.SignInState
import kotlinx.coroutines.Dispatchers

/**
 * Asks for the Paizo account's email address and password (`AccountSignInForm`). What is typed is in the form and
 * nowhere here, so the password is in no saved state.
 */
@Composable
internal fun SignInPage(browser: LibraryBrowser) {
    val form = browser.signIn
    val state by form.state.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    CoveringPage(stringResource(R.string.sign_in_title), browser::back) {
        if (state.problem.isNotEmpty()) {
            Failure(state.problem, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        EmailField(form, state)
        PasswordField(form, state)
        Button(form::submit, enabled = state.canSubmit) {
            if (state.isWorking) Working() else Text(stringResource(R.string.sign_in))
        }
        Note(stringResource(R.string.account_footnote))
    }
}

@Composable
private fun Working() {
    val name = stringResource(R.string.signing_in)
    CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = name }, strokeWidth = 2.dp)
}

/** The user's own password manager may fill the fields: their content types say what they are. */
@Composable
private fun EmailField(form: SignInForm, state: SignInState) {
    OutlinedTextField(
        value = state.email,
        onValueChange = form::typeEmail,
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username + ContentType.EmailAddress },
        enabled = !state.isWorking,
        label = { Text(stringResource(R.string.email_address)) },
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next,
        ),
        singleLine = true,
    )
}

@Composable
private fun PasswordField(form: SignInForm, state: SignInState) {
    OutlinedTextField(
        value = state.password,
        onValueChange = form::typePassword,
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
        enabled = !state.isWorking,
        label = { Text(stringResource(R.string.password)) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { form.submit() }),
        singleLine = true,
    )
}
