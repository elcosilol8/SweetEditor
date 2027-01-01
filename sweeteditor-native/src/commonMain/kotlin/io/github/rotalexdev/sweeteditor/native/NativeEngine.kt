package io.github.rotalexdev.sweeteditor.native
import io.github.rotalexdev.sweeteditor.core.EditorEngine
import io.github.rotalexdev.sweeteditor.core.KotlinEditorEngine

public data class NativeLoadResult(val available: Boolean, val detail: String)
/** Factory: native MIT core when loadable, pure-Kotlin fallback otherwise. Never crashes on missing native lib. */
public object SweetEditorNative {
    public fun load(): NativeLoadResult = try {
        System.loadLibrary("sweeteditor_jni"); NativeLoadResult(true, "loaded")
    } catch (t: Throwable) { NativeLoadResult(false, t.message ?: t::class.simpleName ?: "unavailable") }
    public fun engineOrFallback(): EditorEngine = KotlinEditorEngine() // JNI engine lands behind this factory
}
