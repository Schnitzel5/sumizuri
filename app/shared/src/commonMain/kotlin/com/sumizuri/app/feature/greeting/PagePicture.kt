package com.sumizuri.app.feature.greeting

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.ui.kit.image.encodePicture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.FileSystem
import okio.Path
import kotlin.time.Duration.Companion.seconds

// How many dots wide the picture is at least.
private const val PictureWidth = 1_260f

// Takes a part of a page as a picture, only when it is asked for.
internal class PagePicture(val layer: GraphicsLayer) {
    var asked by mutableStateOf(false)
    var taken = false

    // The picture as a file in the temporary folder, or null when it could not be made.
    suspend fun file(name: String): Path? = try {
        taken = false
        asked = true
        val there = withTimeoutOrNull(2.seconds) {
            while (!taken) withFrameNanos { }
            true
        }
        val image = if (there == true) layer.toImageBitmap() else null
        withContext(Dispatchers.IO) {
            val bytes = image?.let { encodePicture(it) } ?: return@withContext null
            val folder = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "sumizuri_save"
            FileSystem.SYSTEM.createDirectories(folder)
            (folder / "$name.jpg").also { file -> FileSystem.SYSTEM.write(file) { write(bytes) } }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        AppLog.warn("year", "the picture could not be made, ${error.message}")
        null
    } finally {
        asked = false
    }
}

@Composable
internal fun rememberPagePicture(): PagePicture {
    val layer = rememberGraphicsLayer()
    return remember(layer) { PagePicture(layer) }
}

// Marks what goes on the picture, and the color behind it. The picture is drawn anew at its own width, so it is sharp from a small window too.
internal fun Modifier.pagePicture(picture: PagePicture, behind: Color): Modifier = drawWithContent {
    drawContent()
    if (!picture.asked || picture.taken) return@drawWithContent
    val larger = (PictureWidth / size.width).coerceAtLeast(1f)
    val whole = IntSize((size.width * larger).toInt(), (size.height * larger).toInt())
    picture.layer.record(size = whole) {
        drawRect(behind, Offset.Zero, Size(whole.width.toFloat(), whole.height.toFloat()))
        scale(larger, larger, Offset.Zero) { this@drawWithContent.drawContent() }
    }
    picture.taken = true
}
