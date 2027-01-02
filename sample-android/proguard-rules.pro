# SweetEditor JNI is name-based (Java_io_github_rotalexdev_... symbols
# in sweeteditor_jni.cpp, measurer callbacks resolved with GetMethodID
# by name), so R8 must not rename these. The libraries also ship the
# same rules as consumer rules; keeping them here too makes the sample
# correct even against an older AAR without consumer rules.
-keep class io.github.rotalexdev.sweeteditor.native.NativeJni { *; }
-keep class io.github.rotalexdev.sweeteditor.compose.ComposeNativeMeasurer { *; }
-keep interface io.github.rotalexdev.sweeteditor.native.NativeTextMeasurer { *; }
-keep class * implements io.github.rotalexdev.sweeteditor.native.NativeTextMeasurer {
    float measureTextWidth(java.lang.String, int);
    float measureInlayHintWidth(java.lang.String);
    float measureIconWidth(int);
    float[] fontMetrics();
}
