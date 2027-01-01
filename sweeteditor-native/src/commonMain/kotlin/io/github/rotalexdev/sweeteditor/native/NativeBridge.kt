package io.github.rotalexdev.sweeteditor.native

/**
 * Bridge to the MIT native core (FinalScave/SweetEditor, git submodule
 * `external/SweetEditor`), implemented from its public C API headers/docs.
 * No code from any other Compose wrapper is used.
 *
 * Platform plan:
 * - Android/JVM: JNI shim (`src/main/cpp/sweeteditor_jni.cpp`) over
 *   `create_document_from_utf8` / `get_document_utf8` / `free_document`,
 *   built by CMake against the submodule. NOT built in CI yet: linking the
 *   upstream core needs explicit owner approval to compile upstream code.
 * - iOS: cinterop def (`src/nativeInterop/cinterop/sweeteditor.def`)
 *   against the same C header; same approval gate.
 * - JS/Wasm: no native core; pure-Kotlin engine is the declared fallback.
 */
public interface NativeDocumentBridge {
    public val available: Boolean
    /** Create a native document handle from UTF-8 text; 0 when unavailable. */
    public fun createDocument(text: String): Long
    public fun documentText(handle: Long): String?
    public fun freeDocument(handle: Long)
}

public object UnavailableNativeBridge : NativeDocumentBridge {
    override val available: Boolean = false
    override fun createDocument(text: String): Long = 0L
    override fun documentText(handle: Long): String? = null
    override fun freeDocument(handle: Long): Unit = Unit
}

/** Platform bridge: JNI on Android/JVM, cinterop on iOS, unavailable on JS/Wasm. */
public expect fun nativeBridge(): NativeDocumentBridge
