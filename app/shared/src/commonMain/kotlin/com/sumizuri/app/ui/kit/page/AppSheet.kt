package com.sumizuri.app.ui.kit.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sumizuri.app.ui.kit.dialog.PanelSurface
import com.sumizuri.app.ui.kit.dock.PanelHead
import com.sumizuri.app.ui.kit.glass.GlassInk
import com.sumizuri.app.ui.kit.glass.LocalWindowGlass
import com.sumizuri.app.ui.kit.glass.glass
import com.sumizuri.app.ui.kit.glass.glassBehind
import com.sumizuri.app.ui.kit.glass.panelSolid
import com.sumizuri.app.ui.kit.input.closesKeyboard
import com.sumizuri.app.ui.kit.scroll.panelScroll

// A window at least this wide shows a sheet as a panel in the middle, as a sheet across a wide window leaves its words far apart.
private val PanelFrom = 600.dp

// The most width of a sheet shown as a panel, and the most of the height of the window it takes.
private val PanelWidth = 560.dp
private const val PanelHeightShare = 0.86f

// A sheet of choices in the way of the panels of the reader, with its title and a cross on top and a column that scrolls when it is long. On a wide window it is a rounded panel in the middle, and on a phone it slides up from the bottom with the same corners and colors. It opens all the way at once, so nothing waits behind a drag up.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismiss: () -> Unit,
    spacing: Dp = 12.dp,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val wide = with(density) { window.width.toDp() } >= PanelFrom
    val inner: @Composable () -> Unit = {
        Column(Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp)) {
            if (title !=
                null
            ) {
                PanelHead(title, onDismiss)
            }
        }
        Column(
            Modifier
                .panelScroll()
                .padding(horizontal = PageGutter)
                .padding(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
    // What is in a sheet is not under the bar of the page behind it, and its menus lie over the sheet and not over that page.
    val body: @Composable () -> Unit = {
        CompositionLocalProvider(LocalHidingBar provides null, LocalWindowGlass provides null) { inner() }
    }
    if (wide) {
        val behind = glassBehind()
        Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
            PanelSurface(
                behind,
                Modifier
                    .padding(24.dp)
                    .widthIn(max = PanelWidth)
                    .heightIn(max = with(density) { (window.height * PanelHeightShare).toDp() }),
            ) { Column(Modifier.closesKeyboard()) { body() } }
        }
        return
    }
    BottomSheet(onDismiss, whole = true) { Column(Modifier.closesKeyboard()) { body() } }
}

// The room a sheet leaves at its bottom: that of the system bar, or of the keyboard while it is open, so the field a person types in stays in sight.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun sheetRoom(): WindowInsets = BottomSheetDefaults.modalWindowInsets.union(WindowInsets.ime)

// Opens a sheet all the way once the keyboard is open, since the lower part of one that is half open is under it.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpensForKeyboard(sheet: SheetState) {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val typing by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    LaunchedEffect(typing) { if (typing && sheet.isVisible) sheet.expand() }
}

// A sheet that slides up from the bottom, solid or in glass over the window behind it. A whole one opens all the way at once.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(onDismiss: () -> Unit, whole: Boolean = false, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val behind = glassBehind()
    val stops = if (whole) setOf(SheetValue.Hidden, SheetValue.Expanded) else SheetValue.entries.toSet()
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    // A sheet of glass draws its own body, handle and room at the bottom, since the glass has to move with what is in it.
    val glass = if (behind == null) {
        null
    } else {
        Modifier
            .fillMaxWidth()
            .glass(behind, shape, colors.surfaceContainerHigh, panelSolid(), grows = true)
    }
    val sheet = rememberBottomSheetState(SheetValue.Hidden, stops)
    ModalBottomSheet(
        modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top)),
        onDismissRequest = onDismiss,
        sheetState = sheet,
        shape = shape,
        containerColor = if (glass == null) colors.surfaceContainerHigh else Color.Transparent,
        contentColor = colors.onSurface,
        dragHandle = if (glass == null) ({ BottomSheetDefaults.DragHandle() }) else null,
        contentWindowInsets = { if (glass == null) sheetRoom() else WindowInsets(0) },
    ) {
        OpensForKeyboard(sheet)
        CompositionLocalProvider(LocalWindowGlass provides null) {
            if (glass == null) {
                content()
            } else {
                Column(glass.windowInsetsPadding(sheetRoom())) {
                    BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally))
                    GlassInk(content)
                }
            }
        }
    }
}
