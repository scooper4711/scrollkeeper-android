package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.scooper4711.scrollkeeper.R

/** All a build can show that has no library to read. */
@Composable
internal fun NoLibraryYet() {
    var showsAbout by rememberSaveable { mutableStateOf(false) }
    EmptyPage(
        stringResource(R.string.no_library_yet), stringResource(R.string.no_library_yet_text),
        Modifier.safeDrawingPadding()
    ) {
        TextButton(onClick = { showsAbout = true }) { Text(stringResource(R.string.about_app)) }
    }
    if (showsAbout) AboutScrollkeeper { showsAbout = false }
}
