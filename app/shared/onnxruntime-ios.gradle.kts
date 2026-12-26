import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipFile

// ONNX Runtime for iPhone and iPad, pinned to the same 1.28.0 release as Android and desktop so no newer telemetry enters the app. Microsoft's official NuGet package carries the static xcframework for both device and simulator.
val onnxIosVersion = "1.28.0"
val onnxIosSha256 = "769d1d3ea8ab6cd69f737c9dd4d4462aa4ad0ccfa106eaf506efc40d7bead5db"
val onnxIosOutput = layout.buildDirectory.dir("onnxruntime-ios")

val fetchOnnxRuntimeIos = tasks.register("fetchOnnxRuntimeIos") {
    val version = onnxIosVersion
    val sha256 = onnxIosSha256
    val target = onnxIosOutput
    inputs.property("version", version)
    inputs.property("sha256", sha256)
    outputs.dir(target)
    val fetchTries = 4
    val fetchWaitMs = 3_000L
    doLast {
        fun hashOf(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun download(address: String, destination: File) {
            val part = destination.resolveSibling(destination.name + ".part")
            for (attempt in 1..fetchTries) {
                try {
                    URI(address).toURL().openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
                    part.renameTo(destination.apply { delete() })
                    return
                } catch (error: IOException) {
                    part.delete()
                    if (attempt == fetchTries) throw error
                    logger.warn("Fetching $address failed (${error.message}), trying again")
                    Thread.sleep(fetchWaitMs * attempt)
                }
            }
        }

        val address =
            "https://api.nuget.org/v3-flatcontainer/microsoft.ml.onnxruntime/$version/microsoft.ml.onnxruntime.$version.nupkg"
        val archive = temporaryDir.resolve("microsoft.ml.onnxruntime.$version.nupkg")
        if (!archive.isFile || hashOf(archive) != sha256) {
            logger.lifecycle("Fetching $address")
            download(address, archive)
        }
        val found = hashOf(archive)
        if (found != sha256) {
            archive.delete()
            throw GradleException("$address has the hash $found, not the pinned $sha256, so it is not used.")
        }

        val innerZip = temporaryDir.resolve("onnxruntime.xcframework.zip")
        ZipFile(archive).use { zip ->
            val entry = zip.getEntry("runtimes/ios/native/onnxruntime.xcframework.zip")
                ?: throw GradleException("The iOS ONNX Runtime framework is missing from $address.")
            zip.getInputStream(entry).use { input -> innerZip.outputStream().use { input.copyTo(it) } }
        }

        val root = target.get().asFile
        root.resolve("onnxruntime.xcframework").deleteRecursively()
        root.mkdirs()
        // Only the iPhone and simulator slices are unpacked; Mac Catalyst is unused and carries symlinks.
        val wanted = listOf(
            "onnxruntime.xcframework/Info.plist",
            "onnxruntime.xcframework/ios-arm64/",
            "onnxruntime.xcframework/ios-arm64_x86_64-simulator/",
        )
        ZipFile(innerZip).use { zip ->
            for (entry in zip.entries()) {
                if (wanted.none { entry.name == it || entry.name.startsWith(it) }) continue
                val out = root.resolve(entry.name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile.mkdirs()
                    zip.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
                }
            }
        }
        innerZip.delete()
    }
}

// Unpacked before Apple framework linking or Xcode embedding, leaving Linux cross-compilation of iosSimulatorArm64 untouched.
tasks
    .matching {
        it.name == "embedAndSignAppleFrameworkForXcode" ||
            (it.name.startsWith("link") && it.name.contains("FrameworkIos"))
    }.configureEach {
        dependsOn(fetchOnnxRuntimeIos)
    }
