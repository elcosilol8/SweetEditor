package io.github.rotalexdev.sweeteditor.native

/**
 * iOS has no dynamic library to load: the MIT core is statically linked
 * through the cinterop in `src/nativeInterop/cinterop/sweeteditor.def`,
 * so availability is a link-time fact, not a runtime probe. If the
 * cinterop/static library are not wired into the build, this target does
 * not compile/link at all instead of silently degrading (there is no
 * Kotlin fallback engine).
 */
internal actual fun loadNativeLibrary(): NativeLoadResult =
    NativeLoadResult(true, "statically linked via cinterop")
