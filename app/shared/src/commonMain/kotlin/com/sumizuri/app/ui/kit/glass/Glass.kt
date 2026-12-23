package com.sumizuri.app.ui.kit.glass

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.settings.SettingsRepository
import com.sumizuri.app.ui.tv.LocalTv
import kotlinx.coroutines.flow.combine
import kotlin.math.ceil

// Whether this device can blur what lies behind a piece. Where it cannot, glass is only a little see through.
internal expect val canBlurBehind: Boolean

// How solid glass is where nothing can be blurred, so words stay easy to read.
private const val PlainSolid = 0.9f

// How much stronger the colors behind glass are, since a blur washes them out.
private const val Vivid = 1.5f

// The picture behind glass is blurred at this part of its size, which is far less work and cannot be told apart.
private const val Small = 0.25f

// How far gray words on glass go toward the color of the main ones.
private const val InkStrength = 0.75f
private const val FaintStrength = 0.45f

// How long a menu keeps drawing its glass anew while it grows open.
private const val GrowMs = 400L

// What lies behind pieces of glass: a picture of it, taken only while some glass looks at it, and where it is.
class GlassSource internal constructor(internal val window: WindowInfo) {
    internal var picture by mutableStateOf<GraphicsLayer?>(null)

    // The background the picture lies on, when it is drawn by something further back.
    internal var under by mutableStateOf<GraphicsLayer?>(null)
    internal var place: LayoutCoordinates? = null
    internal var lookers by mutableIntStateOf(0)
}

// The ready made strengths of glass, from a hint of what lies behind to a lot of it: how far it blurs, and how solid it is as a percent.
enum class GlassLevel(val blur: Int, val solid: Int) {
    Light(12, 80),
    Medium(20, 60),
    Heavy(32, 42),
}

// How glass looks: whether there is any, how far it blurs, how solid the veil over the blur is, and how strong the colors behind the pages are.
data class GlassLook(
    val on: Boolean = false,
    val blur: Float = GlassLevel.Medium.blur.toFloat(),
    val solid: Float = GlassLevel.Medium.solid / 100f,
    val glow: Float = 1f,
)

val LocalGlassLook = compositionLocalOf { GlassLook() }

// What lies behind the bar or the controls being drawn, or nothing when they are to be drawn as usual.
val LocalGlass = compositionLocalOf<GlassSource?> { null }

// The whole window, which lies behind the menus that open over it.
val LocalWindowGlass = compositionLocalOf<GlassSource?> { null }

// Something for glass to lie over, or nothing while glass is off. A TV has none, since a blur is heavy for its box.
@Composable
fun rememberGlassSource(): GlassSource? {
    val on = LocalGlassLook.current.on
    val window = LocalWindowInfo.current
    return remember(on, window) { if (on) GlassSource(window) else null }
}

// The window of the app, kept as what menus lie over.
@Composable
fun GlassWindow(content: @Composable BoxScope.() -> Unit) {
    val settings = LocalAppContainer.current.settings
    val saved by remember(settings) { settings.glassLook }.collectAsStateWithLifecycle(GlassLook())
    val look = if (LocalTv.current) saved.copy(on = false) else saved
    CompositionLocalProvider(LocalGlassLook provides look) {
        val source = rememberGlassSource()
        CompositionLocalProvider(LocalWindowGlass provides source) {
            // The words of the whole app are a little stronger with glass on. The theme is set in both cases, so turning glass on or off keeps every page as it is.
            val colors = MaterialTheme.colorScheme
            MaterialTheme(remember(colors, look.on) { if (look.on) colors.onGlass() else colors }) {
                Box(Modifier.fillMaxSize().glassSource(source), content = content)
            }
        }
    }
}

// The choices about glass as they are saved.
private val SettingsRepository.glassLook
    get() = combine(
        flag(SettingKey.Glass, false),
        number(SettingKey.GlassBlur, GlassLevel.Medium.blur),
        number(SettingKey.GlassSolid, GlassLevel.Medium.solid),
        number(SettingKey.GlassGlow, 100),
    ) { on, blur, solid, glow -> GlassLook(on, blur.toFloat(), solid / 100f, glow / 100f) }

// Marks what lies behind glass. The glass itself must not be inside it, or it would look at itself.
@Composable
fun Modifier.glassSource(source: GlassSource?): Modifier {
    if (source == null) return this
    val picture = rememberGraphicsLayer()
    DisposableEffect(source, picture) {
        source.picture = picture
        onDispose { source.picture = null }
    }
    return onPlaced { source.place = it }.drawWithContent {
        if (source.lookers == 0) {
            drawContent()
        } else {
            picture.record { this@drawWithContent.drawContent() }
            drawLayer(picture)
        }
    }
}

// Keeps what this draws only for glass to see under the picture of its source, and never draws it on the screen. The background of the app is already there, so drawing it a second time would cost a whole screen of work.
@Composable
fun Modifier.glassUnder(source: GlassSource): Modifier {
    val under = rememberGraphicsLayer()
    DisposableEffect(source, under) {
        source.under = under
        onDispose { source.under = null }
    }
    return drawWithContent { if (source.lookers > 0) under.record { this@drawWithContent.drawContent() } }
}

// The body of a piece of glass in a shape: what lies behind it blurred, a veil of a color over that, and an edge that catches the light. A solid of one hides what is behind.
@Composable
fun Modifier.glass(
    source: GlassSource,
    shape: Shape,
    veil: Color,
    solid: Float = LocalGlassLook.current.solid,
    edge: Boolean = true,
    grows: Boolean = false,
): Modifier {
    val blur = LocalGlassLook.current.blur.dp
    val page = MaterialTheme.colorScheme.background
    val blurred = rememberGraphicsLayer()
    val spot = remember { GlassSpot() }
    DisposableEffect(source) {
        source.lookers++
        onDispose { source.lookers-- }
    }
    // A menu grows as it opens, which moves its glass without telling it.
    if (grows) {
        LaunchedEffect(spot) {
            val start = withFrameNanos { it }
            do {
                val now = withFrameNanos { it }
                spot.moves++
            } while (now - start < GrowMs * 1_000_000)
        }
    }
    val light = glassEdge()
    return clip(shape)
        .onGloballyPositioned {
            spot.place = it
            spot.moves++
        }.drawBehind {
            spot.moves
            val behind = source.picture
            val from = source.place
            val here = spot.place
            val seen = canBlurBehind && behind != null && from?.isAttached == true && here?.isAttached == true
            if (!canBlurBehind) {
                drawRect(veil.copy(alpha = maxOf(solid, PlainSolid)))
                return@drawBehind
            }
            drawRect(page)
            if (seen && solid < 1f) {
                val at = here.positionOnScreen() - from.positionOnScreen()
                val radius = blur.toPx() * Small
                // Taken a little wider than the glass, so the blur has no pale rim.
                val rim = ceil(blur.toPx() * 2f)
                val taken = Size(size.width + rim * 2, size.height + rim * 2) * Small
                blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                blurred.colorFilter = vivid
                blurred.record(size = IntSize(ceil(taken.width).toInt(), ceil(taken.height).toInt())) {
                    scale(Small, Offset.Zero) {
                        translate(rim - at.x, rim - at.y) {
                            source.under?.let { drawLayer(it) }
                            drawLayer(behind)
                        }
                    }
                }
                translate(-rim, -rim) { scale(1f / Small, Offset.Zero) { drawLayer(blurred) } }
            }
            drawRect(veil.copy(alpha = solid))
        }.then(if (edge) Modifier.border(1.dp, light, shape) else Modifier)
}

// What lies on glass. The gray words are drawn nearly as strong as the others, since colors shine through under them.
@Composable
fun GlassInk(content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    MaterialTheme(remember(colors) { colors.onGlass() }, content = content)
}

// The colors of a theme for words on glass, with the gray ones and the faint ones made stronger.
internal fun ColorScheme.onGlass() = copy(
    onSurfaceVariant = lerp(onSurfaceVariant, onSurface, InkStrength),
    outline = lerp(outline, onSurface, FaintStrength),
)

// A floating piece of glass in the container color of the theme, with room for content. A solid one keeps words in it clear.
@Composable
fun GlassSurface(
    source: GlassSource,
    shape: Shape,
    modifier: Modifier = Modifier,
    solid: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.glass(
            source,
            shape,
            colors.surfaceContainerHigh,
            if (solid) maxOf(OpenSolid, LocalGlassLook.current.solid) else LocalGlassLook.current.solid,
        ),
        shape = shape,
        color = Color.Transparent,
        contentColor = colors.onSurface,
    ) { GlassInk(content) }
}

private val vivid = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(Vivid) })

// Where a piece of glass is, and a count that goes up each time it moved.
private class GlassSpot {
    var place: LayoutCoordinates? = null
    var moves by mutableIntStateOf(0)
}
