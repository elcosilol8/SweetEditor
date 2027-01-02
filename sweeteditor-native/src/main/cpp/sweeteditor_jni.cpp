// Own JNI shim over the MIT SweetEditor core C API (submodule
// external/SweetEditor, include/sweeteditor/c_api.h). Written from the
// public header/docs only; no other wrapper's code.
//
// One Session wrapper owns the editor handle, the document handle and a
// JNI global reference to the Kotlin NativeTextMeasurer, so the measurer
// (and its method IDs) stay alive exactly until freeSession.
//
// Measurer dispatch: text_measurer_t carries no user-data pointer, so the
// trampolines cannot know which session the core is measuring for. The
// core invokes the callbacks synchronously from inside its own calls, so
// every entry point below publishes its session in a thread_local slot
// (ActiveGuard) for the duration of the core call and the trampolines
// read that slot. This keeps multiple sessions with different measurers
// correct as long as each session is confined to one thread at a time,
// which the core's lack of a thread-safety guarantee already requires.
#include <jni.h>

#include <cstddef>
#include <cstdint>
#include <cstring>
#include <string>
#include <unordered_map>
#include <vector>

#include "sweeteditor/c_api.h"

namespace {

JavaVM* g_vm = nullptr;

struct Session {
    intptr_t editor = 0;
    intptr_t document = 0;
    jobject measurer = nullptr;  // JNI global ref, deleted in freeSession.
    jmethodID measure_text_width = nullptr;
    jmethodID measure_inlay_hint_width = nullptr;
    jmethodID measure_icon_width = nullptr;
    jmethodID font_metrics = nullptr;
    // Width cache: the core re-measures every line on scroll jumps
    // (100k-line document: ~1.2 s per jump through JNI string
    // conversion + callback, measured in LargeFilePerfTest). The
    // measurer is immutable for the session's life, so caching by
    // (text, style) is exact. Capped; cleared wholesale when full.
    std::unordered_map<std::u16string, float> width_cache;
};

thread_local Session* g_active_session = nullptr;

struct ActiveGuard {
    Session* previous;
    explicit ActiveGuard(Session* session) : previous(g_active_session) {
        g_active_session = session;
    }
    ~ActiveGuard() { g_active_session = previous; }
    ActiveGuard(const ActiveGuard&) = delete;
    ActiveGuard& operator=(const ActiveGuard&) = delete;
};

// JNIEnv for the current thread, attaching to the VM when the core calls
// back on a thread the JVM does not know yet. Detaches only if it
// attached, so the common same-thread path is a plain GetEnv.
struct EnvScope {
    JNIEnv* env = nullptr;
    bool attached = false;

    EnvScope() {
        if (g_vm == nullptr) return;
        if (g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) == JNI_OK) {
            return;
        }
        env = nullptr;
#ifdef __ANDROID__
        // Android's jni.h types this JNIEnv**; desktop JDK types it void**.
        if (g_vm->AttachCurrentThread(&env, nullptr) == JNI_OK) {
#else
        if (g_vm->AttachCurrentThread(reinterpret_cast<void**>(&env), nullptr) == JNI_OK) {
#endif
            attached = true;
        } else {
            env = nullptr;
        }
    }
    ~EnvScope() {
        if (attached && g_vm != nullptr) g_vm->DetachCurrentThread();
    }
    EnvScope(const EnvScope&) = delete;
    EnvScope& operator=(const EnvScope&) = delete;
};

// UTF-16 (null-terminated, as the core passes it) to a Java string.
// U16Char is char16_t, or wchar_t on Windows; both are 2-byte UTF-16
// code units, layout-identical to jchar.
jstring utf16ToJstring(JNIEnv* env, const U16Char* text) {
    if (text == nullptr) return env->NewStringUTF("");
    jsize length = 0;
    while (text[length] != 0) ++length;
    return env->NewString(reinterpret_cast<const jchar*>(text), length);
}

// Java string to a null-terminated UTF-16 buffer for
// create_document_from_utf16. Going through UTF-16 (not
// GetStringUTFChars) avoids modified UTF-8, which would corrupt
// supplementary characters.
std::vector<U16Char> jstringToUtf16(JNIEnv* env, jstring text) {
    std::vector<U16Char> out;
    if (text == nullptr) {
        out.push_back(0);
        return out;
    }
    const jsize length = env->GetStringLength(text);
    const jchar* chars = env->GetStringChars(text, nullptr);
    out.reserve(static_cast<size_t>(length) + 1);
    if (chars != nullptr) {
        for (jsize i = 0; i < length; ++i) {
            out.push_back(static_cast<U16Char>(chars[i]));
        }
        env->ReleaseStringChars(text, chars);
    }
    out.push_back(0);
    return out;
}

// Java string to standard UTF-8 for editor_insert_text (const char*).
// Encoded by hand from UTF-16 so surrogate pairs become one 4-byte
// sequence instead of modified UTF-8's two 3-byte sequences.
std::string jstringToUtf8(JNIEnv* env, jstring text) {
    std::string out;
    if (text == nullptr) return out;
    const jsize length = env->GetStringLength(text);
    const jchar* chars = env->GetStringChars(text, nullptr);
    if (chars == nullptr) return out;
    auto append = [&out](uint32_t cp) {
        if (cp < 0x80) {
            out.push_back(static_cast<char>(cp));
        } else if (cp < 0x800) {
            out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else if (cp < 0x10000) {
            out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        }
    };
    for (jsize i = 0; i < length; ++i) {
        uint32_t cp = chars[i];
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < length) {
            const uint32_t low = chars[i + 1];
            if (low >= 0xDC00 && low <= 0xDFFF) {
                cp = 0x10000 + ((cp - 0xD800) << 10) + (low - 0xDC00);
                ++i;
            }
        }
        append(cp);
    }
    env->ReleaseStringChars(text, chars);
    return out;
}


// Standard UTF-8 (as the core returns) to a Java string.
// NewStringUTF expects modified UTF-8 and would corrupt
// supplementary characters, so decode by hand into UTF-16.
jstring utf8ToJstring(JNIEnv* env, const char* text) {
    if (text == nullptr) return nullptr;
    std::vector<jchar> units;
    const auto* bytes = reinterpret_cast<const uint8_t*>(text);
    for (size_t i = 0; bytes[i] != 0;) {
        uint32_t cp = bytes[i];
        size_t length = 1;
        if (cp >= 0xF0) { cp &= 0x07; length = 4; }
        else if (cp >= 0xE0) { cp &= 0x0F; length = 3; }
        else if (cp >= 0xC0) { cp &= 0x1F; length = 2; }
        bool valid = true;
        for (size_t k = 1; k < length; ++k) {
            if ((bytes[i + k] & 0xC0) != 0x80) { valid = false; break; }
            cp = (cp << 6) | (bytes[i + k] & 0x3F);
        }
        if (!valid) {  // Resync on the next byte, replacement char out.
            units.push_back(0xFFFD);
            ++i;
            continue;
        }
        i += length;
        if (cp >= 0x10000) {
            cp -= 0x10000;
            units.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
            units.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
        } else {
            units.push_back(static_cast<jchar>(cp));
        }
    }
    return env->NewString(units.empty() ? nullptr : units.data(),
                          static_cast<jsize>(units.size()));
}

// Every mutating core call returns a heap EditorActionResult payload the
// caller owns; this session surface does not decode it, so it is freed
// exactly once here. Reading past out_size would be UB: the payload has
// no terminator.
void freePayload(const uint8_t* payload) {
    if (payload != nullptr) {
        free_binary_data(reinterpret_cast<intptr_t>(payload));
    }
}

Session* asSession(jlong handle) {
    return reinterpret_cast<Session*>(static_cast<intptr_t>(handle));
}

size_t nonNegative(jint value) {
    return value < 0 ? 0 : static_cast<size_t>(value);
}

// --- Measurer trampolines -------------------------------------------------
// A Kotlin exception must never unwind into the core or stay pending
// across later JNI calls, so each trampoline clears it and reports a
// zero measurement for that call.

float EDITOR_CALL trampolineMeasureTextWidth(const U16Char* text, int32_t font_style) {
    Session* session = g_active_session;
    if (session == nullptr || session->measurer == nullptr) return 0.0f;
    std::u16string key;
    if (text != nullptr) {
        key.assign(reinterpret_cast<const char16_t*>(text));
        key.push_back(static_cast<char16_t>(font_style + 1));
        const auto cached = session->width_cache.find(key);
        if (cached != session->width_cache.end()) return cached->second;
    }
    EnvScope scope;
    if (scope.env == nullptr) return 0.0f;
    JNIEnv* env = scope.env;
    jstring jtext = utf16ToJstring(env, text);
    if (jtext == nullptr) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        return 0.0f;
    }
    const jfloat width = env->CallFloatMethod(
        session->measurer, session->measure_text_width, jtext, static_cast<jint>(font_style));
    env->DeleteLocalRef(jtext);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return 0.0f;
    }
    const float result = static_cast<float>(width);
    if (!key.empty()) {
        if (session->width_cache.size() >= 262144) session->width_cache.clear();
        session->width_cache.emplace(std::move(key), result);
    }
    return result;
}

float EDITOR_CALL trampolineMeasureInlayHintWidth(const U16Char* text) {
    Session* session = g_active_session;
    if (session == nullptr || session->measurer == nullptr) return 0.0f;
    EnvScope scope;
    if (scope.env == nullptr) return 0.0f;
    JNIEnv* env = scope.env;
    jstring jtext = utf16ToJstring(env, text);
    if (jtext == nullptr) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        return 0.0f;
    }
    const jfloat width =
        env->CallFloatMethod(session->measurer, session->measure_inlay_hint_width, jtext);
    env->DeleteLocalRef(jtext);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return 0.0f;
    }
    return static_cast<float>(width);
}

float EDITOR_CALL trampolineMeasureIconWidth(int32_t icon_id) {
    Session* session = g_active_session;
    if (session == nullptr || session->measurer == nullptr) return 0.0f;
    EnvScope scope;
    if (scope.env == nullptr) return 0.0f;
    JNIEnv* env = scope.env;
    const jfloat width = env->CallFloatMethod(
        session->measurer, session->measure_icon_width, static_cast<jint>(icon_id));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return 0.0f;
    }
    return static_cast<float>(width);
}

void EDITOR_CALL trampolineGetFontMetrics(float* arr, size_t length) {
    if (arr == nullptr || length == 0) return;
    arr[0] = 0.0f;
    if (length > 1) arr[1] = 0.0f;
    Session* session = g_active_session;
    if (session == nullptr || session->measurer == nullptr) return;
    EnvScope scope;
    if (scope.env == nullptr) return;
    JNIEnv* env = scope.env;
    auto* metrics = static_cast<jfloatArray>(
        env->CallObjectMethod(session->measurer, session->font_metrics));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        if (metrics != nullptr) env->DeleteLocalRef(metrics);
        return;
    }
    if (metrics == nullptr) return;
    const jsize count = env->GetArrayLength(metrics);
    jfloat values[2] = {0.0f, 0.0f};
    const jsize to_copy = count < 2 ? count : 2;
    if (to_copy > 0) env->GetFloatArrayRegion(metrics, 0, to_copy, values);
    env->DeleteLocalRef(metrics);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return;
    }
    arr[0] = static_cast<float>(values[0]);  // ascent (normally negative)
    if (length > 1) arr[1] = static_cast<float>(values[1]);  // descent
}

std::vector<uint8_t> byteArrayToVector(JNIEnv* env, jbyteArray payload) {
    std::vector<uint8_t> out;
    if (payload == nullptr) return out;
    const jsize length = env->GetArrayLength(payload);
    if (length <= 0) return out;
    out.resize(static_cast<size_t>(length));
    // Region copy, not GetPrimitiveArrayCritical: the core call below
    // calls back into Java through the measurer, which must not happen
    // while a critical section may have GC disabled.
    env->GetByteArrayRegion(payload, 0, length, reinterpret_cast<jbyte*>(out.data()));
    return out;
}

}  // namespace

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* /*reserved*/) {
    g_vm = vm;
    return JNI_VERSION_1_6;
}

// --- Document bridge (kept working alongside sessions) --------------------

JNIEXPORT jlong JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_createDocument(
    JNIEnv* env, jobject /*thiz*/, jstring text) {
    const std::vector<U16Char> utf16 = jstringToUtf16(env, text);
    const intptr_t handle = create_document_from_utf16(utf16.data());
    return static_cast<jlong>(handle);
}

JNIEXPORT jstring JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_documentText(
    JNIEnv* env, jobject /*thiz*/, jlong handle) {
    if (handle == 0) return nullptr;
    U16Char* utf16 = get_document_utf16(static_cast<intptr_t>(handle));
    if (utf16 == nullptr) return nullptr;
    jstring result = utf16ToJstring(env, utf16);
    free_u16_string(reinterpret_cast<intptr_t>(utf16));
    return result;
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_freeDocument(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (handle != 0) free_document(static_cast<intptr_t>(handle));
}

// --- Editor session --------------------------------------------------------

JNIEXPORT jlong JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_createSession(
    JNIEnv* env, jobject /*thiz*/, jstring text, jobject measurer, jbyteArray options_payload) {
    if (g_vm == nullptr) env->GetJavaVM(&g_vm);
    if (measurer == nullptr) return 0;

    auto* session = new Session();
    session->measurer = env->NewGlobalRef(measurer);
    jclass measurer_class = env->GetObjectClass(measurer);
    if (session->measurer == nullptr || measurer_class == nullptr) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        if (measurer_class != nullptr) env->DeleteLocalRef(measurer_class);
        if (session->measurer != nullptr) env->DeleteGlobalRef(session->measurer);
        delete session;
        return 0;
    }
    // Interface methods are public in bytecode even on internal Kotlin
    // classes, so plain names resolve on the implementation class.
    session->measure_text_width =
        env->GetMethodID(measurer_class, "measureTextWidth", "(Ljava/lang/String;I)F");
    session->measure_inlay_hint_width =
        env->GetMethodID(measurer_class, "measureInlayHintWidth", "(Ljava/lang/String;)F");
    session->measure_icon_width =
        env->GetMethodID(measurer_class, "measureIconWidth", "(I)F");
    session->font_metrics = env->GetMethodID(measurer_class, "fontMetrics", "()[F");
    env->DeleteLocalRef(measurer_class);
    if (session->measure_text_width == nullptr ||
        session->measure_inlay_hint_width == nullptr ||
        session->measure_icon_width == nullptr || session->font_metrics == nullptr) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        env->DeleteGlobalRef(session->measurer);
        delete session;
        return 0;
    }

    const std::vector<U16Char> utf16 = jstringToUtf16(env, text);
    session->document = create_document_from_utf16(utf16.data());
    if (session->document == 0) {
        env->DeleteGlobalRef(session->measurer);
        delete session;
        return 0;
    }

    text_measurer_t core_measurer{};
    core_measurer.measure_text_width = &trampolineMeasureTextWidth;
    core_measurer.measure_inlay_hint_width = &trampolineMeasureInlayHintWidth;
    core_measurer.measure_icon_width = &trampolineMeasureIconWidth;
    core_measurer.get_font_metrics = &trampolineGetFontMetrics;

    // Create-time EditorOptions bytes encoded in Kotlin
    // (encodeEditorOptions), so touch/undo/chord fields are host-set.
    const std::vector<uint8_t> options = byteArrayToVector(env, options_payload);
    {
        // create_editor / editor_set_document may already measure.
        ActiveGuard guard(session);
        session->editor = create_editor(core_measurer, options.data(), options.size());
        if (session->editor != 0) {
            size_t out_size = 0;
            freePayload(editor_set_document(session->editor, session->document, &out_size));
        }
    }
    if (session->editor == 0) {
        free_document(session->document);
        env->DeleteGlobalRef(session->measurer);
        delete session;
        return 0;
    }
    return static_cast<jlong>(reinterpret_cast<intptr_t>(session));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_freeSession(
    JNIEnv* env, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr) return;
    {
        ActiveGuard guard(session);
        // Editor first: it shares the document, and the measurer global
        // ref must outlive any callback the core makes while freeing.
        if (session->editor != 0) free_editor(session->editor);
        if (session->document != 0) free_document(session->document);
    }
    if (session->measurer != nullptr) env->DeleteGlobalRef(session->measurer);
    delete session;
}

JNIEXPORT jstring JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionText(
    JNIEnv* env, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->document == 0) return nullptr;
    // The editor shares this document, so edits are visible here.
    U16Char* utf16 = get_document_utf16(session->document);
    if (utf16 == nullptr) return nullptr;
    jstring result = utf16ToJstring(env, utf16);
    free_u16_string(reinterpret_cast<intptr_t>(utf16));
    return result;
}

JNIEXPORT jintArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionCursor(
    JNIEnv* env, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    size_t line = 0;
    size_t column = 0;
    editor_get_cursor_position(session->editor, &line, &column);
    jintArray result = env->NewIntArray(2);
    if (result == nullptr) return nullptr;
    const jint values[2] = {static_cast<jint>(line), static_cast<jint>(column)};
    env->SetIntArrayRegion(result, 0, 2, values);
    return result;
}

JNIEXPORT jintArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSelection(
    JNIEnv* env, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    size_t start_line = 0;
    size_t start_column = 0;
    size_t end_line = 0;
    size_t end_column = 0;
    const int has_selection = editor_get_selection(
        session->editor, &start_line, &start_column, &end_line, &end_column);
    if (has_selection == 0) return nullptr;
    jintArray result = env->NewIntArray(4);
    if (result == nullptr) return nullptr;
    const jint values[4] = {
        static_cast<jint>(start_line), static_cast<jint>(start_column),
        static_cast<jint>(end_line), static_cast<jint>(end_column)};
    env->SetIntArrayRegion(result, 0, 4, values);
    return result;
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSetViewport(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint width, jint height) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_set_viewport(
        session->editor, width < 0 ? 0 : width, height < 0 ? 0 : height, &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSetReadOnly(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jboolean read_only) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_set_read_only(session->editor, read_only ? 1 : 0, &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionInsertText(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jstring text) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0 || text == nullptr) return;
    const std::string utf8 = jstringToUtf8(env, text);
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_insert_text(session->editor, utf8.c_str(), &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionBackspace(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_backspace(session->editor, &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionDeleteForward(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_delete_forward(session->editor, &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionUndo(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_undo(session->editor, &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionRedo(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_redo(session->editor, &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSelectAll(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_select_all(session->editor, &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSetCursor(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint line, jint column) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_set_cursor_position(
        session->editor, nonNegative(line), nonNegative(column), &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSetSelection(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint start_line, jint start_column,
    jint end_line, jint end_column) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_set_selection(
        session->editor, nonNegative(start_line), nonNegative(start_column),
        nonNegative(end_line), nonNegative(end_column), &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionMoveCursor(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint direction, jboolean extend) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    const int extend_selection = extend ? 1 : 0;
    switch (direction) {
        case 0:
            freePayload(editor_move_cursor_left(session->editor, extend_selection, &out_size));
            break;
        case 1:
            freePayload(editor_move_cursor_right(session->editor, extend_selection, &out_size));
            break;
        case 2:
            freePayload(editor_move_cursor_up(session->editor, extend_selection, &out_size));
            break;
        case 3:
            freePayload(editor_move_cursor_down(session->editor, extend_selection, &out_size));
            break;
        default:
            break;
    }
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSetBatchLineSpans(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jbyteArray payload) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    const std::vector<uint8_t> bytes = byteArrayToVector(env, payload);
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_set_batch_line_spans(
        session->editor, bytes.empty() ? nullptr : bytes.data(), bytes.size(), &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionRegisterTextStyle(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint id, jint color,
    jint background_color, jint font_style) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_register_text_style(
        session->editor, static_cast<uint32_t>(id), static_cast<int32_t>(color),
        static_cast<int32_t>(background_color), static_cast<int32_t>(font_style), &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSetFoldRegions(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jbyteArray payload) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    const std::vector<uint8_t> bytes = byteArrayToVector(env, payload);
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_set_fold_regions(
        session->editor, bytes.empty() ? nullptr : bytes.data(), bytes.size(), &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionToggleFold(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint line) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_toggle_fold(session->editor, nonNegative(line), &out_size));
}


// Decoration batch dispatch: kind ordinals mirror Kotlin
// DecorationBatchKind. A null payload clears the whole family; a
// non-null payload is the family's SetBatch* CoreProtocol bytes.
JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionDecorationBatch(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jint kind, jbyteArray payload) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    const std::vector<uint8_t> bytes = byteArrayToVector(env, payload);
    const uint8_t* data = bytes.empty() ? nullptr : bytes.data();
    ActiveGuard guard(session);
    size_t out_size = 0;
    if (payload == nullptr) {
        switch (kind) {
            case 0: freePayload(editor_clear_inlay_hints(session->editor, &out_size)); break;
            case 1: freePayload(editor_clear_phantom_texts(session->editor, &out_size)); break;
            case 2: freePayload(editor_clear_gutter_icons(session->editor, &out_size)); break;
            case 3: freePayload(editor_clear_codelens(session->editor, &out_size)); break;
            case 4: freePayload(editor_clear_links(session->editor, &out_size)); break;
            case 5: freePayload(editor_clear_diagnostics(session->editor, &out_size)); break;
            case 6: freePayload(editor_clear_highlights_layer(session->editor, 0, &out_size)); break;
            case 7: freePayload(editor_clear_highlights_layer(session->editor, 1, &out_size)); break;
            case 8: freePayload(editor_clear_highlights_layer(session->editor, 2, &out_size)); break;
            case 9: freePayload(editor_clear_diff(session->editor, &out_size)); break;
            case 10:
                // No clear-diff-spans-only entry point in the core;
                // documented no-op (see DecorationBatchKind.DIFF_SPANS).
                break;
            default: break;
        }
        return;
    }
    switch (kind) {
        case 0:
            freePayload(editor_set_batch_line_inlay_hints(session->editor, data, bytes.size(), &out_size));
            break;
        case 1:
            freePayload(editor_set_batch_line_phantom_texts(session->editor, data, bytes.size(), &out_size));
            break;
        case 2:
            freePayload(editor_set_batch_line_gutter_icons(session->editor, data, bytes.size(), &out_size));
            break;
        case 3:
            freePayload(editor_set_batch_line_codelens(session->editor, data, bytes.size(), &out_size));
            break;
        case 4:
            freePayload(editor_set_batch_line_links(session->editor, data, bytes.size(), &out_size));
            break;
        case 5:
            freePayload(editor_set_batch_line_diagnostics(session->editor, data, bytes.size(), &out_size));
            break;
        case 6:
        case 7:
        case 8:
            // Layer is inside the SetBatchLineSpansPayload header.
            freePayload(editor_set_batch_line_spans(session->editor, data, bytes.size(), &out_size));
            break;
        case 9:
            freePayload(editor_set_diff_changes(session->editor, data, bytes.size(), &out_size));
            break;
        case 10:
            // Layer is inside the SetBatchDiffLineSpansPayload header.
            freePayload(editor_set_batch_diff_line_spans(session->editor, data, bytes.size(), &out_size));
            break;
        default:
            break;
    }
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSetMaxGutterIcons(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint count) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_set_max_gutter_icons(
        session->editor, static_cast<uint32_t>(count < 0 ? 0 : count), &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionClearAllDecorations(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_clear_all_decorations(session->editor, &out_size));
    // The core's clear-all does not touch diff state; the session
    // contract clears every family, diff included.
    freePayload(editor_clear_diff(session->editor, &out_size));
}

// Integer option dispatch: kind ordinals mirror Kotlin EditorOptionKind.
JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSetEditorOption(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint kind, jint value) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    ActiveGuard guard(session);
    size_t out_size = 0;
    switch (kind) {
        case 0: freePayload(editor_set_wrap_mode(session->editor, value, &out_size)); break;
        case 1: freePayload(editor_set_tab_size(session->editor, value, &out_size)); break;
        case 2: freePayload(editor_set_fold_arrow_mode(session->editor, value, &out_size)); break;
        case 3: freePayload(editor_set_render_whitespace(session->editor, value, &out_size)); break;
        case 4: freePayload(editor_set_render_line_breaks(session->editor, value, &out_size)); break;
        case 5: freePayload(editor_set_gutter_sticky(session->editor, value, &out_size)); break;
        case 6: freePayload(editor_set_gutter_visible(session->editor, value, &out_size)); break;
        case 7: freePayload(editor_set_auto_indent_mode(session->editor, value, &out_size)); break;
        case 8: freePayload(editor_set_insert_spaces(session->editor, value, &out_size)); break;
        case 9:
            freePayload(editor_set_current_line_render_mode(session->editor, value, &out_size));
            break;
        case 10: freePayload(editor_set_show_split_line(session->editor, value, &out_size)); break;
        case 11:
            freePayload(editor_set_backspace_unindent(session->editor, value, &out_size));
            break;
        default: break;
    }
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSetScrollbarConfig(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jbyteArray payload) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    const std::vector<uint8_t> bytes = byteArrayToVector(env, payload);
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_set_scrollbar_config(
        session->editor, bytes.empty() ? nullptr : bytes.data(), bytes.size(), &out_size));
}

JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSetRenderColors(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jbyteArray payload) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    const std::vector<uint8_t> bytes = byteArrayToVector(env, payload);
    ActiveGuard guard(session);
    size_t out_size = 0;
    freePayload(editor_set_editor_render_colors(
        session->editor, bytes.empty() ? nullptr : bytes.data(), bytes.size(), &out_size));
}

// Search dispatch: kind ordinals mirror Kotlin SearchActionKind.
JNIEXPORT void JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSearchAction(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jint kind, jbyteArray payload) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return;
    const std::vector<uint8_t> bytes = byteArrayToVector(env, payload);
    const uint8_t* data = bytes.empty() ? nullptr : bytes.data();
    ActiveGuard guard(session);
    size_t out_size = 0;
    switch (kind) {
        case 0: freePayload(editor_search(session->editor, data, bytes.size(), &out_size)); break;
        case 1: freePayload(editor_find_next_search_match(session->editor, &out_size)); break;
        case 2: freePayload(editor_find_previous_search_match(session->editor, &out_size)); break;
        case 3:
            freePayload(editor_replace_current_search_match(session->editor, data, bytes.size(), &out_size));
            break;
        case 4:
            freePayload(editor_replace_all_search_matches(session->editor, data, bytes.size(), &out_size));
            break;
        case 5: freePayload(editor_clear_search(session->editor, &out_size)); break;
        default: break;
    }
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionSearchState(
    JNIEnv* env, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    size_t out_size = 0;
    const uint8_t* payload = nullptr;
    {
        ActiveGuard guard(session);
        payload = editor_get_search_state(session->editor, &out_size);
    }
    if (payload == nullptr) return nullptr;
    jbyteArray result = env->NewByteArray(static_cast<jsize>(out_size));
    if (result != nullptr && out_size > 0) {
        env->SetByteArrayRegion(
            result, 0, static_cast<jsize>(out_size),
            reinterpret_cast<const jbyte*>(payload));
    }
    free_binary_data(reinterpret_cast<intptr_t>(payload));
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionRenderModel(
    JNIEnv* env, jobject /*thiz*/, jlong handle) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    size_t out_size = 0;
    const uint8_t* payload = nullptr;
    {
        ActiveGuard guard(session);
        payload = editor_build_render_model(session->editor, &out_size);
    }
    if (payload == nullptr) return nullptr;
    // Copy exactly out_size bytes (no terminator exists), then free the
    // core buffer once; Kotlin decodes via decodeCoreRenderModel.
    jbyteArray result = env->NewByteArray(static_cast<jsize>(out_size));
    if (result != nullptr && out_size > 0) {
        env->SetByteArrayRegion(
            result, 0, static_cast<jsize>(out_size),
            reinterpret_cast<const jbyte*>(payload));
    }
    free_binary_data(reinterpret_cast<intptr_t>(payload));
    return result;
}

// --- Dispatch primitives ----------------------------------------------------
// Kind ordinals mirror the Kotlin enums in NativeEditorSession.kt
// (EditorCommandKind / EditorFloatCommandKind /
// EditorPayloadCommandKind / EditorTextCommandKind / EditorQueryKind);
// append-only on both sides. Every command returns the core
// EditorActionResult payload copied into a Java byte array (the core
// buffer is freed exactly once); a null core payload, an unknown
// kind, or a dead session returns null / 0 instead of crashing.

jbyteArray payloadToJbyteArray(JNIEnv* env, const uint8_t* payload, size_t out_size) {
    if (payload == nullptr) return nullptr;
    jbyteArray result = env->NewByteArray(static_cast<jsize>(out_size));
    if (result != nullptr && out_size > 0) {
        env->SetByteArrayRegion(
            result, 0, static_cast<jsize>(out_size),
            reinterpret_cast<const jbyte*>(payload));
    }
    free_binary_data(reinterpret_cast<intptr_t>(payload));
    return result;
}

// Decodes encodeCodePointPairsPayload bytes (LE u32 count, count u32
// opens, count u32 closes) into the parallel UTF-32 arrays the core
// pair setters take. Null/empty payload means an empty pair list;
// malformed bytes return false so the caller no-ops.
bool decodeCodePointPairs(
    JNIEnv* env, jbyteArray payload,
    std::vector<uint32_t>* opens, std::vector<uint32_t>* closes) {
    opens->clear();
    closes->clear();
    if (payload == nullptr) return true;
    const std::vector<uint8_t> bytes = byteArrayToVector(env, payload);
    if (bytes.empty()) return true;
    if (bytes.size() < 4) return false;
    auto u32 = [&bytes](size_t offset) {
        return static_cast<uint32_t>(bytes[offset]) |
               (static_cast<uint32_t>(bytes[offset + 1]) << 8) |
               (static_cast<uint32_t>(bytes[offset + 2]) << 16) |
               (static_cast<uint32_t>(bytes[offset + 3]) << 24);
    };
    const uint32_t count = u32(0);
    if (bytes.size() < 4 + 8 * static_cast<size_t>(count)) return false;
    opens->reserve(count);
    closes->reserve(count);
    for (uint32_t i = 0; i < count; ++i) opens->push_back(u32(4 + 4 * i));
    for (uint32_t i = 0; i < count; ++i) {
        closes->push_back(u32(4 + 4 * static_cast<size_t>(count) + 4 * i));
    }
    return true;
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionEditorCommand(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jint kind,
    jint a, jint b, jint c, jint d) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    ActiveGuard guard(session);
    size_t out_size = 0;
    const intptr_t editor = session->editor;
    const uint8_t* payload = nullptr;
    switch (kind) {
        case 0:  // SCROLL_TO_LINE
            payload = editor_scroll_to_line(
                editor, nonNegative(a), static_cast<uint8_t>(b), &out_size);
            break;
        case 1:  // GOTO_POSITION
            payload = editor_goto_position(
                editor, nonNegative(a), nonNegative(b), &out_size);
            break;
        case 2: payload = editor_ensure_cursor_visible(editor, &out_size); break;
        case 3: payload = editor_tick_animations(editor, &out_size); break;
        case 4:  // UPDATE_POINTER_MODIFIERS
            payload = editor_update_pointer_modifiers(
                editor, static_cast<uint8_t>(a), &out_size);
            break;
        case 5: payload = editor_fold_at(editor, nonNegative(a), &out_size); break;
        case 6: payload = editor_unfold_at(editor, nonNegative(a), &out_size); break;
        case 7: payload = editor_fold_all(editor, &out_size); break;
        case 8: payload = editor_unfold_all(editor, &out_size); break;
        case 9: payload = editor_move_line_up(editor, &out_size); break;
        case 10: payload = editor_move_line_down(editor, &out_size); break;
        case 11: payload = editor_copy_line_up(editor, &out_size); break;
        case 12: payload = editor_copy_line_down(editor, &out_size); break;
        case 13: payload = editor_delete_line(editor, &out_size); break;
        case 14: payload = editor_insert_line_above(editor, &out_size); break;
        case 15: payload = editor_insert_line_below(editor, &out_size); break;
        case 16:  // MOVE_CURSOR_TO_LINE_START
            payload = editor_move_cursor_to_line_start(editor, a, &out_size);
            break;
        case 17:  // MOVE_CURSOR_TO_LINE_END
            payload = editor_move_cursor_to_line_end(editor, a, &out_size);
            break;
        case 18: payload = editor_clear_highlights(editor, &out_size); break;
        case 19: payload = editor_clear_document_highlights(editor, &out_size); break;
        case 20: payload = editor_clear_guides(editor, &out_size); break;
        case 21: payload = editor_clear_matched_brackets(editor, &out_size); break;
        case 22:  // CLEAR_LINE_SPANS
            payload = editor_clear_line_spans(
                editor, nonNegative(a), static_cast<uint8_t>(b), &out_size);
            break;
        case 23: payload = editor_on_font_metrics_changed(editor, &out_size); break;
        case 24: payload = editor_linked_editing_next(editor, &out_size); break;
        case 25: payload = editor_linked_editing_prev(editor, &out_size); break;
        case 26: payload = editor_cancel_linked_editing(editor, &out_size); break;
        case 27:  // DELETE_TEXT
            payload = editor_delete_text(
                editor, nonNegative(a), nonNegative(b),
                nonNegative(c), nonNegative(d), &out_size);
            break;
        case 28:  // SET_MATCHED_BRACKETS
            payload = editor_set_matched_brackets(
                editor, nonNegative(a), nonNegative(b),
                nonNegative(c), nonNegative(d), &out_size);
            break;
        case 29:  // CLEAR_HIGHLIGHTS_LAYER
            payload = editor_clear_highlights_layer(
                editor, static_cast<uint8_t>(a), &out_size);
            break;
        default: return nullptr;
    }
    return payloadToJbyteArray(env, payload, out_size);
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionEditorFloatCommand(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jint kind, jfloat x, jfloat y) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    ActiveGuard guard(session);
    size_t out_size = 0;
    const intptr_t editor = session->editor;
    const uint8_t* payload = nullptr;
    switch (kind) {
        case 0: payload = editor_set_scroll(editor, x, y, &out_size); break;
        case 1: payload = editor_set_scale(editor, x, &out_size); break;
        case 2: payload = editor_set_line_spacing(editor, x, y, &out_size); break;
        case 3:
            payload = editor_set_content_start_padding(editor, x, &out_size);
            break;
        default: return nullptr;
    }
    return payloadToJbyteArray(env, payload, out_size);
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionEditorPayloadCommand(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jint kind, jbyteArray payload_arg) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    const intptr_t editor = session->editor;
    size_t out_size = 0;
    const uint8_t* payload = nullptr;
    if (kind == 22 || kind == 23) {  // SET_BRACKET_PAIRS / SET_AUTO_CLOSING_PAIRS
        std::vector<uint32_t> opens;
        std::vector<uint32_t> closes;
        if (!decodeCodePointPairs(env, payload_arg, &opens, &closes)) return nullptr;
        ActiveGuard guard(session);
        payload = kind == 22
            ? editor_set_bracket_pairs(
                  editor, opens.empty() ? nullptr : opens.data(),
                  closes.empty() ? nullptr : closes.data(), opens.size(), &out_size)
            : editor_set_auto_closing_pairs(
                  editor, opens.empty() ? nullptr : opens.data(),
                  closes.empty() ? nullptr : closes.data(), opens.size(), &out_size);
        return payloadToJbyteArray(env, payload, out_size);
    }
    const std::vector<uint8_t> bytes = byteArrayToVector(env, payload_arg);
    const uint8_t* data = bytes.empty() ? nullptr : bytes.data();
    const size_t size = bytes.size();
    ActiveGuard guard(session);
    switch (kind) {
        case 0: payload = editor_handle_gesture_event(editor, data, size, &out_size); break;
        case 1: payload = editor_set_keymap(editor, data, size, &out_size); break;
        case 2: payload = editor_apply_text_edits(editor, data, size, &out_size); break;
        case 3: payload = editor_start_linked_editing(editor, data, size, &out_size); break;
        case 4: payload = editor_ime_apply_commands(editor, data, size, &out_size); break;
        case 5:
            payload = editor_ime_apply_text_updates(editor, data, size, &out_size);
            break;
        case 6: payload = editor_set_handle_config(editor, data, size, &out_size); break;
        case 7:
            payload = editor_set_editor_range_effect_styles(editor, data, size, &out_size);
            break;
        case 8: payload = editor_set_indent_guides(editor, data, size, &out_size); break;
        case 9: payload = editor_set_bracket_guides(editor, data, size, &out_size); break;
        case 10: payload = editor_set_flow_guides(editor, data, size, &out_size); break;
        case 11:
            payload = editor_set_separator_guides(editor, data, size, &out_size);
            break;
        case 12:
            payload = editor_set_batch_line_document_highlights(
                editor, data, size, &out_size);
            break;
        case 13:
            payload = editor_set_line_document_highlights(editor, data, size, &out_size);
            break;
        case 14: payload = editor_set_line_spans(editor, data, size, &out_size); break;
        case 15:
            payload = editor_set_line_inlay_hints(editor, data, size, &out_size);
            break;
        case 16:
            payload = editor_set_line_phantom_texts(editor, data, size, &out_size);
            break;
        case 17:
            payload = editor_set_line_gutter_icons(editor, data, size, &out_size);
            break;
        case 18: payload = editor_set_line_codelens(editor, data, size, &out_size); break;
        case 19: payload = editor_set_line_links(editor, data, size, &out_size); break;
        case 20:
            payload = editor_set_line_diagnostics(editor, data, size, &out_size);
            break;
        case 21:
            payload = editor_register_batch_text_styles(editor, data, size, &out_size);
            break;
        default: return nullptr;
    }
    return payloadToJbyteArray(env, payload, out_size);
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionEditorTextCommand(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jint kind, jstring text,
    jint a, jint b, jint c, jint d) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    // Only HANDLE_KEY_EVENT accepts null text (special keys); the
    // other kinds treat null as empty text.
    const bool has_text = text != nullptr;
    const std::string utf8 = has_text ? jstringToUtf8(env, text) : std::string();
    ActiveGuard guard(session);
    size_t out_size = 0;
    const intptr_t editor = session->editor;
    const uint8_t* payload = nullptr;
    switch (kind) {
        case 0:  // REPLACE_TEXT
            payload = editor_replace_text(
                editor, nonNegative(a), nonNegative(b),
                nonNegative(c), nonNegative(d), utf8.c_str(), &out_size);
            break;
        case 1:  // INSERT_SNIPPET
            payload = editor_insert_snippet(editor, utf8.c_str(), &out_size);
            break;
        case 2:  // COMPUTE_DIFF
            payload = editor_compute_diff(editor, utf8.c_str(), &out_size);
            break;
        case 3:  // HANDLE_KEY_EVENT
            payload = editor_handle_key_event(
                editor, static_cast<uint16_t>(a),
                has_text ? utf8.c_str() : nullptr,
                static_cast<uint8_t>(b), &out_size);
            break;
        default: return nullptr;
    }
    return payloadToJbyteArray(env, payload, out_size);
}

JNIEXPORT jint JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionEditorQueryInt(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle, jint kind, jint a, jint /*b*/) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return 0;
    ActiveGuard guard(session);
    const intptr_t editor = session->editor;
    switch (kind) {
        case 0: return editor_can_undo(editor);
        case 1: return editor_can_redo(editor);
        case 2: return editor_is_read_only(editor);
        case 3: return editor_get_auto_indent_mode(editor);
        case 4: return editor_is_line_visible(editor, nonNegative(a));
        case 5: return editor_is_in_linked_editing(editor);
        case 6:
            return session->document == 0
                ? 0
                : static_cast<jint>(get_document_line_count(session->document));
        default: return 0;
    }
}

JNIEXPORT jstring JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionEditorQueryText(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jint kind, jint a, jint b) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    ActiveGuard guard(session);
    const intptr_t editor = session->editor;
    // Ownership differs per entry point (c_api.h): selected text and
    // word-at-cursor are borrowed core buffers (no free documented),
    // link target and document line are caller-owned (free_u8_string).
    const char* borrowed = nullptr;
    const char* owned = nullptr;
    switch (kind) {
        case 7: borrowed = editor_get_selected_text(editor); break;
        case 8: borrowed = editor_get_word_at_cursor(editor); break;
        case 9:
            owned = editor_get_link_target_at(editor, nonNegative(a), nonNegative(b));
            break;
        case 10:
            if (session->document != 0) {
                owned = get_document_line_utf8(session->document, nonNegative(a));
            }
            break;
        default: return nullptr;
    }
    const char* text = borrowed != nullptr ? borrowed : owned;
    jstring result = utf8ToJstring(env, text);
    if (owned != nullptr) free_u8_string(reinterpret_cast<intptr_t>(owned));
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionEditorQueryPayload(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jint kind,
    jlong a, jlong b, jlong c, jlong d) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    ActiveGuard guard(session);
    size_t out_size = 0;
    const intptr_t editor = session->editor;
    const uint8_t* payload = nullptr;
    switch (kind) {
        case 11: payload = editor_get_layout_metrics(editor, &out_size); break;
        case 12: payload = editor_get_scroll_metrics(editor, &out_size); break;
        case 13:  // IME_BEGIN_SESSION, a=mutation model
            payload = editor_ime_begin_session(
                editor, static_cast<int>(a), &out_size);
            break;
        case 14:  // IME_END_SESSION, a=session id
            payload = editor_ime_end_session(
                editor, static_cast<uint64_t>(a), &out_size);
            break;
        case 15:  // IME_STATE, a=session id
            payload = editor_ime_get_state(
                editor, static_cast<uint64_t>(a), &out_size);
            break;
        case 16:  // IME_CONTEXT, a=session id, b=source, c/d=UTF-16 slice
            payload = editor_ime_get_context(
                editor, static_cast<uint64_t>(a), static_cast<int>(b),
                static_cast<int64_t>(c), static_cast<int64_t>(d), &out_size);
            break;
        default: return nullptr;
    }
    return payloadToJbyteArray(env, payload, out_size);
}

JNIEXPORT jfloatArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionEditorQueryFloats(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jint kind, jint a, jint b) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    ActiveGuard guard(session);
    float x = 0.0f;
    float y = 0.0f;
    float height = 0.0f;
    switch (kind) {
        case 19:  // CURSOR_RECT
            editor_get_cursor_rect(session->editor, &x, &y, &height);
            break;
        case 20:  // POSITION_RECT
            editor_get_position_rect(
                session->editor, nonNegative(a), nonNegative(b), &x, &y, &height);
            break;
        default: return nullptr;
    }
    jfloatArray result = env->NewFloatArray(3);
    if (result == nullptr) return nullptr;
    const jfloat values[3] = {x, y, height};
    env->SetFloatArrayRegion(result, 0, 3, values);
    return result;
}

JNIEXPORT jintArray JNICALL
Java_io_github_rotalexdev_sweeteditor_native_NativeJni_sessionEditorQueryInts(
    JNIEnv* env, jobject /*thiz*/, jlong handle, jint kind, jint /*a*/, jint /*b*/) {
    Session* session = asSession(handle);
    if (session == nullptr || session->editor == 0) return nullptr;
    ActiveGuard guard(session);
    if (kind == 17) {  // VISIBLE_LINE_RANGE
        int32_t start_line = 0;
        int32_t end_line = -1;
        editor_get_visible_line_range(session->editor, &start_line, &end_line);
        jintArray result = env->NewIntArray(2);
        if (result == nullptr) return nullptr;
        const jint values[2] = {start_line, end_line};
        env->SetIntArrayRegion(result, 0, 2, values);
        return result;
    }
    if (kind == 18) {  // WORD_RANGE_AT_CURSOR
        size_t start_line = 0;
        size_t start_column = 0;
        size_t end_line = 0;
        size_t end_column = 0;
        editor_get_word_range_at_cursor(
            session->editor, &start_line, &start_column, &end_line, &end_column);
        jintArray result = env->NewIntArray(4);
        if (result == nullptr) return nullptr;
        const jint values[4] = {
            static_cast<jint>(start_line), static_cast<jint>(start_column),
            static_cast<jint>(end_line), static_cast<jint>(end_column)};
        env->SetIntArrayRegion(result, 0, 4, values);
        return result;
    }
    return nullptr;
}

}  // extern "C"
