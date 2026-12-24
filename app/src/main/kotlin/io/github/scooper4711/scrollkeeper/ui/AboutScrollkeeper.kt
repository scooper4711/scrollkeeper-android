package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.tabletopkit.about.AboutDialog
import io.github.scooper4711.tabletopkit.about.AboutInfo

/** The kit's About screen with what is Scrollkeeper's own. An empty `url_tip` takes the tip link out. */
@Composable
internal fun AboutScrollkeeper(onDismiss: () -> Unit) {
    val info = AboutInfo(
        appName = stringResource(R.string.app_name),
        tagline = stringResource(R.string.about_tagline),
        credits = emptyList(),
        contactUrl = stringResource(R.string.url_contact),
        privacyUrl = stringResource(R.string.url_privacy),
        tipUrl = stringResource(R.string.url_tip),
        licensesFolder = "licenses",
    )
    AboutDialog(info, onDismiss)
}
