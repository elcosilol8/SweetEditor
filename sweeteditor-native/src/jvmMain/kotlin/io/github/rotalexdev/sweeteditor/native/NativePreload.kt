package io.github.rotalexdev.sweeteditor.native

/**
 * No-op on this target: the compiled core is loaded/linked synchronously
 * inside [createNativeEditorSession], so there is nothing to preload.
 * The asynchronous preload only exists for the JS/Wasm Emscripten module.
 */
public actual suspend fun preloadSweetEditorCore(): Boolean = true
