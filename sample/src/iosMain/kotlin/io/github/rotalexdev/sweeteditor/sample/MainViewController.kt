package io.github.rotalexdev.sweeteditor.sample

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/**
 * iOS entry point for the sample.
 *
 * A host iOS app embeds the editor by presenting this view controller
 * (for example from SwiftUI through a `UIViewControllerRepresentable`).
 * There is no standalone Xcode app in this repo: the sample proves the
 * shared [SampleApp] composable compiles and links for iosArm64 and
 * iosSimulatorArm64 in CI, with the compiled core linked through
 * cinterop. Explicit visibility and return type are required by the
 * module's `explicitApi()` mode.
 */
public fun MainViewController(): UIViewController = ComposeUIViewController { SampleApp() }
