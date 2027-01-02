# The native core calls back into ComposeNativeMeasurer by name
# (GetMethodID in sweeteditor_jni.cpp); keep the class and its
# measurer methods unrenamed in minified consumer apps.
-keep class io.github.rotalexdev.sweeteditor.compose.ComposeNativeMeasurer { *; }
