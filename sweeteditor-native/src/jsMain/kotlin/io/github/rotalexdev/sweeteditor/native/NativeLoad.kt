package io.github.rotalexdev.sweeteditor.native

// No native core library is linked on this target yet; the pure-Kotlin
// engine is the supported path here (see README "Targets and limits").
internal actual fun loadNativeLibrary(): NativeLoadResult =
    NativeLoadResult(false, "native core not linked on this target; pure-Kotlin engine in use")

public actual fun nativeBridge(): io.github.rotalexdev.sweeteditor.native.NativeDocumentBridge =
    io.github.rotalexdev.sweeteditor.native.UnavailableNativeBridge
