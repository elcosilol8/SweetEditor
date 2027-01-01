// Own JNI shim over the MIT SweetEditor core C API (submodule
// external/SweetEditor, include/sweeteditor/c_api.h). Written from the
// public header/docs only; no other wrapper's code.
// NOT built in CI yet: compiling/linking the upstream core is gated on
// explicit owner approval (see docs/NATIVE_LINKING.md).
#include <jni.h>
#include "sweeteditor/c_api.h"

extern "C" {

JNIEXPORT jlong JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_createDocument(
    JNIEnv* env, jobject /*thiz*/, jstring text) {
    const char* utf8 = env->GetStringUTFChars(text, nullptr);
    if (utf8 == nullptr) return 0;
    intptr_t handle = create_document_from_utf8(utf8);
    env->ReleaseStringUTFChars(text, utf8);
    return static_cast<jlong>(handle);
}

JNIEXPORT jstring JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_documentText(
    JNIEnv* env, jobject /*thiz*/, jlong handle) {
    if (handle == 0) return nullptr;
    char* utf8 = get_document_utf8(static_cast<intptr_t>(handle));
    if (utf8 == nullptr) return nullptr;
    jstring result = env->NewStringUTF(utf8);
    return result;
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_freeDocument(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (handle != 0) free_document(static_cast<intptr_t>(handle));
}

}  // extern "C"
