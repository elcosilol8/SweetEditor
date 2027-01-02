# Name-based JNI: sweeteditor_jni.cpp exports
# Java_io_github_rotalexdev_sweeteditor_native_NativeJni_* symbols and
# resolves measurer callbacks with GetMethodID by name. Renaming any
# of these breaks the editor at runtime in minified consumer apps.
-keep class io.github.rotalexdev.sweeteditor.native.NativeJni { *; }
-keep interface io.github.rotalexdev.sweeteditor.native.NativeTextMeasurer { *; }
-keep class * implements io.github.rotalexdev.sweeteditor.native.NativeTextMeasurer {
    float measureTextWidth(java.lang.String, int);
    float measureInlayHintWidth(java.lang.String);
    float measureIconWidth(int);
    float[] fontMetrics();
}
