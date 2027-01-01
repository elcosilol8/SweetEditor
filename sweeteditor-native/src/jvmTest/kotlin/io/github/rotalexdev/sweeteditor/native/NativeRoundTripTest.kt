package io.github.rotalexdev.sweeteditor.native
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NativeRoundTripTest {
    @Test fun nativeDocumentRoundTripWhenLibraryPresent() {
        val bridge = nativeBridge()
        if (System.getenv("SWEETEDITOR_NATIVE") == "1") {
            assertTrue(bridge.available, "native library must load in native CI job")
            val handle = bridge.createDocument("val x = 1\n// hi")
            assertTrue(handle != 0L)
            assertEquals("val x = 1\n// hi", bridge.documentText(handle))
            bridge.freeDocument(handle)
        } else {
            // Without the built library the bridge must degrade, never crash.
            assertEquals(0L, bridge.createDocument("x").also { if (it != 0L) bridge.freeDocument(it) }.let { if (bridge.available) 0L else it })
        }
    }
}
