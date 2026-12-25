package com.sumizuri.app.feature.greeting

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumizuri.app.data.model.Title
import com.sumizuri.app.data.model.stats.YearReading
import com.sumizuri.app.data.text.monthYearText
import com.sumizuri.app.feature.greeting.story.DropShape
import com.sumizuri.app.feature.greeting.story.StepKind
import com.sumizuri.app.feature.greeting.story.blotShape
import com.sumizuri.app.feature.greeting.story.circleShape
import com.sumizuri.app.feature.greeting.story.clockShape
import com.sumizuri.app.feature.greeting.story.daysShape
import com.sumizuri.app.feature.greeting.story.drawStill
import com.sumizuri.app.feature.greeting.story.hourName
import com.sumizuri.app.feature.greeting.story.pilesShape
import com.sumizuri.app.feature.greeting.story.textShape
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.app_name
import com.sumizuri.app.shared.resources.year_finished
import com.sumizuri.app.shared.resources.year_hidden
import com.sumizuri.app.shared.resources.year_story_days
import com.sumizuri.app.shared.resources.year_story_streak
import com.sumizuri.app.ui.kit.cover.CoverArt
import com.sumizuri.app.ui.language.pluralStringResource
import com.sumizuri.app.ui.language.stringResource

private const val CoverAspect = 2f / 3f

// The whole year on one picture, drawn with the drops of the show. The titles in covered are for adults, and ink takes the place of their cover and name.
@Composable
internal fun YearPoster(reading: YearReading, covered: Set<Long>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer(cacheSize = 0)
    Column(
        modifier
            .background(colors.background)
            .drawBehind {
                light(StepKind.Year.accent, Offset(size.width * 0.1f, 0f))
                light(StepKind.Hours.accent, Offset(size.width, size.height * 0.45f))
                light(StepKind.Title.accent, Offset(size.width * 0.15f, size.height))
            }.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        val figures = type.displayLarge.copy(
            fontSize = 240.sp,
            lineHeight = 280.sp,
            letterSpacing = 4.sp,
            fontWeight = FontWeight.Black,
        )
        DropPicture(StepKind.Year.accent, Modifier.fillMaxWidth().height(104.dp)) { area ->
            val year = measurer.measure(
                reading.year.toString(),
                figures,
                softWrap = false,
                maxLines = 1,
                density = Density(1f),
            )
            textShape(620, year, area)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                reading.total.toString(),
                style = type.displayMedium,
                fontWeight = FontWeight.Black,
                color = colors.onBackground,
            )
            Text(
                pluralStringResource(Res.plurals.year_finished, reading.total, reading.year),
                Modifier.weight(1f),
                style = type.bodyLarge,
                color = colors.onSurfaceVariant,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DropPicture(
                StepKind.Days.accent,
                Modifier.fillMaxWidth().height(136.dp),
            ) { daysShape(520, reading.days, it) }
            Caption(pluralStringResource(Res.plurals.year_story_days, reading.activeDays, reading.activeDays))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (reading.longestStreak > 1) {
                Medal(
                    pluralStringResource(Res.plurals.year_story_streak, reading.longestStreak, reading.longestStreak),
                    StepKind.Streak.accent,
                    { circleShape(300, it) },
                ) {
                    Text(
                        reading.longestStreak.toString(),
                        style = type.headlineMedium,
                        fontWeight = FontWeight.Black,
                        color = colors.onBackground,
                    )
                }
            }
            Medal(stringResource(hourName(reading)), StepKind.Hours.accent, { clockShape(170, reading.hours, it) })
            Medal(
                reading.busiestAt?.let { monthYearText(it) }.orEmpty(),
                StepKind.Months.accent,
                { pilesShape(420, reading.months, it) },
            )
        }
        if (reading.top.isNotEmpty()) Podium(reading.top.take(3), covered)
        Text(
            stringResource(Res.string.app_name),
            Modifier.align(Alignment.End),
            style = type.labelLarge,
            fontWeight = FontWeight.Black,
            color = colors.onBackground,
        )
    }
}

private fun DrawScope.light(color: Color, at: Offset) {
    val reach = size.width * 0.95f
    drawRect(Brush.radialGradient(listOf(color.copy(alpha = 0.2f), Color.Transparent), at, reach))
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier, lines: Int = 1) = Text(
    text,
    modifier.fillMaxWidth(),
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.Bold,
    textAlign = TextAlign.Center,
    minLines = lines,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
    color = MaterialTheme.colorScheme.onBackground,
)

// Drops at rest in the shape that is worked out for the room there is.
@Composable
private fun DropPicture(accent: Color, modifier: Modifier, shape: (Rect) -> DropShape) {
    val ink = MaterialTheme.colorScheme.onBackground
    Box(
        modifier.drawWithCache {
            val drops = if (size.minDimension > 1f) shape(Rect(Offset.Zero, size)) else DropShape(0)
            onDrawBehind { drops.drawStill(this, ink, accent) }
        },
    )
}

// A small round of the year with its line under it.
@Composable
private fun RowScope.Medal(
    text: String,
    accent: Color,
    shape: (Rect) -> DropShape,
    middle: @Composable () -> Unit = {},
) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(contentAlignment = Alignment.Center) {
            DropPicture(accent, Modifier.fillMaxWidth().aspectRatio(1f), shape)
            middle()
        }
        Caption(text)
    }
}

// The three titles read most, with the first in the middle and larger than the others.
@Composable
private fun Podium(top: List<Pair<Title, Int>>, covered: Set<Long>) {
    val places = if (top.size == 3) listOf(1, 0, 2) else top.indices.toList()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
        for (place in places) {
            val (title, count) = top[place]
            Column(
                Modifier.weight(if (place == 0) 1.3f else 1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val cover = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                if (title.id in
                    covered
                ) {
                    InkedCover(cover)
                } else {
                    CoverArt(title, cover, letterSize = 48, aspect = CoverAspect)
                }
                Caption(
                    if (title.id in covered) stringResource(Res.string.year_hidden) else title.name,
                    Modifier.padding(top = 8.dp),
                    // Room for two lines, so the covers stand on one line whatever the names are.
                    lines = 2,
                )
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// What stands in for the cover of a title for adults: a blot of ink with the age on it.
@Composable
private fun InkedCover(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.aspectRatio(CoverAspect).background(colors.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.matchParentSize().drawWithCache {
                val blot = blotShape(260, Rect(Offset.Zero, Size(size.width, size.height)))
                onDrawBehind { blot.drawStill(this, colors.onBackground, colors.onBackground) }
            },
        )
        Text(
            "18+",
            style = MaterialTheme.typography.titleLarge.merge(TextStyle(fontWeight = FontWeight.Black)),
            color = colors.background,
        )
    }
}
