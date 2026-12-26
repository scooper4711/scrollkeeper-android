package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.DetailsState
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import io.github.scooper4711.scrollkeeper.screens.LibraryFrame
import io.github.scooper4711.scrollkeeper.screens.Page
import io.github.scooper4711.scrollkeeper.screens.WindowLayout

/** The library with, as the window has room, the scopes on its left and a title's details on its right. */
@Composable
internal fun LibraryPage(
    browser: LibraryBrowser, layout: WindowLayout, position: CatalogPosition, handlers: DetailsHandlers
) {
    val details by browser.details.collectAsStateWithLifecycle()
    val shown = details
    Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        when (layout) {
            WindowLayout.OneColumn -> if (shown is DetailsState.Shown) {
                DetailsColumn(shown, handlers, Modifier.weight(1f)) { BackButton(browser::back) }
            } else {
                LibraryColumn(browser, position, opensScopes = true)
            }
            WindowLayout.TwoColumns -> {
                LibraryColumn(browser, position, opensScopes = true)
                if (shown is DetailsState.Shown) DetailsBeside(shown, browser, handlers)
            }
            WindowLayout.ThreeColumns -> {
                ScopesList(browser, Modifier.width(SCOPES_WIDTH).fillMaxHeight(), verticalBars())
                VerticalDivider()
                LibraryColumn(browser, position, opensScopes = false)
                if (shown is DetailsState.Shown) DetailsBeside(shown, browser, handlers) else NoDetails()
            }
        }
    }
}

/** The system's bars and the keyboard at the top and the bottom, for what scrolls behind them. */
@Composable
private fun verticalBars(): PaddingValues =
    WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical).asPaddingValues()

@Composable
private fun RowScope.LibraryColumn(browser: LibraryBrowser, position: CatalogPosition, opensScopes: Boolean) {
    val frame by browser.frame.collectAsStateWithLifecycle()
    Scaffold(
        Modifier.weight(1f),
        topBar = {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
                LibraryHeader(browser, opensScopes)
                Banners(browser, frame)
            }
        },
        bottomBar = { StatusBar(frame.status, browser.actions::stopLoading) { browser.open(Page.Accounts) } },
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical),
    ) { padding -> CatalogUnderHeader(browser, frame, position, padding) }
}

/** The titles begin below the header and scroll behind the bar at the bottom. */
@Composable
private fun CatalogUnderHeader(
    browser: LibraryBrowser, frame: LibraryFrame, position: CatalogPosition, padding: PaddingValues
) {
    val catalog by browser.catalog.collectAsStateWithLifecycle()
    val place by browser.place.collectAsStateWithLifecycle()
    val bottom = PaddingValues(start = 8.dp, end = 8.dp, bottom = padding.calculateBottomPadding() + 8.dp)
    Column(Modifier.padding(top = padding.calculateTopPadding())) {
        Catalog(
            catalog, CatalogFrame(frame.view, position, place.titleID, bottom), browser::openTitle, browser::act
        )
    }
}

@Composable
private fun Banners(browser: LibraryBrowser, frame: LibraryFrame) {
    val filters by browser.filters.collectAsStateWithLifecycle()
    if (frame.isDemo) {
        Banner(
            stringResource(R.string.demo_banner), stringResource(R.string.leave_demo), isWarm = true, browser::leaveDemo
        )
    }
    if (frame.isSignedOut) {
        Banner(stringResource(R.string.signed_out_banner), stringResource(R.string.sign_in_item), isWarm = true) {
            browser.open(Page.Accounts)
        }
    }
    if (frame.formerFiles.isNotEmpty()) {
        Banner(
            stringResource(R.string.former_banner, frame.formerFiles), stringResource(R.string.former_review),
            isWarm = false,
        ) { browser.open(Page.Accounts) }
    }
    if (filters.isOn) {
        Banner(filters.active, stringResource(R.string.clear_filters), isWarm = false, browser::clearFilters)
    }
}

@Composable
private fun DetailsBeside(title: DetailsState.Shown, browser: LibraryBrowser, handlers: DetailsHandlers) {
    VerticalDivider()
    DetailsColumn(title, handlers, Modifier.width(DETAILS_WIDTH)) {
        IconButton(onClick = browser::closeTitle, Modifier.align(Alignment.End)) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close_details))
        }
    }
}

@Composable
private fun DetailsColumn(
    title: DetailsState.Shown, handlers: DetailsHandlers, modifier: Modifier,
    button: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
        button()
        TitleDetails(title, handlers, Modifier.weight(1f))
    }
}

@Composable
private fun NoDetails() {
    VerticalDivider()
    EmptyPage(stringResource(R.string.no_title_selected), text = "", Modifier.width(DETAILS_WIDTH).fillMaxHeight())
}

private val SCOPES_WIDTH = 240.dp
private val DETAILS_WIDTH = 340.dp
