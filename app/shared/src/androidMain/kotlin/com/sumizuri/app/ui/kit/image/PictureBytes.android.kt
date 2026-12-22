package com.sumizuri.app.ui.kit.image

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.ByteArrayOutputStream

internal actual fun encodePicture(image: ImageBitmap): ByteArray? = runCatching {
    ByteArrayOutputStream().use { out ->
        image.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 95, out)
        out.toByteArray()
    }
}.getOrNull()
