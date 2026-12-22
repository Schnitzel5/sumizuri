package com.sumizuri.app.ui.kit.image

import androidx.compose.ui.graphics.ImageBitmap
import coil3.PlatformContext
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.toUri
import okio.use

// Makes a JPEG of a picture that can be read point by point, or null where the system cannot.
internal expect fun encodePicture(image: ImageBitmap): ByteArray?

// The file of a picture as it is, wherever it is kept: on the device, inside an archive, in the disk cache, or still only on its site.
suspend fun pictureBytes(context: PlatformContext, address: String, headers: Map<String, String>): ByteArray? {
    val loader = PageImages.get(context)
    val options = Options(context, extras = buildImageRequest(context, address, headers).extras)
    val (fetcher) = loader.components.newFetcher(address.toUri(), options, loader) ?: return null
    val result = fetcher.fetch() as? SourceFetchResult ?: return null
    return result.source.use { it.source().readByteArray() }
}

// The ending a file of this picture should have, told by its first bytes, since an address often does not say it or says it wrong.
fun ByteArray.pictureEnding(): String {
    fun has(at: Int, text: String) =
        size >= at + text.length && text.indices.all { this[at + it].toInt() == text[it].code }
    return when {
        has(1, "PNG") -> "png"
        has(0, "GIF8") -> "gif"
        has(0, "RIFF") && has(8, "WEBP") -> "webp"
        has(4, "ftypavi") -> "avif"
        else -> "jpg"
    }
}
