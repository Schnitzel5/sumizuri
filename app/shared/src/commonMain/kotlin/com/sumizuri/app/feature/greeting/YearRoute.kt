package com.sumizuri.app.feature.greeting

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.model.stats.YearReading
import com.sumizuri.app.data.model.stats.yearReadingOf
import com.sumizuri.app.data.widget.AgeGate
import com.sumizuri.app.feature.greeting.story.TitleSteps
import com.sumizuri.app.feature.greeting.story.YearStory
import com.sumizuri.app.feature.settings.SettingsPageFrame
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.reader_page_not_saved
import com.sumizuri.app.shared.resources.reader_page_save
import com.sumizuri.app.shared.resources.reader_page_saved
import com.sumizuri.app.shared.resources.reader_page_share
import com.sumizuri.app.shared.resources.year_hide_adult
import com.sumizuri.app.shared.resources.year_hide_adult_hint
import com.sumizuri.app.shared.resources.year_story_again
import com.sumizuri.app.shared.resources.year_title
import com.sumizuri.app.ui.kit.art.InkButton
import com.sumizuri.app.ui.kit.art.InkTextButton
import com.sumizuri.app.ui.kit.input.canShareFiles
import com.sumizuri.app.ui.kit.input.rememberFileSaver
import com.sumizuri.app.ui.kit.input.rememberFileSharer
import com.sumizuri.app.ui.kit.page.LocalBottomClearance
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

// What a year page shows: the reading, and which of its titles are for adults.
internal class YearPage(val reading: YearReading, val adults: Set<Long>)

// A year of reading: the show first, then one picture of it to share.
@Composable
fun YearRoute(year: Int, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val now by remember(container, year) {
        container.statistics.reading
            .map { all ->
                // A title that is hidden for its age is never named here.
                val gate = AgeGate.of(container)
                val reading = yearReadingOf(year, all, TitleSteps) { !gate.hides(it) }
                val adult = AgeGate.adults(container)
                YearPage(
                    reading,
                    reading.top.mapNotNullTo(HashSet()) { (title) -> title.id.takeIf { adult.hides(title) } },
                )
            }.flowOn(Dispatchers.Default)
    }.collectAsStateWithLifecycle(null)
    // The show is told from what was read as it opened, so nothing changes in the middle of it.
    var page by remember(year) { mutableStateOf<YearPage?>(null) }
    if (page == null) page = now
    var told by rememberSaveable(year) { mutableStateOf(false) }
    val read = (page?.reading?.total ?: 0) > 0
    Crossfade(page == null || (read && !told), animationSpec = tween(450)) { telling ->
        val shown = page
        when {
            // The show runs under the bars of the system, while the page after it keeps clear of them.
            !telling -> CompositionLocalProvider(
                LocalBottomClearance provides WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ) {
                val clear = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                Box(Modifier.windowInsetsPadding(clear)) {
                    YearScreen(year, shown, { told = false }.takeIf { read }, onBack)
                }
            }

            shown != null -> YearStory(shown.reading, onDone = { told = true }, onClose = onBack)
        }
    }
}

@Composable
internal fun YearScreen(year: Int, page: YearPage?, onReplay: (() -> Unit)?, onBack: () -> Unit) {
    val picture = rememberPagePicture()
    // On until it is turned off here, so nobody shares such a cover by accident.
    var hide by rememberSaveable { mutableStateOf(true) }
    SettingsPageFrame(stringResource(Res.string.year_title, year), onBack, null) {
        if (page == null) return@SettingsPageFrame
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            YearPoster(
                page.reading,
                if (hide) page.adults else emptySet(),
                Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraLarge)
                    .pagePicture(picture, MaterialTheme.colorScheme.background),
            )
        }
        if (page.adults.isNotEmpty()) {
            SwitchSetting(Res.string.year_hide_adult, hide, { hide = it }, Res.string.year_hide_adult_hint)
        }
        SharePicture(picture, "sumizuri-$year", onReplay)
    }
}

// The button that makes the picture, which a phone hands to another app and a computer saves as a file.
@Composable
private fun SharePicture(picture: PagePicture, name: String, onReplay: (() -> Unit)?) {
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<StringResource?>(null) }
    val share = rememberFileSharer()
    val save = rememberFileSaver { note = if (it) Res.string.reader_page_saved else Res.string.reader_page_not_saved }
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InkButton({
            note = null
            scope.launch {
                val file = picture.file(name)
                when {
                    file == null -> note = Res.string.reader_page_not_saved
                    canShareFiles() -> share(file.name, file)
                    else -> save(file.name, file)
                }
            }
        }) {
            Text(stringResource(if (canShareFiles()) Res.string.reader_page_share else Res.string.reader_page_save))
        }
        onReplay?.let { InkTextButton(it) { Text(stringResource(Res.string.year_story_again)) } }
        note?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
    }
}
