package io.github.rotalexdev.sweeteditor.native

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.js.Promise
import kotlin.test.Test

/**
 * Node round-trip against the real compiled core module; the shared
 * assertions live in webTest. Returning a [Promise] is how kotlin.test
 * on JS awaits asynchronous tests (Mocha). Browser/Karma is not run.
 */
class NativeWebSessionJsTest {
    @Test
    fun webSessionRoundTrip(): Promise<Unit> = Promise { resolve, reject ->
        suspend { nativeWebSessionRoundTrip() }.startCoroutine(
            object : Continuation<Unit> {
                override val context: EmptyCoroutineContext = EmptyCoroutineContext

                override fun resumeWith(result: Result<Unit>) {
                    result.fold(
                        onSuccess = { resolve(Unit) },
                        onFailure = { reject(it) },
                    )
                }
            },
        )
    }
}
