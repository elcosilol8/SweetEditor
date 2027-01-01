package io.github.rotalexdev.sweeteditor.native

/** Result of probing/loading the native MIT core library on this target. */
public data class NativeLoadResult(
    /** True when the compiled core is loaded (Android/JVM) or linked (iOS). */
    public val available: Boolean,
    /** Human-readable detail: how it loaded, or why it did not. */
    public val detail: String,
)

/** Platform attempt to load the native MIT core library, if this target has one. */
internal expect fun loadNativeLibrary(): NativeLoadResult

/**
 * Entry point for native-core availability.
 *
 * There is no pure-Kotlin fallback engine: every target runs the compiled
 * MIT core through [createNativeEditorSession], and a native library that
 * fails to load throws there instead of silently degrading. [load] exists
 * so hosts/tests can probe and report the packaging state up front.
 */
public object SweetEditorNative {
    /** Loads (Android/JVM) or reports the linked state of (iOS) the core. */
    public fun load(): NativeLoadResult = loadNativeLibrary()
}
