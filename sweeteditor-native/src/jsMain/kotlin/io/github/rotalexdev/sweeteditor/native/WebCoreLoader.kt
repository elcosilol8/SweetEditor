package io.github.rotalexdev.sweeteditor.native

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Kotlin/JS loader for the compiled core module. Dynamic-imports
 * `sweeteditor_c_abi.js`, awaits the async `SweetEditorCAbi` factory,
 * and wraps the instance. The `.wasm` beside the `.js` is located by
 * the Emscripten module itself, relative to its own URL, in both Node
 * and the browser.
 */
internal actual suspend fun loadSweetEditorCoreModule(): SweetEditorCoreModule {
    val failures = mutableListOf<String>()
    for (specifier in candidateSpecifiers()) {
        try {
            val namespace = awaitJsPromise(dynamicImport(specifier))
            val factory: dynamic =
                js("namespace.default !== undefined && namespace.default !== null ? namespace.default : namespace")
            val module = awaitJsPromise(factory())
            return JsSweetEditorCoreModule(module)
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

/**
 * Dynamic import through the `Function` constructor so bundlers
 * (webpack) do not try to resolve the variable specifier at build time:
 * the core module is a runtime resource, not part of the Kotlin bundle.
 */
private fun dynamicImport(specifier: String): dynamic =
    js("Function('s', 'return import(s)')(specifier)")

private suspend fun awaitJsPromise(promise: dynamic): dynamic =
    suspendCoroutine { continuation ->
        promise.then(
            { value: dynamic -> continuation.resume(value) },
            { error: dynamic ->
                continuation.resumeWithException(
                    IllegalStateException(error?.toString() ?: "promise rejected"),
                )
            },
        )
    }

/**
 * Specifiers to try, in order: `SWEETEDITOR_C_ABI_JS` override, Node
 * filesystem hits for [CORE_JS_RELATIVE_CANDIDATES] walking up from the
 * working directory and this file's directory, then plain relative
 * specifiers for browser bundles serving the resource next to the JS.
 */
private suspend fun candidateSpecifiers(): List<String> {
    val result = linkedSetOf<String>()
    val envOverride = js(
        "typeof process !== 'undefined' && process.env " +
            "? process.env.SWEETEDITOR_C_ABI_JS : undefined",
    ) as? String
    if (!envOverride.isNullOrBlank()) result += envOverride

    // Node-only filesystem probe. `node:fs` is loaded through the same
    // Function-constructor dynamic import as the core module: a literal
    // require('fs') here makes webpack fail the browser bundle with
    // "Can't resolve 'fs'" (found by the served-sample CI smoke), even
    // though the branch never runs in a browser.
    val isNode = js(
        "typeof process !== 'undefined' && !!(process.versions && process.versions.node)",
    ) as Boolean
    val fs: dynamic = if (isNode) {
        try {
            awaitJsPromise(dynamicImport("node:fs"))
        } catch (_: Throwable) {
            null
        }
    } else {
        null
    }
    if (fs != null) {
        val starts = mutableListOf<String>()
        val cwd = js(
            "typeof process !== 'undefined' && process.cwd ? process.cwd() : undefined",
        ) as? String
        if (!cwd.isNullOrBlank()) starts += cwd
        val dirname = js("typeof __dirname !== 'undefined' ? __dirname : undefined") as? String
        if (!dirname.isNullOrBlank()) starts += dirname
        for (start in starts) {
            var dir = start.replace('\\', '/').trimEnd('/')
            repeat(9) {
                if (dir.isEmpty()) return@repeat
                for (suffix in CORE_JS_RELATIVE_CANDIDATES) {
                    val path = "$dir/$suffix"
                    val exists = try {
                        fs.existsSync(path) as Boolean
                    } catch (_: Throwable) {
                        false
                    }
                    if (exists) result += toImportSpecifier(path)
                }
                val parent = dir.substringBeforeLast('/', "")
                if (parent == dir) return@repeat
                dir = parent
            }
        }
    }

    result += "./sweeteditor_c_abi.js"
    result += "sweeteditor_c_abi.js"
    return result.toList()
}

/** Absolute POSIX paths import directly; Windows drive paths need a file URL. */
private fun toImportSpecifier(path: String): String =
    if (path.length >= 2 && path[1] == ':') "file:///$path" else path

private class JsSweetEditorCoreModule(
    private val module: dynamic,
) : SweetEditorCoreModule {

    override fun callInt(name: String, vararg args: CoreArg): Int {
        val result: dynamic = module.ccall(name, "number", argTypes(args), argValues(args))
        return (result as Double).toInt()
    }

    override fun callVoid(name: String, vararg args: CoreArg) {
        module.ccall(name, null, argTypes(args), argValues(args))
    }

    private fun argTypes(args: Array<out CoreArg>): Array<String> =
        Array(args.size) { i ->
            when (args[i]) {
                is CoreArg.Num -> "number"
                is CoreArg.Flt -> "number"
                is CoreArg.Str -> "string"
            }
        }

    private fun argValues(args: Array<out CoreArg>): Array<Any> =
        Array(args.size) { i ->
            when (val arg = args[i]) {
                is CoreArg.Num -> arg.value
                is CoreArg.Flt -> arg.value
                is CoreArg.Str -> arg.value
            }
        }

    override fun malloc(size: Int): Int = (module._malloc(size) as Double).toInt()

    override fun free(ptr: Int) {
        module._free(ptr)
    }

    override fun getI32(ptr: Int): Int = (module.getValue(ptr, "i32") as Double).toInt()

    override fun setI32(ptr: Int, value: Int) {
        module.setValue(ptr, value, "i32")
    }

    override fun getI16(ptr: Int): Int = (module.getValue(ptr, "i16") as Double).toInt()

    override fun getI8(ptr: Int): Int = (module.getValue(ptr, "i8") as Double).toInt()

    override fun setI8(ptr: Int, value: Int) {
        module.setValue(ptr, value, "i8")
    }

    override fun setF32(ptr: Int, value: Float) {
        module.setValue(ptr, value, "float")
    }

    override fun getF32(ptr: Int): Float =
        (module.getValue(ptr, "float") as Double).toFloat()

    override fun utf8ToString(ptr: Int): String = module.UTF8ToString(ptr) as String

    override fun registerMeasurer(measurer: NativeTextMeasurer): IntArray {
        val indexes = IntArray(4)
        try {
            indexes[0] = addFunction(
                { textPtr: Int, fontStyle: Int ->
                    measurer.measureTextWidth(readUtf16Z(textPtr), fontStyle)
                },
                "fii",
            )
            indexes[1] = addFunction(
                { textPtr: Int -> measurer.measureInlayHintWidth(readUtf16Z(textPtr)) },
                "fi",
            )
            indexes[2] = addFunction(
                { iconId: Int -> measurer.measureIconWidth(iconId) },
                "fi",
            )
            indexes[3] = addFunction(
                { metricsPtr: Int, length: Int ->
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

    private fun addFunction(fn: dynamic, signature: String): Int =
        (module.addFunction(fn, signature) as Double).toInt()

    override fun removeFunctions(indexes: IntArray) {
        for (index in indexes) {
            if (index != 0) module.removeFunction(index)
        }
    }
}
