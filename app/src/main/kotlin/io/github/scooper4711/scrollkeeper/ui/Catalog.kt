package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView
import io.github.scooper4711.scrollkeeper.screens.CatalogState
import io.github.scooper4711.scrollkeeper.screens.EmptyAction
import io.github.scooper4711.scrollkeeper.screens.EmptyNotice

/** The tag of the titles, as covers or as a list. */
const val CATALOG = "catalog"

/** How far the covers and the list are scrolled. */
class CatalogPosition(val covers: LazyGridState, val list: LazyListState)

/**
 * The positions, kept over a rotation and while a page or a title's details cover the library. They start at the top
 * again when the search, a filter, the scope or the order changes, but not when only titles come or go.
 */
@Composable
internal fun rememberCatalogPosition(catalog: CatalogState): CatalogPosition {
    val arrangement = (catalog as? CatalogState.Titles)?.arrangement
    return CatalogPosition(
        rememberSaveable(arrangement, saver = LazyGridState.Saver) { LazyGridState() },
        rememberSaveable(arrangement, saver = LazyListState.Saver) { LazyListState() },
    )
}

/** What the list needs of the page around it. */
class CatalogFrame(
    val view: LibraryView,
    val position: CatalogPosition,
    /** The title whose details are open; empty for none. */
    val selected: String,
    /** Room for the system's bars, which the titles scroll behind. */
    val padding: PaddingValues
)

/** The titles, or why there are none. */
@Composable
internal fun Catalog(
    catalog: CatalogState, frame: CatalogFrame, onOpen: (String) -> Unit, onAction: (EmptyAction) -> Unit
) {
    when (catalog) {
        CatalogState.Starting -> Loading()
        is CatalogState.Empty -> EmptyCatalog(catalog.notice, onAction)
        is CatalogState.Titles -> when (frame.view) {
            LibraryView.Covers -> Covers(catalog, frame, onOpen)
            LibraryView.List -> Titles(catalog, frame, onOpen)
        }
    }
}

@Composable
private fun Loading() {
    val name = stringResource(R.string.loading)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.semantics { contentDescription = name })
    }
}

@Composable
private fun EmptyCatalog(notice: EmptyNotice, onAction: (EmptyAction) -> Unit) {
    EmptyPage(notice.title, notice.text) {
        notice.actions.forEach { action -> Button(onClick = { onAction(action) }) { Text(action.label) } }
    }
}

@Composable
private fun Covers(catalog: CatalogState.Titles, frame: CatalogFrame, onOpen: (String) -> Unit) {
    // Larger text gets wider columns, so words aren't broken up.
    val scale = LocalDensity.current.fontScale.coerceIn(1f, WIDEST_COLUMN)
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp * scale), Modifier.fillMaxSize().testTag(CATALOG), frame.position.covers,
        contentPadding = frame.padding,
        verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(catalog.cells, key = { it.id }, contentType = { CATALOG }) { cell ->
            CoverCell(cell, cell.id == frame.selected) { onOpen(cell.id) }
        }
    }
}

@Composable
private fun Titles(catalog: CatalogState.Titles, frame: CatalogFrame, onOpen: (String) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().testTag(CATALOG), frame.position.list, contentPadding = frame.padding
    ) {
        items(catalog.cells, key = { it.id }, contentType = { CATALOG }) { cell ->
            TitleRow(cell, cell.id == frame.selected) { onOpen(cell.id) }
            HorizontalDivider()
        }
    }
}

private const val WIDEST_COLUMN = 1.6f
