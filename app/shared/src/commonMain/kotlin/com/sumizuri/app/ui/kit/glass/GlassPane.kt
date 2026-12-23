package com.sumizuri.app.ui.kit.glass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// The least solid a panel of many words is, so a dialog stays easy to read at every level.
private const val PanelSolid = 0.62f

// How solid a floating panel is where what lies behind it cannot be blurred.
private const val FloatShade = 0.96f

// How solid glass is that holds many words, such as an open panel.
internal const val OpenSolid = 0.76f

// Whether the app is drawn in glass now.
val glassOn: Boolean
    @Composable get() = LocalGlassLook.current.on

// The look of glass with no blur: light that falls on its top and an edge that catches it. For the cards, chips and fields, which have only the plain background of the page behind them, so there is nothing to blur and no work is wasted. It does nothing while glass is off.
@Composable
fun Modifier.glassPane(shape: Shape): Modifier {
    if (!glassOn) return this
    val light = glassLight()
    return background(Brush.verticalGradient(listOf(light, light.copy(alpha = light.alpha * 0.3f))), shape)
        .border(1.dp, glassEdge(), shape)
}

// The light that lies on a piece of glass, brighter the clearer the glass is.
@Composable
internal fun glassLight(): Color {
    val clear = 1f - LocalGlassLook.current.solid
    return Color.White.copy(alpha = if (darkGlass()) 0.05f + clear * 0.13f else 0.2f + clear * 0.6f)
}

// The edge of a piece of glass, which catches the light at its top.
@Composable
internal fun glassEdge(): Brush {
    val shine = if (darkGlass()) 0.28f else 0.7f
    return remember(shine) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = shine), Color.White.copy(alpha = shine * 0.25f)))
    }
}

@Composable
private fun darkGlass() = MaterialTheme.colorScheme.background.luminance() < 0.5f

// The window behind a dialog or a sheet about to open, or nothing when it opens over another one or glass is off.
@Composable
internal fun glassBehind(): GlassSource? = LocalWindowGlass.current?.takeIf { it.window == LocalWindowInfo.current }

// How solid a dialog or a sheet of glass is.
@Composable
internal fun panelSolid(): Float = maxOf(LocalGlassLook.current.solid, PanelSolid)

// How solid a control over a video is, which glass makes clearer but which has no blur to keep its words apart from the picture.
@Composable
internal fun controlShade(shade: Float): Float = if (glassOn) minOf(shade, panelSolid()) else shade

// A panel that floats over a page: glass over what lies behind it where that is known, and otherwise the color of the theme, a little see-through and with the edge of glass while glass is on.
@Composable
fun FloatSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    border: BorderStroke? = null,
    shadow: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val glass = LocalGlass.current
    if (glass != null) {
        GlassSurface(glass, shape, modifier, solid = true, content)
        return
    }
    Surface(
        modifier.glassPane(shape),
        shape = shape,
        color = if (glassOn) color.copy(alpha = color.alpha * FloatShade) else color,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = if (glassOn) null else border,
        shadowElevation = if (glassOn) 0.dp else shadow,
        content = content,
    )
}

// The short notices at the bottom of a page, such as one that offers to take a removal back.
@Composable
fun NoticeHost(host: SnackbarHostState, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.medium
    SnackbarHost(host, modifier) { data ->
        if (!glassOn) {
            Snackbar(data)
        } else {
            FloatSurface(shape, Modifier.padding(12.dp).widthIn(max = 600.dp)) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        data.visuals.message,
                        Modifier.weight(1f).padding(vertical = 14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    data.visuals.actionLabel?.let { label -> TextButton({ data.performAction() }) { Text(label) } }
                }
            }
        }
    }
}
