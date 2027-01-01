package io.github.rotalexdev.sweeteditor.native
import io.github.rotalexdev.sweeteditor.core.EditorEngine
import io.github.rotalexdev.sweeteditor.core.KotlinEditorEngine

public data class NativeLoadResult(val available: Boolean, val detail: String)

/** Platform attempt to load the native MIT core library, if this target has one. */
internal expect fun loadNativeLibrary(): NativeLoadResult

/** Factory: native MIT core when loadable, pure-Kotlin fallback otherwise. Never crashes on missing native lib. */
public object SweetEditorNative {
    public fun load(): NativeLoadResult = loadNativeLibrary()
    public fun engineOrFallback(): EditorEngine = KotlinEditorEngine() // native engine lands behind this factory
}
