@file:OptIn(ExperimentalForeignApi::class)

package com.sumizuri.app.ui.kit.image

import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.ImageSource
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.interpretCPointer
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import okio.FileSystem
import okio.use
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFURLCreateFromFileSystemRepresentation
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberSInt32Type
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBlendMode
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetBlendMode
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImagePropertyOrientation
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceShouldCache
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import kotlin.math.ceil
import kotlin.math.max

// Enough of the ISO file type box to check the major brand and compatible brands without reading the whole picture.
private const val HeaderBytes = 64

private val AppleBrands = setOf("avif", "avis", "heic", "heix", "hevc", "hevx", "mif1", "msf1")

// Matches the BGRA_8888 premultiplied layout of the Skia bitmap the picture is drawn into.
private val BgraPremul = kCGBitmapByteOrder32Little or CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value

// Peeks at the first bytes without consuming the source so Skia still gets the full stream when ImageIO is not needed.
internal fun isApplePicture(source: ImageSource): Boolean = runCatching {
    val peek = source.source().peek()
    peek.request(HeaderBytes.toLong())
    val available = minOf(HeaderBytes.toLong(), peek.buffer.size)
    if (available < 12L) return@runCatching false
    isAppleHeader(peek.readByteArray(available))
}.getOrDefault(false)

private fun isAppleHeader(header: ByteArray): Boolean {
    if (header.size < 12) return false
    if (header[4] != 'f'.code.toByte() ||
        header[5] != 't'.code.toByte() ||
        header[6] != 'y'.code.toByte() ||
        header[7] != 'p'.code.toByte()
    ) {
        return false
    }
    val boxSize =
        ((header[0].toInt() and 0xFF) shl 24) or
            ((header[1].toInt() and 0xFF) shl 16) or
            ((header[2].toInt() and 0xFF) shl 8) or
            (header[3].toInt() and 0xFF)
    if (boxSize in 2..11) return false
    val limit = if (boxSize == 0 || boxSize == 1) header.size else minOf(boxSize, header.size)
    if (header.decodeToString(8, 12) in AppleBrands) return true
    var offset = 16
    while (offset + 4 <= limit) {
        if (header.decodeToString(offset, offset + 4) in AppleBrands) return true
        offset += 4
    }
    return false
}

// Decodes AVIF and HEIF pictures through Apple's ImageIO because the bundled Skia build on iOS has no codec for them. ImageIO turns the picture upright and, when scaleFor gives a scale for its upright size, cuts it down while decoding, so a small cover never makes a full-size bitmap.
internal fun decodeWithImageIO(source: ImageSource, scaleFor: (width: Int, height: Int) -> Float?): DecodeResult? {
    val imageSource = openImageSource(source) ?: return null
    try {
        val (width, height) = uprightSize(imageSource) ?: return null
        val maxEdge = scaleFor(width, height)?.let { ceil(max(width, height) * it).toInt().coerceAtLeast(1) }
        val cgImage = createUprightImage(imageSource, maxEdge) ?: return null
        try {
            val bitmap = toSkiaBitmap(cgImage) ?: return null
            return DecodeResult(bitmap.asImage(), isSampled = maxEdge != null)
        } finally {
            CGImageRelease(cgImage)
        }
    } finally {
        CFRelease(imageSource)
    }
}

// Opens disk files by URL so ImageIO reads from storage without copying the whole compressed picture into Kotlin memory first.
private fun openImageSource(source: ImageSource): CGImageSourceRef? {
    val path = if (source.fileSystem == FileSystem.SYSTEM) source.fileOrNull() else null
    if (path != null) {
        val pathBytes = path.toString().encodeToByteArray()
        if (pathBytes.isEmpty()) return null
        val cfUrl = pathBytes.usePinned {
            CFURLCreateFromFileSystemRepresentation(
                kCFAllocatorDefault,
                it.addressOf(0).reinterpret(),
                pathBytes.size.convert(),
                false,
            )
        } ?: return null
        return try {
            CGImageSourceCreateWithURL(cfUrl, null)
        } finally {
            CFRelease(cfUrl)
        }
    }
    val bytes = source.source().use { it.readByteArray() }
    if (bytes.isEmpty()) return null
    val cfData = bytes.usePinned {
        CFDataCreate(kCFAllocatorDefault, it.addressOf(0).reinterpret(), bytes.size.convert())
    } ?: return null
    return try {
        CGImageSourceCreateWithData(cfData, null)
    } finally {
        CFRelease(cfData)
    }
}

// The size of the picture once turned upright, read from its properties without decoding it.
private fun uprightSize(imageSource: CGImageSourceRef): Pair<Int, Int>? {
    val properties = CGImageSourceCopyPropertiesAtIndex(imageSource, 0uL, null) ?: return null
    try {
        val width = properties.int(kCGImagePropertyPixelWidth) ?: return null
        val height = properties.int(kCGImagePropertyPixelHeight) ?: return null
        val turned = (properties.int(kCGImagePropertyOrientation) ?: 1) in 5..8
        return if (turned) height to width else width to height
    } finally {
        CFRelease(properties)
    }
}

private fun CFDictionaryRef.int(key: CFStringRef?): Int? {
    val number = CFDictionaryGetValue(this, key) ?: return null
    return memScoped {
        val out = alloc<IntVar>()
        if (CFNumberGetValue(number.reinterpret(), kCFNumberSInt32Type, out.ptr)) out.value else null
    }
}

// Decodes the picture upright, at most maxEdge pixels on its longer side when given. ImageIO keeps no cache of it, so decoded pages do not stay pinned in system memory alongside the reader's own page cache.
private fun createUprightImage(imageSource: CGImageSourceRef, maxEdge: Int?): CGImageRef? {
    val options = CFDictionaryCreateMutable(
        kCFAllocatorDefault,
        0,
        kCFTypeDictionaryKeyCallBacks.ptr,
        kCFTypeDictionaryValueCallBacks.ptr,
    ) ?: return null
    try {
        CFDictionarySetValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
        CFDictionarySetValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
        CFDictionarySetValue(options, kCGImageSourceShouldCache, kCFBooleanFalse)
        if (maxEdge != null) {
            val number = memScoped {
                val edge = alloc<IntVar>().apply { value = maxEdge }
                CFNumberCreate(kCFAllocatorDefault, kCFNumberSInt32Type, edge.ptr)
            } ?: return null
            CFDictionarySetValue(options, kCGImageSourceThumbnailMaxPixelSize, number)
            CFRelease(number)
        }
        return CGImageSourceCreateThumbnailAtIndex(imageSource, 0uL, options)
    } finally {
        CFRelease(options)
    }
}

// Draws the picture straight into the pixels of a Skia bitmap, so they are never held twice.
private fun toSkiaBitmap(cgImage: CGImageRef): Bitmap? {
    val width = CGImageGetWidth(cgImage).toInt()
    val height = CGImageGetHeight(cgImage).toInt()
    if (width <= 0 || height <= 0) return null
    val bitmap = Bitmap()
    val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB)
    val pixels = if (bitmap.allocPixels(info)) bitmap.peekPixels() else null
    val colorSpace = CGColorSpaceCreateWithName(kCGColorSpaceSRGB) ?: CGColorSpaceCreateDeviceRGB()
    val context = pixels?.let {
        CGBitmapContextCreate(
            interpretCPointer<ByteVar>(it.addr),
            width.convert(),
            height.convert(),
            8uL,
            bitmap.rowBytes.convert(),
            colorSpace,
            BgraPremul,
        )
    }
    CGColorSpaceRelease(colorSpace)
    if (context == null) {
        bitmap.close()
        return null
    }
    CGContextSetBlendMode(context, CGBlendMode.kCGBlendModeCopy)
    CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), cgImage)
    CGContextRelease(context)
    bitmap.setImmutable()
    return bitmap
}
