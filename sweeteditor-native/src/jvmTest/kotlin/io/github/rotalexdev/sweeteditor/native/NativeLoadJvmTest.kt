package io.github.rotalexdev.sweeteditor.native

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure JVM tests for the jar-extraction loader: classifier mapping,
 * cache-root locations and hash-keyed extraction. No native library is
 * loaded here; fake bytes only need the platform executable magic.
 */
class NativeLoadJvmTest {

    @Test
    fun classifierMapsSupportedDesktopPlatforms() {
        assertEquals("linux-x86_64", jvmNativePlatform("Linux", "amd64")?.classifier)
        assertEquals("linux-x86_64", jvmNativePlatform("Linux", "x86_64")?.classifier)
        assertEquals("linux-aarch64", jvmNativePlatform("Linux", "aarch64")?.classifier)
        assertEquals("macos-aarch64", jvmNativePlatform("Mac OS X", "arm64")?.classifier)
        assertEquals("macos-x86_64", jvmNativePlatform("Mac OS X", "x86_64")?.classifier)
        assertEquals("windows-x86_64", jvmNativePlatform("Windows 11", "amd64")?.classifier)
    }

    @Test
    fun classifierRejectsUnsupportedPlatforms() {
        // No bundled classifier: the loader must say so and fall back to
        // java.library.path instead of guessing linux-x86_64.
        assertNull(jvmNativePlatform("Windows 11", "aarch64"))
        assertNull(jvmNativePlatform("Linux", "arm"))
        assertNull(jvmNativePlatform("Linux", "riscv64"))
        assertNull(jvmNativePlatform("FreeBSD", "amd64"))
        assertNull(jvmNativePlatform("", ""))
    }

    @Test
    fun resourcePathsMatchJarLayout() {
        assertEquals(
            listOf("jni/linux-x86_64/libsweeteditor_jni.so"),
            jvmNativePlatform("Linux", "amd64")?.resourcePaths,
        )
        assertEquals(
            listOf("jni/macos-aarch64/libsweeteditor_jni.dylib"),
            jvmNativePlatform("Mac OS X", "arm64")?.resourcePaths,
        )
        // CMake emits no lib prefix on Windows; both names are tried.
        assertEquals(
            listOf(
                "jni/windows-x86_64/sweeteditor_jni.dll",
                "jni/windows-x86_64/libsweeteditor_jni.dll",
            ),
            jvmNativePlatform("Windows 11", "amd64")?.resourcePaths,
        )
    }

    @Test
    fun cacheRootIsPerUserPerOs() {
        assertEquals(
            Paths.get("/home/u", ".cache", "sweeteditor-jni"),
            defaultNativeCacheRoot("Linux", "/home/u", null, null, "/tmp"),
        )
        assertEquals(
            Paths.get("/xdg", "sweeteditor-jni"),
            defaultNativeCacheRoot("Linux", "/home/u", "/xdg", null, "/tmp"),
        )
        assertEquals(
            Paths.get("/Users/u", "Library", "Caches", "sweeteditor-jni"),
            defaultNativeCacheRoot("Mac OS X", "/Users/u", null, null, "/tmp"),
        )
        assertEquals(
            Paths.get("C:\\Users\\u\\AppData\\Local", "sweeteditor-jni"),
            defaultNativeCacheRoot("Windows 11", "C:\\Users\\u", null, "C:\\Users\\u\\AppData\\Local", "C:\\Temp"),
        )
        assertEquals(
            Paths.get("/tmp", "sweeteditor-jni"),
            defaultNativeCacheRoot("Linux", null, null, null, "/tmp"),
        )
    }

    @Test
    fun extractionIsHashKeyedAndReused() {
        val root = Files.createTempDirectory("sweeteditor-loader-test")
        val platform = jvmNativePlatform("Linux", "amd64")!!
        val bytes = fakeElf("build-1")

        val first = extractBundledNativeLibrary(bytes, platform, "libsweeteditor_jni.so", root)
        assertEquals(
            root.resolve("linux-x86_64").resolve(sha256Hex(bytes)).resolve("libsweeteditor_jni.so"),
            first,
        )
        assertTrue(Files.readAllBytes(first).contentEquals(bytes))

        val modified = Files.getLastModifiedTime(first)
        val second = extractBundledNativeLibrary(bytes, platform, "libsweeteditor_jni.so", root)
        assertEquals(first, second)
        assertEquals(modified, Files.getLastModifiedTime(second))

        // A different build lands in a different hash directory.
        val other = extractBundledNativeLibrary(fakeElf("build-2"), platform, "libsweeteditor_jni.so", root)
        assertTrue(other != first)
        assertTrue(Files.readAllBytes(first).contentEquals(bytes))
    }

    @Test
    fun extractionRefusesCorruptedCacheEntry() {
        val root = Files.createTempDirectory("sweeteditor-loader-test")
        val platform = jvmNativePlatform("Linux", "amd64")!!
        val bytes = fakeElf("build-1")
        val extracted = extractBundledNativeLibrary(bytes, platform, "libsweeteditor_jni.so", root)
        Files.write(extracted, fakeElf("tampered"))
        assertFailsWith<IOException> {
            extractBundledNativeLibrary(bytes, platform, "libsweeteditor_jni.so", root)
        }
    }

    @Test
    fun extractionRefusesSymlinkedCacheEntry() {
        val root = Files.createTempDirectory("sweeteditor-loader-test")
        val platform = jvmNativePlatform("Linux", "amd64")!!
        val bytes = fakeElf("build-1")
        val dir = root.resolve("linux-x86_64").resolve(sha256Hex(bytes))
        Files.createDirectories(dir)
        val elsewhere = root.resolve("elsewhere.so")
        Files.write(elsewhere, bytes)
        try {
            Files.createSymbolicLink(dir.resolve("libsweeteditor_jni.so"), elsewhere)
        } catch (e: Exception) {
            return // Filesystem without symlinks: nothing to verify here.
        }
        assertFailsWith<IOException> {
            extractBundledNativeLibrary(bytes, platform, "libsweeteditor_jni.so", root)
        }
    }

    @Test
    fun extractionRejectsEmptyAndWrongMagic() {
        val root = Files.createTempDirectory("sweeteditor-loader-test")
        val linux = jvmNativePlatform("Linux", "amd64")!!
        assertFailsWith<IllegalArgumentException> {
            extractBundledNativeLibrary(ByteArray(0), linux, "libsweeteditor_jni.so", root)
        }
        assertFailsWith<IllegalArgumentException> {
            extractBundledNativeLibrary("not a library".toByteArray(), linux, "libsweeteditor_jni.so", root)
        }
        // A Windows PE is not a Linux library, even with valid magic.
        assertFailsWith<IllegalArgumentException> {
            extractBundledNativeLibrary(
                byteArrayOf(0x4D, 0x5A, 0, 0) + "pe".toByteArray(),
                linux,
                "libsweeteditor_jni.so",
                root,
            )
        }
    }

    private fun fakeElf(tag: String): ByteArray =
        byteArrayOf(0x7F, 0x45, 0x4C, 0x46) + tag.toByteArray()
}
