package com.sumizuri.app.feature.language

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.language.Languages
import com.sumizuri.app.navigation.LocalTabShown
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.words_pick
import com.sumizuri.app.ui.language.PageLines
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.tv.LocalTv
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// A button over every page while a person wants it, which opens the lines of that page to be translated. It starts low on the right, over the tabs, and can be dragged out of the way.
@Composable
internal fun PageLinesButton(onOpen: () -> Unit) {
    val book by Languages.book.collectAsStateWithLifecycle()
    val code = book.pick ?: return
    if (PageLines.resting || LocalTv.current) return
    val scope = rememberCoroutineScope()
    var looking by remember { mutableStateOf(false) }
    var moved by remember { mutableStateOf(Offset.Zero) }
    var room by remember { mutableStateOf(IntSize.Zero) }
    var own by remember { mutableStateOf(IntSize.Zero) }
    val limits by rememberUpdatedState(Offset((own.width - room.width).toFloat(), (own.height - room.height).toFloat()))
    // Its own words are no part of the page.
    CompositionLocalProvider(LocalTabShown provides false) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp)
                .onSizeChanged { room = it },
            contentAlignment = Alignment.BottomEnd,
        ) {
            SmallFloatingActionButton(
                {
                    if (!looking) {
                        looking = true
                        scope.launch {
                            try {
                                if (PageLines.look()) {
                                    Languages.openNext = code
                                    onOpen()
                                }
                            } finally {
                                looking = false
                            }
                        }
                    }
                },
                Modifier
                    .offset { IntOffset(moved.x.roundToInt(), moved.y.roundToInt()) }
                    .onSizeChanged { own = it }
                    .pointerInput(Unit) {
                        detectDragGestures { change, by ->
                            change.consume()
                            moved = Offset(
                                (moved.x + by.x).coerceIn(minOf(limits.x, 0f), 0f),
                                (moved.y + by.y).coerceIn(minOf(limits.y, 0f), 0f),
                            )
                        }
                    },
                elevation = FloatingActionButtonDefaults.elevation(4.dp),
            ) { Icon(Icons.Outlined.Translate, stringResource(Res.string.words_pick)) }
        }
    }
}
