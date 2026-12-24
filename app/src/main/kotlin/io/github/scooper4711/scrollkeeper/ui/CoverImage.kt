package io.github.scooper4711.scrollkeeper.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.scooper4711.scrollkeeper.files.CoverSource
import io.github.scooper4711.scrollkeeper.screens.CoverState

/** Where covers come from; without a source every cover is drawn. */
internal val LocalCovers = staticCompositionLocalOf { CoverSource { _, _ -> null } }

/**
 * The cover of a title, `height` high, or a drawn one while there is none (`CoverImage`). It says nothing to TalkBack:
 * the title is always beside it.
 *
 * A cover is shown whole: Paizo's Community Use Policy forbids cropping it, and that includes rounding its corners.
 */
@Composable
internal fun CoverImage(cover: CoverState, height: Dp, modifier: Modifier = Modifier) {
    val covers = LocalCovers.current
    val pixels = with(LocalDensity.current) { height.roundToPx() }
    val image by produceState<Bitmap?>(null, cover, covers, pixels) {
        value = if (cover.isOnDevice) covers.cover(cover.sku, pixels) else null
    }
    Box(modifier.height(height), contentAlignment = Alignment.Center) {
        val shown = image
        if (shown == null) {
            DrawnCover(cover.title, showsTitle = height >= TITLE_FITS)
        } else {
            Image(shown.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit)
        }
    }
}

/** A plain scroll with the title on it. */
@Composable
private fun DrawnCover(title: String, showsTitle: Boolean) {
    val sheet = MaterialTheme.colorScheme.tertiaryContainer
    val rolls = MaterialTheme.colorScheme.tertiary
    Box(
        Modifier.aspectRatio(COVER_SHAPE, matchHeightConstraintsFirst = true).clearAndSetSemantics {}
            .background(sheet).drawBehind { drawRolls(rolls) },
        contentAlignment = Alignment.Center,
    ) {
        if (showsTitle) {
            Text(
                title, Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 22.dp),
                color = MaterialTheme.colorScheme.onTertiaryContainer, textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

/** The rolled ends of the scroll, at the top and the bottom. */
private fun DrawScope.drawRolls(color: Color) {
    val roll = Size(size.width, size.height * ROLL_HEIGHT)
    val corner = CornerRadius(roll.height / 2)
    drawRoundRect(color, Offset.Zero, roll, corner)
    drawRoundRect(color, Offset(0f, size.height - roll.height), roll, corner)
}

private const val COVER_SHAPE = 0.77f
private const val ROLL_HEIGHT = 0.06f
private val TITLE_FITS = 120.dp
