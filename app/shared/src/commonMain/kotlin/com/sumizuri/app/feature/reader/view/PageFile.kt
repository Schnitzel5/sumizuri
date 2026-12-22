package com.sumizuri.app.feature.reader.view

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import coil3.PlatformContext
import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.source.model.Descramble
import com.sumizuri.app.ui.kit.image.encodePicture
import com.sumizuri.app.ui.kit.image.forgetFailedPicture
import com.sumizuri.app.ui.kit.image.pictureBytes
import com.sumizuri.app.ui.kit.image.pictureEnding
import com.sumizuri.app.ui.kit.image.release
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path

// Puts the picture of a page in a file of its own in the temporary folder, under this name with the ending that fits it, or gives null when it could not be read. A shuffled page is put right first, and any other page keeps its file as it came.
internal suspend fun pageFile(
    context: PlatformContext,
    address: String,
    headers: Map<String, String>,
    descramble: Descramble?,
    name: String,
): Path? = withContext(Dispatchers.IO) {
    try {
        // A page that failed a moment ago is asked for again, since the person wants it now.
        forgetFailedPicture(address)
        val bytes = if (descramble == null) {
            pictureBytes(context, address, headers)
        } else {
            readSlices(context, address, headers, null, descramble, crop = false)?.let(::joined)
        } ?: return@withContext null
        val folder = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "sumizuri_save"
        FileSystem.SYSTEM.createDirectories(folder)
        (folder / "$name.${bytes.pictureEnding()}").also { file -> FileSystem.SYSTEM.write(file) { write(bytes) } }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        AppLog.warn("reader", "a page could not be made a file, ${error.message}")
        null
    }
}

// The slices of a page as one picture again.
private fun joined(slices: List<ImageBitmap>): ByteArray? {
    val whole = ImageBitmap(slices.maxOf { it.width }, slices.sumOf { it.height })
    val canvas = Canvas(whole)
    var top = 0f
    for (slice in slices) {
        canvas.drawImage(slice, Offset(0f, top), Paint())
        top += slice.height
    }
    slices.release()
    return encodePicture(whole)
}
