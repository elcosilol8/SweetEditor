package io.github.rotalexdev.sweeteditor.sample

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport

/**
 * Web (JS + Wasm) entry point for the sample, shared through the
 * `webMain` source set.
 *
 * The editor view preloads the compiled core (Emscripten module) before
 * creating its session and shows its error state if that fails, so the
 * entry point only mounts [SampleApp] into the page body. Build the
 * browser distribution with `./gradlew :sample:jsBrowserDistribution`
 * or `./gradlew :sample:wasmJsBrowserDistribution` and serve the output
 * directory over HTTP (the core `.wasm` cannot load from `file://`).
 */
@OptIn(ExperimentalComposeUiApi::class)
public fun main(): Unit {
    ComposeViewport {
        SampleApp()
    }
}
