package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import io.github.scooper4711.scrollkeeper.screens.Sheet

/** What is open over the page. The system's Back closes it. */
@Composable
internal fun OpenSheet(sheet: Sheet, browser: LibraryBrowser) {
    when (sheet) {
        Sheet.None -> Unit
        Sheet.Scopes -> BottomSheet(browser) { ScopesList(browser) }
        Sheet.Filters -> BottomSheet(browser) { FilterPanel(browser) }
        Sheet.Downloads -> BottomSheet(browser) { DownloadsList(browser) }
        Sheet.Sorting -> BottomSheet(browser) { SortPanel(browser) }
        Sheet.About -> AboutScrollkeeper(browser::closeSheet)
    }
}

/** A sheet that opens as high as it needs: half open, large text would leave its end out of sight. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottomSheet(browser: LibraryBrowser, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = browser::closeSheet,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
    ) { content() }
}
