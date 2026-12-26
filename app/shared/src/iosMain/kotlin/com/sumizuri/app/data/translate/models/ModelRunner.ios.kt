@file:OptIn(BetaInteropApi::class, ExperimentalForeignApi::class)

package com.sumizuri.app.data.translate.models

import com.sumizuri.app.IosApp
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import okio.Path
import platform.Foundation.NSData
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.create
import platform.posix.memcpy

actual val CanRunModels: Boolean = true

actual fun openModelRunner(folder: Path): ModelRunner = IosOnnxModelRunner(folder, IosApp.openModelRunner())

// The models are large and fetched again on demand, so iCloud leaves their folder out of backups.
actual fun markModelsFolder(folder: Path) {
    NSURL
        .fileURLWithPath(folder.toString(), isDirectory = true)
        .setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = null)
}

// Picks the next letter from the scores of one step, or returns a negative number to stop.
interface IosLetterChooser {
    fun choose(scores: NSData): Int
}

// Implemented by the Swift side over the linked ONNX Runtime library, carrying raw float buffers in NSData so Kotlin does not need Apple cinterop on Linux checks.
interface IosModelRunner {
    val lastError: String?

    fun answer(modelPath: String, input: NSData, width: Int, height: Int): NSData?

    fun write(
        eyePath: String,
        openerPath: String,
        writerPath: String,
        input: NSData,
        width: Int,
        height: Int,
        first: Int,
        chooser: IosLetterChooser,
    ): Boolean

    fun close()
}

private class IosOnnxModelRunner(private val folder: Path, private val backend: IosModelRunner) : ModelRunner {
    override fun answer(model: ModelFile, picture: ModelPicture): FloatArray {
        val output = backend.answer(
            (folder / model.name).toString(),
            picture.values.toRawData(),
            picture.width,
            picture.height,
        ) ?: error(backend.lastError ?: "ONNX model failed")
        return output.toFloatArray()
    }

    override fun write(model: WritingModel, picture: ModelPicture, first: Int, choose: (FloatArray) -> Int?) {
        val chooser = object : IosLetterChooser {
            override fun choose(scores: NSData): Int = choose(scores.toFloatArray()) ?: -1
        }
        val ok = backend.write(
            (folder / model.eye.name).toString(),
            (folder / model.opener.name).toString(),
            (folder / model.writer.name).toString(),
            picture.values.toRawData(),
            picture.width,
            picture.height,
            first,
            chooser,
        )
        if (!ok) error(backend.lastError ?: "ONNX model failed")
    }

    override fun close() = backend.close()
}

private fun FloatArray.toRawData(): NSData {
    if (isEmpty()) return NSData()
    return usePinned { NSData.create(bytes = it.addressOf(0), length = (size * Float.SIZE_BYTES).convert()) }
}

private fun NSData.toFloatArray(): FloatArray {
    val count = length.toInt() / Float.SIZE_BYTES
    val out = FloatArray(count)
    if (count > 0) out.usePinned { memcpy(it.addressOf(0), bytes, (count * Float.SIZE_BYTES).convert()) }
    return out
}
