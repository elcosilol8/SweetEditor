@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.rotalexdev.sweeteditor.native

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.js.Promise

/**
 * Kotlin/Wasm loader for the compiled core module. Dynamic-imports
 * `sweeteditor_c_abi.js`, awaits the async `SweetEditorCAbi` factory,
 * and wraps the instance. The `.wasm` beside the `.js` is located by
 * the Emscripten module itself, relative to its own URL, in both Node
 * and the browser. Interop goes through small `@JsFun` trampolines
 * because Kotlin/Wasm has no `dynamic` type.
 */
internal actual suspend fun loadSweetEditorCoreModule(): SweetEditorCoreModule {
    val specifiers = resolveCoreSpecifiers(
        CORE_JS_RELATIVE_CANDIDATES.joinToString("\n"),
    ).awaitJs().toString().split('\n').filter { it.isNotBlank() }
    val failures = mutableListOf<String>()
    for (specifier in specifiers) {
        try {
            val namespace = dynamicImport(specifier).awaitJs()
            val module = callCoreFactory(namespace).awaitJs()
            return WasmSweetEditorCoreModule(module)
        } catch (t: Throwable) {
            failures += "$specifier (${t.message ?: t::class.simpleName})"
        }
    }
    throw IllegalStateException(
        "Could not load the SweetEditor compiled core module " +
            "sweeteditor_c_abi.js; tried: ${failures.joinToString("; ")}. " +
            "Serve/copy sweeteditor_c_abi.js and sweeteditor_c_abi.wasm " +
            "next to the bundle, or set SWEETEDITOR_C_ABI_JS to its path/URL.",
    )
}

private suspend fun <T : JsAny> Promise<T>.awaitJs(): T =
    suspendCoroutine { continuation ->
        then(
            onFulfilled = { value ->
                continuation.resume(value)
                null
            },
            onRejected = { error ->
                continuation.resumeWithException(
                    IllegalStateException(error.toString()),
                )
                null
            },
        )
    }

/**
 * Dynamic import through the `Function` constructor so bundlers
 * (webpack) do not try to resolve the variable specifier at build time:
 * the core module is a runtime resource, not part of the Kotlin bundle.
 */
@JsFun("(specifier) => Function('s', 'return import(s)')(specifier)")
private external fun dynamicImport(specifier: String): Promise<JsAny>

@JsFun("(namespace) => (namespace.default ?? namespace)()")
private external fun callCoreFactory(namespace: JsAny): Promise<JsAny>

/**
 * Returns newline-joined specifiers to try, in order:
 * `SWEETEDITOR_C_ABI_JS` override, Node filesystem hits for the given
 * relative candidates walking up from the working directory and this
 * module's directory, then plain relative specifiers for browser
 * bundles serving the resource next to the JS.
 */
@JsFun(
    """
    async (candidatesCsv) => {
      const candidates = candidatesCsv.split('\n').filter(Boolean);
      const specifiers = [];
      const env = globalThis.process?.env?.SWEETEDITOR_C_ABI_JS;
      if (env) specifiers.push(env);
      // Node only: in a browser the import('node:fs') probe itself
      // logs a CORS console error even though it is caught (found by
      // the served-sample CI smoke on the Wasm distribution).
      if (globalThis.process?.versions?.node) try {
        // Function-constructor import: a literal import('node:fs')
        // makes webpack fail the browser bundle ("Can't resolve
        // 'fs'"), even though this branch never runs in a browser.
        const dynImport = Function('s', 'return import(s)');
        const fs = await dynImport('node:fs');
        const starts = [];
        if (globalThis.process?.cwd) starts.push(process.cwd());
        try {
          const url = await dynImport('node:url');
          starts.push(url.fileURLToPath(new URL('.', import.meta.url)));
        } catch {}
        for (const start of starts) {
          let dir = start.replace(/\\/g, '/').replace(/\/$/, '');
          for (let depth = 0; depth < 9 && dir; depth++) {
            for (const suffix of candidates) {
              const path = dir + '/' + suffix;
              if (fs.existsSync(path)) {
                specifiers.push(/^[A-Za-z]:/.test(path) ? 'file:///' + path : path);
              }
            }
            const parent = dir.slice(0, dir.lastIndexOf('/'));
            if (parent === dir) break;
            dir = parent;
          }
        }
      } catch {}
      specifiers.push('./sweeteditor_c_abi.js', 'sweeteditor_c_abi.js');
      return [...new Set(specifiers)].join('\n');
    }
    """,
)
private external fun resolveCoreSpecifiers(candidatesCsv: String): Promise<JsString>

@JsFun(
    "(m, name, argTypes, argsJson) => " +
        "m.ccall(name, 'number', argTypes ? argTypes.split(',') : [], JSON.parse(argsJson)) | 0",
)
private external fun coreCcallInt(
    module: JsAny,
    name: String,
    argTypes: String,
    argsJson: String,
): Int

@JsFun(
    "(m, name, argTypes, argsJson) => { " +
        "m.ccall(name, null, argTypes ? argTypes.split(',') : [], JSON.parse(argsJson)); }",
)
private external fun coreCcallVoid(
    module: JsAny,
    name: String,
    argTypes: String,
    argsJson: String,
)

@JsFun("(m, size) => m._malloc(size)")
private external fun coreMalloc(module: JsAny, size: Int): Int

@JsFun("(m, ptr) => m._free(ptr)")
private external fun coreFree(module: JsAny, ptr: Int)

@JsFun("(m, ptr, type) => m.getValue(ptr, type)")
private external fun coreGetValue(module: JsAny, ptr: Int, type: String): Double

@JsFun("(m, ptr, value, type) => m.setValue(ptr, value, type)")
private external fun coreSetValue(module: JsAny, ptr: Int, value: Double, type: String)

@JsFun("(m, ptr) => m.UTF8ToString(ptr)")
private external fun coreUtf8ToString(module: JsAny, ptr: Int): String

@JsFun("(m, fn, sig) => m.addFunction(fn, sig)")
private external fun coreAddFunction2(
    module: JsAny,
    fn: (Int, Int) -> Double,
    sig: String,
): Int

@JsFun("(m, fn, sig) => m.addFunction(fn, sig)")
private external fun coreAddFunction1(
    module: JsAny,
    fn: (Int) -> Double,
    sig: String,
): Int

@JsFun("(m, fn, sig) => m.addFunction(fn, sig)")
private external fun coreAddFunctionMetrics(
    module: JsAny,
    fn: (Int, Int) -> Unit,
    sig: String,
): Int

@JsFun("(m, index) => m.removeFunction(index)")
private external fun coreRemoveFunction(module: JsAny, index: Int)

private class WasmSweetEditorCoreModule(
    private val module: JsAny,
) : SweetEditorCoreModule {

    override fun callInt(name: String, vararg args: CoreArg): Int =
        coreCcallInt(module, name, argTypes(args), argsJson(args))

    override fun callVoid(name: String, vararg args: CoreArg) {
        coreCcallVoid(module, name, argTypes(args), argsJson(args))
    }

    private fun argTypes(args: Array<out CoreArg>): String =
        args.joinToString(",") { arg ->
            when (arg) {
                is CoreArg.Num -> "number"
                is CoreArg.Flt -> "number"
                is CoreArg.Str -> "string"
            }
        }

    /**
     * `ccall` arguments as JSON: numbers verbatim, strings JSON-escaped.
     * Why JSON instead of a `JsArray`: building typed JS arrays from
     * Kotlin/Wasm needs several interop hops per call, while the
     * argument lists here are tiny and `JSON.parse` is exact for the
     * number/string shapes the C API takes.
     */
    private fun argsJson(args: Array<out CoreArg>): String =
        args.joinToString(",", "[", "]") { arg ->
            when (arg) {
                is CoreArg.Num -> arg.value.toString()
                // JSON has no NaN/Infinity; a non-finite float
                // argument degrades to 0 instead of breaking the call.
                is CoreArg.Flt ->
                    if (arg.value.isFinite()) arg.value.toString() else "0"
                is CoreArg.Str -> jsonString(arg.value)
            }
        }

    private fun jsonString(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch < ' ') {
                    out.append("\\u")
                    out.append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    out.append(ch)
                }
            }
        }
        out.append('"')
        return out.toString()
    }

    override fun malloc(size: Int): Int = coreMalloc(module, size)

    override fun free(ptr: Int) {
        coreFree(module, ptr)
    }

    override fun getI32(ptr: Int): Int = coreGetValue(module, ptr, "i32").toInt()

    override fun setI32(ptr: Int, value: Int) {
        coreSetValue(module, ptr, value.toDouble(), "i32")
    }

    override fun getI16(ptr: Int): Int = coreGetValue(module, ptr, "i16").toInt()

    override fun getI8(ptr: Int): Int = coreGetValue(module, ptr, "i8").toInt()

    override fun setI8(ptr: Int, value: Int) {
        coreSetValue(module, ptr, value.toDouble(), "i8")
    }

    override fun setF32(ptr: Int, value: Float) {
        coreSetValue(module, ptr, value.toDouble(), "float")
    }

    override fun getF32(ptr: Int): Float =
        coreGetValue(module, ptr, "float").toFloat()

    override fun utf8ToString(ptr: Int): String = coreUtf8ToString(module, ptr)

    override fun registerMeasurer(measurer: NativeTextMeasurer): IntArray {
        val indexes = IntArray(4)
        try {
            indexes[0] = coreAddFunction2(
                module,
                { textPtr, fontStyle ->
                    measurer.measureTextWidth(readUtf16Z(textPtr), fontStyle).toDouble()
                },
                "fii",
            )
            indexes[1] = coreAddFunction1(
                module,
                { textPtr -> measurer.measureInlayHintWidth(readUtf16Z(textPtr)).toDouble() },
                "fi",
            )
            indexes[2] = coreAddFunction1(
                module,
                { iconId -> measurer.measureIconWidth(iconId).toDouble() },
                "fi",
            )
            indexes[3] = coreAddFunctionMetrics(
                module,
                { metricsPtr, length ->
                    val metrics = measurer.fontMetrics()
                    if (length >= 1 && metrics.isNotEmpty()) setF32(metricsPtr, metrics[0])
                    if (length >= 2 && metrics.size >= 2) setF32(metricsPtr + 4, metrics[1])
                },
                "vii",
            )
        } catch (t: Throwable) {
            removeFunctions(indexes)
            throw t
        }
        return indexes
    }

    override fun removeFunctions(indexes: IntArray) {
        for (index in indexes) {
            if (index != 0) coreRemoveFunction(module, index)
        }
    }
}
