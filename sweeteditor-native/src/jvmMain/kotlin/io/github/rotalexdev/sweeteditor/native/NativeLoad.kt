package io.github.rotalexdev.sweeteditor.native

internal actual fun loadNativeLibrary(): NativeLoadResult = try {
    System.loadLibrary("sweeteditor_jni"); NativeLoadResult(true, "loaded")
} catch (t: Throwable) { NativeLoadResult(false, t.message ?: t::class.simpleName ?: "unavailable") }
