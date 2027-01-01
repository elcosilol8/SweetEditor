package io.github.rotalexdev.sweeteditor.native

/**
 * Low-level document bridge to the MIT native core
 * (FinalScave/SweetEditor, git submodule `external/SweetEditor`),
 * implemented from its public C API header. No code from any other
 * Compose wrapper is used.
 *
 * Most hosts want [NativeEditorSession] via [createNativeEditorSession],
 * which owns an editor plus its document; this bridge only creates,
 * reads and frees standalone native documents.
 *
 * Platform implementation:
 * - Android/JVM: JNI shim (`src/main/cpp/sweeteditor_jni.cpp`) over
 *   `create_document_from_utf16` / `get_document_utf16` / `free_document`.
 *   Android loads `libsweeteditor_jni.so` from the AAR `jniLibs`; the JVM
 *   jar carries it under `jni/<classifier>/` and extracts it at load.
 * - iOS: cinterop (`src/nativeInterop/cinterop/sweeteditor.def`) against
 *   the same C header, statically linked.
 * - JS/Wasm: compiled core provided by the web lane; no Kotlin fallback.
 */
public interface NativeDocumentBridge {
    /** True when the compiled core is loaded/linked on this target. */
    public val available: Boolean

    /** Create a native document handle from text; 0 when unavailable. */
    public fun createDocument(text: String): Long

    /** Current text of a document created by [createDocument], or null. */
    public fun documentText(handle: Long): String?

    /** Free a document created by [createDocument]. */
    public fun freeDocument(handle: Long)
}

/** Bridge for targets whose compiled core is not linked yet. */
public object UnavailableNativeBridge : NativeDocumentBridge {
    override val available: Boolean = false
    override fun createDocument(text: String): Long = 0L
    override fun documentText(handle: Long): String? = null
    override fun freeDocument(handle: Long): Unit = Unit
}

/** Platform bridge: JNI on Android/JVM, cinterop on iOS. */
public expect fun nativeBridge(): NativeDocumentBridge
