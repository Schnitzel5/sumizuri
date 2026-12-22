package com.sumizuri.app.feature.reader.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.local.isLocalAddress
import com.sumizuri.app.feature.reader.view.pageFile
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.close
import com.sumizuri.app.shared.resources.reader_open_browser
import com.sumizuri.app.shared.resources.reader_page_copy_link
import com.sumizuri.app.shared.resources.reader_page_menu_title
import com.sumizuri.app.shared.resources.reader_page_not_saved
import com.sumizuri.app.shared.resources.reader_page_save
import com.sumizuri.app.shared.resources.reader_page_saved
import com.sumizuri.app.shared.resources.reader_page_set_cover
import com.sumizuri.app.shared.resources.reader_page_share
import com.sumizuri.app.source.model.Descramble
import com.sumizuri.app.ui.kit.dock.DockAction
import com.sumizuri.app.ui.kit.dock.LocalDockLabels
import com.sumizuri.app.ui.kit.dock.PanelHead
import com.sumizuri.app.ui.kit.image.PageImages
import com.sumizuri.app.ui.kit.image.buildImageRequest
import com.sumizuri.app.ui.kit.input.canShareFiles
import com.sumizuri.app.ui.kit.input.rememberCopyText
import com.sumizuri.app.ui.kit.input.rememberFileSaver
import com.sumizuri.app.ui.kit.input.rememberFileSharer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okio.FileSystem
import okio.Path
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// How tall the picture of the page is at the head of the panel.
private val BannerHeight = 88.dp

// How long the panel says that a picture was saved before it closes.
private const val SavedMs = 1_200L

// What a long press on a page offers, as a panel the island grows to hold: saving or sharing the picture as a file, making it the cover of the title, and copying its address. The picture is taken from wherever the page is kept, so a saved chapter and a file on the device work like a page from a site. The cover is not offered when it is null, as for a page that is shuffled.
@Composable
fun PageMenuPanel(
    number: Int,
    address: String,
    headers: Map<String, String>,
    descramble: Descramble?,
    onSetCover: (() -> Unit)?,
    onOpenBrowser: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    val copy = rememberCopyText()
    val share = rememberFileSharer()
    val made = remember { mutableStateOf<Path?>(null) }
    // The picture is being read, so a second tap does nothing until it is there.
    var busy by remember(address) { mutableStateOf(false) }
    var note by remember(address) { mutableStateOf<StringResource?>(null) }
    val saveFile = rememberFileSaver { saved ->
        made.value?.let { quietly { FileSystem.SYSTEM.delete(it) } }
        busy = false
        note = if (saved) Res.string.reader_page_saved else Res.string.reader_page_not_saved
    }
    LaunchedEffect(note) {
        if (note != Res.string.reader_page_saved) return@LaunchedEffect
        delay(SavedMs)
        onDismiss()
    }

    fun withFile(use: (Path) -> Unit) {
        if (busy) return
        busy = true
        note = null
        scope.launch {
            val file = pageFile(context, address, headers, descramble, "page-$number")
            if (file == null) {
                busy = false
                note = Res.string.reader_page_not_saved
            } else {
                use(file)
            }
        }
    }
    val actions = buildList {
        add(
            PageAction(Icons.Outlined.Download, stringResource(Res.string.reader_page_save)) {
                withFile { file ->
                    made.value = file
                    saveFile(file.name, file)
                }
            },
        )
        if (canShareFiles()) {
            add(
                PageAction(Icons.Outlined.Share, stringResource(Res.string.reader_page_share)) {
                    withFile { file ->
                        share(file.name, file)
                        onDismiss()
                    }
                },
            )
        }
        if (onSetCover != null) {
            add(
                PageAction(Icons.Outlined.Image, stringResource(Res.string.reader_page_set_cover)) {
                    onSetCover()
                    onDismiss()
                },
            )
        }
        // The address of a picture on the device means nothing outside the app.
        if (!isLocalAddress(address)) {
            add(
                PageAction(Icons.Outlined.Link, stringResource(Res.string.reader_page_copy_link)) {
                    copy(address)
                    onDismiss()
                },
            )
        }
        if (onOpenBrowser != null) {
            add(
                PageAction(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(Res.string.reader_open_browser)) {
                    onOpenBrowser()
                    onDismiss()
                },
            )
        }
    }
    val title = stringResource(Res.string.reader_page_menu_title, number)
    Column(Modifier.verticalScroll(rememberScrollState())) {
        // The page heads the panel as a wide picture with its number and the close button on it, and the actions sit under it. A shuffled page has the plain head, since its picture would show shuffled.
        if (descramble == null) PageBanner(address, headers, title, onDismiss) else PanelHead(title, onDismiss)
        // The actions in one row, drawn as the buttons of the dock with their names, so the panel stays low over the page.
        CompositionLocalProvider(LocalDockLabels provides true) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                for (action in actions) DockAction(action.icon, action.label, false, action.onClick)
            }
        }
        note?.let { said ->
            Text(
                stringResource(said),
                Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// One action of the panel: its picture, its name and what it does.
private class PageAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

// The page as a wide picture across the panel, its middle shown, darkened at the bottom where its number sits, with the close button in a corner.
@Composable
private fun PageBanner(address: String, headers: Map<String, String>, title: String, onClose: () -> Unit) {
    val context = LocalPlatformContext.current
    val request = remember(address, headers) { buildImageRequest(context, address, headers) }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .height(BannerHeight)
            .clip(MaterialTheme.shapes.large),
    ) {
        AsyncImage(request, null, PageImages.get(context), Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0.4f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.7f),
                ),
            ),
        )
        Text(
            title,
            Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 10.dp),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
        )
        IconButton(
            onClose,
            Modifier.align(Alignment.TopEnd).padding(6.dp),
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = Color.Black.copy(alpha = 0.45f),
                contentColor = Color.White,
            ),
        ) { Icon(Icons.Outlined.Close, stringResource(Res.string.close)) }
    }
}
