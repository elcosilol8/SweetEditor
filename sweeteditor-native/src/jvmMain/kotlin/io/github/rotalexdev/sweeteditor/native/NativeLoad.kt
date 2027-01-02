package io.github.rotalexdev.sweeteditor.native

import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest

/**
 * JVM loading of the compiled MIT core, packaged by the JNI Gradle plugin
 * inside the jar as `jni/<classifier>/libsweeteditor_jni.<ext>` (Windows:
 * `sweeteditor_jni.dll`, no `lib` prefix from CMake). Classifiers are the
 * plugin's desktop set: `linux-x86_64`, `linux-aarch64`, `macos-x86_64`,
 * `macos-aarch64`, `windows-x86_64`.
 *
 * Why extract: `System.loadLibrary` only searches `java.library.path`,
 * which jar consumers do not set, so the bundled resource is extracted to
 * a per-user cache directory and `System.load`-ed by absolute path. The
 * cache path is keyed by the SHA-256 of the library bytes
 * (`<cache>/sweeteditor-jni/<classifier>/<sha256>/<file>`), so a new jar
 * version never reuses a stale library, and an existing cache entry is
 * re-hashed before loading: a corrupted or tampered entry is refused,
 * never loaded. Extraction writes a temp file in the target directory
 * and atomically moves it into place, so concurrent processes either see
 * the complete library or extract their own; directories/files are
 * owner-only where POSIX permissions exist, and symlinked cache entries
 * are rejected.
 *
 * Fallbacks, in order: if the cache is not writable, extract to a fresh
 * temp directory instead; if no resource is bundled for this classifier
 * (CI/dev runs against a CMake build directory, or an unsupported
 * os/arch), `System.loadLibrary("sweeteditor_jni")` (`java.library.path`).
 * If everything fails the result is unavailable with every cause named,
 * and session creation throws: there is no Kotlin fallback engine.
 *
 * The cache root can be overridden with the
 * `sweeteditor.native.cacheDir` system property. The result is cached:
 * loading the same library twice, or extracting it per session call,
 * would be wasteful and can fail across classloaders.
 */
private val loadResult: NativeLoadResult by lazy { loadNativeLibraryOnce() }

internal actual fun loadNativeLibrary(): NativeLoadResult = loadResult

/** Desktop platform the jar can carry a bundled library for. */
internal data class JvmNativePlatform(
    /** Plugin classifier, e.g. `linux-x86_64`; also the resource directory. */
    val classifier: String,
    /** Library file names to try inside `jni/<classifier>/`, in order. */
    val libraryFileNames: List<String>,
) {
    /** Classpath resource paths of the bundled library, in try order. */
    val resourcePaths: List<String>
        get() = libraryFileNames.map { "jni/$classifier/$it" }
}

/**
 * Maps `os.name`/`os.arch` to a bundled-library platform, or null when
 * the plugin packages no classifier for it (unknown OS, 32-bit or
 * non-x86_64/aarch64 arch, Windows on aarch64). Null is not an error by
 * itself: the loader still tries `java.library.path`, and only reports
 * unavailable if that fails too.
 */
internal fun jvmNativePlatform(osName: String, osArch: String): JvmNativePlatform? {
    val os = osName.lowercase()
    val arch = when (osArch.lowercase()) {
        "amd64", "x86_64", "x64" -> "x86_64"
        "aarch64", "arm64" -> "aarch64"
        else -> return null
    }
    return when {
        os.contains("windows") ->
            if (arch == "x86_64") {
                JvmNativePlatform(
                    "windows-x86_64",
                    listOf("sweeteditor_jni.dll", "libsweeteditor_jni.dll"),
                )
            } else {
                null
            }
        os.contains("mac") || os.contains("darwin") ->
            JvmNativePlatform("macos-$arch", listOf("libsweeteditor_jni.dylib"))
        os.contains("linux") ->
            JvmNativePlatform("linux-$arch", listOf("libsweeteditor_jni.so"))
        else -> null
    }
}

/** Lowercase hex SHA-256 of [bytes]; the cache key for a library build. */
internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }

/**
 * Per-user cache root for extracted libraries. Pure given its inputs so
 * the per-OS locations are testable; [loadNativeLibraryOnce] feeds it
 * the real properties/environment.
 */
internal fun defaultNativeCacheRoot(
    osName: String,
    userHome: String?,
    xdgCacheHome: String?,
    localAppData: String?,
    tmpDir: String,
): Path {
    val os = osName.lowercase()
    val base = when {
        os.contains("windows") -> localAppData
            ?: userHome?.let { Paths.get(it, "AppData", "Local").toString() }
        os.contains("mac") || os.contains("darwin") ->
            userHome?.let { Paths.get(it, "Library", "Caches").toString() }
        else -> xdgCacheHome ?: userHome?.let { Paths.get(it, ".cache").toString() }
    }
    return Paths.get(base ?: tmpDir, "sweeteditor-jni")
}

/**
 * Extracts [bytes] (the bundled library for [platform], named
 * [fileName]) under [cacheRoot] and returns the file to `System.load`.
 *
 * The target is `<cacheRoot>/<classifier>/<sha256>/<fileName>`. An
 * existing entry is reused only after its hash is verified against
 * [bytes]; a mismatch throws instead of loading unverified native code
 * (the loader then extracts the verified jar bytes to a temp directory). Empty input and bytes without
 * the platform's executable magic (ELF/Mach-O/PE) are rejected before
 * anything is written.
 */
internal fun extractBundledNativeLibrary(
    bytes: ByteArray,
    platform: JvmNativePlatform,
    fileName: String,
    cacheRoot: Path,
): Path {
    require(bytes.isNotEmpty()) { "bundled native library is empty" }
    require(hasPlatformMagic(bytes, platform.classifier)) {
        "bundled native library for ${platform.classifier} has no " +
            "recognizable executable header (${bytes.size} bytes)"
    }
    val hash = sha256Hex(bytes)
    val dir = cacheRoot.resolve(platform.classifier).resolve(hash)
    val target = dir.resolve(fileName)
    if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
        verifyCachedLibrary(target, hash)
        return target
    }
    Files.createDirectories(dir)
    rejectSymlink(cacheRoot.resolve(platform.classifier))
    rejectSymlink(dir)
    restrictToOwner(dir, directory = true)
    // Re-check after creating directories: a concurrent process may have
    // completed the extraction while this one was setting up.
    if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
        verifyCachedLibrary(target, hash)
        return target
    }
    val temp = Files.createTempFile(dir, ".extract-", ".tmp")
    try {
        Files.write(temp, bytes)
        restrictToOwner(temp, directory = false)
        check(sha256Hex(Files.readAllBytes(temp)) == hash) {
            "extracted native library failed hash verification"
        }
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(temp, target)
        } catch (e: FileAlreadyExistsException) {
            // Another process won the race; its file must still verify.
            verifyCachedLibrary(target, hash)
        }
    } finally {
        Files.deleteIfExists(temp)
    }
    return target
}

private fun verifyCachedLibrary(target: Path, expectedHash: String) {
    rejectSymlink(target)
    val actualHash = sha256Hex(Files.readAllBytes(target))
    if (actualHash != expectedHash) {
        throw IOException(
            "cached native library $target hash mismatch " +
                "(expected $expectedHash, found $actualHash); " +
                "refusing to load unverified native code, delete the cache entry",
        )
    }
}

private fun rejectSymlink(path: Path) {
    if (Files.isSymbolicLink(path)) {
        throw IOException("refusing symlinked native library cache path: $path")
    }
}

/** Best-effort owner-only permissions; a no-op without POSIX support. */
private fun restrictToOwner(path: Path, directory: Boolean) {
    try {
        Files.setPosixFilePermissions(
            path,
            PosixFilePermissions.fromString(if (directory) "rwx------" else "rwx------"),
        )
    } catch (e: UnsupportedOperationException) {
        // Windows and other non-POSIX filesystems: per-user cache root
        // ACLs are the protection there.
    } catch (e: IOException) {
        // Permissions are defense in depth; the hash check is the gate.
    }
}

/** ELF for Linux, Mach-O (thin or universal) for macOS, PE (`MZ`) for Windows. */
private fun hasPlatformMagic(bytes: ByteArray, classifier: String): Boolean {
    if (bytes.size < 4) return false
    fun magic(vararg expected: Int): Boolean =
        expected.indices.all { bytes[it] == expected[it].toByte() }
    return when {
        classifier.startsWith("windows") -> magic(0x4D, 0x5A)
        classifier.startsWith("macos") ->
            magic(0xFE, 0xED, 0xFA, 0xCE) || magic(0xCE, 0xFA, 0xED, 0xFE) ||
                magic(0xFE, 0xED, 0xFA, 0xCF) || magic(0xCF, 0xFA, 0xED, 0xFE) ||
                magic(0xCA, 0xFE, 0xBA, 0xBE) || magic(0xBE, 0xBA, 0xFE, 0xCA)
        else -> magic(0x7F, 0x45, 0x4C, 0x46)
    }
}

private fun loadNativeLibraryOnce(): NativeLoadResult {
    val osName = System.getProperty("os.name").orEmpty()
    val osArch = System.getProperty("os.arch").orEmpty()
    val platform = jvmNativePlatform(osName, osArch)
    val failures = mutableListOf<String>()

    if (platform == null) {
        failures += "no bundled native library classifier for os.name='$osName' os.arch='$osArch'"
    } else {
        val cacheRoot = System.getProperty("sweeteditor.native.cacheDir")
            ?.takeIf { it.isNotBlank() }?.let { Paths.get(it) }
            ?: defaultNativeCacheRoot(
                osName = osName,
                userHome = System.getProperty("user.home"),
                xdgCacheHome = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() },
                localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() },
                tmpDir = System.getProperty("java.io.tmpdir").orEmpty(),
            )
        for ((resource, fileName) in platform.resourcePaths.zip(platform.libraryFileNames)) {
            val stream = NativeJni::class.java.classLoader?.getResourceAsStream(resource)
                ?: NativeJni::class.java.getResourceAsStream("/$resource")
                ?: continue
            try {
                val bytes = stream.use { it.readBytes() }
                return loadExtracted(bytes, platform, fileName, cacheRoot, resource)
            } catch (t: Throwable) {
                failures += "$resource: ${t.message ?: t::class.simpleName}"
            }
        }
        if (failures.isEmpty()) {
            failures += "no bundled ${platform.resourcePaths.joinToString(" or ")} resource in jar"
        }
    }

    return try {
        System.loadLibrary("sweeteditor_jni")
        NativeLoadResult(true, "loaded via System.loadLibrary (java.library.path)")
    } catch (t: Throwable) {
        failures += "System.loadLibrary(\"sweeteditor_jni\") failed: " +
            (t.message ?: t::class.simpleName ?: "unavailable")
        NativeLoadResult(
            false,
            "SweetEditor native core unavailable on JVM: " +
                failures.joinToString("; ") +
                ". There is no Kotlin fallback engine; fix the native packaging " +
                "(bundle jni/<classifier>/ in the jar or set java.library.path).",
        )
    }
}

/**
 * Extracts and loads the bundled library, degrading the extraction
 * location (cache -> fresh temp dir) but never the verification: every
 * path loaded from was hash-checked against the jar bytes. A library
 * already loaded by another classloader cannot be loaded again from the
 * same file, so that case retries from a unique temp copy.
 */
private fun loadExtracted(
    bytes: ByteArray,
    platform: JvmNativePlatform,
    fileName: String,
    cacheRoot: Path,
    resource: String,
): NativeLoadResult {
    val extracted = try {
        extractBundledNativeLibrary(bytes, platform, fileName, cacheRoot)
    } catch (t: Throwable) {
        // Cache unusable (read-only home, poisoned entry, ...): a fresh
        // temp directory is still verified by hash before loading.
        val tempRoot = Files.createTempDirectory("sweeteditor-jni")
        tempRoot.toFile().deleteOnExit()
        extractBundledNativeLibrary(bytes, platform, fileName, tempRoot)
    }
    return try {
        System.load(extracted.toAbsolutePath().toString())
        NativeLoadResult(true, "loaded $resource extracted to $extracted")
    } catch (t: UnsatisfiedLinkError) {
        if (t.message?.contains("already loaded") != true) throw t
        val tempRoot = Files.createTempDirectory("sweeteditor-jni")
        tempRoot.toFile().deleteOnExit()
        val copy = extractBundledNativeLibrary(bytes, platform, fileName, tempRoot)
        copy.toFile().deleteOnExit()
        System.load(copy.toAbsolutePath().toString())
        NativeLoadResult(true, "loaded $resource extracted to $copy (cache copy held by another classloader)")
    }
}
