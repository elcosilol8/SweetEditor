package io.github.rotalexdev.sweeteditor.native

/**
 * JNI declarations for the shim in src/main/cpp/sweeteditor_jni.cpp.
 * The shared library is not built/linked yet (see NativeBridge docs);
 * calls are only made after a successful load, never unguarded.
 */
internal object NativeJni {
    external fun createDocument(text: String): Long
    external fun documentText(handle: Long): String?
    external fun freeDocument(handle: Long)
}

internal class JniNativeBridge : NativeDocumentBridge {
    override val available: Boolean get() = loadNativeLibrary().available
    override fun createDocument(text: String): Long =
        if (available) NativeJni.createDocument(text) else 0L
    override fun documentText(handle: Long): String? =
        if (available && handle != 0L) NativeJni.documentText(handle) else null
    override fun freeDocument(handle: Long) {
        if (available && handle != 0L) NativeJni.freeDocument(handle)
    }
}

public actual fun nativeBridge(): NativeDocumentBridge = JniNativeBridge()
