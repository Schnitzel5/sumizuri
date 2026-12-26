import Foundation
import Shared

// Holds the Kotlin chooser behind a concrete Swift object so the C callback can pass it safely via void*.
private final class ChooserBox {
    let chooser: IosLetterChooser

    init(_ chooser: IosLetterChooser) {
        self.chooser = chooser
    }
}

// Runs the page translation models on iPhone and iPad through the linked ONNX Runtime C library.
final class OnnxModelRunner: NSObject, IosModelRunner {
    private var handle: OpaquePointer?
    var lastError: String?

    private func ensureOpen() -> OpaquePointer? {
        if let handle { return handle }
        let threads = Int32(min(max(ProcessInfo.processInfo.activeProcessorCount / 2, 1), 4))
        var errorPtr: UnsafeMutablePointer<CChar>?
        let created = ort_runner_create(threads, &errorPtr)
        if let errorPtr {
            lastError = String(cString: errorPtr)
            ort_free(errorPtr)
        }
        handle = created
        return created
    }

    private func requiredBytes(width: Int32, height: Int32) -> Int? {
        guard width > 0, height > 0 else { return nil }
        let pixels = Int(width) * Int(height)
        return pixels * 3 * MemoryLayout<Float>.size
    }

    func answer(modelPath: String, input: Data, width: Int32, height: Int32) -> Data? {
        lastError = nil
        guard let needed = requiredBytes(width: width, height: height), input.count >= needed else {
            lastError = "ONNX model input size does not match picture dimensions"
            return nil
        }
        guard let runner = ensureOpen() else { return nil }
        var count: Int = 0
        var errorPtr: UnsafeMutablePointer<CChar>?
        let outputPtr: UnsafeMutablePointer<Float>? = input.withUnsafeBytes { raw in
            guard let floats = raw.bindMemory(to: Float.self).baseAddress else { return nil }
            return modelPath.withCString { path in
                ort_runner_answer(runner, path, floats, width, height, &count, &errorPtr)
            }
        }
        if let errorPtr {
            lastError = String(cString: errorPtr)
            ort_free(errorPtr)
        }
        guard let outputPtr else {
            if lastError == nil { lastError = "ONNX model failed" }
            return nil
        }
        defer { ort_free(outputPtr) }
        return Data(bytes: outputPtr, count: count * MemoryLayout<Float>.size)
    }

    func write(
        eyePath: String,
        openerPath: String,
        writerPath: String,
        input: Data,
        width: Int32,
        height: Int32,
        first: Int32,
        chooser: IosLetterChooser
    ) -> Bool {
        lastError = nil
        guard let needed = requiredBytes(width: width, height: height), input.count >= needed else {
            lastError = "ONNX model input size does not match picture dimensions"
            return false
        }
        guard let runner = ensureOpen() else { return false }
        var errorPtr: UnsafeMutablePointer<CChar>?
        let box = ChooserBox(chooser)
        let ok: Bool = withExtendedLifetime(box) {
            let boxRef = Unmanaged.passUnretained(box).toOpaque()
            return input.withUnsafeBytes { raw in
                guard let floats = raw.bindMemory(to: Float.self).baseAddress else { return false }
                return eyePath.withCString { eye in
                    openerPath.withCString { opener in
                        writerPath.withCString { writer in
                            ort_runner_write(
                                runner,
                                eye,
                                opener,
                                writer,
                                floats,
                                width,
                                height,
                                first,
                                { scores, count, ctx in
                                    guard let ctx else { return -1 }
                                    let holder = Unmanaged<ChooserBox>.fromOpaque(ctx).takeUnretainedValue()
                                    let data = Data(bytes: scores, count: count * MemoryLayout<Float>.size)
                                    return holder.chooser.choose(scores: data)
                                },
                                boxRef,
                                &errorPtr
                            )
                        }
                    }
                }
            }
        }
        if let errorPtr {
            lastError = String(cString: errorPtr)
            ort_free(errorPtr)
        }
        if !ok && lastError == nil { lastError = "ONNX model failed" }
        return ok
    }

    func close() {
        if let handle {
            ort_runner_destroy(handle)
            self.handle = nil
        }
    }

    deinit {
        close()
    }
}
