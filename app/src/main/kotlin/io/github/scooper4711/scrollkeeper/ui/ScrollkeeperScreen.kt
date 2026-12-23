package io.github.scooper4711.scrollkeeper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.OpenLibrary
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.files.BookOpener
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import io.github.scooper4711.scrollkeeper.screens.Page
import io.github.scooper4711.scrollkeeper.screens.WindowLayout
import kotlinx.coroutines.launch

/** The app on its library. */
@Composable
fun ScrollkeeperScreen(library: OpenLibrary) =
    CompositionLocalProvider(LocalCovers provides library.covers) { Pages(library.browser) }

@Composable
private fun Pages(browser: LibraryBrowser) {
    val place by browser.place.collectAsStateWithLifecycle()
    val catalog by browser.catalog.collectAsStateWithLifecycle()
    // Kept here, so coming back from a page or a title finds the library where it was.
    val position = rememberCatalogPosition(catalog)
    val messages = remember { SnackbarHostState() }
    val handlers = rememberHandlers(browser, messages)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = WindowLayout.of(maxWidth.value.toInt(), LocalDensity.current.fontScale)
        BackHandler(enabled = place.canGoBack(layout), onBack = browser::back)
        when (place.page) {
            Page.Library -> LibraryPage(browser, layout, position, handlers)
            Page.Accounts -> AccountsPage(browser)
            Page.SignIn -> SignInPage(browser)
            Page.Settings -> SettingsPage(browser)
        }
        Box(Modifier.align(Alignment.BottomCenter).safeDrawingPadding()) { SnackbarHost(messages) }
    }
    OpenSheet(place.sheet, browser)
    Notices(browser)
    val frame by browser.frame.collectAsStateWithLifecycle()
    val downloads by browser.downloads.collectAsStateWithLifecycle()
    // The demo's downloads end with the app, so they show no notification.
    AskForNotifications(isDownloading = downloads.canCancelAll && !frame.isDemo)
}

/** Opening and sharing end in a message when no app takes the file. */
@Composable
private fun rememberHandlers(browser: LibraryBrowser, messages: SnackbarHostState): DetailsHandlers {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val refusal = stringResource(R.string.no_application)
    return remember(browser, context, refusal) {
        val opener = BookOpener(context)
        fun orSay(handedOn: Boolean) {
            if (!handedOn) scope.launch { messages.showSnackbar(refusal) }
        }
        DetailsHandlers(
            actions = browser.actions,
            onDownload = browser::download,
            onOpen = { orSay(opener.open(it.file)) },
            onShare = { orSay(opener.share(it.file)) },
        )
    }
}
