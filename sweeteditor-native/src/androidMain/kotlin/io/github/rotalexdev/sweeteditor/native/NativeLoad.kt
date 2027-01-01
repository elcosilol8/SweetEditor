package io.github.rotalexdev.sweeteditor.native

/**
 * Android loading of `libsweeteditor_jni.so`: the JNI Gradle plugin
 * packages it into the AAR under `jniLibs/<abi>/`, so the platform loader
 * resolves it by name. The result is cached so bridge/session calls do
 * not re-enter the loader; a failure is reported, and session creation
 * turns it into a loud error (there is no Kotlin fallback engine).
 */
private val loadResult: NativeLoadResult by lazy {
    try {
        System.loadLibrary("sweeteditor_jni")
        NativeLoadResult(true, "loaded via System.loadLibrary (AAR jniLibs)")
    } catch (t: Throwable) {
        NativeLoadResult(false, t.message ?: t::class.simpleName ?: "unavailable")
    }
}

internal actual fun loadNativeLibrary(): NativeLoadResult = loadResult
