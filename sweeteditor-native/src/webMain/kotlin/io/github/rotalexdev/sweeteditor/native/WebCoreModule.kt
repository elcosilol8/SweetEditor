package io.github.rotalexdev.sweeteditor.native

/**
 * Minimal synchronous surface over one instantiated Emscripten module of
 * the MIT core (`sweeteditor_c_abi.js` + `.wasm` from the submodule's
 * `prebuilt/wasm`, copied into js/wasmJs resources by the build).
 *
 * Why this seam: the session logic in webMain is identical for Kotlin/JS
 * and Kotlin/Wasm, but their JS interop is not (`dynamic` vs `JsAny` +
 * `@JsFun`). Each target provides one thin actual loader/wrapper behind
 * this interface; everything above it is shared, plain Kotlin.
 *
 * Pointers and handles are wasm32 `Int`s. Byte payloads move through
 * `getValue`/`setValue` one byte at a time because the shipped module
 * does not export `HEAPU8` (verified against the prebuilt artifact:
 * exported runtime methods are ccall/cwrap/addFunction/removeFunction/
 * getValue/setValue/UTF8ToString/stringToUTF8/lengthBytesUTF8/FS).
 * Payloads here are small (render model, spans, folds), so the loop is
 * not a bottleneck worth a second code path.
 */
internal interface SweetEditorCoreModule {
    /** `ccall(name, 'number', ...)`; every C argument is a number or a UTF-8 string. */
    fun callInt(name: String, vararg args: CoreArg): Int

    /** `ccall(name, null, ...)` for void C functions. */
    fun callVoid(name: String, vararg args: CoreArg)

    fun malloc(size: Int): Int
    fun free(ptr: Int)
    fun getI32(ptr: Int): Int
    fun setI32(ptr: Int, value: Int)
    fun getI16(ptr: Int): Int
    fun getI8(ptr: Int): Int
    fun setI8(ptr: Int, value: Int)
    fun setF32(ptr: Int, value: Float)
    fun getF32(ptr: Int): Float
    fun utf8ToString(ptr: Int): String

    /**
     * Registers the four `text_measurer_t` callbacks with `addFunction`
     * (signatures `fii`/`fi`/`fi`/`vii`, per the core's web API doc) and
     * returns their wasm table indexes in struct order. The indexes stay
     * valid until [removeFunctions], which must run after `free_editor`.
     */
    fun registerMeasurer(measurer: NativeTextMeasurer): IntArray

    fun removeFunctions(indexes: IntArray)
}

/** One C argument for [SweetEditorCoreModule.callInt]/`callVoid`. */
internal sealed interface CoreArg {
    class Num(val value: Int) : CoreArg

    /** Float C argument; `ccall` passes it as a JS number. */
    class Flt(val value: Float) : CoreArg
    class Str(val value: String) : CoreArg
}

/**
 * Loads and instantiates the Emscripten core module on this target.
 *
 * Implementations dynamic-import `sweeteditor_c_abi.js` (the `.wasm`
 * beside it is located by the module itself, relative to its own URL),
 * await the async `SweetEditorCAbi` factory, and wrap the instance.
 * Throws [IllegalStateException] listing every specifier tried when the
 * module cannot be loaded; there is no Kotlin fallback.
 */
internal expect suspend fun loadSweetEditorCoreModule(): SweetEditorCoreModule

/**
 * Relative locations of `sweeteditor_c_abi.js` the Node loaders probe
 * from the working directory and the importing file's directory, walking
 * up ancestors. Covers: resource copied next to the bundle/test output,
 * Gradle `processedResources` for both web targets (from the module dir
 * or the repo root), the generated copy-task output, and the submodule
 * prebuilt itself. Browser hosts serve the resource next to the bundle
 * and hit the plain `./sweeteditor_c_abi.js` specifier instead.
 * `SWEETEDITOR_C_ABI_JS` (absolute path or URL) overrides the search.
 */
internal val CORE_JS_RELATIVE_CANDIDATES: List<String> = listOf(
    "sweeteditor_c_abi.js",
    "build/processedResources/js/main/sweeteditor_c_abi.js",
    "build/processedResources/wasmJs/main/sweeteditor_c_abi.js",
    "sweeteditor-native/build/processedResources/js/main/sweeteditor_c_abi.js",
    "sweeteditor-native/build/processedResources/wasmJs/main/sweeteditor_c_abi.js",
    "build/generated/sweeteditor-core-web-resources/sweeteditor_c_abi.js",
    "sweeteditor-native/build/generated/sweeteditor-core-web-resources/sweeteditor_c_abi.js",
    "external/SweetEditor/prebuilt/wasm/sweeteditor_c_abi.js",
)

/**
 * Calls a C function returning a CoreProtocol payload
 * (`const uint8_t*` + `size_t* out_size`), copies the bytes out, and
 * frees the payload with `free_binary_data`. Returns null when the core
 * returns a null pointer.
 */
internal fun SweetEditorCoreModule.callPayload(name: String, vararg args: CoreArg): ByteArray? {
    val outSize = malloc(4)
    check(outSize != 0) { "SweetEditor core _malloc failed for out_size of $name" }
    try {
        setI32(outSize, 0)
        val ptr = callInt(name, *args, CoreArg.Num(outSize))
        val size = getI32(outSize)
        if (ptr == 0) return null
        try {
            if (size <= 0) return ByteArray(0)
            return ByteArray(size) { getI8(ptr + it).toByte() }
        } finally {
            callVoid("free_binary_data", CoreArg.Num(ptr))
        }
    } finally {
        free(outSize)
    }
}

/** Calls a payload-returning C function taking `(editor, data, size, out_size)`. */
internal fun SweetEditorCoreModule.callPayloadBytes(
    name: String,
    editor: Int,
    payload: ByteArray,
): ByteArray? {
    val ptr = writeBytes(payload)
    try {
        return callPayload(name, CoreArg.Num(editor), CoreArg.Num(ptr), CoreArg.Num(payload.size))
    } finally {
        free(ptr)
    }
}

/** Copies [bytes] into core memory; caller frees the returned pointer. */
internal fun SweetEditorCoreModule.writeBytes(bytes: ByteArray): Int {
    val ptr = malloc(maxOf(bytes.size, 1))
    check(ptr != 0) { "SweetEditor core _malloc failed for ${bytes.size} byte(s)" }
    for (i in bytes.indices) setI8(ptr + i, bytes[i].toInt())
    return ptr
}

/** Reads a null-terminated UTF-16 string (measurer callback argument). */
internal fun SweetEditorCoreModule.readUtf16Z(ptr: Int): String {
    if (ptr == 0) return ""
    val out = StringBuilder()
    var offset = 0
    while (true) {
        val codeUnit = getI16(ptr + offset) and 0xFFFF
        if (codeUnit == 0) return out.toString()
        out.append(codeUnit.toChar())
        offset += 2
    }
}
