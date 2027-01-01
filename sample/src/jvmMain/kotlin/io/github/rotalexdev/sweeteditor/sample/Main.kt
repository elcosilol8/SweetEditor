package io.github.rotalexdev.sweeteditor.sample

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/**
 * Desktop (JVM) entry point for the sample.
 *
 * Run it with `./gradlew :sample:run`. The `run` task and the main
 * class wiring come from the Compose Desktop application DSL in
 * `sample/build.gradle.kts` (`compose.desktop.application.mainClass`
 * points at this file's `MainKt`).
 *
 * Explicit visibility and return type are required by the module's
 * `explicitApi()` mode.
 */
public fun main(): Unit = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "SweetEditor sample",
        state = rememberWindowState(width = 1100.dp, height = 750.dp),
    ) {
        SampleApp()
    }
}
