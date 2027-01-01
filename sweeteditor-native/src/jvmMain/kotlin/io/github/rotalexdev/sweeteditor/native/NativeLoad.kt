package io.github.rotalexdev.sweeteditor.native

import java.io.File
import java.nio.file.Files

/**
 * JVM loading of `libsweeteditor_jni`, packaged by the JNI Gradle plugin
 * inside the jar as `jni/<classifier>/libsweeteditor_jni.<ext>` with
 * classifiers `linux-x86_64`, `linux-aarch64`, `macos-aarch64`,
 * `macos-x86_64` and `windows-x86_64` (ext `so`/`dylib`/`dll`).
 *
 * Why extract: `System.loadLibrary` only searches `java.library.path`,
 * which jar consumers do not set; extracting the bundled resource to a
 * temp file and `System.load`-ing it makes the jar self-contained. When
 * no resource is bundled (CI/dev runs against a CMake build directory),
 * it falls back to `System.loadLibrary("sweeteditor_jni")`, i.e.
 * `java.library.path` / `SWEETEDITOR_LIBDIR`-style setups.
 *
 * The result is cached: loading the same library twice, or extracting it
 * per bridge/session call, would be wasteful and can fail across
 * classloaders.
 */
private val loadResult: NativeLoadResult by lazy { loadNativeLibraryOnce() }

internal actual fun loadNativeLibrary(): NativeLoadResult = loadResult

private fun loadNativeLibraryOnce(): NativeLoadResult {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    val arch = System.getProperty("os.arch").orEmpty().lowercase()
    val extension = when {
        os.contains("windows") -> "dll"
        os.contains("mac") -> "dylib"
        else -> "so"
    }
    val classifier = when {
        os.contains("windows") -> "windows-x86_64"
        os.contains("mac") ->
            if (arch.contains("aarch64") || arch.contains("arm64")) "macos-aarch64" else "macos-x86_64"
        arch.contains("aarch64") || arch.contains("arm64") -> "linux-aarch64"
        else -> "linux-x86_64"
    }

    val classLoader = NativeJni::class.java.classLoader
    val resourceNames = listOf(
        "jni/$classifier/libsweeteditor_jni.$extension",
        "jni/$classifier/sweeteditor_jni.$extension",
    )
    var resourceError: String? = null
    for (resource in resourceNames) {
        val stream = classLoader?.getResourceAsStream(resource)
            ?: NativeJni::class.java.getResourceAsStream("/$resource")
            ?: continue
        try {
            val dir = Files.createTempDirectory("sweeteditor-jni").toFile()
            dir.deleteOnExit()
            val file = File(dir, "libsweeteditor_jni.$extension")
            file.deleteOnExit()
            stream.use { input -> file.outputStream().use(input::copyTo) }
            System.load(file.absolutePath)
            return NativeLoadResult(true, "loaded $resource extracted to ${file.absolutePath}")
        } catch (t: Throwable) {
            resourceError = "$resource: ${t.message ?: t::class.simpleName}"
        }
    }

    return try {
        System.loadLibrary("sweeteditor_jni")
        NativeLoadResult(true, "loaded via System.loadLibrary (java.library.path)")
    } catch (t: Throwable) {
        val fallbackError = t.message ?: t::class.simpleName ?: "unavailable"
        NativeLoadResult(
            false,
            "no bundled jni/$classifier/libsweeteditor_jni.$extension resource loaded" +
                (resourceError?.let { " ($it)" } ?: "") +
                " and System.loadLibrary failed: $fallbackError",
        )
    }
}
