package io.github.scooper4711.scrollkeeper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.screens.DownloadBadge
import io.github.scooper4711.scrollkeeper.screens.TitleCell

/** A title as its cover (`CoverCell`). */
@Composable
internal fun CoverCell(cell: TitleCell, isSelected: Boolean, onOpen: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().choosable(isSelected, onOpen).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CoverImage(cell.cover, height = 200.dp)
            BadgeMark(cell.badge, Modifier.align(Alignment.TopEnd))
        }
        Text(cell.title, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Text(
            cell.subtitle, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A title as a row of the list (`TitleRow`). What is downloaded stands there in words, not only as a mark.
 *
 * A beginning that many titles share stands small above the rest, and TalkBack reads the whole title in one go. The
 * Apple app gives a title two lines; here it has as many as it needs, so that nothing is cut off.
 */
@Composable
internal fun TitleRow(cell: TitleCell, isSelected: Boolean, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().choosable(isSelected, onOpen).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(cell.cover, height = 56.dp, Modifier.width(44.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (cell.parts.beginning.isNotEmpty()) Note(cell.parts.beginning, Modifier.clearAndSetSemantics {})
            Text(
                cell.parts.rest, Modifier.clearAndSetSemantics { text = AnnotatedString(cell.title) },
                style = MaterialTheme.typography.bodyLarge,
            )
            Note(cell.details)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Note(cell.formats)
                if (cell.tags.isNotEmpty()) Note(cell.tags)
                BadgeWords(cell.badge)
            }
        }
    }
}

/** The whole cell opens the title; the one whose details are open is tinted and is spoken as selected. */
@Composable
private fun Modifier.choosable(isSelected: Boolean, onOpen: () -> Unit): Modifier {
    val tint = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    return clip(RoundedCornerShape(8.dp)).background(tint).selectable(isSelected, onClick = onOpen)
}

@Composable
private fun BadgeMark(badge: DownloadBadge, modifier: Modifier = Modifier) {
    if (badge == DownloadBadge.None) return
    val colors = MaterialTheme.colorScheme
    val isOutdated = badge == DownloadBadge.Outdated
    Box(
        modifier.size(28.dp).background(if (isOutdated) colors.tertiary else colors.primary, CircleShape)
            .clearAndSetSemantics { contentDescription = badge.description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(if (isOutdated) R.drawable.ic_update else R.drawable.ic_download),
            contentDescription = null, Modifier.size(18.dp),
            tint = if (isOutdated) colors.onTertiary else colors.onPrimary,
        )
    }
}

@Composable
private fun BadgeWords(badge: DownloadBadge) {
    if (badge == DownloadBadge.None) return
    val colors = MaterialTheme.colorScheme
    Text(
        badge.label,
        Modifier.clearAndSetSemantics { contentDescription = badge.description },
        color = if (badge == DownloadBadge.Outdated) colors.tertiary else colors.primary,
        style = MaterialTheme.typography.labelMedium,
    )
}
