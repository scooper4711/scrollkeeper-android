package io.github.scooper4711.scrollkeeper

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.scooper4711.scrollkeeper.library.rules.TitleParts
import io.github.scooper4711.scrollkeeper.screens.CoverState
import io.github.scooper4711.scrollkeeper.screens.DownloadBadge
import io.github.scooper4711.scrollkeeper.screens.TitleCell
import io.github.scooper4711.scrollkeeper.ui.TitleRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What TalkBack gets from a row of the list: the title in one piece, however it is drawn. */
@RunWith(AndroidJUnit4::class)
class TitleRowTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aTitleInTwoPartsIsSpokenWholeAndOnce() =
        assertEquals(listOf(TITLE, "Maps", "PDF"), spoken(TitleParts("Atlas Flip-Mat", "Cellar")))

    @Test
    fun aWholeTitleIsSpokenOnce() = assertEquals(listOf(TITLE, "Maps", "PDF"), spoken(TitleParts("", TITLE)))

    private fun spoken(parts: TitleParts): List<String> {
        val cell = TitleCell(
            id = "map", title = TITLE, parts = parts, subtitle = "", details = "Maps", tags = "", formats = "PDF",
            badge = DownloadBadge.None, cover = CoverState("MADEUP", TITLE, isOnDevice = false)
        )
        compose.setContent { TitleRow(cell, isSelected = false) {} }
        val row = compose.onNode(isSelectable()).fetchSemanticsNode()
        return row.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }

    private companion object {
        const val TITLE = "Atlas Flip-Mat: Cellar"
    }
}
