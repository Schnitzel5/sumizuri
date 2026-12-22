package com.sumizuri.app.feature.library.tile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.model.SourceState
import com.sumizuri.app.data.model.Title
import com.sumizuri.app.data.model.library.CoverBadgeKind
import com.sumizuri.app.data.model.library.CoverCorner
import com.sumizuri.app.ui.kit.cover.badge.SourceWarningBadge
import com.sumizuri.app.ui.kit.cover.badge.UnreadBadge
import org.jetbrains.compose.resources.stringResource

// The marks in the top corners of a cover, each where the person chose for it.
@Composable
internal fun BoxScope.TopMarks(title: Title, context: TileContext, picking: Boolean) {
    // The ring for picking sits in the top left corner, and the marks that would be there wait.
    if (!picking) CornerMarks(CoverCorner.TopStart, title, context, Modifier.align(Alignment.TopStart).padding(6.dp))
    CornerMarks(CoverCorner.TopEnd, title, context, Modifier.align(Alignment.TopEnd).padding(6.dp))
}

// The marks in the bottom corners in one line, so a long source name gets shorter and never runs into the marks on the left.
@Composable
internal fun BottomMarks(title: Title, context: TileContext, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CornerMarks(CoverCorner.BottomStart, title, context)
        Spacer(Modifier.weight(1f).widthIn(min = 4.dp))
        CornerMarks(CoverCorner.BottomEnd, title, context)
    }
}

// Whether a title has a mark at the bottom of its cover.
internal fun hasBottomMarks(title: Title, context: TileContext): Boolean = title.sourceState != SourceState.Ready ||
    (context.badges.at(CoverCorner.BottomStart) + context.badges.at(CoverCorner.BottomEnd))
        .any { shows(it, title, context) }

// The marks of one corner. A title whose source is gone or off always has its warning at the bottom left, since that matters more than the look.
@Composable
private fun CornerMarks(corner: CoverCorner, title: Title, context: TileContext, modifier: Modifier = Modifier) {
    val kinds = context.badges.at(corner).filter { shows(it, title, context) }
    val warning = corner == CoverCorner.BottomStart && title.sourceState != SourceState.Ready
    if (kinds.isEmpty() && !warning) return
    Row(modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        if (warning) SourceWarningBadge()
        for (kind in kinds) Mark(kind, title, context)
    }
}

private fun shows(kind: CoverBadgeKind, title: Title, context: TileContext): Boolean = when (kind) {
    CoverBadgeKind.Unread -> title.unread > 0
    CoverBadgeKind.Status -> title.status != com.sumizuri.app.data.model.Status.Unknown
    CoverBadgeKind.Source -> context.rawSourceName(title).isNotBlank()
    CoverBadgeKind.Language -> context.sources[title.sourceId]?.lang?.isNotBlank() == true
    CoverBadgeKind.Favorite -> title.favorite && context.favoritesEnabled
}

@Composable
private fun Mark(kind: CoverBadgeKind, title: Title, context: TileContext) {
    when (kind) {
        CoverBadgeKind.Unread -> UnreadBadge(title.unread)

        CoverBadgeKind.Status -> TextMark(stringResource(title.status.label))

        CoverBadgeKind.Source -> TextMark(context.shownSourceName(title))

        CoverBadgeKind.Language -> TextMark(
            context.sources[title.sourceId]
                ?.lang
                .orEmpty()
                .uppercase(),
        )

        CoverBadgeKind.Favorite -> Box(
            Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Star, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onTertiary)
        }
    }
}

// A short word on a small dark chip, readable on any cover.
@Composable
private fun TextMark(text: String) {
    Text(
        text,
        Modifier
            .widthIn(max = 84.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.62f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
